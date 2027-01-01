import UIKit
import AudioToolbox
import TeleHexCore

final class KeyboardDriver {
    let preferences: KeyboardPreferences
    let store: KeyboardDataStore
    lazy var view = HexKeyboardView(preferences: preferences)
    let session = TypingSession()
    lazy var files: KeyboardFiles = {
        let service = KeyboardFiles(store: store,preferences: preferences)
        service.onReload = { [weak self] configurationChanged in
            guard let self else { return }
            self.loadContacts() // khôi phục bản sao lưu thay cả tệp đã nhớ
            if configurationChanged { self.applyConfiguration() }
            self.reloadVocabulary()
        }
        service.onMessage = { [weak self] in self?.view.message($0) }
        return service
    }()
    private let document: () -> TextDocument
    private let traits: () -> (UIKeyboardType, UITextAutocapitalizationType)
    private let loadVocabulary: VocabularyLoader.Load
    private var preferredEnglish = false
    private var currentDocument: UUID?
    private var wordDeleteAnchor: DocumentAnchor?
    private var generation = 0
    /// Khoá hoa, hoa/thường một lần (⇧, vuốt lên phím cách): quy tắc chung với Android (module typing).
    private let caps = CapsState()
    /// Ô nhập tự viết hoa ở vị trí con trỏ (đầu câu…).
    private var automaticCapital = false
    private var capsLock: Bool { caps.capsLock }
    /// Chữ sắp gõ là hoa: khoá hoa, ⇧ một lần, hoặc tự viết hoa của ô nhập chưa bị ghi đè.
    private var upperNext: Bool { caps.upperNext(auto: automaticCapital) }
    /// Ngưỡng chạm đúp ⇧ (ms), như mặc định của Android.
    static let doubleTapMs: Int64 = 300
    var onNextKeyboard: (() -> Void)?
    var fullAccess: () -> Bool = { false }
    /// Clipboard cho cắt/chép/dán trên phím cách; test dùng clipboard riêng.
    var pasteboard = UIPasteboard.general
    lazy var clipboard = ClipboardHistory(store: store)
    /// Lịch sử clipboard: người dùng bật trong app và bàn phím có Truy cập đầy đủ (iOS mới cho đọc clipboard).
    var clipboardEnabled: Bool { fullAccess() && preferences.configuration.clipboardHistory }

