# Kế hoạch TeleHex

Tài liệu này mô tả trạng thái hiện tại và công việc còn lại. README là hướng dẫn sử dụng.
Lịch sử thay đổi và mốc phiên bản chỉ ghi trong CHANGELOG.
Mã Android hiện tại là nguồn tham chiếu cho hành vi và hình học.

## 1. Nguyên tắc

- Bàn phím Telex tiếng Việt trên lưới lục giác đều 7 cột; profile "Truyền thống" cho bố cục QWERTY 10 cột; hỗ trợ profile tuỳ biến.
- Chạy hoàn toàn offline, không xin quyền INTERNET, dữ liệu gõ ở bộ nhớ riêng của app.
- Không autocorrect: chỉ thay chữ khi người dùng chạm một gợi ý.
- Phím cách và Enter cố định; từng lớp Chữ / Vuốt xuống / 123 sắp xếp riêng theo ô.
- Giữ dependency tối thiểu; không chép mã có giấy phép không tương thích với MIT.

## 2. Kiến trúc và hình học

- `telex/`: Kotlin Multiplatform; thuật toán chung ở `commonMain`, Unicode/IO theo nền tảng ở `jvmMain` và `appleMain`; Android tiếp tục dùng JVM artifact, iOS dùng framework native. Chỉ chứa Telex, sửa chính tả và dự đoán.
- `layout/`: Kotlin Multiplatform thuần `commonMain`: kiểu lưới, lớp chữ / vuốt xuống / 123, profile có sẵn, hình học và nhận phím chạm (điểm và hình phím trung lập, mỗi app tự vẽ). JSON lưu bố cục của Android ở `app/data/LayoutJson.kt`.
- `typing/`: Kotlin Multiplatform thuần `commonMain`: quy tắc gõ dùng chung cho hai app, chuyển dần từ `HexKeyboardService` và `TypingSession.swift` theo bảng quyết định trong ghi chú đối chiếu: chèn gợi ý và khoảng trắng (`Spacing`), nội dung, thứ tự và hoa/thường của thanh gợi ý (`Suggestions`), gõ tắt (`Shortcuts`), tự viết hoa và ⇧ / khoá hoa (`AutoCap`, `CapsState`), xoá theo từ khi kéo phím cách (`WordStep`), điều kiện gõ vuốt (`GlideRule`), …
- Nhận chạm (`layout/TouchModel`, dùng chung): ô gần nhất theo khoảng cách chuẩn hoá của lưới (`KeyGeometry.nearestCells` trên Android, `TouchCells` dựng từ khung nút trên iOS); phím chức năng theo ô gần nhất, chạm trong 0,25 bề rộng quanh tâm phím chữ gõ đúng phím đó, phần ngoài bù độ lệch chung rồi độ lệch của chữ gần nhất, vùng chạm động đổi sang chữ thứ hai khi chênh dưới 1,8 lần. Học độ lệch từ điểm chạm xuống: hệ số 0,08, tối đa 0,4 bề rộng phím; Android lưu px theo chữ (đóng dấu bố cục), iOS lưu điểm theo `pt:<profile>:<chữ>`.
- `bridge/`: gói `telex` + `layout` thành framework `TeleHexCore` cho iOS (Kotlin/Native chỉ cho một framework mỗi app) và `LayoutBridge` chuyển bố cục sang định dạng iOS lưu (mảng phẳng, mã `#symbols` `#backspace` `"\n"`, phím cách `" "` + `""`). iOS lấy profile có sẵn, số đo lưới, kiểm tra hợp lệ, dời giá trị lớp phím và ô kề từ đây; còn tự tính khung phím và nhận chạm.
- `ios/`: app + keyboard extension UIKit đang triển khai. Chuẩn phát hành là đủ tính năng Android 0.8.1 mà iOS hỗ trợ; tiến độ và khác biệt nền tảng ở [bảng đối chiếu iOS](ios/docs/feature-parity.md).
- `app/ime/`: InputMethodService và custom Views vẽ Canvas; settings/editor dùng Android Views.
- `app/data/`: SharedPreferences cho tuỳ chọn/profile; file riêng cho mô hình và clipboard.
- `tools/`: dựng/đo n-gram, dựng dữ liệu emoji, version, ký APK và release.

Với chiều rộng khả dụng `Wu` (trừ padding 8dp mỗi bên):

