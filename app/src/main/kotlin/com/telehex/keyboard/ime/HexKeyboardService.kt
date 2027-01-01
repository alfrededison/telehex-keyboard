package com.telehex.keyboard.ime

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.LinearLayout
import com.telehex.keyboard.data.ClipboardStore
import com.telehex.keyboard.data.ContactStore
import com.telehex.keyboard.data.PredictionStore
import com.telehex.keyboard.data.Prefs
import com.telehex.layout.KeyCode
import com.telehex.layout.Landscape
import com.telehex.layout.Profile
import com.telehex.keyboard.settings.SettingsActivity
import com.telehex.typing.CapsState
import com.telehex.typing.ClipEntities
import com.telehex.typing.ClipEntity
import com.telehex.typing.ClipField
import com.telehex.typing.ContactField
import com.telehex.typing.ContactMemory
import com.telehex.typing.EnterKey
import com.telehex.typing.Shortcuts
import com.telehex.typing.Spacing
import com.telehex.typing.Suggestions
import com.telehex.telex.Corrector
import com.telehex.telex.TelexDecomposer
import com.telehex.telex.TelexEngine
import com.telehex.telex.predict.GlideDecoder
import com.telehex.telex.predict.EnglishPredictor
import com.telehex.telex.predict.PredictionContext