    init(preferences: KeyboardPreferences = KeyboardPreferences(), store: KeyboardDataStore = KeyboardDataStore(), document: @escaping () -> TextDocument, traits: @escaping () -> (UIKeyboardType, UITextAutocapitalizationType), loadVocabulary: @escaping VocabularyLoader.Load = VocabularyLoader.load) {
        self.preferences = preferences; self.store = store; self.document = document; self.traits = traits
        self.loadVocabulary = loadVocabulary
        session.configure(preferences)
        loadContacts()
        session.onContactsChanged = { [weak self] in self?.saveContacts() }
        session.onPersonalChanged = { [weak self] text in self?.store.schedulePersonal(text) }
        session.capitalizesWord = { [weak self] before in
            guard let self else { return false }
            return self.capsLock || Self.capitalizes(self.traits().1, before: before, enabled: self.preferences.configuration.autoCapitalization)
        }
        view.onKey = { [weak self] key in
            guard let self else { return }
            self.update()
            if self.session.composing.isEmpty { self.session.suppressCapitalizationLearning = self.capsLock || self.automaticCapital }
            if self.fullAccess() {
                if self.preferences.configuration.haptics { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
                if self.preferences.configuration.sound { AudioServicesPlaySystemSound(1104) }
            }
            self.session.press(key, in: self.document())
            // Như Android: hoa/thường một lần chỉ cho chữ kế tiếp; dấu câu, ↵, ⌫ cũng bỏ nó (cách thì không). Phím khác
            // chen giữa thì không còn là chạm đúp ⇧.
            if key != " " { self.caps.clearOneShot() }
            self.caps.otherKey()
            self.update()
        }
        view.onCandidate = { [weak self] word in
            guard let self else { return }
            // Gợi ý đã viết hoa/thường sẵn theo quy tắc chung (module typing): chèn đúng chữ đang hiện, như Android
            let value = self.view.emoji?.variant(word,gender: self.preferences.configuration.emojiGender,tone: self.preferences.configuration.emojiTone) ?? word
            self.session.choose(word,replacement: value,in: self.document())
            // Chọn gợi ý cũng là đã gõ chữ kế tiếp: bỏ ⇧ một lần, như Android
            self.caps.clearOneShot()
            self.update()
        }
        view.onForgetCandidate = { [weak self] word in
            guard let self else { return }; self.session.forget(word,in: self.document()); self.update()
        }
        view.onToggleLanguage = { [weak self] in
            guard let self else { return }
            // Như Android: chốt âm tiết đang gõ trước khi đổi (khôi phục phím "ủe" → user, học từ)
            self.session.finishComposition(in: self.document())
            self.session.englishMode.toggle(); self.preferredEnglish=self.session.englishMode; self.update()
        }
        view.onCapsLock = { [weak self] in
            guard let self else { return }
            // Như Android: tắt khoá thì tự viết hoa chạy lại; đầu câu thì chữ kế tiếp ra thường; còn lại khoá hoa
            let locked = self.caps.toggleLock(auto: self.automaticCapital)
            if let locked { self.view.message(locked.boolValue ? "⇪ Khoá chữ hoa" : "Tắt khoá chữ hoa") }
            self.update()
        }
        view.onShift = { [weak self] in self?.pressShift() }
        view.onNextKeyboard = { [weak self] in self?.onNextKeyboard?() }
        view.onPreferencesChanged = { [weak self] in
            self?.applyConfiguration()
        }
        view.onGlide = { [weak self] path, centers in
            guard let self else { return }
            let attempted = self.session.glide(path: path,centers: centers,in: self.document()); self.update()
            if attempted && self.session.candidates.isEmpty { self.view.message("Chưa nhận ra từ, thử lướt lại") }
        }
        view.onCursor = { [weak self] horizontal, vertical in
            guard let self else { return }
            if horizontal != 0 { self.session.moveCursor(horizontal,in: self.document()) }
            if vertical != 0 { self.session.moveLine(vertical,in: self.document()) }
            self.update()
        }
        view.onWordDelete = { [weak self] count, commit, toLineStart in
            guard let self else { return }
            if count == 0 && !commit && !toLineStart { self.wordDeleteAnchor = DocumentAnchor(self.document()) }
            if commit, let anchor = self.wordDeleteAnchor {
                if !anchor.selected.isEmpty { self.command("space-left") }
                else { self.session.deleteWords(count,toLineStart: toLineStart,anchor: anchor,in: self.document()) }
                self.wordDeleteAnchor=nil; self.update()
            }
        }
        view.onCommand = { [weak self] command in self?.command(command) }
        view.onInsertText = { [weak self] text in
            guard let self else { return }; self.session.insertText(text, in: self.document()); self.update()
        }
        view.clipboard = clipboard
        reloadVocabulary()
    }
    /// Phím ⇧ của bố cục truyền thống, như Android: chữ kế tiếp đang thường thì viết hoa, đang hoa (cả tự viết hoa
    /// đầu câu) thì viết thường; chạm đúp thì khoá chữ hoa, chạm lần nữa để tắt.
    func pressShift() {
        caps.pressShift(nowMs: Int64(Date().timeIntervalSince1970 * 1000), doubleTapMs: Self.doubleTapMs, auto: automaticCapital)
        update()
    }
    /// Cài đặt app gửi qua App Group: áp khi bàn phím mở ra, chạy lệnh xoá dữ liệu học/nạp lại gói ngôn ngữ.
    /// Có Truy cập đầy đủ thì báo lại profile đang dùng để app hiện đúng.
    func syncShared(_ shared: UserDefaults? = SharedSettings.store) {
        let update = preferences.applyShared(from: shared)
        if update.clearPersonal { session.clearLearned(in: document()); store.clearPersonal() }
        if update.changed { applyConfiguration() }
        if update.clearPersonal || update.reloadPacks { reloadVocabulary() }
        if fullAccess() { SharedSettings.reportKeyboardProfiles(preferences.configuration, in: shared) }
        if clipboardEnabled { clipboard.prune() }
    }
    private func loadContacts() {
        session.contacts = ContactMemory(saved: store.read(KeyboardDataStore.contactsFile).flatMap { String(data: $0, encoding: .utf8) } ?? "")
    }
    private func saveContacts() {
        guard let contacts = session.contacts else { return }
        try? store.save(Data(contacts.serialize().utf8), name: KeyboardDataStore.contactsFile)
    }
    /// Loại ô nhập đối với việc nhớ số điện thoại và email. Thanh địa chỉ/tìm kiếm của trình duyệt và ô chỉ nhận chữ Latinh (tên đăng nhập,
    /// mã) thì không nhớ. iOS tự thay bằng bàn phím hệ thống ở ô số điện thoại, nên `.phone` chỉ gặp ở bàn phím nhúng trong app.
    static func contactField(_ type: UIKeyboardType) -> ContactField {
        switch type {
        case .emailAddress: return .email
        case .phonePad, .namePhonePad: return .phone
        case .numberPad, .asciiCapableNumberPad: return .number
        case .URL, .webSearch, .asciiCapable, .decimalPad: return .none
        default: return .text
        }
    }
    private func applyConfiguration() {
        if fullAccess() { SharedSettings.reportKeyboardProfiles(preferences.configuration, in: SharedSettings.store) }
        // Tắt lịch sử clipboard là xoá hết những gì đã lưu.
        if !preferences.configuration.clipboardHistory && !clipboard.items.isEmpty { clipboard.clearAll() }
        // Tắt nhớ số điện thoại và email cũng vậy.
        if !preferences.configuration.contacts, session.contacts?.isEmpty == false { session.contacts?.clear(); store.remove(KeyboardDataStore.contactsFile) }
        session.configure(preferences)
        update()
        view.superview?.setNeedsLayout()
    }
    /// Đổi hướng màn: profile đang hiện đổi (profile ngang), ô kề cho sửa gõ sai và lưới phím theo.
    func setLandscape(_ landscape: Bool) {
        guard preferences.landscape != landscape else { return }
        preferences.landscape = landscape
        session.configureVocabulary(preferences)
        update()
    }
    func reloadVocabulary() {
        generation += 1; let request = generation
        session.reset(); session.vocabulary = nil
        loadVocabulary(store) { [weak self] vocabulary, emoji in
            guard let self, request == self.generation else { return }
            self.session.vocabulary=vocabulary; self.session.emoji=emoji; self.view.emoji=emoji
            self.session.configureVocabulary(self.preferences)
            self.update(); self.view.refreshPanel()
        }
    }
    /// Nhãn phím ↵ theo nút Return của ô nhập, cùng chữ với Android (module typing).
    static func enterLabel(_ type: UIReturnKeyType) -> String {
        let action: EnterKey.Action
        switch type {
        case .search, .google, .yahoo: action = .search
        case .send: action = .send
        case .go, .route, .join: action = .go
        case .next: action = .next
        case .done, .continue: action = .done
        default: action = .none
        }
        return EnterKey.shared.label(action: action)
    }
    /// Ô nhập tự viết hoa chữ đứng sau `before` không (đầu câu, đầu mọi từ…), theo quy tắc của Android (`AutoCap`): đầu
    /// câu cần khoảng trắng sau dấu chấm nên "google.com" không thành "google.Com".
    static func capitalizes(_ capitalization: UITextAutocapitalizationType, before: String, enabled: Bool) -> Bool {
        guard enabled else { return false }
        let mode: AutoCap.Mode
        switch capitalization {
        case .allCharacters: mode = .characters
        case .words: mode = .words
        case .sentences: mode = .sentences
        default: mode = .none
        }
        return AutoCap.shared.capitalizes(textBefore: before, mode: mode)
    }
    func update() {
        let document = document(), (type,capitalization) = traits()
        if document.documentID != currentDocument {
            session.finishContact()
            currentDocument = document.documentID; session.reset(); caps.reset()
            session.englishMode = preferredEnglish || [.emailAddress,.URL,.asciiCapable].contains(type)
            // Như Android: ô số nguyên không có `-` và `.`, ô số thập phân không có `-`; ô điện thoại có cả hai
            let integer = [.numberPad,.asciiCapableNumberPad].contains(type)
            view.setNumeric([.numberPad,.phonePad,.decimalPad,.asciiCapableNumberPad,.numbersAndPunctuation].contains(type),
                            minus: !integer && type != .decimalPad, dot: !integer)
        }
        let restricted = [.emailAddress,.URL,.numberPad,.phonePad,.decimalPad,.asciiCapable,.asciiCapableNumberPad].contains(type)
        session.learningAllowed = !restricted
        session.contactField = Self.contactField(type)
        session.suggestionsEnabled = preferences.suggestions && !restricted
        automaticCapital = Self.capitalizes(capitalization, before: document.beforeInput ?? "", enabled: preferences.configuration.autoCapitalization)
        view.capsLocked = capsLock
        view.glideAllowed = session.glideAvailable
        // Kéo đổi chỗ phím chỉ khi có Truy cập đầy đủ, để profile tạo ra về được app.
        view.rearrangeAllowed = fullAccess()
        view.clipboardEnabled = clipboardEnabled
        view.validNextLetter = preferences.configuration.dynamicHitZones && !session.englishMode
            ? { [weak self] letter in self?.session.keepsSyllableValid(letter) ?? true } : nil
        view.enterLabel = Self.enterLabel(document.returnKey)
        session.capsLock = capsLock; session.capitalizeNext = upperNext
        session.refreshCandidates(in: document)
        view.update(candidates: session.candidates,english: session.englishMode,uppercase: upperNext)
    }
    private func command(_ name: String) {
        let doc = document()
        switch name {
        // Vuốt trái phím cách: xoá một ký tự; có vùng chọn trong ứng dụng thì cắt.
        case "space-left":
            if selection(in: doc) != nil { clipboardAction("cut", in: doc) } else { session.press("⌫",in: doc) }
        // Vuốt lên phím cách: có vùng chọn thì chép, không thì khoá/mở chữ hoa.
        case "space-up":
            if selection(in: doc) != nil { clipboardAction("copy", in: doc) } else { view.onCapsLock?(); return }
        case "paste": clipboardAction("paste", in: doc)
        // Hai ngón vuốt trái/phải: báo kết quả như Android.
        case "undo": view.message(session.undo(in: doc) ? "↶ Đã hoàn tác" : "Không còn gì để hoàn tác")
        case "redo": view.message(session.redo(in: doc) ? "↷ Đã làm lại" : "Không còn gì để làm lại")
        case "clear-personal":
            session.clearLearned(in: doc); store.clearPersonal()
            reloadVocabulary()
        case "remove-VI", "remove-EN":
            store.remove(name == "remove-VI" ? "vi.ngram" : "en.ngram"); reloadVocabulary()
        case "import-VI", "import-EN", "import-backup", "export-backup": files.run(name)
        default: break
        }
        update()
    }
    private func selection(in doc: TextDocument) -> String? { doc.selection.flatMap { $0.isEmpty ? nil : $0 } }
    /// Cắt/chép vùng chọn của ứng dụng, dán clipboard. iOS chỉ cho bàn phím đọc/ghi clipboard khi có Truy cập đầy đủ;
    /// không có quyền thì cắt vẫn xoá vùng chọn như trước (hoàn tác được) và báo cần quyền.
    private func clipboardAction(_ action: String, in doc: TextDocument) {
        guard fullAccess() else {
            if action == "cut" { session.press("⌫",in: doc) }
            view.message(action == "cut" ? "Đã xoá; cần Truy cập đầy đủ để cắt vào clipboard"
                         : "Cần cho phép Truy cập đầy đủ để \(action == "copy" ? "chép" : "dán")")
            return
        }
        if action == "paste" {
            guard let text = pasteboard.string, !text.isEmpty else { view.message("Clipboard trống"); return }
            session.insertText(text, in: doc); view.message("Đã dán")
            return
        }
        guard let text = selection(in: doc) else { return }
        pasteboard.string = text
        if action == "cut" { session.press("⌫",in: doc) }
        view.message(action == "cut" ? "✂ Đã cắt" : "Đã chép")
    }
}