- `W = Wu / 7.5`, `H = W · 2/√3`, bước hàng `P = 0.75 · H`.
- Độ lệch hàng `[0.5, 0, 0.5, 0, 0.5] · W`; chiều cao lưới `4P + H`.
- Phím cách ghép 3 ô giữa hàng cuối; thu hình vẽ 1.5dp mỗi cạnh để có khe.
- Hit-test chọn tâm gần nhất, có tuỳ chọn học độ lệch chạm và vùng chạm động.
- Một tay thu lưới về 80%, dồn trái/phải; lục giác luôn đều.
- Tổ ong có hàng số (`GridSpec.HEX7_NUM`, 10 + 5 × 7 ô): hàng 1…0 là 10 lục giác đều rộng `0.75 · W` (vừa đúng
  `7.5 · W`), xếp chồng lên hàng chữ không gối 1/4 vì lục giác nhỏ không lồng được; chiều cao lưới `0.75 · H + 4P + H`.
  Hit-test lấy tâm gần nhất với khoảng cách chia bề rộng ô của hàng, nên ranh giới hai hàng rơi đúng chỗ xếp chồng.
- Tổ ong 8 cột (`GridSpec.HEX8`, 5 × 8 ô): `W = Wu / 8.5`; lục giác giãn dọc `stretch = 8.5 / 7.5` nên
  `H = W · 2/√3 · stretch` bằng H của 7 cột và lưới cao bằng nhau (máy 411dp: ô 46,5 × 60,8dp). Hit-test chia khoảng
  cách dọc cho `stretch` để Voronoi vẫn là các lục giác giãn. `, . ? ! '` là phím dấu câu (`KeyCode.PUNCT`): gõ đúng
  dấu, có ký tự vuốt xuống và giữ được giá trị lớp 123.
- Tổ ong 8 cột có hàng số (`GridSpec.HEX8_NUM`, 10 + 5 × 8 ô): độ giãn theo hàng (`GridSpec.stretches`); hàng 1…0 là
  10 lục giác đều rộng `0.85 · W` (= `Wu / 10`), không giãn, xếp chồng trên hàng chữ giãn của HEX8, nên lưới cao bằng
  HEX7_NUM (máy 411dp: 289dp). Ranh giới số/chữ không thẳng vì không phím số nào thẳng cột với phím chữ.

Kiểu lưới (`GridSpec`) nhận ra từ số ô mỗi hàng của lớp chữ, nên JSON bố cục không thêm trường; nó giữ mép trái
từng ô nên một hàng không cần lệch đều. Ba lớp của một profile luôn cùng kiểu lưới. Lưới truyền thống
(`GridSpec.QWERTY`):

- 4 hàng 10/9/9/10 ô, `W = Wu / 10`. Q…P mép trái `0…9 · W`, A…L lệch `0.5 · W`; hàng Z: ⇧ ở `0`, Z…M ở
  `1.5…7.5 · W` (Z ngay dưới S), ⌫ ở `9 · W`, chừa ½ ô hai bên chữ; hàng cuối 10 ô.
- Ô kề: hai ô cùng hàng và các ô hàng trên/dưới có tâm lệch không quá 1 ô (lưới lệch ½ ô cho 2, hàng thẳng cột
  cho 3).
- Phím chữ nhật bo góc, bước hàng `min(1.44 · W, 60dp)` (Gboard đo trên máy 411dp: 40,8 × 58,7dp); khe ngang
  ~5,5dp, dọc ~11dp. Lề hai bên 2dp (tổ ong 8dp) để phím bằng cỡ Gboard: đo trên emulator 1080px, phím Q
  92 × 121px ở Gboard, 92 × 124px ở TeleHex (lề 8dp trước 0.8.5: 90 × 119px).
- Hàng cuối `123 ☺ [cách 4 ô] , . ↵` (↵ rộng 2 ô). Lớp 123: phím 1/2 ở ô ⇧.
- Hit-test lấy ô gần nhất theo khoảng cách Chebyshev chia nửa ô (ô chứa điểm luôn thắng; chạm khoảng trống cạnh
  ⇧ / ⌫ ra phím gần nhất), cùng học độ lệch chạm và vùng chạm động.

Màn ngang (`Landscape`, vùng bàn phím rộng hơn chiều cao màn) dùng profile riêng, chỉ dạng chữ nhật (Truyền thống,
Có hàng số và profile tự tạo cùng dạng; mặc định Truyền thống); màn dọc giữ profile đang chọn:

- Thanh gợi ý 44dp; bước hàng `clamp((0.55 · Hmàn − 44 − 12) / số hàng, 34dp, 48dp)` thay cho `min(1.44 · W, 60dp)`,
  nên thanh gợi ý + lưới chiếm khoảng 55% chiều cao màn (máy 411dp: 4 hàng 42,5dp, có hàng số 34dp). Một tay bỏ qua.
- Chia đôi (bật sẵn, có công tắc): `W = min(Wu / 10, 56dp)`, khoảng giữa `Wu − 10 · W`; ô có tâm quá giữa lưới dời
  sang phải đúng khoảng đó (`12345|67890`, `QWERT|YUIOP`, `ASDFG|HJKL`, `⇧ZXCV|BNM⌫`). Khoảng giữa hẹp hơn 2 ô thì
  không chia. Phím cách có ô ở cả hai nửa nên nối liền qua khoảng giữa; chạm vào khoảng giữa ở hàng khác, cách phím
  quá nửa ô, thì bỏ qua.
- Độ lệch chạm học riêng cho màn ngang. Android tắt ô nhập toàn màn hình của hệ thống khi ngang; iOS chừa vùng an
  toàn hai bên (Dynamic Island).

Mặc định dùng composing text. App trong danh sách dự phòng dùng
`deleteSurroundingText` + `commitText`. Theo dõi thay đổi selection để giữ chữ và kết thúc
âm tiết khi con trỏ di chuyển. Ô mật khẩu tắt Telex, gợi ý và học.

## 3. Đã triển khai

### Gõ và bố cục

- [x] Telex đầy đủ, kiểu dấu cũ/mới, L tuỳ chọn làm dấu huyền, bộ test vàng.
- [x] Gõ lại phím biến đổi để huỷ: `ass → as`, `aaa → aa`; kết quả huỷ giữ dạng literal.
- [x] Chuỗi không thể là tiếng Việt giữ đúng phím đã gõ: `windows`, `pornt`.
- [x] Lưới chữ, lớp ký tự 2 trang, dialpad tự mở theo inputType.
- [x] Vuốt lên đảo hoa/thường, vuốt xuống ký tự phụ; tự viết hoa và khoá hoa.
- [x] EN bật/tắt bằng vuốt xuống phím cách, mặc định theo app và ô email.
- [x] Gõ vuốt offline: một âm tiết mỗi lượt, ít nhất 3 phím chữ khác nhau; chạm gợi ý để chèn.
- [x] Profile Mặc định (gần QWERTY, lớp 123 theo Gboard) và profile cá nhân.
- [x] Editor ba lớp, đổi chỗ phím bằng giữ-kéo ngay trên bàn phím.
- [x] Snippet vuốt xuống tối đa 8 đơn vị UTF-16; phím chức năng không làm mất đường vào Cài đặt.
- [x] Một tay, sáng/tối, màu nhấn, rung/âm thanh, padding đáy, học độ lệch chạm.

### Chỉnh sửa

- [x] Vuốt trái ngắn trên phím cách xoá ký tự; vuốt dài chọn-để-xoá theo từ, kéo qua dòng.
- [x] Giữ-kéo phím cách di con trỏ, chạm đúp-kéo chọn văn bản.
- [x] Cut/copy/paste bằng cử chỉ, undo/redo hai ngón, chọn hết.
- [x] Thanh chỉnh sửa khi chọn/con trỏ; bảng chỉnh sửa riêng mở bằng nút clipboard trên thanh gợi ý.
- [x] Giữ nút ⌫ để xoá liên tục; xoá emoji theo grapheme.
- [x] Clipboard history, ghim, hết hạn 1 giờ, bỏ qua nội dung nhạy cảm.

### Gợi ý và tiện ích