class HexKeyboardService : InputMethodService(), KeyboardView.Listener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: Prefs
    private lateinit var engine: TelexEngine
    private lateinit var root: LinearLayout
    private lateinit var toast: ActionToast
    private lateinit var candidateBar: CandidateBar
    private lateinit var keyboardView: KeyboardView
    private var emojiPanel: EmojiPanel? = null
    private var dialpad: DialpadView? = null
    private var editPanel: EditPanel? = null
    private var expandedSuggestions: SuggestionPanel? = null
    private lateinit var clipboardStore: ClipboardStore
    private lateinit var contacts: ContactStore
    private var contactField = ContactField.NONE
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }
    /** Email, số trong văn bản vừa chép, gợi ý dán riêng từng mục; chỉ giữ trong bộ nhớ. */
    private var clipEntities: List<ClipEntity> = emptyList()
    private var clipTime = 0L
    /** Đã gõ vào ô hiện tại: nhường thanh gợi ý cho chữ đang gõ tới khi sang ô khác hoặc chép tiếp. */
    private var clipsHidden = false
    /** Chế độ tìm emoji: chữ gõ vào thanh tìm thay vì ô nhập. */
    private var emojiSearch = false

    private val history = EditHistory()
    private lateinit var spaceGestures: SpaceGestures
    private var corrector: Corrector? = null
    private lateinit var predictions: PredictionStore
    private val glideDecoder = GlideDecoder()
    private var englishSuggestionsAllowed = false
    private var glideSuggestions: List<String> = emptyList()
    /** Các âm tiết vừa chốt trong ô nhập hiện tại (ngữ cảnh dự đoán), gần nhất ở cuối. */
    private val recent = ArrayDeque<String>()
    private var noLearning = false
    private var personalDirty = false
    // Chỉ xoá cờ khi đã thật sự lên lịch ghi (đang nạp thì store tự ghi khi nạp xong)
    private val savePersonal = Runnable { if (personalDirty && predictions.saveAsync()) personalDirty = false }
    private var touchOffsets: MutableMap<String, FloatArray> = HashMap()
    private var offsetsDirty = false
    /** Độ lệch trong bộ nhớ học khi màn ngang (lưu vào bộ riêng). */
    private var offsetsLandscape = false
    private val saveOffsets = Runnable {
        if (!offsetsDirty) return@Runnable
        offsetsDirty = false
        val dp = touchOffsets.mapValues { floatArrayOf(it.value[0] / density(), it.value[1] / density()) }
        if (offsetsLandscape) prefs.landscapeTouchOffsets = dp else prefs.touchOffsets = dp
    }

    private fun density(): Float = resources.displayMetrics.density

    private fun loadOffsets() {
        offsetsLandscape = landscape
        offsetsDirty = false
        val dp = if (landscape) prefs.landscapeTouchOffsets else prefs.touchOffsets
        touchOffsets = dp.mapValues { floatArrayOf(it.value[0] * density(), it.value[1] * density()) }.toMutableMap()
        if (::keyboardView.isInitialized) keyboardView.touchOffsets = if (prefs.learnTouchOffsets) touchOffsets else null
    }

    /** Bỏ độ lệch trong bộ nhớ mà không ghi (bản lưu đã bị xoá hay không còn khớp bố cục). */
    private fun dropOffsets() {
        touchOffsets.clear(); offsetsDirty = false
        if (::keyboardView.isInitialized) keyboardView.removeCallbacks(saveOffsets)
    }

    private fun rebuildCorrector() {
        corrector = Corrector(engine.config, shownProfile().letters.letterNeighbors())
    }

    /** Màn ngang: profile ngang, lưới thấp, chia đôi ([Landscape]). Cập nhật ở [updateOrientation]. */
    private var landscape = false
    private var shownCache: Profile? = null

    /** Ba lớp bàn phím đang hiện: profile ngang khi màn ngang, không thì profile đang dùng. */
    private fun shownProfile(): Profile =
        shownCache ?: (if (landscape) prefs.landscapeProfile else prefs.portraitLayers).also { shownCache = it }

    private fun screenIsLandscape(): Boolean =
        resources.displayMetrics.let { Landscape.isLandscape(it.widthPixels.toFloat(), it.heightPixels.toFloat()) }

    /** Đổi hướng màn: đổi profile, độ lệch chạm và kích thước lưới theo hướng mới. */
    private fun updateOrientation() {
        val now = screenIsLandscape()
        if (now != landscape) {
            if (::keyboardView.isInitialized) keyboardView.removeCallbacks(saveOffsets)
            saveOffsets.run() // độ lệch chưa ghi thuộc hướng cũ
            landscape = now
            shownCache = null
            loadOffsets()
            rebuildCorrector()
        }
        if (!::keyboardView.isInitialized) return
        applyLandscape()
        refreshKeys()
    }

    private fun applyLandscape() {
        candidateBar.compact = landscape
        keyboardView.landscape = if (!landscape) null else KeyboardView.LandscapeLayout(
            resources.displayMetrics.heightPixels.toFloat(), dpF(Landscape.BAR.toInt()), prefs.splitLandscape,
        )
        (toast.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let {
            it.topMargin = dp((if (landscape) Landscape.BAR.toInt() else CandidateBar.HEIGHT_DP) + 8)
            toast.layoutParams = it
        }
    }

    /** Màn ngang vẫn thấy ứng dụng: không dùng ô nhập toàn màn hình của hệ thống. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOrientation()
    }

    private var sink: TextSink = ComposingSink()
    private var mode = Mode.ABC
    private var symbolPage = 1
    /** Ô mật khẩu: tắt Telex, không học, không lưu clipboard, không tự viết hoa. */
    private var secureField = false
    /** Chế độ EN: tắt Telex, gõ đúng phím. Bật sẵn ở app đã chọn và ô email; vuốt xuống phím cách để đổi. */
    private var english = false
    /** EN/VI đổi bằng tay, giữ qua các ô của cùng app ([overridePkg]); null = theo mặc định của app. */
    private var englishOverride: Boolean? = null
    private var overridePkg = ""
    /** Ô email: luôn mở ở EN; đổi bằng tay ở đây chỉ áp cho ô này, không thành lựa chọn của cả app. */
    private var emailField = false
    private val telexEnabled: Boolean get() = !secureField && !english
    private var enterLabel = "↵"
    private var candStart = -1
    private var candEnd = -1
    private var selStart = 0
    private var selEnd = 0
    private var cursorMode = false
    private var numberOnly = false
    /** Chữ đầu của âm tiết đang soạn được viết hoa chỉ vì đầu câu (hoặc khoá chữ hoa): học như chữ thường. */
    private var autoCappedFirst = false
    /** Từ đã có trong ô nhập vừa được nạp lại để sửa: chốt y nguyên thì không học lại lần nữa. */
    private var resumedWord: String? = null

    /** Ghi đè tự viết hoa (phím ⇧, vuốt lên phím cách), dùng chung quy tắc với iOS. */
    private val caps = CapsState()

    /** Bỏ chữ hoa/thường một lần (chỉ dành cho chữ kế tiếp); giữ khoá chữ hoa. */
    private fun clearOneShotCaps() = caps.clearOneShot()
    /**
     * Văn bản vừa chèn từ một gợi ý trên thanh, kết thúc bằng khoảng trắng tự thêm. Dấu câu gõ ngay
     * sau đó (phím kế tiếp) xoá khoảng trắng này: chọn "không" rồi gõ "," ra "không,".
     */
    private var suggestionSpace: String? = null
    /** Văn bản quanh con trỏ: nhận ra con trỏ còn ở đúng chỗ cũ, kể cả khi chỗ khác cũng kết thúc bằng cùng chữ. */
    private data class CursorContext(val before: String, val after: String)
    /**
     * Chỗ vừa chèn một gợi ý mà không kèm khoảng trắng, vì sau con trỏ đã có khoảng trắng hay dấu câu. Chữ gõ tiếp
     * ngay sau gợi ý đó được tách ra ([separateFromPick]): "hel| world" chọn "help" rồi gõ "me" ra "help me world".
     */
    private var unspacedPick: CursorContext? = null
    private var numberSigned = true
    private var numberDecimal = true
    private var autoDial = false

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        // Profile có sẵn đổi ở bản mới (hay đã bỏ): áp ngay, đừng chờ mở Cài đặt
        prefs.ensureProfiles()
        prefs.registerListener(this)
        engine = TelexEngine(prefs.telexConfig())
        spaceGestures = SpaceGestures(spaceHost)
        landscape = screenIsLandscape()
        rebuildCorrector()
        predictions = loadPredictions()
        clipboardStore = ClipboardStore(this)
        contacts = ContactStore(this)
        clipboard().addPrimaryClipChangedListener(clipListener)
        loadOffsets()
    }

    override fun onDestroy() {
        prefs.unregisterListener(this)
        clipboard().removePrimaryClipChangedListener(clipListener)
        if (::keyboardView.isInitialized) keyboardView.removeCallbacks(savePersonal)
        predictions.close(save = personalDirty)
        super.onDestroy()
    }

    private fun loadPredictions(): PredictionStore = PredictionStore(this).also { store ->
        store.loadAsync { if (predictions === store && ::candidateBar.isInitialized && isInputViewShown) updateBar() }
    }

    private fun onClipChanged() {
        clipEntities = emptyList() // kể cả khi clipboard vừa bị xoá hay nội dung mới không được đọc
        readClip()
        if (::candidateBar.isInitialized && isInputViewShown) updateBar()
    }

    /** Lưu clipboard history và tách email, số để gợi ý; bỏ qua nội dung nhạy cảm và khi đang ở ô mật khẩu. */
    private fun readClip() {
        if ((!prefs.clipboardHistory && !prefs.clipboardSuggestions) || secureField) return
        val clip = clipboard().primaryClip ?: return
        if (clip.itemCount == 0) return
        val desc = clip.description
        if (Build.VERSION.SDK_INT >= 33 && desc.extras?.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE) == true) return
        val item = clip.getItemAt(0)
        // Chỉ chữ thật: chép ảnh hay file ra URI, số trong đó vô nghĩa
        if (prefs.clipboardSuggestions) item.text?.let {
            clipEntities = ClipEntities.find(it.toString())
            clipTime = android.os.SystemClock.elapsedRealtime()
            clipsHidden = false
        }
        if (!prefs.clipboardHistory) return
        val text = item.coerceToText(this)?.toString() ?: return
        clipboardStore.add(text)
        if (mode == Mode.EDIT) editPanel?.showClipboard(clipboardStore.all())
    }

    /** Email, số vừa chép hợp với ô đang nhập; rỗng khi đã gõ vào ô, quá hạn hoặc ở ô mật khẩu. */
    private fun clipOffers(): List<String> {
        if (clipEntities.isEmpty() || clipsHidden || secureField || !prefs.clipboardSuggestions) return emptyList()
        if (android.os.SystemClock.elapsedRealtime() - clipTime > CLIP_OFFER_MS) { clipEntities = emptyList(); return emptyList() }
        return ClipEntities.offers(clipEntities, clipField())
    }

    private fun clipField(): ClipField = when {
        numberOnly -> ClipField.NUMBER
        autoDial -> ClipField.PHONE
        emailField -> ClipField.EMAIL
        else -> ClipField.TEXT
    }

    /** Dán một mục; các mục còn lại vẫn hiện để điền tiếp ô khác (email rồi số điện thoại). */
    private fun pasteClip(text: String) {
        val field = clipField()
        clipEntities = clipEntities.filter { it.insertion(field) != text }
        pasteText(text)
    }

    private fun openEditPanel() {
        commitSyllable()
        val t = Theme.resolve(this, prefs.themeMode, prefs.accent)
        val panel = editPanel ?: EditPanel(this, t).also { p ->
            p.listener = object : EditPanel.Listener {
                override fun onAction(action: String) = editAction(action)
                override fun onPasteItem(text: String) { pasteText(text) }
                override fun onPinItem(text: String) { clipboardStore.togglePin(text); p.showClipboard(clipboardStore.all()) }
                override fun onDeleteItem(text: String) { clipboardStore.remove(text); p.showClipboard(clipboardStore.all()) }
            }
            editPanel = p
        }
        panel.pad.hapticEnabled = prefs.haptic
        panel.pad.soundEnabled = prefs.sound
        panel.pad.longPressMs = prefs.longPressMs.toLong()
        panel.showClipboard(clipboardStore.all())
        mode = Mode.EDIT
        showPanel(panel)
    }

    private fun editAction(action: String) {
        when (action) {
            "abc" -> openAbc()
            "up" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_UP)
            "down" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_DOWN)
            "left" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
            "right" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
            "home" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_MOVE_HOME)
            "end" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_MOVE_END)
            "selectWord" -> selectWordAtCursor()
            "selectAll" -> selectAll()
            "cut" -> cut()
            "copy" -> copy()
            "paste" -> paste()
            "undo" -> undo()
            "redo" -> redo()
            "backspace" -> deleteBackward()
            "profile" -> openProfiles()
        }
    }

    private fun selectWordAtCursor() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(32, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(32, 0)?.toString() ?: ""
        var i = before.length
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        var j = 0
        while (j < after.length && !after[j].isWhitespace()) j++
        if (before.length - i + j == 0) return
        ic.setSelection(selStart - (before.length - i), selEnd + j)
    }

    /**
     * Nút Profile trong bảng sửa văn bản: danh sách profile thay lưới phím. Chọn một profile thì dùng ngay và về bàn
     * phím để thấy bố cục mới.
     */
    private fun openProfiles() {
        val theme = Theme.resolve(this, prefs.themeMode, prefs.accent)
        if (landscape) {
            // Màn ngang chỉ chọn trong profile dạng chữ nhật; profile dọc giữ nguyên
            showPanel(ProfilePanel(this, theme, Landscape.options(prefs.userProfiles), prefs.landscapeProfile.name, onClose = ::openAbc) { p ->
                prefs.landscapeProfileName = p.name
                openAbc()
                flash("Profile màn ngang: ${p.name}")
            })
            return
        }
        val active = prefs.activeProfile.name
        showPanel(ProfilePanel(this, theme, Profile.BUILT_IN + prefs.userProfiles, active, onClose = ::openAbc) { p ->
            if (p.name != prefs.activeProfile.name) prefs.saveProfiles(prefs.userProfiles, p)
            openAbc()
            flash("Profile: ${p.name}")
        })
    }

    private fun pasteText(text: String) {
        val ic = currentInputConnection ?: return
        commitSyllable()
        if (hasSelection()) history.record(EditHistory.Op.Delete(ic.getSelectedText(0)?.toString() ?: ""))
        ic.commitText(text, 1)
        history.record(EditHistory.Op.Insert(text))
        flash("Đã dán")
        updateBar()
    }

    // ---- Tìm emoji ----

    private fun startEmojiSearch() {
        emojiSearch = true
        engine.reset()
        openAbc()
        updateBar()
    }

    private fun stopEmojiSearch() {
        emojiSearch = false
        engine.reset()
        updateBar()
    }

    /** Bỏ tìm mà không chọn emoji: về bảng emoji, nơi bắt đầu tìm. */
    private fun cancelEmojiSearch() {
        stopEmojiSearch()
        openEmoji()
    }

    private fun insertEmoji(emoji: String) {
        val e = preferredEmoji(emoji)
        if (emojiSearch) stopEmojiSearch() // chữ đang tìm không nằm trong ô nhập
        separateFromPick(e)
        commitSyllable(e)
        prefs.recentEmoji = listOf(emoji) + prefs.recentEmoji.filter { it != emoji }
        emojiPanel?.recent = prefs.recentEmoji
    }

    private fun preferredEmoji(emoji: String): String =
        EmojiData.get(this).withPreferences(emoji, prefs.emojiGender, prefs.skinTone)

    private fun incognito(): Boolean = noLearning || prefs.incognito || !telexEnabled

    /** Ngữ cảnh từ vài chục ký tự trước con trỏ, để gợi ý đúng ngay khi mở bàn phím. */
    private fun seedContext() {
        recent.clear()
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(80, 0)?.toString() ?: return
        recent.addAll(PredictionContext.before(before))
    }

    /** @param autoCapped chữ hoa đầu do bàn phím tự thêm (đầu câu): học như chữ thường, đừng coi là tên riêng. */
    private fun pushContext(raw: String, autoCapped: Boolean = false) {
        if (raw.isEmpty() || !raw.all { it.isLetter() }) return
        val syllable = if (autoCapped) raw.replaceFirstChar { it.lowercaseChar() } else raw
        val unchanged = raw == resumedWord
        resumedWord = null
        if (!incognito() && !unchanged) {
            predictions.learn(recent.toList(), syllable)
            personalDirty = true
            keyboardView.removeCallbacks(savePersonal); keyboardView.postDelayed(savePersonal, 5000)
        }
        recent.addLast(syllable)
        while (recent.size > 2) recent.removeFirst()
    }

    /** Đầu câu: chưa có gì trước con trỏ, hoặc sau dấu kết câu. */
    private fun atSentenceStart(): Boolean {
        val before = currentInputConnection?.getTextBeforeCursor(3, 0)?.toString() ?: return true
        val t = before.trimEnd()
        return t.isEmpty() || t.last() in ".!?\n"
    }

    /** Đầu câu ở ô có tự viết hoa: gợi ý cũng viết hoa như chữ sắp gõ. */
    private fun capsSentenceStart(): Boolean = caps.override == null && capRequest() != 0 && atSentenceStart()

    /**
     * Gợi ý hoàn thành âm tiết đang gõ theo hoa/thường của phần đã gõ, như biến thể dấu:
     * "Yêu" → "Yếu", "KH" → "KHÔNG". Gõ thường thì chỉ viết hoa tên riêng đã học.
     */
    private fun casedCompletion(s: String, typed: String): String =
        Suggestions.casedCompletion(s, typed, capsLockActive(), predictions.predictor.personal.usuallyCapitalized(s))

    private fun casedPrediction(s: String): String = Suggestions.casedPrediction(
        s, capsLockActive(), capsSentenceStart() || oneShotUpper(), predictions.predictor.personal.usuallyCapitalized(s))

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == Prefs.KEY_RECENT_EMOJI || key == Prefs.KEY_OFFSETS_LAYOUT || key == Prefs.KEY_OFFSETS_LAND_LAYOUT) return
        shownCache = null
        if (key == Prefs.KEY_PROFILES || key == Prefs.KEY_ACTIVE_PROFILE) {
            // Màn dọc: ba lớp đổi theo KEY_LAYOUT… Màn ngang: profile ngang có thể vừa được sửa, đổi tên hay xoá
            if (!landscape) return
            if (!prefs.landscapeOffsetsMatch()) dropOffsets()
            rebuildCorrector()
            refreshKeys()
            return
        }
        if (key == Prefs.KEY_TOUCH_OFFSETS || key == Prefs.KEY_TOUCH_OFFSETS_LAND) {
            // Người dùng xoá dữ liệu độ lệch trong Cài đặt: bỏ bản trong bộ nhớ, đừng ghi đè lại
            val cleared = if (key == Prefs.KEY_TOUCH_OFFSETS_LAND) prefs.landscapeTouchOffsets.isEmpty() else prefs.touchOffsets.isEmpty()
            if (cleared && (key == Prefs.KEY_TOUCH_OFFSETS_LAND) == offsetsLandscape) dropOffsets()
            return
        }
        if (key == Prefs.KEY_MODELS_VERSION) {
            // Dữ liệu trên đĩa vừa đổi (khôi phục, xoá, nạp gói): bỏ store cũ mà không ghi đè, nạp lại.
            personalDirty = false
            if (::keyboardView.isInitialized) keyboardView.removeCallbacks(savePersonal)
            predictions.discard()
            predictions = loadPredictions()
            clipboardStore = ClipboardStore(this)
            contacts = ContactStore(this)
            return
        }
        if (key == Prefs.KEY_LAYOUT && !landscape && !prefs.offsetsStampedOnLayout()) {
            // Độ lệch học cho ô cũ của chữ; bản lưu cũng tự bị bỏ vì khác bố cục (Prefs.touchOffsets).
            // Đổi chỗ phím ngay trên bàn phím đóng dấu lại bố cục mới nên độ lệch được giữ.
            dropOffsets()
        }
        if (key == Prefs.KEY_CONTACTS && !prefs.rememberContacts) contacts.clear()
        if (key == Prefs.KEY_LANDSCAPE_PROFILE && landscape && !prefs.landscapeOffsetsMatch()) dropOffsets()
        engine.config = prefs.telexConfig()
        rebuildCorrector()
        if (key == Prefs.KEY_LEARN_OFFSETS && !prefs.learnTouchOffsets) touchOffsets.clear()
        if (::keyboardView.isInitialized) applyTheme()
        refreshKeys()
        if (mode == Mode.DIAL && ::keyboardView.isInitialized) openDial() // dựng lại dialpad đang hiện theo theme mới
    }

    // ---- View ----

    override fun onCreateInputView(): View {
        candidateBar = CandidateBar(this).apply {
            onPick = { tone -> engine.setTone(tone); replaceComposing(engine.text()) }
            onBackspace = { barBackspace() }
            onSettings = { openSettings() }
            // Bảng đang mở thì chạm lần nữa để về bàn phím
            onClipboard = { if (mode == Mode.EDIT) openAbc() else openEditPanel() }
        }
        keyboardView = KeyboardView(this).apply { listener = this@HexKeyboardService }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(candidateBar)
            addView(keyboardView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            setOnApplyWindowInsetsListener { v, insets ->
                val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    insets.getInsets(WindowInsets.Type.systemBars()).bottom
                else @Suppress("DEPRECATION") insets.systemWindowInsetBottom
                v.setPadding(0, 0, 0, bottom + dp(prefs.extraBottomDp))
                insets
            }
        }
        toast = ActionToast(this)
        val frame = android.widget.FrameLayout(this).apply {
            addView(root)
            // Ngay dưới thanh gợi ý, giữa bề ngang: không che chữ đang soạn
            addView(toast, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL,
            ).apply { topMargin = dp(60) })
        }
        applyTheme()
        updateOrientation()
        return frame
    }

    /** Phản hồi trực quan cho hành động không tự thấy rõ trên bàn phím (hoàn tác, dán, chép…). */
    private fun flash(message: String) { if (::toast.isInitialized) toast.show(message) }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpF(v: Int): Float = v * resources.displayMetrics.density

    private fun applyTheme() {
        val t = Theme.resolve(this, prefs.themeMode, prefs.accent)
        keyboardView.theme = t
        keyboardView.hapticEnabled = prefs.haptic
        keyboardView.soundEnabled = prefs.sound
        // EN chỉ lướt ở ô được gợi ý từ EN (không phải email, URL, ô tắt gợi ý)
        keyboardView.canGlide = { prefs.glideTyping && mode == Mode.ABC && !secureField && (!english || englishSuggestionsAllowed) &&
            !emojiSearch && !hasSelection() && !cursorMode }
        keyboardView.setThresholds(dpF(prefs.swipeThresholdDp), prefs.longPressMs.toLong())
        keyboardView.oneHanded = prefs.oneHanded
        if (::toast.isInitialized) applyLandscape()
        keyboardView.canLift = if (prefs.dragToRearrange) ::canLift else null
        keyboardView.canDrop = ::canDrop
        keyboardView.dragHoldMs = DRAG_HOLD_MS
        keyboardView.touchOffsets = if (prefs.learnTouchOffsets) touchOffsets else null
        keyboardView.onTouchOffsetsChanged = {
            offsetsDirty = true
            keyboardView.removeCallbacks(saveOffsets); keyboardView.postDelayed(saveOffsets, 3000)
        }
        keyboardView.validNextLetter = if (prefs.dynamicHitZones) { ch -> mode != Mode.ABC || telexEnabled.not() || engine.copy().apply { press(ch) }.isSuspicious().not() } else null
        candidateBar.theme = t
        candidateBar.hapticEnabled = prefs.haptic
        candidateBar.soundEnabled = prefs.sound
        toast.theme = t
        root.setBackgroundColor(t.background)
        emojiPanel = null // dựng lại theo theme khi mở lần sau
        dialpad = null
        editPanel = null
    }

    private fun refreshKeys() {
        if (!::keyboardView.isInitialized) return
        clearGlide()
        if (mode != Mode.ABC && ::candidateBar.isInitialized) candidateBar.onMore = null
        val p = shownProfile()
        keyboardView.keys = KeyPage.build(p.letters, mode, symbolPage, engine.config, p.swipe, p.symbols, enterLabel)
        updateShift()
    }

    /** Nhãn chữ hoa/thường theo chữ sắp gõ. */
    private fun updateShift() {
        if (!::keyboardView.isInitialized) return
        keyboardView.shifted = upperNext()
        keyboardView.capsLock = capsLockActive()
        keyboardView.english = english && !secureField
    }

    /** Thay lưới phím bằng một bảng (emoji, dialpad) có cùng chiều cao; null = về lưới phím. */
    private fun showPanel(panel: View?) {
        if (panel !== expandedSuggestions) {
            expandedSuggestions = null
            candidateBar.onMore = null
        }
        stopBackRepeat() // lưới phím rời màn hình: không để ⌫ đang giữ xoá tiếp khi quay lại
        while (root.childCount > 1) root.removeViewAt(1)
        if (panel == null) {
            root.addView(keyboardView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            refreshKeys()
        } else {
            root.addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, panelHeight()))
        }
    }

    private fun closeMoreSuggestions() {
        if (expandedSuggestions == null || !::root.isInitialized) return
        expandedSuggestions = null
        while (root.childCount > 1) root.removeViewAt(1)
        root.addView(keyboardView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun offerMore(choices: List<SuggestionPanel.Choice>, visible: Int) {
        val distinct = choices.distinctBy { it.text }
        candidateBar.onMore = if (mode != Mode.ABC || secureField || distinct.size <= visible) null else (showMore@ {
            if (mode != Mode.ABC || secureField) { candidateBar.onMore = null; return@showMore }
            closeMoreSuggestions()
            val guarded = distinct.map { choice ->
                SuggestionPanel.Choice(choice.text, choice.onForget?.let { forget ->
                    { closeMoreSuggestions(); forget() }
                }) { closeMoreSuggestions(); choice.onPick() }
            }
            val panel = SuggestionPanel(this, Theme.resolve(this, prefs.themeMode, prefs.accent), guarded) { closeMoreSuggestions() }
            expandedSuggestions = panel
            showPanel(panel)
        })
    }

    /** Chiều cao lưới phím, tính được cả khi lưới chưa từng được đo (mở thẳng dialpad). */
    private fun panelHeight(): Int {
        val w = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        return keyboardView.expectedHeight(w, shownProfile().spec)
    }

    private fun openAbc() {
        mode = Mode.ABC
        showPanel(null)
    }

    private fun openSettings() {
        commitSyllable()
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private fun openEmoji() {
        if (emojiSearch) stopEmojiSearch()
        val panel = emojiPanel ?: EmojiPanel(this, Theme.resolve(this, prefs.themeMode, prefs.accent), EmojiData.get(this)).also { p ->
            p.listener = object : EmojiPanel.Listener {
                override fun onEmoji(emoji: String) { insertEmoji(emoji) }
                override fun onAbc() { openAbc() }
                override fun onBackspace() { deleteBackward() }
                override fun onSearch() { startEmojiSearch() }
            }
            emojiPanel = p
        }
        mode = Mode.EMOJI
        panel.recent = prefs.recentEmoji
        panel.formatEmoji = ::preferredEmoji
        panel.open()
        showPanel(panel)
    }

    private fun openDial() {
        val t = Theme.resolve(this, prefs.themeMode, prefs.accent)
        val h = panelHeight()
        val panel = dialpad?.takeIf { it.heightPx == h } ?: DialpadView(this, t, h).also { d ->
            d.listener = this
            d.onBackspaceRepeat = { deleteBackward() }
            dialpad = d
        }
        panel.hapticEnabled = prefs.haptic
        panel.soundEnabled = prefs.sound
        panel.setThresholds(dpF(prefs.swipeThresholdDp), prefs.longPressMs.toLong())
        panel.enterLabel = enterLabel
        panel.allowMinus = !numberOnly || numberSigned
        panel.allowDot = !numberOnly || numberDecimal
        mode = Mode.DIAL
        showPanel(panel)
    }

    // ---- Lifecycle của ô nhập ----

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        closeMoreSuggestions()
        clearGlide()
        suggestionSpace = null
        // Có app restartInput sau mỗi lần chèn: cùng ô thì giữ, separateFromPick vẫn đối chiếu văn bản thật
        if (!restarting) unspacedPick = null
        if (!restarting) { caps.reset(); clipsHidden = false }
        engine.reset()
        history.clear()
        emojiSearch = false
        candStart = -1; candEnd = -1
        selStart = attribute?.initialSelStart ?: 0
        selEnd = attribute?.initialSelEnd ?: 0
        val pkg = attribute?.packageName ?: ""
        sink = if (pkg in prefs.fallbackPackages) CommitSink() else ComposingSink()
        val inputType = attribute?.inputType ?: 0
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val isPassword = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        secureField = isPassword
        contactField = ContactFieldPolicy.of(inputType)
        englishSuggestionsAllowed = EnglishFieldPolicy.allows(inputType)
        if (pkg != overridePkg) englishOverride = null
        emailField = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            )
        // Khởi động lại cùng ô (xoay màn hình, app gọi restartInput) thì giữ EN/VI đang dùng
        if (!restarting) english = emailField || (englishOverride ?: (pkg in prefs.englishPackages))
        noLearning = isPassword || (attribute?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        numberOnly = cls == InputType.TYPE_CLASS_NUMBER
        numberSigned = inputType and InputType.TYPE_NUMBER_FLAG_SIGNED != 0
        numberDecimal = inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0
        autoDial = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
        mode = if (autoDial) Mode.DIAL else Mode.ABC
        symbolPage = 1
        enterLabel = enterLabelFor(attribute)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        clipboardStore.expire()
        seedContext()
        applyTheme()
        updateOrientation()
        if (mode == Mode.DIAL) openDial() else { mode = Mode.ABC; showPanel(null) }
        updateBar()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        finishContact()
        stopBackRepeat()
        closeMoreSuggestions()
        clearGlide()
        if (::keyboardView.isInitialized) keyboardView.cancelTouches()
        spaceGestures.cancel()
        currentInputConnection?.let { sink.detach(it) }
        engine.reset()
        history.clear()
        if (::candidateBar.isInitialized) candidateBar.clear()
    }

    private fun enterLabelFor(info: EditorInfo?): String {
        info ?: return "↵"
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "↵"
        return EnterKey.label(when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> EnterKey.Action.SEARCH
            EditorInfo.IME_ACTION_SEND -> EnterKey.Action.SEND
            EditorInfo.IME_ACTION_GO -> EnterKey.Action.GO
            EditorInfo.IME_ACTION_NEXT -> EnterKey.Action.NEXT
            EditorInfo.IME_ACTION_DONE -> EnterKey.Action.DONE
            else -> EnterKey.Action.NONE
        })
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (oldSelStart != newSelStart || oldSelEnd != newSelEnd) clearGlide()
        candStart = candidatesStart; candEnd = candidatesEnd
        selStart = newSelStart; selEnd = newSelEnd
        // Con trỏ rời khỏi gợi ý vừa chọn: quay lại sau đó là để sửa từ ấy, đừng tách
        if (unspacedPick != null && !atUnspacedPick()) unspacedPick = null
        if (!engine.isEmpty) {
            val ic = currentInputConnection
            // Update có thể là của lần commit trước đến trễ (candidatesStart = -1 dù ta đã gửi composing mới),
            // nên khi không khớp vẫn đối chiếu văn bản thật trước con trỏ trước khi huỷ.
            if (ic != null && !sink.matchesCursor(ic, engine.text(), newSelStart, newSelEnd, candidatesStart, candidatesEnd) &&
                !textBeforeCursorMatches(ic, engine.text())) {
                // Người dùng di chuyển con trỏ: huỷ âm tiết đang soạn, giữ nguyên chữ.
                sink.detach(ic)
                engine.reset()
                resumedWord = null
                history.clear()
                seedContext()
            }
        }
        updateBar()
    }

    private fun hasSelection(): Boolean = selStart != selEnd

    private fun textBeforeCursorMatches(ic: InputConnection, composing: String): Boolean {
        if (selStart != selEnd) return false
        val before = ic.getTextBeforeCursor(composing.length, 0) ?: return false
        return before.toString() == composing
    }

    /** [text] vừa chèn từ một gợi ý; [spaced]: kết thúc bằng khoảng trắng tự thêm. */
    private fun rememberPick(text: String, spaced: Boolean) {
        suggestionSpace = text.takeIf { spaced }
        unspacedPick = if (spaced) null else cursorContext()
    }

    private fun cursorContext(): CursorContext? {
        val ic = currentInputConnection ?: return null
        return CursorContext(ic.getTextBeforeCursor(160, 0)?.toString() ?: return null, ic.getTextAfterCursor(64, 0)?.toString() ?: return null)
    }

    private fun atUnspacedPick(): Boolean = !hasSelection() && unspacedPick != null && cursorContext() == unspacedPick

    /** Sắp chèn [typed] ngay sau gợi ý chưa có khoảng trắng ([unspacedPick]): thêm khoảng trắng trước nó. */
    private fun separateFromPick(typed: String) {
        if (unspacedPick == null || emojiSearch) return
        val separate = engine.isEmpty && Spacing.spaceBeforeTyping(typed) && atUnspacedPick()
        unspacedPick = null
        if (!separate) return
        val ic = currentInputConnection ?: return
        sink.commit(ic, " ")
        history.record(EditHistory.Op.Insert(" "))
    }

    // ---- Soạn thảo ----

    private fun updateComposing() {
        if (emojiSearch) { updateBar(); return }
        val ic = currentInputConnection ?: return
        if (!engine.isEmpty) clipsHidden = true
        if (engine.isEmpty) sink.clearComposing(ic) else sink.setComposing(ic, engine.text(), engine.isSuspicious())
        updateBar()
    }

    /** Thanh trên bàn phím: biến thể dấu khi đang soạn; thanh chỉnh sửa khi có vùng chọn / chế độ con trỏ. */
    private fun updateBar() {
        updateShift()
        if (!::candidateBar.isInitialized) return
        closeMoreSuggestions()
        candidateBar.onMore = null
        if (emojiSearch) {
            val q = engine.text()
            val results = (if (q.isEmpty()) prefs.recentEmoji.take(20) else EmojiData.get(this).search(q, 30))
                .map(::preferredEmoji).distinct()
            // Chạm ô tìm (có ✕), ⌫ khi ô tìm trống, ↵ hoặc ☺ đều bỏ tìm
            candidateBar.showSuggestions("🔍 " + q.ifEmpty { "tìm emoji…" } + "  ✕", results.take(6), onTyped = { cancelEmojiSearch() }) { insertEmoji(it); stopEmojiSearch() }
            offerMore(results.map { emoji -> SuggestionPanel.Choice(emoji) { insertEmoji(emoji); stopEmojiSearch() } }, 6)
            return
        }
        if (glideSuggestions.isNotEmpty()) {
            val pickGlide: (String) -> Unit = pick@ { word ->
                val auto = upperNext() && !predictions.predictor.personal.usuallyCapitalized(word)
                clearGlide()
                if (english) {
                    // EN không soạn âm tiết và không học: chèn thẳng, tách khỏi chữ ngay trước con trỏ
                    val ic = currentInputConnection ?: run { updateBar(); return@pick }
                    val previous = ic.getTextBeforeCursor(1, 0)?.lastOrNull()
                    // Cách sau chữ và dấu câu ("hello,|"), không cách sau khoảng trắng hay dấu mở ngoặc
                    val lead = if (Spacing.spaceBeforeGlide(previous)) " " else ""
                    // Đã có khoảng trắng hay dấu câu đứng sát sau con trỏ thì đừng thêm khoảng trắng
                    val spaced = Spacing.spaceAfterPick(ic.getTextAfterCursor(1, 0)?.firstOrNull())
                    val text = lead + word + if (spaced) " " else ""
                    clearOneShotCaps()
                    commitSyllable(text)
                    rememberPick(text, spaced)
                } else if (!engine.isEmpty) {
                    replaceComposing(word)
                } else {
                    separateFromPick(word)
                    val inserted = word + pickSpace()
                    commitSyllable(inserted)
                    pushContext(word, auto)
                    rememberPick(inserted, inserted != word)
                    clearOneShotCaps()
                    updateBar()
                }
            }
            candidateBar.showPredictions(glideSuggestions.take(6), emptyList(), onPick = pickGlide, onPickEmoji = {}, onForget = {})
            offerMore(glideSuggestions.map { word -> SuggestionPanel.Choice(word) { pickGlide(word) } }, 6)
            return
        }
        val clips = if (engine.isEmpty && !hasSelection() && !cursorMode) clipOffers() else emptyList()
        if (clips.isNotEmpty()) {
            candidateBar.showClips(clips, ::pasteClip)
        } else if ((hasSelection() || cursorMode) && engine.isEmpty) {
            val sel = hasSelection()
            candidateBar.showEditBar(
                listOf(
                    CandidateBar.EditAction("↶ Undo", "2 ngón ←", history.canUndo) { undo() },
                    CandidateBar.EditAction("↷ Redo", "2 ngón →", history.canRedo) { redo() },
                    CandidateBar.EditAction("Cắt", "chọn + vuốt ←", sel) { cut() },
                    CandidateBar.EditAction("Chép", "chọn + vuốt ↑", sel) { copy() },
                    CandidateBar.EditAction("Dán", "vuốt →") { paste() },
                    CandidateBar.EditAction("Chọn hết", "2 ngón giữ") { selectAll() },
                )
            )
        } else if (showContactSuggestions()) {
            // Số điện thoại hay email đã nhớ khớp với chữ đang gõ: chiếm cả thanh, gợi ý từ lúc này vô nghĩa
        } else if (english && !emojiSearch) {
            showEnglishSuggestions()
        } else if (!engine.isEmpty && engine.hasVowel() && !engine.isValid()) {
            // Âm tiết chưa hợp lệ: giữ đúng chữ đang gõ ở ô đầu, kèm gợi ý sửa (biến thể dấu lúc này vô nghĩa).
            val typed = engine.text()
            val fixes = Suggestions.forInvalidSyllable(syllableCorrections(typed))
            candidateBar.showSuggestions(typed, fixes.take(5), onTyped = { replaceComposing(typed) }) { replaceComposing(it) }
            offerMore(fixes.map { word -> SuggestionPanel.Choice(word) { replaceComposing(word) } }, 5)
        } else if (!engine.isEmpty) {
            val typed = engine.text()
            val variants = engine.candidates()
            // Như iOS: hoàn thành rồi phương án sửa gõ sai ("ban" có thể là "bạn"), chữ trùng biến thể dấu chỉ hiện một lần
            val completions = if (prefs.predictions) predictions.predictor.next(recent.toList(), typed, 24)
                .map { casedCompletion(it, typed) } else emptyList()
            val words = Suggestions.wordsBesideTones(variants.map { it.text }, completions, syllableCorrections(typed))
            val emoji = emojiFor(typed)
            candidateBar.show(variants, words.take(Suggestions.LEADING_WORDS), emoji, onPickText = { replaceComposing(it) }, onPickEmoji = { replaceComposingWithEmoji(it) })
            offerMore(words.map { word -> SuggestionPanel.Choice(word) { replaceComposing(word) } } +
                variants.map { candidate -> SuggestionPanel.Choice(candidate.text) { engine.setTone(candidate.tone); replaceComposing(engine.text()) } } +
                emoji.map { e -> SuggestionPanel.Choice(e) { replaceComposingWithEmoji(e) } }, 2 + variants.size + emoji.size)
        } else if (prefs.predictions && mode == Mode.ABC && telexEnabled &&
            Suggestions.offersNextWords(currentInputConnection?.getTextBeforeCursor(1, 0)?.toString())) {
            val next = predictions.predictor.next(recent.toList(), "", 24).map { casedPrediction(it) }
            val emoji = recent.lastOrNull()?.let { emojiFor(it) } ?: emptyList()
            if (next.isEmpty() && emoji.isEmpty()) showWordAtCursorSuggestions()
            else {
                val pickNext: (String) -> Unit = { pick ->
                    // Gợi ý được viết hoa vì đầu câu (không phải tên riêng đã học) thì học như chữ thường
                    val auto = (capsLockActive() || capsSentenceStart()) && !predictions.predictor.personal.usuallyCapitalized(pick)
                    val inserted = pick + pickSpace()
                    commitSyllable(inserted); pushContext(pick, auto)
                    rememberPick(inserted, inserted != pick)
                    clearOneShotCaps()
                }
                candidateBar.showPredictions(next.take(3), emoji, onPick = pickNext, onPickEmoji = { insertEmoji(it) }, onForget = { forget(it) })
                offerMore(next.map { word -> SuggestionPanel.Choice(word, { forget(word) }) { pickNext(word) } } +
                    emoji.map { e -> SuggestionPanel.Choice(e) { insertEmoji(e) } }, 3 + emoji.size)
            }
        } else {
            showWordAtCursorSuggestions()
        }
    }

    /** Được nhớ số điện thoại/email gõ ở ô này không; gợi ý thì vẫn hiện khi ẩn danh. */
    private fun remembersContacts(): Boolean =
        prefs.rememberContacts && contactField != ContactField.NONE && !noLearning && !prefs.incognito

    /** Gọi sau mỗi phím người dùng gõ hay xoá (không gọi khi dán), để nhận ra số điện thoại/email vừa gõ xong. */
    private fun noteContact(deleted: Boolean = false) {
        if (emojiSearch) return
        if (!remembersContacts()) { contacts.memory.discardDraft(); return }
        val before = currentInputConnection?.getTextBeforeCursor(ContactMemory.CONTEXT, 0)?.toString() ?: return
        if (contacts.memory.observe(before, deleted, System.currentTimeMillis())) contacts.save()
    }

    /** Rời ô nhập hay bấm ↵: số/email gõ cuối cùng đã xong. */
    private fun finishContact() {
        if (!remembersContacts()) contacts.memory.discardDraft()
        else if (contacts.memory.finish(System.currentTimeMillis())) contacts.save()
    }

    /** @return false nếu không có số/email nào khớp (thanh gợi ý chưa đổi). */
    private fun showContactSuggestions(): Boolean {
        if (!prefs.rememberContacts || contactField == ContactField.NONE || !contacts.memory.hasSuggestions) return false
        if (mode != Mode.ABC && mode != Mode.SYMBOLS && mode != Mode.DIAL) return false
        fun current() = currentInputConnection?.let { ic ->
            contacts.memory.suggest(ic.getTextBeforeCursor(ContactMemory.CONTEXT, 0)?.toString() ?: return@let null,
                ic.getTextAfterCursor(1, 0)?.toString() ?: "", contactField)
        }.orEmpty()
        val found = current()
        if (found.isEmpty()) return false
        val pick: (String) -> Unit = pick@ { text ->
            val ic = currentInputConnection ?: return@pick
            // Ô nhập có thể đã đổi mà callback con trỏ đến trễ: đọc lại phần sẽ thay
            val typed = current().firstOrNull { it.text == text }?.typed ?: run { updateBar(); return@pick }
            // Trong câu thì thêm khoảng trắng như mọi gợi ý; ô chỉ chứa số/email thì không
            val inserted = if (contactField == ContactField.TEXT) text + pickSpace() else text
            ic.beginBatchEdit()
            if (!engine.isEmpty) {
                history.record(EditHistory.Op.Insert(engine.text()))
                sink.detach(ic)
                engine.reset()
            }
            resumedWord = null
            ic.deleteSurroundingText(typed.length, 0)
            ic.commitText(inserted, 1)
            ic.endBatchEdit()
            history.record(EditHistory.Op.Delete(typed))
            history.record(EditHistory.Op.Insert(inserted))
            rememberPick(inserted, inserted != text)
            if (contactField != ContactField.TEXT) unspacedPick = null // gõ tiếp trong ô số, ô email là sửa chính nó
            clearOneShotCaps()
            if (remembersContacts()) { contacts.memory.picked(text, System.currentTimeMillis()); contacts.save() }
            updateBar()
        }
        candidateBar.showPredictions(found.map { it.text }, emptyList(), onPick = pick, onPickEmoji = {},
            onForget = { contacts.memory.forget(it); contacts.save(); flash("Đã quên $it"); updateBar() })
        return true
    }

    private fun showEnglishSuggestions() {
        val ic = currentInputConnection
        if (!prefs.predictions || !englishSuggestionsAllowed || secureField || hasSelection() || cursorMode || mode != Mode.ABC || ic == null) {
            candidateBar.clear()
            return
        }
        val before = ic.getTextBeforeCursor(160, 0)?.toString() ?: run { candidateBar.clear(); return }
        val after = ic.getTextAfterCursor(64, 0)?.toString() ?: run { candidateBar.clear(); return }
        val query = EnglishPredictor.queryAtCursor(before, after)
        if (query == null) { candidateBar.clear(); return }
        val token = query.token
        val suggestions = if (token.head.isEmpty()) predictions.englishPredictor.next(query.context,
            capsLock = capsLockActive(), capitalize = capsSentenceStart())
        else predictions.englishPredictor.complete(token.head, capsLock = capsLockActive(), context = query.context)
        if (suggestions.isEmpty()) { candidateBar.clear(); return }
        val spaced = Spacing.spaceAfterPick(after.drop(token.tail.length).firstOrNull())
        val pick: (String) -> Unit = pick@ { word ->
            val connection = currentInputConnection ?: return@pick
            // Gợi ý chỉ thay đúng token đã hiển thị, kể cả khi editor đổi con trỏ mà callback đến trễ.
            if (!english || !prefs.predictions || !englishSuggestionsAllowed || secureField || hasSelection() ||
                cursorMode || mode != Mode.ABC || emojiSearch ||
                connection.getTextBeforeCursor(160, 0)?.toString() != before ||
                connection.getTextAfterCursor(64, 0)?.toString() != after) {
                updateBar(); return@pick
            }
            // Như chọn gợi ý tiếng Việt: thêm khoảng trắng trừ khi sau từ đã có khoảng trắng hay dấu câu đứng sát
            val inserted = if (spaced) "$word " else word
            connection.beginBatchEdit()
            connection.deleteSurroundingText(token.head.length, token.tail.length)
            connection.commitText(inserted, 1)
            connection.endBatchEdit()
            history.record(EditHistory.Op.Delete(token.head + token.tail))
            history.record(EditHistory.Op.Insert(inserted))
            rememberPick(inserted, spaced)
            clearOneShotCaps()
            updateBar()
        }
        candidateBar.showPredictions(suggestions.take(3), emptyList(), onPick = pick, onPickEmoji = {}, onForget = {})
        offerMore(suggestions.map { word -> SuggestionPanel.Choice(word) { pick(word) } }, 3)
    }

    private fun emojiFor(word: String): List<String> {
        val curated = EmojiKeywords.forWord(word, recent.lastOrNull()?.takeIf { it != word })
        if (curated.isEmpty() && word.length < 3) return emptyList() // khỏi nạp EmojiData
        val data = EmojiData.get(this)
        val drawable = curated.filter { data.canDraw(it) }
        if (drawable.isNotEmpty()) return drawable.map(::preferredEmoji).distinct()
        return if (word.length >= 3) data.exactKeyword(word, 2).map(::preferredEmoji).distinct() else emptyList()
    }

    /** Phương án sửa gõ sai cho âm tiết đang soạn [typed], theo ngữ cảnh trước nó. */
    private fun syllableCorrections(typed: String): List<String> = corrector?.suggest(engine.rawText(), engine.rawCaps(), 24,
        predictions.predictor.correctionScorer(contextBeforeComposing(typed))) ?: emptyList()

    /** Giữ một gợi ý học được để xoá khỏi từ điển cá nhân. */
    private fun forget(text: String) {
        predictions.forget(text)
        personalDirty = true
        savePersonal.run()
        updateBar()
    }

    /** Khoảng trắng thêm sau từ chọn trên thanh gợi ý ([Spacing.spaceAfterPick] theo ký tự ngay sau con trỏ). */
    private fun pickSpace(): String =
        if (Spacing.spaceAfterPick(currentInputConnection?.getTextAfterCursor(1, 0)?.firstOrNull())) " " else ""

    /** Thay âm tiết đang gõ bằng gợi ý người dùng chạm, rồi thêm khoảng trắng như khi chạm cách. */
    private fun replaceComposing(text: String) {
        val ic = currentInputConnection ?: return
        val auto = autoCappedFirst
        val inserted = text + pickSpace()
        engine.reset()
        sink.commit(ic, inserted)
        history.record(EditHistory.Op.Insert(inserted))
        rememberPick(inserted, inserted != text)
        clearOneShotCaps() // chọn gợi ý cũng là đã gõ chữ kế tiếp: bỏ ⇧ một lần, như iOS
        pushContext(text, auto) // học cả từ gợi ý người dùng đã chọn
        updateBar()
    }

    /** Chạm emoji gợi ý cho âm tiết đang gõ: emoji thay chữ đó ("tim" → "❤️ "), không học chữ. */
    private fun replaceComposingWithEmoji(emoji: String) {
        val ic = currentInputConnection ?: return
        val e = preferredEmoji(emoji)
        val inserted = e + pickSpace()
        engine.reset()
        resumedWord = null
        sink.commit(ic, inserted)
        history.record(EditHistory.Op.Insert(inserted))
        rememberPick(inserted, inserted != e)
        clearOneShotCaps()
        prefs.recentEmoji = listOf(emoji) + prefs.recentEmoji.filter { it != emoji }
        emojiPanel?.recent = prefs.recentEmoji
        updateBar()
    }

    private fun contextBeforeComposing(typed: String): List<String> {
        val before = currentInputConnection?.getTextBeforeCursor(160 + typed.length, 0)?.toString() ?: return emptyList()
        if (!before.endsWith(typed)) return emptyList()
        return PredictionContext.before(before.dropLast(typed.length))
    }

    /** Con trỏ nằm trong một từ đã gõ: hiện phương án sửa cho từ đó (kiểu Gboard). */
    private fun showWordAtCursorSuggestions() {
        val ic = currentInputConnection ?: run { candidateBar.clear(); return }
        // Ở EN / ô mật khẩu chữ gõ ra là cố ý, đừng gợi ý đổi sang tiếng Việt
        if (hasSelection() || cursorMode || mode != Mode.ABC || !telexEnabled) { candidateBar.clear(); return }
        val before = ic.getTextBeforeCursor(160, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(24, 0)?.toString() ?: ""
        var i = before.length
        while (i > 0 && before[i - 1].isLetter()) i--
        var j = 0
        while (j < after.length && after[j].isLetter()) j++
        val head = before.substring(i); val tail = after.substring(0, j)
        val word = head + tail
        if (word.isEmpty() || head.isEmpty()) { candidateBar.clear(); return }
        val (keys, caps) = TelexDecomposer.keysOf(word, engine.config) ?: run { candidateBar.clear(); return }
        val fixes = corrector?.suggest(keys, caps, 24,
            predictions.predictor.correctionScorer(PredictionContext.before(before.substring(0, i)))) ?: emptyList()
        if (fixes.isEmpty()) { candidateBar.clear(); return }
        // Như iOS: thêm khoảng trắng sau từ sửa, trừ khi sau từ đã có khoảng trắng hay dấu câu đứng sát.
        // Không thêm thì phím kế tiếp nạp lại từ vừa sửa và gõ dính vào nó.
        val next = after.getOrNull(tail.length)
        val spaced = Spacing.spaceAfterPick(next)
        val pickFix: (String) -> Unit = pick@ { fix ->
            val c = currentInputConnection ?: return@pick
            val inserted = if (spaced) "$fix " else fix
            c.beginBatchEdit()
            c.deleteSurroundingText(head.length, tail.length)
            c.commitText(inserted, 1)
            c.endBatchEdit()
            history.record(EditHistory.Op.Delete(word)); history.record(EditHistory.Op.Insert(inserted))
            rememberPick(inserted, spaced)
            clearOneShotCaps()
            updateBar()
        }
        candidateBar.showSuggestions(word, fixes.take(4), onTyped = { pickFix(word) }, onPick = pickFix)
        offerMore(fixes.map { fix -> SuggestionPanel.Choice(fix) { pickFix(fix) } }, 4)
    }

    /** Chốt âm tiết đang soạn rồi chèn thêm [extra]. */
    private fun commitSyllable(extra: String = "") {
        if (emojiSearch && (extra == " " || extra == "\n" || extra.isEmpty())) {
            if (extra.isEmpty() || extra == "\n") stopEmojiSearch() else { engine.reset(); updateBar() }
            return
        }
        if (emojiSearch) stopEmojiSearch()
        if (extra.isNotEmpty()) unspacedPick = null
        val ic = currentInputConnection ?: return
        if (extra.isNotEmpty()) clipsHidden = true
        val typed = engine.text()
        val keys = engine.rawText()
        // Như UniKey: gõ tắt trước, không khớp mới khôi phục phím cho từ có dấu mà sai chính tả ("ủe" → user)
        val restoredKeys = engine.restoredKeys()
        engine.reset()
        var text = (restoredKeys ?: typed) + extra
        var shortcutHead = 0
        var expanded = false
        // Có vùng chọn thì chạm cách chỉ thay vùng chọn, không bung gõ tắt từ chữ trước vùng chọn
        if (extra == " " && prefs.shortcuts.isNotEmpty() && !hasSelection()) {
            // getTextBeforeCursor có cả phần đang soạn (composing) nên bỏ nó đi trước
            val before = (ic.getTextBeforeCursor(32 + typed.length, 0)?.toString() ?: "").removeSuffix(typed)
            Shortcuts.match(prefs.shortcuts, before, typed, keys)?.let { m ->
                shortcutHead = m.prefix.length
                text = "${m.expansion} "
                expanded = true
            }
        }
        val restored = restoredKeys.takeIf { !expanded }
        val syllable = if (expanded) "" else restored ?: typed
        if (text.isNotEmpty()) {
            if (hasSelection()) history.record(EditHistory.Op.Delete(ic.getSelectedText(0)?.toString() ?: ""))
            if (shortcutHead > 0) {
                ic.beginBatchEdit()
                sink.clearComposing(ic) // bỏ âm tiết đang soạn khỏi ô nhập
                val head = ic.getTextBeforeCursor(shortcutHead, 0)?.toString() ?: ""
                ic.deleteSurroundingText(shortcutHead, 0)
                history.record(EditHistory.Op.Delete(head))
                ic.commitText(text, 1)
                ic.endBatchEdit()
            } else sink.commit(ic, text)
            history.record(EditHistory.Op.Insert(text))
        } else sink.detach(ic)
        // Từ vừa khôi phục phím (không phải tiếng Việt): đừng học, và nó ngắt ngữ cảnh dự đoán.
        // Gõ tắt cũng không học chữ viết tắt.
        if (restored != null) { recent.clear(); resumedWord = null }
        else if (syllable.isNotEmpty()) pushContext(syllable, autoCappedFirst)
        else resumedWord = null
        if (extra.isNotEmpty() && extra.last() in ".!?\n") recent.clear()
        if (extra.isNotEmpty()) noteContact()
        updateBar()
    }

    /**
     * Như Gboard: vuốt lên đảo hoa/thường so với trạng thái hiện tại (nhãn phím cho biết trạng thái),
     * nên đầu câu vuốt lên ra chữ thường.
     */
    private fun typeLetter(ch: Char, swipedUp: Boolean) {
        if (engine.isEmpty) resumedWord = null
        separateFromPick(ch.toString())
        val resumed = resumeWordBeforeCursor()
        val auto = upperNext()
        val upper = auto != swipedUp
        // Chữ hoa vì ⇧ là chủ ý (tên riêng): học như đã gõ; chỉ đầu câu hay khoá hoa mới học như chữ thường
        if (engine.isEmpty) autoCappedFirst = auto && !swipedUp && !caps.oneShotUpper
        else if (resumed != null) autoCappedFirst = resumed
        clearOneShotCaps()
        // Tìm emoji đọc chữ từ engine nên vẫn gõ vào engine dù đang EN
        if (!telexEnabled && !emojiSearch) {
            commitSyllable((if (upper) ch.uppercaseChar() else ch).toString())
            return
        }
        engine.press(ch, upper)
        updateComposing()
        noteContact()
    }

    /**
     * Con trỏ đứng ngay sau một từ đã chốt (vừa xoá dấu cách, hoặc chạm vào cuối từ): nạp lại từ đó
     * làm âm tiết đang soạn để phím kế tiếp gõ tiếp vào nó như Gboard: "hiêu␣" ⌫ s → hiếu,
     * chạm sau "ban" rồi gõ s → bán. Con trỏ giữa từ thì không nạp.
     * @return null nếu không nạp; ngược lại cho biết chữ hoa đầu từ có phải do ô nhập tự viết hoa ở vị trí đó.
     */
    private fun resumeWordBeforeCursor(): Boolean? {
        if (!engine.isEmpty || emojiSearch || hasSelection() || !telexEnabled || mode != Mode.ABC) return null
        val ic = currentInputConnection ?: return null
        val after = ic.getTextAfterCursor(1, 0) ?: return null
        if (after.isNotEmpty() && partOfWord(after[0])) return null
        val before = ic.getTextBeforeCursor(80 + TelexEngine.MAX_RESUME, 0)?.toString() ?: return null
        var i = before.length
        while (i > 0 && partOfWord(before[i - 1])) i--
        val word = before.substring(i)
        // Từ chạm đầu đoạn đã đọc thì có thể còn dài hơn: bỏ qua
        if (word.isEmpty() || word.length > TelexEngine.MAX_RESUME || (i == 0 && before.length >= 80 + TelexEngine.MAX_RESUME)) return null
        if (!engine.resume(word)) return null
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length, 0)
        sink.setComposing(ic, engine.text(), engine.isSuspicious())
        ic.endBatchEdit()
        history.record(EditHistory.Op.Delete(word))
        resumedWord = engine.text()
        // Ngữ cảnh dự đoán là phần trước từ này, không phải chính nó
        val head = before.substring(0, i)
        recent.clear(); recent.addAll(PredictionContext.before(head))
        // Ô tự viết hoa ở đầu từ này (đầu câu, hay mọi từ ở ô tên): chữ hoa là tự động, đừng học như tên riêng
        return word[0].isUpperCase() && TextUtils.getCapsMode(head, head.length, capRequest()) != 0
    }

    /** Chữ, số hoặc dấu kết hợp (văn bản NFD): thuộc cùng một từ. */
    private fun partOfWord(c: Char): Boolean = c.isLetterOrDigit() || Character.getType(c) == Character.NON_SPACING_MARK.toInt()

    /**
     * Phím chữ sắp gõ có tự viết hoa không. Theo cờ CAP_* của ô nhập. Ô không đặt cờ nào thường là
     * cố ý (username, tìm kiếm, mã), nên chỉ coi như viết hoa đầu câu khi là ô tin nhắn / nhiều dòng.
     */
    private fun autoCaps(): Boolean {
        var req = capRequest()
        // Đang giữa âm tiết: chỉ CAP_CHARACTERS mới viết hoa tiếp
        if (!engine.isEmpty) req = req and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        if (req == 0) return false
        return (currentInputConnection?.getCursorCapsMode(req) ?: 0) != 0
    }

    /** Chữ sắp gõ là hoa: tự viết hoa của ô nhập, trừ khi vuốt lên phím cách đã ghi đè. */
    private fun upperNext(): Boolean = mode == Mode.ABC && !emojiSearch && caps.upperNext(autoCaps())

    private fun capsLockActive(): Boolean = caps.capsLock && mode == Mode.ABC && !emojiSearch

    /** Vừa chạm ⇧ để viết hoa chữ kế tiếp (gợi ý và gõ vuốt cũng viết hoa chữ đầu). */
    private fun oneShotUpper(): Boolean = caps.oneShotUpper && mode == Mode.ABC && !emojiSearch

    /**
     * Vuốt lên phím cách: đang khoá hoa thì tắt; chữ sắp gõ đang hoa (tự viết hoa đầu câu) thì chữ
     * kế tiếp ra thường; đang thường thì khoá chữ hoa.
     */
    private fun toggleCaps() {
        if (mode != Mode.ABC || emojiSearch) return
        when (caps.toggleLock(autoCaps())) {
            true -> flash("⇪ Khoá chữ hoa")
            false -> flash("Tắt khoá chữ hoa")
            null -> {}
        }
        updateBar() // nhãn phím + gợi ý viết hoa theo trạng thái mới
    }

    /**
     * Phím ⇧ như Gboard: chữ kế tiếp đang thường thì viết hoa, đang hoa (cả tự viết hoa đầu câu) thì viết thường;
     * chạm đúp thì khoá chữ hoa, chạm lần nữa để tắt.
     */
    private fun pressShift() {
        if (mode != Mode.ABC || emojiSearch) return
        caps.pressShift(android.os.SystemClock.uptimeMillis(), prefs.doubleTapMs.toLong(), autoCaps())
        updateBar()
    }

    /** Giữ ⌫ trên lưới để xoá liên tục, như nút ⌫ trên thanh gợi ý. */
    private var backRepeated = false
    private val backRepeat = object : Runnable {
        override fun run() {
            backRepeated = true
            // Ô tìm emoji đã trống: lần này chỉ thoát tìm, đừng xoá tiếp chữ trong ô nhập
            val stop = emojiSearch && engine.isEmpty
            deleteBackward()
            if (!stop) keyboardView.postDelayed(this, 50)
        }
    }

    /** Dừng xoá liên tục. @return true nếu đã xoá ít nhất một lần lúc giữ. */
    private fun stopBackRepeat(): Boolean {
        if (::keyboardView.isInitialized) keyboardView.removeCallbacks(backRepeat)
        return backRepeated.also { backRepeated = false }
    }

    /**
     * Vuốt xuống phím cách: bật/tắt chế độ EN. Lựa chọn giữ cho các ô khác của cùng app, sang app
     * khác thì về mặc định (app trong danh sách EN thì EN, còn lại VI). Ở ô email chỉ đổi cho ô đó.
     */
    private fun toggleEnglish() {
        if (mode == Mode.DIAL || emojiSearch || secureField) return
        commitSyllable()
        english = !english
        if (!emailField) {
            englishOverride = english
            overridePkg = currentInputEditorInfo?.packageName ?: ""
        }
        flash(if (english) "EN · tắt Telex" else "VI · bật Telex")
        updateBar()
    }

    /** Nút ⌫ trên thanh gợi ý: như phím ⌫ trên lưới. */
    private fun barBackspace() {
        spaceGestures.noteOtherKey()
        suggestionSpace = null
        clearOneShotCaps()
        // Ô tìm emoji đã trống: lần này chỉ thoát tìm, đừng để phần giữ lặp tiếp xoá chữ trong ô nhập
        if (emojiSearch && engine.isEmpty) candidateBar.stopBackspace()
        deleteBackward()
    }

    /** Cờ CAP_* áp cho ô nhập hiện tại (0 = không tự viết hoa). */
    private fun capRequest(): Int {
        if (!prefs.autoCapitalize || secureField || emojiSearch || mode != Mode.ABC) return 0
        val info = currentInputEditorInfo ?: return 0
        if (info.privateImeOptions?.split(',')?.any { it.trim() == NO_AUTO_CAP } == true) return 0
        val type = info.inputType
        if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return 0
        val capFlags = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        var req = type and capFlags
        if (req == 0) {
            val v = type and InputType.TYPE_MASK_VARIATION
            val message = v == InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE || v == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE ||
                (v == InputType.TYPE_TEXT_VARIATION_NORMAL && type and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0)
            if (!message) return 0
            req = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        return req
    }

    private fun deleteBackward() {
        if (glideSuggestions.isNotEmpty()) { clearGlide(); updateBar(); return }
        if (!emojiSearch) unspacedPick = null // xoá rồi gõ tiếp là sửa từ vừa chọn
        val ic = currentInputConnection ?: return
        if (engine.backspace()) { updateComposing(); noteContact(deleted = true); return }
        if (emojiSearch) { cancelEmojiSearch(); return } // ô tìm đã trống: đừng xoá chữ trong ô nhập
        if (hasSelection()) { deleteSelection(); return }
        val before = ic.getTextBeforeCursor(16, 0)
        if (before.isNullOrEmpty()) {
            // Ô nhập không trả văn bản (terminal, chip, một số WebView): gửi phím DEL.
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }
        val n = lastGraphemeLength(before)
        ic.deleteSurroundingText(n, 0)
        history.record(EditHistory.Op.Delete(before.subSequence(before.length - n, before.length).toString()))
        noteContact(deleted = true)
    }

    private fun deleteSelection() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString() ?: ""
        ic.commitText("", 1)
        history.record(EditHistory.Op.Delete(selected))
        noteContact(deleted = true)
        updateBar()
    }

    /** Xoá theo grapheme để emoji nhiều code point (❤️) xoá trong một lần. */
    private fun lastGraphemeLength(text: CharSequence): Int {
        val it = BreakIterator.getCharacterInstance()
        it.setText(text.toString())
        val end = text.length
        val start = it.preceding(end)
        return if (start == BreakIterator.DONE) 1 else end - start
    }

    /**
     * Ô có hành động (Gửi, Tìm…) thì làm hành động đó; ngược lại chèn "\n" như Gboard.
     * Chỉ ô TYPE_NULL (terminal) mới cần phím ENTER thật.
     */
    private fun pressEnter() {
        if (emojiSearch) { cancelEmojiSearch(); return } // không gửi / xuống dòng trong ô nhập
        commitSyllable()
        noteContact() // chốt từ có thể vừa trả lại phím đã gõ: "x.ìno" → "x.info"
        finishContact()
        if (sendDefaultEditorAction(true)) return
        if ((currentInputEditorInfo?.inputType ?: InputType.TYPE_NULL) == InputType.TYPE_NULL) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        else commitSyllable("\n")
    }

    // ---- Chỉnh sửa: undo/redo, cut/copy/paste ----

    private fun undo() {
        val ic = currentInputConnection ?: return
        commitSyllable()
        if (history.undo(ic)) {
            keyboardView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            flash("↶ Đã hoàn tác")
            noteContact(deleted = true)
        } else flash("Không còn gì để hoàn tác")
        updateBar()
    }

    private fun redo() {
        val ic = currentInputConnection ?: return
        commitSyllable()
        flash(if (history.redo(ic)) "↷ Đã làm lại" else "Không còn gì để làm lại")
        updateBar()
    }

    private fun copy() {
        val ic = currentInputConnection ?: return
        if (!hasSelection()) return
        if (!ic.performContextMenuAction(android.R.id.copy)) {
            val text = ic.getSelectedText(0) ?: return
            clipboard().setPrimaryClip(android.content.ClipData.newPlainText("text", text))
        }
        flash("Đã chép")
    }

    private fun cut() {
        val ic = currentInputConnection ?: return
        if (!hasSelection()) return
        val selected = ic.getSelectedText(0)?.toString() ?: ""
        if (!ic.performContextMenuAction(android.R.id.cut)) {
            clipboard().setPrimaryClip(android.content.ClipData.newPlainText("text", selected))
            ic.commitText("", 1)
        }
        history.record(EditHistory.Op.Delete(selected))
        contacts.memory.discardDraft()
        flash("✂ Đã cắt")
        updateBar()
    }

    private fun paste() {
        val ic = currentInputConnection ?: return
        commitSyllable()
        val text = clipboard().primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrEmpty()) { flash("Clipboard trống"); return }
        if (hasSelection()) history.record(EditHistory.Op.Delete(ic.getSelectedText(0)?.toString() ?: ""))
        ic.commitText(text, 1)
        history.record(EditHistory.Op.Insert(text))
        flash("Đã dán")
        updateBar()
    }

    private fun selectAll() {
        val ic = currentInputConnection ?: return
        commitSyllable()
        if (ic.performContextMenuAction(android.R.id.selectAll)) flash("Đã chọn hết")
    }

    private fun clipboard() = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    // ---- Cử chỉ phím cách ----

    private val spaceHost = object : SpaceGestures.Host {
        override val holdMs: Long get() = prefs.holdMs.toLong()
        override val stepPx: Float get() = dpF(prefs.stepDp)
        override val swipePx: Float get() = dpF(prefs.swipeThresholdDp)
        override val doubleTapMs: Long get() = prefs.doubleTapMs.toLong()
        override val leftEdgeDx: Float get() = if (mode == Mode.DIAL) -Float.MAX_VALUE else keyboardView.spaceLeftEdgeDx()

        override fun hasSelection(): Boolean = this@HexKeyboardService.hasSelection()
        override fun cursorPosition(): Int = selEnd
        override fun textBeforeCursor(n: Int): CharSequence = currentInputConnection?.getTextBeforeCursor(n, 0) ?: ""
        override fun setSelection(start: Int, end: Int) { currentInputConnection?.setSelection(start, end) }
        override fun detachComposing() {
            val ic = currentInputConnection ?: return
            if (!engine.isEmpty) { history.record(EditHistory.Op.Insert(engine.text())); sink.detach(ic); engine.reset(); updateBar() }
        }
        override fun deleteBackward() = this@HexKeyboardService.deleteBackward()
        override fun deleteSelection() = this@HexKeyboardService.deleteSelection()
        override fun commitSpace() {
            clearOneShotCaps()
            commitSyllable(" ")
        }
        override fun undoLastSpace(): Boolean {
            val ic = currentInputConnection ?: return false
            if (ic.getTextBeforeCursor(1, 0)?.toString() != " ") return false
            ic.deleteSurroundingText(1, 0)
            history.trimLastInsert(1)
            return true
        }
        override fun moveCursor(dxChars: Int, dyLines: Int) {
            repeat(kotlin.math.abs(dxChars)) { sendDownUpKeyEvents(if (dxChars < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT) }
            repeat(kotlin.math.abs(dyLines)) { sendDownUpKeyEvents(if (dyLines < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN) }
        }
        override fun copy() = this@HexKeyboardService.copy()
        override fun cut() = this@HexKeyboardService.cut()
        override fun paste() = this@HexKeyboardService.paste()
        override fun toggleCaps() = this@HexKeyboardService.toggleCaps()
        override fun toggleEnglish() = this@HexKeyboardService.toggleEnglish()
        override fun setCursorMode(on: Boolean) {
            cursorMode = on
            keyboardView.dimmed = on
            updateBar()
        }
        override fun haptic() { if (prefs.haptic) keyboardView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP) }
        override fun onSelectionGestureEnd() = updateBar()
    }

    // ---- Phím ----

    override fun onKeyDown(key: Key) {
        if (glideSuggestions.isNotEmpty()) { clearGlide(); updateBar() }
        if (key.isSpace) spaceGestures.onDown(android.os.SystemClock.uptimeMillis()) else spaceGestures.noteOtherKey()
        // Chỉ ⌫ của lưới phím; bàn phím số tự lặp ⌫ và không báo nhả tay sau khi đã lặp
        if (key.code == KeyCode.BACKSPACE && mode != Mode.DIAL) {
            stopBackRepeat()
            keyboardView.postDelayed(backRepeat, prefs.longPressMs.toLong())
        }
    }

    override fun onKeyMove(key: Key, dx: Float, dy: Float, dt: Long) {
        if (key.isSpace) spaceGestures.onMove(dx, dy)
    }

    override fun onKeyCancel(key: Key) {
        if (key.isSpace) spaceGestures.cancel()
        if (key.code == KeyCode.BACKSPACE) stopBackRepeat()
    }

    override fun onMultiTouchStart() { spaceGestures.onMultiTouch() }

    override fun onTwoFinger(gesture: Gesture) {
        when (gesture) {
            Gesture.SWIPE_LEFT -> undo()
            Gesture.SWIPE_RIGHT -> redo()
            Gesture.LONG_PRESS -> selectAll()
            else -> {}
        }
    }

    private fun clearGlide() { glideSuggestions = emptyList() }

    override fun onGlide(points: List<GlideDecoder.Point>, centers: Map<Char, GlideDecoder.Point>) {
        if (keyboardView.canGlide?.invoke() != true) return
        clearGlide()
        suggestionSpace = null
        glideSuggestions = if (english) {
            val before = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString().orEmpty()
            val words = predictions.englishPredictor.glideWords(EnglishPredictor.contextBefore(before))
            glideDecoder.suggest(points, centers, words, max = 24, english = true).map {
                Suggestions.casedGlide(it, english = true, typed = "", capsLockActive(), capsSentenceStart() || oneShotUpper(), false)
            }
        } else {
            val words = predictions.predictor.glideWords(recent.toList())
            val typed = engine.text()
            glideDecoder.suggest(points, centers, words, engine.config, max = 24).map {
                if (typed.isEmpty()) casedPrediction(it) else casedCompletion(it, typed)
            }
        }
        if (glideSuggestions.isEmpty()) flash("Chưa nhận ra từ, thử lướt lại")
        updateBar()
    }

    override fun onKeyUp(key: Key, gesture: Gesture, dx: Float, dy: Float, dt: Long) {
        val code = key.code
        // Chỉ lần nhả ⌫ mới dừng xoá liên tục: hai ngón thì phím kia nhả trước không được ăn mất cờ đã lặp
        val backHeld = code == KeyCode.BACKSPACE && stopBackRepeat()
        // Phím khác chen giữa hai lần chạm ⇧ thì không còn là chạm đúp
        if (code != KeyCode.SHIFT) caps.otherKey()
        // Chỉ phím ngay sau lần chọn gợi ý mới được xoá khoảng trắng tự thêm
        val autoSpace = suggestionSpace
        suggestionSpace = null
        // Hoa/thường một lần chỉ dành cho chữ kế tiếp: phím khác (dấu câu, ↵, ⌫…) bỏ nó
        if (!key.isLetter && !key.isSpace && code != KeyCode.SHIFT) clearOneShotCaps()
        when {
            code == KeyCode.SPACE -> spaceGestures.onUp(gesture, android.os.SystemClock.uptimeMillis())
            code == KeyCode.ENTER -> pressEnter()
            code == KeyCode.NUMBERS -> {
                if (gesture == Gesture.LONG_PRESS) { commitSyllable(); openDial(); return }
                mode = if (mode == Mode.SYMBOLS) Mode.ABC else Mode.SYMBOLS
                symbolPage = 1
                refreshKeys()
            }
            code == KeyCode.PAGE -> { symbolPage = if (symbolPage == 2) 1 else 2; refreshKeys() }
            code == KeyCode.EMOJI -> openEmoji()
            code == KeyCode.DIAL -> { commitSyllable(); openDial() }
            code == KeyCode.ABC -> openAbc()
            code == KeyCode.BACKSPACE -> if (!backHeld) deleteBackward()
            code == KeyCode.SHIFT -> pressShift()
            // Dấu câu và hàng số: ở lớp chữ, vuốt xuống gõ ký tự vuốt xuống như phím chữ (rỗng thì không chèn gì, như
            // iOS); chạm, hay vuốt ở lớp 123, gõ đúng phím
            KeyCode.isPunct(code) || (KeyCode.isDigit(code) && mode == Mode.ABC) ->
                if (gesture != Gesture.SWIPE_DOWN || mode != Mode.ABC) insertChar(code, autoSpace)
                else if (key.hint.isNotEmpty()) insertChar(key.hint, autoSpace)
            mode == Mode.DIAL -> insertChar(if (gesture == Gesture.SWIPE_DOWN && key.hint.isNotEmpty()) key.hint else code, null)
            key.isLetter && mode == Mode.ABC -> when (gesture) {
                Gesture.SWIPE_DOWN -> if (key.hint.isNotEmpty()) insertChar(key.hint, autoSpace) // hint rỗng: không chèn gì
                Gesture.SWIPE_UP -> typeLetter(code[0], true)
                else -> typeLetter(code[0], false)
            }
            code.isEmpty() -> {} // ô trống ở lớp ký tự
            else -> insertChar(code, autoSpace) // ký tự ở lớp ký tự
        }
    }

    /**
     * Chỉ phím ký tự nhấc lên được: chữ, số và dấu câu ở lớp chữ, ký tự ở lớp 123. Giữ lâu các phím này nhả ra chỉ
     * gõ ký tự, nên không đụng long-press của 123.
     */
    private fun canLift(key: Key): Boolean = when (mode) {
        Mode.ABC -> key.isLetter || KeyCode.isDigit(key.code) || KeyCode.isPunct(key.code)
        Mode.SYMBOLS -> key.kind == KeyKind.SYMBOL && key.code.isNotEmpty()
        else -> false
    }

    /** Phím chức năng không tự nhấc nhưng đổi chỗ được khi phím ký tự thả lên nó; phím cách và ↵ cố định. */
    private fun canDrop(key: Key): Boolean = when (mode) {
        Mode.ABC -> !key.isSpace && key.code != KeyCode.ENTER
        Mode.SYMBOLS -> key.kind == KeyKind.SYMBOL
        else -> false
    }

    override fun onKeyLift(key: Key) = flash("Kéo thả lên phím khác để đổi chỗ")

    /**
     * Đổi chỗ ở lớp đang hiện rồi lưu ngay vào profile đang dùng (profile có sẵn thì thành profile mới).
     * Độ lệch chạm học theo chữ, đo từ tâm phím, nên vẫn đúng ở chỗ mới: giữ lại.
     */
    override fun onKeySwap(from: Key, to: Key) {
        val active = if (landscape) prefs.landscapeProfile else prefs.activeProfile
        val a = from.cells.first(); val b = to.cells.first()
        val edited = when (mode) {
            Mode.ABC -> active.swapLetters(a, b)
            Mode.SYMBOLS -> active.swapSymbols(if (symbolPage == 2) 1 else 0, a, b)
            else -> return
        }
        val (user, saved) = Profile.saveEdit(edited, active, prefs.userProfiles)
        // Ghi độ lệch chưa lưu theo bố cục cũ trước, để saveProfiles đóng dấu lại đúng bản đang dùng
        keyboardView.removeCallbacks(saveOffsets); saveOffsets.run()
        if (landscape) prefs.saveLandscapeEdit(user, saved) else prefs.saveProfiles(user, saved, keepTouchOffsets = true)
        val what = "Đã đổi ${from.label.ifEmpty { "ô trống" }} ↔ ${to.label.ifEmpty { "ô trống" }}"
        flash(if (saved.name == active.name) what else "$what · lưu vào \"${saved.name}\"")
    }

    /**
     * Chèn ký tự từ phím. Dấu câu gõ ngay sau gợi ý vừa chọn thì xoá khoảng trắng tự thêm trước nó,
     * nếu văn bản trước con trỏ vẫn đúng là gợi ý đó (con trỏ chưa bị dời đi).
     */
    private fun insertChar(text: String, autoSpace: String?) {
        if (emojiSearch && text.isNotBlank()) stopEmojiSearch() // số, dấu câu vào ô nhập: thoát tìm trước để còn tách khỏi gợi ý
        val ic = currentInputConnection
        if (autoSpace != null && ic != null && engine.isEmpty && !hasSelection() &&
            Spacing.removesAutoSpace(text) &&
            ic.getTextBeforeCursor(autoSpace.length, 0)?.toString() == autoSpace) {
            ic.deleteSurroundingText(1, 0)
            history.trimLastInsert(1)
        }
        separateFromPick(text)
        commitSyllable(text)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
    }

    @Suppress("unused")
    private fun ic(): InputConnection? = currentInputConnection

    companion object {
        /** Đặt vào `privateImeOptions` của ô nhập để không tự viết hoa (ô gõ tắt: viết tắt so khớp theo chữ thường). */
        const val NO_AUTO_CAP = "com.telehex.keyboard.noAutoCap"

        /** Giữ tối thiểu (ms) trước khi phím nhấc lên để kéo đổi chỗ. */
        private const val DRAG_HOLD_MS = 800L

        /** Gợi ý dán email, số trong chừng này (ms) sau khi chép. */
        private const val CLIP_OFFER_MS = 5 * 60_000L
    }
}
