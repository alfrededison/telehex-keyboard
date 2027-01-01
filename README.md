# TeleHex – Bàn phím Telex tổ ong

Bản Android đã phát hành. Bản **iOS native + engine Kotlin Multiplatform dùng chung** đang được triển khai trong [`ios/`](ios/README.md); theo dõi [mức tương đương với Android 0.8.1](ios/docs/feature-parity.md) và điều kiện phát hành tại đó. Bản iOS đã có trên [App Store](https://apps.apple.com/app/id6833505005), bản thử mở công khai qua [TestFlight](https://testflight.apple.com/join/gvyHeek6); quy trình App Store ở [docs/app-store.md](docs/app-store.md).

Bàn phím tiếng Việt gõ **Telex** trên lưới **lục giác đều 7 cột**. Giữ tinh thần QWERTY (Q-W-E-R-T-…-U-I-O-P đọc zigzag giữa hai hàng trên, G H chen giữa vì hàng giữa chỉ có 7 ô) nhưng mỗi phím rộng hơn khoảng 30% so với bàn phím 10 cột. Thao tác phụ (chữ hoa, ký tự phụ, con trỏ, chọn, dán…) chuyển sang cử chỉ vuốt, nên lưới chữ không có phím shift; ⌫ nằm ở góc phải trên. Nút ⚙ (Cài đặt) và clipboard nằm ở góc trái thanh gợi ý, không ở trong lưới, để khỏi bấm nhầm khi gõ.

```
  Q   E   T   Y   U   O   ⌫
123 W   R   G   H   I   P
  A   S   D   F   J   K   L
Z   X   C   V   B   N   M
  ☺   ,  \___cách___/  .   ↵
```

Ai quen bàn phím 10 cột có thể chọn profile **Truyền thống**: thứ tự QWERTY 10 cột quen thuộc, phím chữ nhật, có phím ⇧ và ⌫, phím ↵ rộng gấp đôi. Profile **Có hàng số** thêm hàng số 1…0 trên cùng (5 hàng); **Tổ ong có hàng số** thêm hàng 1…0 gồm 10 lục giác nhỏ trên lưới tổ ong; **Tổ ong 8 cột** thêm một cột có phím ⇧ và ? ! ' riêng, phím : (vuốt xuống ra ;), **Tổ ong 8 cột có hàng số** thêm cả hàng 1…0. Mọi cử chỉ và gợi ý bên dưới dùng như nhau trên mọi bố cục.

```
 Q  W  E  R  T  Y  U  I  O  P
   A  S  D  F  G  H  J  K  L
 ⇧    Z  X  C  V  B  N  M    ⌫
 123 ☺  [    cách    ]  ,  .  [ ↵ ]
```

Ở lớp 123 của Truyền thống, ô ⇧ là phím chuyển trang 1/2 và ô ☺ là 1234 (bàn phím số). Ở lớp 123 của tổ ong 7 cột, ô ☺ là phím 1/2; giữ 123 để mở bàn phím số.

## Quyền riêng tư

**Bản Android không xin quyền INTERNET; bản iOS không có code mạng và gõ không cần Truy cập đầy đủ.** Không có dữ liệu gõ nào được gửi đi đâu; mọi xử lý (Telex, gợi ý, học từ người dùng, clipboard) nằm trên máy, trong bộ nhớ riêng của app. Chi tiết: [docs/privacy-policy.md](docs/privacy-policy.md).

## Bật bàn phím

1. Android: cài APK từ [Releases](../../releases) (hoặc build như dưới). iPhone/iPad: cài từ [App Store](https://apps.apple.com/app/id6833505005) (hoặc bản thử qua [TestFlight](https://testflight.apple.com/join/gvyHeek6)), mở TeleHex và làm theo màn chào (chi tiết ở [ios/README.md](ios/README.md)).
2. Mở app TeleHex. Lần đầu mở, màn chào hướng dẫn hai bước: "Mở Cài đặt bàn phím" để bật TeleHex, rồi "Chọn bàn phím" để dùng TeleHex (hoặc chạm biểu tượng bàn phím ở thanh điều hướng khi đang gõ). Mỗi bước hiện ✓ khi xong.
3. Chọn kiểu bàn phím: **Tổ ong** (profile "Mặc định"), **Truyền thống** (QWERTY 10 cột), **Có hàng số** (Truyền thống thêm hàng số) **Tổ ong có hàng số**, **Tổ ong 8 cột** hay **Tổ ong 8 cột có hàng số**, có hình xem trước và ô gõ thử. Đổi lại sau trong Cài đặt › Bàn phím.

Sau lần đầu, hai nút bật/chọn bàn phím vẫn có trong Cài đặt › Bật bàn phím.

## Cử chỉ

| Cử chỉ | Hành vi |
|---|---|
| Chạm phím chữ | Gõ Telex (`tieengs vieetj` → tiếng việt) |
| Lướt qua ít nhất **3 phím chữ khác nhau** rồi nhả tay | Slide to type: hiện các từ phù hợp với đường vuốt, chạm một gợi ý để chèn kèm khoảng trắng. Lướt chữ không dấu (`t → i → e → n → g` → tiếng) hoặc chuỗi Telex, mỗi lần một âm tiết. Có nét vuốt trên bàn phím; không tự chèn từ |
| Vuốt **lên** phím chữ | Đảo hoa/thường như Gboard: nhãn phím đang thường thì ra chữ hoa (giữ hoa khi biến đổi: vuốt lên D rồi gõ d → Đ), đang hoa (đầu câu) thì ra chữ thường |
| Vuốt **xuống** phím chữ / `,` / `.` | Ký tự phụ hiện nhỏ phía dưới chữ (số, emoji, ký hiệu; tuỳ biến từng phím trong Cài đặt) |
| Chạm phím ↵ | Ô có hành động (Tìm, Gửi…) thì làm hành động đó, ngược lại xuống dòng |
| Chạm phím cách | Chốt âm tiết + khoảng trắng; áp dụng gõ tắt nếu khớp |
| Vuốt **trái ngắn** trên phím cách | Xoá 1 ký tự (xoá theo grapheme, emoji ghép xoá một lần) |
| Vuốt **trái dài** trên phím cách | Chọn-để-xoá theo từ: bôi đen xem trước, mỗi ~1 phím thêm 1 từ, kéo ngược để bớt, nhả để xoá; mỗi dấu xuống dòng là một bước nên kéo tiếp được lên dòng trên; kéo quá mép trái = tới đầu dòng |
| **Giữ** phím cách ≥ 300 ms rồi kéo | Di con trỏ (ngang theo ký tự, dọc theo dòng); bàn phím mờ đi |
| Chạm đúp phím cách, giữ lần hai rồi kéo | Chọn văn bản |
| Vuốt **phải** trên phím cách | Dán |
| Vuốt **lên** trên phím cách (không có vùng chọn) | Đổi hoa/thường: chữ sắp gõ đang thường thì khoá chữ hoa (phím cách ghi "⇪ HOA", vuốt lên lần nữa để tắt); đang tự viết hoa đầu câu thì chữ kế tiếp ra thường |
| Vuốt **xuống** trên phím cách | Bật/tắt chế độ EN (tắt Telex, gõ đúng phím); phím cách ghi "cách · EN". Giữ cho các ô khác của cùng app, sang app khác thì về mặc định. Ô email và các app chọn trong Cài đặt › Telex mở sẵn ở EN (đổi ở ô email thì chỉ áp cho ô đó) |
| Có vùng chọn: vuốt lên / vuốt trái (ngắn hay dài) trên phím cách | Chép / Cắt |
| Có vùng chọn: ⌫ | Xoá vùng chọn, không đưa vào clipboard |
| Nút ⌫ ở góc phải thanh gợi ý | Xoá lùi như phím ⌫; giữ để xoá liên tục |
| Hai ngón vuốt trái / phải | Undo / Redo (bàn phím tự quản lý lịch sử) |
| Hai ngón giữ | Chọn hết |
| Phím 1234 ở lớp ký tự (hoặc giữ phím 123) | Dialpad (tự mở ở ô số điện thoại / số / ngày giờ) |
| Nút clipboard ở góc trái thanh gợi ý | Bảng sửa văn bản + clipboard history; chạm lần nữa để về bàn phím |
| **Giữ** một phím ký tự ~0,8 s đến khi nó nổi lên, kéo thả lên phím khác | Đổi chỗ hai phím ngay trên bàn phím (lớp chữ hoặc trang 123 đang hiện). Chỉ phím ký tự nhấc lên được; phím chức năng đổi chỗ khi phím ký tự thả lên nó; phím cách và ↵ cố định. Tự lưu vào profile đang dùng (profile có sẵn thì thành profile mới "Của tôi"), giữ độ lệch chạm đã học. Nhả tại chỗ thì vẫn gõ ký tự đó. Tắt được trong Cài đặt › Bàn phím |
| Nút ⚙ ở góc trái thanh gợi ý | Cài đặt |
| Chạm ⇧ (profile Truyền thống, Có hàng số) | Chữ kế tiếp đang thường thì viết hoa, đang hoa (đầu câu) thì viết thường; chạm đúp để khoá chữ hoa, chạm lần nữa để tắt |
| Chạm / giữ ⌫ (profile Truyền thống, Có hàng số) | Xoá lùi; giữ để xoá liên tục |

Mọi ngưỡng (vuốt, giữ, bước xoá từ, chạm đúp) chỉnh được trong Cài đặt → Cử chỉ.

## Thanh gợi ý (không autocorrect)

Bàn phím **không bao giờ tự đổi chữ** đã gõ. Thanh trên bàn phím hiện:

- 6 biến thể dấu của âm tiết đang soạn (mới / mởi / mời / mỡi / mợi / mơi), chạm để chốt âm tiết với dấu đó kèm khoảng trắng;
- gợi ý sửa khi âm tiết chưa hợp lệ (phím lân cận trên lưới lục giác, thiếu/thừa/đảo phím, quên phím Telex), chữ đang gõ luôn giữ nguyên ở ô đầu; thứ tự xét hai âm tiết trước từ từ mô hình cá nhân/gói ngôn ngữ, thiếu dữ liệu thì giữ xếp hạng theo lỗi gõ và độ phổ biến;
- gợi ý âm tiết tiếp theo sau khi chạm cách (học từ chính bạn; giữ một gợi ý để xoá khỏi từ điển cá nhân);
- phương án sửa cho từ đã gõ khi đặt con trỏ vào từ, dùng ngữ cảnh thực tế ngay trước từ đó;
- emoji theo từ khoá (gõ "cười" → 😂);
- số điện thoại và email bạn đã gõ từ hai lần;
- email và số (điện thoại, OTP, số tài khoản, số tiền) tách từ văn bản vừa chép, như Gboard (Android): chạm để dán riêng mục đó, các mục khác vẫn còn để điền tiếp ô khác. Ô email chỉ hiện email; ô số và ô điện thoại chỉ hiện số, bỏ dấu ngăn cách. Ẩn khi bắt đầu gõ, hết hạn sau 5 phút; không hiện ở ô mật khẩu. Tắt được trong Cài đặt › Emoji và clipboard.

**Số điện thoại và email hay nhập**: ô số điện thoại và ô email gợi ý ngay khi chưa gõ gì; ô khác gợi ý khi đã gõ ba chữ số đầu ("091") hoặc phần đầu email có ký tự không phải chữ cái ("hieu@", "hieu.n"), để không chen vào gợi ý từ. Hay dùng nhất đứng trước; giữ một gợi ý để quên. Nhận số Việt Nam (di động 10 số, cố định 11 số, cả dạng +84, gõ rời hay liền) và số quốc tế có dấu +; số khác như OTP, số tài khoản, số thẻ, căn cước thì không nhớ. Không nhớ ở ô mật khẩu, ô địa chỉ web, ô văn bản yêu cầu không gợi ý, khi ẩn danh và khi dán. Ô email thì vẫn nhớ dù có yêu cầu không gợi ý, vì nhiều app đặt cờ này cho mọi ô email. Trên iOS, ô số điện thoại luôn dùng bàn phím hệ thống nên không có gợi ý này. Tắt trong Cài đặt › Gợi ý thì xoá hết đã nhớ. Trên Android, nếu vừa chép văn bản có email hay số hợp với ô đang nhập thì các mục đó hiện trước, bắt đầu gõ mới tới số/email đã nhớ.

Tiếng Việt có sẵn asset từ vựng/tần suất để bổ sung hoàn thành âm tiết khi chưa nạp gói VI
và mở rộng vốn từ cho gõ vuốt. Bảng cụm từ cũng nằm trong asset; dữ liệu cá nhân và cụm từ theo ngữ cảnh được ưu tiên;
gói `vi.ngram` vẫn tự nạp riêng. Nguồn và giấy phép: [docs/vietnamese-dictionary.md](docs/vietnamese-dictionary.md).

Ở **EN**, thanh gợi ý hoàn thành từ theo ngữ cảnh bằng từ điển **50.000 từ** có sẵn và mô hình **n-gram 1–3 từ** nếu đã nạp gói EN. Khi có gói EN, sau khoảng trắng sẽ gợi ý từ tiếp theo dựa trên hai từ trước con trỏ; đầu ô/câu dùng unigram của mô hình. Chưa nạp gói thì hoàn thành từ theo độ phổ biến. Giữ hoa/thường và chỉ chèn khi chạm, kèm khoảng trắng; dấu câu ngay sau đó bỏ khoảng trắng này. Sau con trỏ đã có khoảng trắng hay dấu câu thì chưa chèn, gõ tiếp chữ mới mới thêm. Chạy offline, không học dữ liệu gõ hay trộn với tiếng Việt; tắt ở ô mật khẩu, email, URL, ô yêu cầu không gợi ý và khi tắt Gợi ý trong Cài đặt. Nguồn dữ liệu, giới hạn và cách dựng lại: [docs/english-dictionary.md](docs/english-dictionary.md).

Nút **…** hiện khi còn ứng viên: mở lưới gợi ý cuộn được trong vùng phím, chạm **← Bàn phím** để quay lại. Giữ gợi ý từ đã học trong lưới vẫn xoá khỏi từ điển cá nhân.

Chạm một gợi ý thì chèn luôn kèm khoảng trắng; gõ dấu câu (`. , ! ? : ; … ) ] }`) ngay sau đó thì khoảng trắng này bị xoá ("Tối" rồi `,` → "Tối,").

Chuỗi phím không thể là tiếng Việt thì hiện đúng phím đã gõ (`windows` không thành `ưindows`) và được tô nhạt.

**Slide to type** bật mặc định, tắt được trong Cài đặt → Gợi ý. Hoạt động ở lớp chữ tiếng Việt, theo profile và kích thước một tay đang dùng; tắt ở EN, ô mật khẩu và tìm emoji. Chỉ nhận khi đường lướt đi qua ít nhất **3 phím chữ khác nhau**, áp dụng cùng một quy tắc cho mọi hướng; lướt qua 1–2 phím vẫn là cử chỉ thường (vuốt lên/xuống đổi hoa/gõ ký tự phụ). Đếm phím đi qua, không đếm số ký tự của từ: `o → w → r` vẫn có thể gợi ý “ở”. Giữ yên rồi kéo vẫn đổi chỗ phím. Có sẵn vốn âm tiết phổ biến để dùng offline ngay; từ đã học và gói `.ngram` đã nạp bổ sung từ vựng và ngữ cảnh. Từ ngoài vốn từ hiện có có thể chưa nhận ra. ⌫ bỏ gợi ý vuốt đang chờ; chọn gợi ý khi đang soạn dở sẽ thay âm tiết đó.

### Gói ngôn ngữ (tuỳ chọn)

Gợi ý âm tiết tiếp theo dùng thêm một mô hình n-gram âm tiết nếu có. APK không đóng gói sẵn mô hình tiếng Việt, và app không có quyền INTERNET nên không tự tải. Bạn tự dựng từ corpus tiếng Việt rồi nạp trong Cài đặt → "Nạp gói tiếng Việt (.ngram)…". Hướng dẫn đầy đủ gồm nguồn corpus và giấy phép, cách tải, làm sạch, dựng, đo chất lượng và nạp: [docs/language-pack.md](docs/language-pack.md).

## Tuỳ biến

- **Chỉnh sửa phím**: kéo một phím thả lên phím khác để đổi chỗ; phím cách và ↵ cố định. Màn này có 3 chế độ: **Chữ**, **Vuốt xuống**, **123**; mỗi lớp đổi chỗ riêng, hai lớp còn lại đứng yên theo ô. Ở chế độ 123, đang kéo thì giữ ngón trên phím 1/2 để sang trang kia. Lớp 123 mặc định có hai trang ký hiệu: số ở hai hàng trên, phím 1/2 ở ô ☺ (tổ ong 7 cột) hoặc ô ⇧ (các bố cục khác), trang 2 có `<` `>` thay `,` `.`; vuốt xuống Q…P ra 1…0. Mọi ký tự kéo được như nhau.
- **Profile**: mỗi profile giữ đủ ba lớp Chữ, Vuốt xuống, 123. Màn chỉnh sửa luôn sửa profile đang dùng; Lưu là áp ngay cho bàn phím. Menu ⋮ có Tạo mới, Nhân bản (gồm cả thay đổi chưa lưu), Đổi tên, Xoá, Bỏ thay đổi. Có sẵn profile "Mặc định" (tổ ong 7 cột), "Truyền thống" (QWERTY 10 cột), "Có hàng số" (QWERTY 10 cột thêm hàng số 1…0; vuốt xuống hàng số ra `! @ # $ % ^ & * ( )`) và "Tổ ong có hàng số" (tổ ong thêm hàng 1…0 gồm 10 lục giác nhỏ, không có ký tự vuốt xuống; chữ vuốt xuống như "Có hàng số") và "Tổ ong 8 cột" (Mặc định thêm một cột: ⇧ đầu hàng Z, ⌫ sau L, `'` `!` `?` là phím riêng; lục giác giãn dọc để cao bằng 7 cột) và "Tổ ong 8 cột có hàng số" (thêm hàng 1…0 lục giác đều không vuốt xuống; Q…P vuốt xuống ra `+ = ~ | [ ] < > { }`), khoá 🔒: sửa thì lưu thành profile mới cùng kiểu lưới. Tạo mới và "Về mặc định" theo kiểu lưới của profile đang dùng. Đổi nhanh profile ngay trong Cài đặt › Bàn phím.
- **Ký tự vuốt xuống** cho từng ô phím: số, ký hiệu, emoji hoặc đoạn văn bản ngắn (≤ 8 ký tự). Ở chế độ **Vuốt xuống** của màn chỉnh sửa phím, chạm một phím để chọn ký tự, kéo để đổi chỗ.
- **App tự bật EN**: chọn app (Termux, app code…) trong Cài đặt › Telex để luôn mở bàn phím ở chế độ EN.
- Kiểu đặt dấu cũ/mới (hòa/hoà), "L cũng là dấu huyền" (`lal` → là), tự viết hoa đầu câu, rung, âm thanh, giao diện sáng/tối, màu nhấn, chế độ một tay, tông da và giới tính emoji mặc định, gõ tắt, clipboard history, chế độ ẩn danh, vùng chạm động (tắt mặc định), học độ lệch chạm.
- **Sao lưu / khôi phục** mọi thứ ra một file zip.
- **Emoji**: Cài đặt › Emoji và clipboard cho chọn giới tính mặc định Nguyên bản / Nữ / Nam. Chỉ emoji trung tính có biến thể hợp lệ và máy vẽ được mới đổi; emoji đã chọn rõ giới tính giữ nguyên. Kết hợp được với tông da, áp dụng cho bảng emoji, tìm kiếm và gợi ý.
- **Đổi profile nhanh**: nút Profile (màu phím dấu thanh) trong bảng sửa văn bản (nút clipboard trên thanh gợi ý) hiện danh sách profile ngay trong vùng bàn phím; chạm một profile để dùng, "← Bàn phím" để quay lại.

## Build

```
./gradlew :telex:test        # engine Telex thuần Kotlin + bộ test vàng ~400 ca
./gradlew :app:assembleDebug # APK debug (có activity "TeleHex test" để thử nhanh)
tools/release-build.sh       # APK release đã minify ở out/TeleHex.apk + .sha256 (X.Y.Z-dev.N)
```

Yêu cầu JDK 17+, Android SDK 36.

## Commit

Tiêu đề commit một dòng, bắt đầu bằng tiền tố chữ thường cho biết phần bị ảnh hưởng, rồi đến câu mệnh lệnh tiếng Anh viết thường, không dấu chấm cuối: `android: add a space after picking a fix for the word at the cursor`.

| Tiền tố | Dùng khi |
|---|---|
| `core:` | Bộ gõ dùng chung: module KMP `telex/` (engine Telex, sửa chính tả, dự đoán), kể cả khi kéo theo sửa app để dùng thay đổi đó |
| `layout:` | Module KMP `layout/` (và `bridge/` đưa nó sang iOS): bố cục, lớp vuốt xuống và 123, profile có sẵn, hình học và nhận phím chạm, dùng chung cho hai app |
| `typing:` | Module KMP `typing/`: quy tắc gõ dùng chung cho hai app (chèn gợi ý, dấu câu, gõ tắt, viết hoa…), kể cả khi kéo theo sửa app để dùng nó |
| `app:` | Cùng một thay đổi ở **cả hai app** (`app/` và `ios/`) mà không đụng `telex/`, `layout/` hay `typing/`: giao diện, hành vi gõ viết riêng ở mỗi nền tảng |
| `android:` | Chỉ app Android (`app/`) |
| `ios:` | Chỉ app iOS (`ios/`) |
| `ci:` | Workflow GitHub (`.github/`) và script phát hành |
| `docs:` | Chỉ tài liệu (`*.md`, `docs/`) |

Lớp gõ trên mỗi nền tảng (`HexKeyboardService.kt`, `TypingSession.swift`) là code của app, không thuộc core: sửa một bên thì dùng `android:` hoặc `ios:`, sửa cả hai thì dùng `app:`. Commit `Release X.Y.Z` và `Start X.Y.Z development` do `tools/release.sh` tạo thì không có tiền tố.

## Phát hành

- **Phiên bản chỉ viết ở một nơi**: dòng `appVersion` trong `app/build.gradle.kts`. `tools/version.sh` tính versionCode cố định từ X.Y.Z: bản release là `X·10^7 + Y·10^5 + Z·10^3 + 999`, bản dev `X.Y.Z-dev.N` là `… + N` với N đếm commit từ lần đổi `appVersion`. Build từ tag ở đâu cũng ra cùng số (cần cho F-Droid).
- **Bản dev**: mỗi push lên `main` có đổi mã thay prerelease `dev` trên GitHub bằng APK `TeleHex-X.Y.Z-dev.N.apk` + `.sha256`, ký bằng key dự án nên các bản dev cài đè được lên nhau. Bản dev chỉ cài đè được lên bản release khi `appVersion` đã được tăng sau release (versionCode của `X.Y.Z-dev.N` luôn thấp hơn của `X.Y.Z`); workflow dev dừng nếu tag `v<appVersion>` đã tồn tại để nhắc việc này. Push chỉ sửa tài liệu (`*.md`, LICENSE, NOTICE), nội dung trang Play (`fastlane/`) hay bộ dựng ảnh Play (`tools/store/`, `tools/store_screens.py`) không chạy gì. Commit "Start … development" ngay sau tag release chỉ đổi số phiên bản nên không build, mà xoá prerelease `dev` cũ (bản đó thấp hơn bản release); commit mã tiếp theo sẽ phát hành lại `dev`. Workflow `ci` chỉ chạy cho pull request, vì trên `main` workflow dev đã chạy đủ test và lint.
- **Bản release**: ghi thay đổi vào mục `## <appVersion> — unreleased` của CHANGELOG.md, rồi chạy

  ```
  tools/release.sh            # không tham số: phát hành đúng appVersion hiện tại
  tools/release.sh minor      # có tham số: bump appVersion trước rồi mới phát hành
  git push --atomic origin main vX.Y.Z
  ```

  **Không tham số** thì phát hành đúng `appVersion` hiện tại. **Thêm tham số để bump** `appVersion` trước khi tag; với `appVersion` 0.1.1: `patch` → 0.1.2 (bỏ qua 0.1.1), `minor` → 0.2.0, `major` → 1.0.0. Khi bump, mục `unreleased` của CHANGELOG cũng đổi sang số mới. `tools/release.sh -h` in hướng dẫn này. Script đóng ngày cho mục CHANGELOG, commit "Release X.Y.Z", gắn tag `vX.Y.Z`, rồi tạo ngay commit "Start X.Y.(Z+1) development" tăng `appVersion` và mở mục CHANGELOG mới. Trước khi ghi gì, script fetch `origin` và dừng nếu `main` đang tụt sau GitHub, tag đã có trên GitHub, mục `unreleased` chưa ghi thay đổi nào (nên chạy lại ngay sau một release không tạo bản rỗng) hoặc CHANGELOG đã có mục mang số sắp phát hành; `--force` bỏ qua riêng kiểm tra `main` tụt sau hoặc lệch với GitHub: script liệt kê các commit trên GitHub sẽ bị ghi đè và in lệnh push kèm `--force-with-lease` (push thất bại nếu có ai push thêm sau lần fetch); nếu lỗi giữa chừng (hook, GPG) thì tự quay về commit ban đầu và xoá tag để chạy lại được. Script không tự push; `--atomic` đảm bảo tag và `main` cùng lên hoặc cùng không. Push tag thì workflow chạy test, build, kiểm tra chứng chỉ, rồi phát hành ngay **release** kèm APK + `.sha256`, và nếu đã có secret `PLAY_SERVICE_ACCOUNT_JSON` thì tải AAB lên Google Play; push `main` thì prerelease `dev` cũ bị xoá, và commit mã tiếp theo phát hành `X.Y.(Z+1)-dev.N`, cao hơn bản release.
- **Ghim chứng chỉ**: `signing/release-cert.sha256` là SHA-256 của chứng chỉ ký. Bản release và bản dev bị chặn nếu APK hoặc AAB không ký đúng key này, vì Android không cho cài đè một APK ký bằng key khác.
- **Google Play**: build ký bằng key dự án tạo thêm `out/TeleHex.aab` và `out/mapping.txt`. Play App Signing giữ chính key dự án, nên bản Play và bản GitHub cập nhật đè lên nhau được. Cách thiết lập, nội dung Store (`fastlane/metadata/android/`) và các câu trả lời trong Play Console: [docs/play-store.md](docs/play-store.md).
- **Secrets**: `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Keystore và mật khẩu nằm trong `.signing/` (không commit); `python3 .signing/upload-secrets.py` đẩy chúng lên GitHub Secrets bằng `gh`.

Kiểm tra một APK tải về:

```
shasum -a 256 -c TeleHex-v0.1.0.apk.sha256
apksigner verify --print-certs TeleHex-v0.1.0.apk   # SHA-256 phải trùng signing/release-cert.sha256
```

Thiết kế và kế hoạch: [plan.md](plan.md). Lịch sử thay đổi: [CHANGELOG.md](CHANGELOG.md).

## License

MIT. Dữ liệu emoji/CLDR của Unicode, Inc. theo Unicode-3.0 (xem [NOTICE](NOTICE)).