- [x] Biến thể dấu hợp lệ; chạm để chốt kèm khoảng trắng, dấu câu bỏ khoảng trắng tự thêm.
- [x] Gợi ý sửa lỗi phím lân cận/Telex và khôi phục dấu; sửa từ ở con trỏ.
- [x] Dự đoán âm tiết tiếp theo và hoàn thành tiền tố từ mô hình cá nhân/gói n-gram.
- [x] Ngữ cảnh trước con trỏ, học tên riêng, xoá từ đã học, chế độ ẩn danh.
- [x] Pipeline n-gram 3 bậc, Kneser–Ney, lượng tử hoá, mmap và script đo chất lượng.
- [x] Gói n-gram VI/EN do người dùng tự dựng và nạp/xoá riêng qua trình chọn file; APK kèm từ điển tần suất VI/EN.
- [x] Asset tần suất tiếng Việt có nguồn/giấy phép, bổ sung hoàn thành khi thiếu gói VI và vốn từ gõ vuốt.
- [x] Tìm/gợi ý emoji tiếng Việt từ CLDR, lọc theo font máy, tông da mặc định.
- [x] Gõ tắt hai cột, sao lưu/khôi phục zip.
- [x] Nút Profile trong bảng sửa văn bản mở danh sách profile (thay nút giọng nói đã bỏ ở 0.7.3).
- [x] CI test/lint, dev APK và release có ký, ghim chứng chỉ và version tái lập từ tag.
- [x] **Giới tính emoji mặc định**: nguyên bản / nữ / nam, kết hợp tông da; chỉ đổi sang
  biến thể Unicode hợp lệ và font vẽ được. Áp dụng nhất quán khi chọn từ bảng/tìm/gợi ý.
- [x] **Nút xem thêm gợi ý**: `…` hiện khi có thêm ứng viên, mở rộng ngay trong vùng bàn phím;
  chọn từ giữ hành vi chèn hiện có. Giữ gợi ý vẫn xoá khỏi từ điển cá nhân.
- [x] **Gợi ý EN**: 50.000 từ theo độ phổ biến có sẵn + gói n-gram 1–3 từ tự nạp, chạy offline;
  hoàn thành theo ngữ cảnh và gợi ý từ tiếp theo, giữ hoa/thường, chạm để chèn. Không học chung
  với tiếng Việt, không hiện ở ô mật khẩu/email/URL/mã. Có pipeline dựng và đo trên tập test riêng.
- [x] **Màn ngang**: profile riêng dạng chữ nhật (mặc định Truyền thống), lưới thấp khoảng 55% màn, chia đôi sát
  hai mép (có công tắc), cả Android và iOS.
- [x] **Sửa lỗi xét ngữ cảnh**: kết hợp chi phí sửa, độ phổ biến và xác suất n-gram cá nhân/gốc;
  áp dụng cả khi đang gõ và khi đặt con trỏ vào từ. Không có dữ liệu thì giữ thứ tự dự phòng.
  Test cùng lỗi với hai ngữ cảnh và kiểm tra độ trễ.

## 4. Để sau

- [ ] Bàn phím nổi.
- [ ] Nạp mô hình transformer nhỏ do người dùng cung cấp (GGUF/llama.cpp).

## 5. Ý tưởng chưa chốt

- Bố cục riêng cho tablet/màn hình gập; cân nhắc giới hạn chiều rộng và căn giữa trước khi chia đôi.
- Vẽ dấu: thử nghiệm nếu có lợi hơn việc chọn 6 biến thể dấu.
- Phát hành lên F-Droid: kiểm tra yêu cầu build và metadata trước khi lên lịch.

Không bổ sung cử chỉ vuốt trái rồi giữ để xoá liên tục: thao tác này đã có trên nút ⌫.
Enter tuân theo imeOptions hoặc chèn xuống dòng; không có tuỳ chọn ép gửi tin cho app chat.

## 6. Kiểm tra và phát hành

- `./gradlew :telex:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
- Kiểm thử UI trên emulator, quay một video cho mỗi kịch bản đạt; lưu `test-recordings/`,
  bỏ qua bằng `.git/info/exclude`. Chỉ thử trên điện thoại thật khi được yêu cầu.
- Với feature lớn, review độc lập diff chưa commit; một commit cho mỗi feature hoàn tất.
- Version chỉ sửa ở `appVersion`; quy trình release đầy đủ nằm trong README và `tools/release.sh`.
- Dữ liệu Unicode/CLDR theo Unicode-3.0, ghi công trong NOTICE. Corpus n-gram phải có giấy phép
  phù hợp trước khi chia sẻ mô hình; không đưa corpus vào repo.

## 7. iOS native + KMP

- Nguồn đối chiếu tính năng và gate phát hành: [ios/docs/feature-parity.md](ios/docs/feature-parity.md).
- Engine chung; UIKit native cho keyboard/app và các giới hạn proxy iOS được ghi rõ.
- Chỉ phát hành khi đủ tính năng 0.8.1 mà iOS hỗ trợ và qua các gate thiết bị/CI/signing.
