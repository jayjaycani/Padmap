# PadMap – Kế hoạch bản app hoàn chỉnh

Bản hiện tại: chỉnh riêng cho eFootball, tay cầm GameSir Nova 2 Lite, máy 3120x1440.

## Định hướng
- **Bộ phím chính tập trung cho eFootball (PES)** — đây là cấu hình mặc định đi kèm app.
- **Người dùng tùy chỉnh được cho game khác**, không bị giới hạn trong các thao tác của eFootball.

## Việc cần làm
1. **Trình chỉnh layout**: hiện các điểm đè lên màn hình game, người dùng kéo thả vào đúng vị trí nút.
2. **Màn Bố trí nút**: liệt kê mọi thao tác (Chuyền/Chọc khe/Sút × Chạm/Vuốt lên/xuống/trái/phải, Dash, Flick, Joystick…), mỗi thao tác hiện tổ hợp đang gán hoặc "+ Gán"; một thao tác gán được nhiều tổ hợp; báo trùng và đề nghị đổi chỗ.
3. **Thao tác tự tạo (cho game khác)**:
   - Chạm vào 1 điểm bất kỳ
   - Vuốt ngang / dọc / lên / xuống từ 1 điểm
   - Vuốt từ điểm A tới điểm B
   - Nhấn giữ theo nút
4. **Dò nút tay cầm**: tự nhận mã nút/trục cho mọi loại tay cầm (Xbox, PS, 8BitDo…). ĐÃ LÀM ở build-74.
5. **Màn Độ nhạy**: thanh kéo tên tiếng Việt thay cho JSON.
6. **Nhiều bộ phím** (theo từng game), xuất/nhập để chia sẻ.
7. **Nhúng phần kích hoạt Shizuku vào app** (vẫn cần bật Gỡ lỗi không dây; không root thì không bỏ được bước này).

Bản vẽ giao diện: https://claude.ai/artifact/6hE2MR8J4YjTVGS4Y72w1C

## Cách làm việc
- CHỈ sửa khi người dùng nói "bây giờ sửa đi" / "sửa". "Bạn tự làm" = để mình tự nghĩ cách làm, KHÔNG phải cho phép sửa.
- Ý tưởng / vấn đề Claude tự nghĩ ra: chỉ GỢI Ý cho người dùng, không tự ghi vào "Chờ sửa", không tự sửa. Người dùng duyệt mới ghi.
- Ý tưởng / vấn đề Claude tự nghĩ ra: chỉ GỢI Ý cho người dùng, không tự ghi vào "Chờ sửa", không tự sửa. Người dùng duyệt mới ghi.
- Không gửi lại file/tài liệu cho người dùng. Người dùng báo "ok phần N" → tự nhắc bước tiếp theo.
- Người dùng báo lỗi / đề xuất → chỉ ghi vào đây, xác nhận ngắn. Nói "sửa" mới sửa, gom cả đợt.
- Ưu tiên chạy ổn, mượt, tiện; làm đẹp giao diện để sau.
- (23/12) Khi làm một tính năng: tự nghĩ các tình huống hiển nhiên (rời game, thoát app, xoay màn, mất tay cầm, bấm nhầm, cách tắt / hủy…) và xử lý luôn trong cùng bản, đừng để người dùng phải thử ra.

## Chờ sửa
(trống)

## Gợi ý chờ người dùng duyệt
- (22/12) Giao diện mới + giá + lộ trình: tài liệu https://claude.ai/artifact/VL2LL9FHeB4rTvUzCfN7Ku ; bản vẽ https://claude.ai/artifact/4tBC8g1p3Y4CsY2yudeguQ (nền tối, 1 màu nhấn cam, font Be Vietnam Pro, 3 tab Trang chủ / Bộ phím / Cài đặt, 1 nút nổi có menu + vùng kéo để ẩn, trang Pro: tuần 15.000đ, trọn đời 99.000đ / 49.000đ cho 100 người đầu). Giao diện đã làm ở build-73. Còn lại: giá + trang Pro.
- Giao diện (xem app khác 22/12; G1, G3, G4, G5 đã có, còn G2 kéo chấm vào thùng rác để xóa): (G1) gộp 3 nút nổi (✎, 📷 Chụp bố cục, AI) thành 1 nút nổi, bấm mở menu: Sửa nút / Chụp bố cục / Đá AI / Tắt map (GameSir, Octopus đều 1 nút nổi trong game); (G2) màn chỉnh nổi: chạm 1 chấm → hiện ngay bảng chỉnh của chấm đó, kéo chấm vào thùng rác để xóa (GameSir); (G3) sơ đồ tay cầm: hình tay cầm, mỗi nút ghi đang làm gì, chạm vào nút để đổi (thay cho danh sách chữ); (G4) màn chính kiểu thư viện game: thẻ game to có ảnh + nút ▶ chạy thẳng (GameSir chạy game từ app); (G5) một theme tối thống nhất cho mọi màn (Mantis). Cần ảnh chụp các màn PadMap hiện tại để góp ý cụ thể.
- (Gợi ý từ chat thị trường 22/12) Nếu sau này đưa lên Google Play: chính sách Play cấm app tự cập nhật ngoài cơ chế của Play → bản Play phải tắt Updater.kt (báo bản mới / tự tải APK).
- MỤC TIÊU (20/12): máy nào (điện thoại, tablet) tải về là dùng được ngay, không phải chỉnh nhiều. Hướng đề xuất:
  (A) Đá AI nhận theo CHỮ (OCR, ML Kit Text Recognition chạy offline trong máy): tìm đúng chữ "Skip", "Next", "To Match", "Continue", "Enter", "OK", "Tap to Close", "Event - VS AI"… ở bất kỳ đâu → bấm vào chữ đó. Không phụ thuộc độ phân giải, tỉ lệ màn, theme sự kiện. Mẫu hình chỉ giữ cho thứ không có chữ (dấu tích, nút X, icon Match) và cho dò nhiều cỡ (0,7–1,4×). Giải luôn lỗi Skip bấm nhầm.
  (B) Tự đặt nút: nút "Tự nhận vị trí nút" – mở game ở màn Button Configuration (Cài đặt nút trong game) hoặc đang trong trận; PadMap chụp màn, đọc chữ trên các nút (Pass, Through Pass, Shoot, Dash, Match-up, Tackle, Switch…) + tìm vòng joystick → đặt chấm đúng chỗ, cỡ vòng theo cỡ nút thật, độ dài vuốt theo cỡ nút → người dùng xem lại rồi Lưu. Lần đầu mở PadMap: hướng dẫn làm bước này thay cho kéo tay từng chấm.
  Cách dùng người dùng chốt (20/12): có nút nổi "📷 Chụp bố cục" (nút mới hoặc gộp vào ✎). Người dùng vào màn Button Configuration trong game → bấm nút → PadMap tự chụp, tự đặt chấm vào đúng nút → hỏi: lưu thành trò mới (vd "eFootball 2") hay ghi đè bộ mặc định.
  (C) GỌN GIAO DIỆN cho người mới: màn chính chỉ giữ việc dễ dùng (Chơi, Đặt bố cục tự động = nút chụp, Đá AI). Còn lại xếp vào nhóm lớn, bấm vào mới hiện (kiểu A chứa B, C): vd "Tinh chỉnh nút" (Bố trí nút, Chỉnh vị trí, Độ nhạy, layout D‑pad), "Đá AI nâng cao", "Công cụ" (Kích hoạt, Bấm thử tay cầm, Chia sẻ bộ phím, Hướng dẫn). Giữ đủ tính năng, chỉ sắp lại.
  Tablet chưa chạy được thì người dùng chia sẻ mã bộ phím cho nhau (đã có Xuất / Nhập).
  ĐÃ CÓ ảnh Button Configuration (S25 Ultra, eFootball chính, ảnh 1000044723 tab Attacking, 1000044725 chế độ kéo Cancel/Done): nút có chữ "Pass", "Through", "Shoot (Clear)" (2 dòng), "Dash"; joystick là vòng tròn xám không chữ (dưới trái); dưới có Back, ↺, ✥ (chỉnh). Vị trí trên ảnh 2576x1189: joystick (0.153,0.766) r≈0.08H; Through (0.791,0.600) r≈0.10H; Shoot (0.894,0.544); Pass (0.766,0.823); Dash (0.886,0.805) r≈0.115H. Tab Defending (Match-up / Tackle / Switch / Dash & Pressure) cùng vị trí với Attacking (đối chiếu ảnh trong trận) → chỉ cần chụp tab Attacking. Chụp ở màn thường (ảnh 1), không chụp khi đang ở chế độ kéo (chữ bị mờ). Ghép: OCR chữ → tâm nút = tâm vòng tròn xanh quanh chữ (dò viền tròn), bán kính → cỡ vòng & độ dài vuốt; joystick = vòng xám sáng lớn nhất nửa trái dưới.
  Cần (cũ): ảnh màn Button Configuration + ảnh trong trận lúc tấn công và phòng thủ (thấy rõ các nút) trên máy người dùng; nếu được thì ảnh từ máy bạn bè khác cỡ / tablet. App nặng thêm ~5–10 MB.
- Macro (đã làm ở build-74), còn thiếu so với bản tả cũ: nút "Phát thử" ngay trong app. Nút sau lưng tay cầm muốn làm nút kích hoạt thì phải ra mã riêng (xem ở Bấm thử tay cầm); không thì gán nó thành L3 / R3 trong app GameSir.
- Quy tắc sau trận cho eFootball: cần video màn hết trận → về màn sự kiện.
- Cần trái / nút chạy / ngắm / điểm bút đang dùng chung mọi layout. Nếu cần khác nhau theo layout thì tách riêng.

## Chờ người dùng test
- **build-75 (23/12) FC MOBILE + HỘP THƯ TRẢ LỜI** (người dùng: "hai game đấy là đủ rồi", còn game khác người ta tự tạo; góp ý thì trả lời thẳng vào máy khách).
  · FC Mobile (bản Garena `com.garena.game.fcmobilevn` và bản quốc tế `com.ea.gp.fifamobile`): máy có game là trò tự hiện, đứng ngay sau eFootball. Chưa cài thì Thêm › "FC Mobile, có sẵn bộ phím", cài xong tự gắn vào. Xóa trò rồi thì không tự thêm lại. Lần đầu chơi hỏi trước về rủi ro khóa nick (Garena ghi 30 ngày hoặc vĩnh viễn ngay lần đầu).
  · Phím: A chuyền, X bổng, Y chọc khe, B sút / xoạc, RT giữ chạy, LB đổi người, RB+B cứa lòng, LB+B lốp, LT+B uy lực, LT+X giả sút, RB+A sệt mạnh, RB+X bổng mạnh, LB+A chuyền rồi chạy, LT+A và LT+Y lốp nhẹ, LB+Y chọc khe bổng, RB+Y thủ môn lao ra, cần phải và R3 là kỹ thuật (đang giữ chạy vẫn ra được), Select chuột ảo.
  · VỊ TRÍ NÚT FC MOBILE LÀ ƯỚC LƯỢNG (mình không có ảnh trong trận). Cần ảnh chụp màn lúc tấn công + lúc phòng thủ thì đặt sẵn cho khớp được.
  · Đặt nút nhanh (mọi game trừ eFootball): vào trận, PadMap hỏi từng nút, chạm vào đúng nút đó của game là xong (FC Mobile 5 chạm). Có kính lúp, lùi lại, bỏ qua, thoát không lưu. Trò chưa đặt thì tự nhắc cạnh nút nổi, tối đa 3 lần; trang trò chơi ghi "Chưa đặt".
  · Dream League Soccer: game tự nhận tay cầm rồi nên KHÔNG làm bộ phím, app báo "cắm là chơi", vẫn cho thêm nếu muốn đổi nút.
  · Hộp thư (Cài đặt › Hỗ trợ và góp ý): khách gửi email như cũ, cuối thư có dòng "Mã thư". Trả lời bằng `python3 tools/tra_loi.py "<mã>" "nội dung"` → nằm ở nhánh `tin` (đã mã hóa, chỉ máy khách mở được) → máy khách tự lấy khi mở app và 4 tiếng một lần khi còn thư chờ → thông báo, tờ báo ở Trang chủ, chấm cam ở tab Cài đặt, khung trò chuyện viết tiếp được. Quy trình đọc thư và trả lời: doc `claude/padmap-ho-tro-khach.md`.
  · Tự lo: Android đóng PadMap lúc đang ở app email thì mở lại vẫn hỏi "đã gửi chưa"; khách bấm "Đã ổn" rồi mà mình báo thêm (vd "bản mới sửa xong") thì vẫn nhận; mất mạng thì lần mở app sau hỏi lại ngay; app văng thì nút Gửi báo lỗi vào thẳng đây kèm nhật ký.
  · Menu nút nổi: bỏ vệt bóng tối ở bốn góc.
  · Bài thử mới trong CI: `h_ready`, `h_quick`, `h_engine` (15 cú của FC Mobile bằng tay cầm ảo), `h_mail` (lấy trả lời thật từ nhánh tin, thư thử TESTPAD222). Android 15: 52 mục mới + 52 mục động cơ đều đạt, không văng. Android 9: chỉ chạy phần giao diện, không văng. CHƯA thử với FC Mobile thật.
  · (Ghi cho lần sau) Trong bài `e_real`, có lúc bấm Home xong Lịch lại hiện lên: do app Lịch (đóng vai game) tự mở màn "Có gì mới" trễ, không phải PadMap mở lại. `starts.txt` ghi ai mở app nào.
  · Khi chuyển kho sang riêng tư: đổi `Inbox.REPO` cùng lúc với `Updater` sang kho công khai mới.
  · Cần người dùng thử: (1) FC Mobile thật: đặt nút nhanh, rồi từng kiểu sút / chuyền có ra đúng không; (2) gửi thử một góp ý từ app rồi bảo mình trả lời.
- **build-74 (23/12) BÙ CHỖ THUA APP KHÁC** (người dùng: "xem so với các app mình còn gì thua k tự làm cho từ bằng đến hơn"). Bảng so sánh đầy đủ: doc `claude/padmap-so-voi-doi-thu.md`.
  · Giữ thẻ trò chơi ~0,5 giây là menu tự hiện, KHÔNG cần nhả tay (cả ở Trang chủ). Đang có menu mà kéo tiếp thì menu đóng, thẻ đi theo tay để đổi chỗ. Chuyển từ menu sang hộp hỏi xóa không còn nháy sáng.
  · Nhận tay cầm mọi hãng: phần nền hỏi Android đang dùng bảng phím (.kl) nào cho tay cầm đó rồi dùng đúng mã. Tay lạ không có bảng thì đoán cò / cần phải theo khoảng giá trị. Ký hiệu nút theo hãng (Xbox, PlayStation, Nintendo). Bấm thử tay cầm có "Nút sáng sai chỗ?" để dạy lại từng nút, nhớ riêng từng tay cầm.
  · Kiểu bấm: Thường / Liên tục (turbo 3–20 lần/giây) / Bấm để giữ / Nhiều lần / Lần lượt nhiều chỗ. Thêm "Vẽ đường vuốt" (vẽ bằng ngón tay trong màn chỉnh).
  · Macro: Gán nút › Thêm thao tác › Macro. Ghi bằng tay cầm (nút, tổ hợp, cả hai cần), sửa từng bước (giữ, nghỉ, đổi nút, đổi thứ tự, xóa), chạy 1 lần / lặp khi giữ / bấm để chạy và dừng. Tối đa 64 bước.
  · Tên nút hiện trên game (mặc định tắt; bật ở nút nổi), chỉnh độ đậm. Tên layout hiện một nhịp khi đổi. Có thể bật rung khi đổi layout.
  · Bảng phím: hình tay cầm, bấm nút thật là thấy nó làm gì, còn trống thì gán luôn, gửi ảnh. Xem nhanh được trong game.
  · Màn chỉnh: kính lúp khi kéo chấm, nút hoàn tác, bấm nút tay cầm là nhảy tới chấm của nút đó, D‑pad nhích từng chút.
  · Độ nhạy: vùng chết cần phải riêng, độ sâu cò, camera ngang / dọc riêng.
  · Ô bật nhanh ở thanh cài đặt nhanh, lối tắt từng game ra màn hình chính, pin tay cầm ở Trang chủ + nhắc pin yếu trong game (Android 12+), báo lỗi khi app văng, "Có gì mới".
  · Tự lo: thoát game khi đang giữ khóa nút hoặc macro đang lặp thì tự nhả; rời app giữa lúc gán nút thì map chạy tiếp, quay lại thì tạm dừng; bấm đúp nút Bắt đầu tính một lần; app bị hệ thống tắt rồi mở lại vẫn biết map đang chạy.
  · LỖI NẶNG tìm ra lúc thử: phần chạy nền cũ còn sống mà mã đã đổi (cài lại app, xóa dữ liệu) thì kích hoạt có lúc đứng mãi ở "Đang kích hoạt". Do thư viện ADB đứng im khi đọc phiên + phần nền mới tắt luôn vì cổng cũ chưa nhả. Đã sửa: mọi lệnh ADB chạy ở luồng riêng có giới hạn giờ, phiên kẹt thì nối phiên mới, phần nền thử mở cổng lại trong 5 giây. Đo trên máy ảo: kích hoạt đè lên phần nền cũ mất khoảng 2 giây. (Bẫy: `pkill -9 -f` của toybox coi "-9" là chữ cần tìm, giết luôn phiên shell đang chạy lệnh.)
  · Bảng phím của máy thiếu dòng (vài hãng cắt bớt) thì nút, trục còn thiếu lấy theo bảng chung của Android, không thành nút chết.
  · Đã thử thật trên máy ảo Android 15 với 5 kiểu tay cầm ảo (GameSir, PS4, Xbox, tay lạ kiểu XInput, Switch Pro): cùng bấm một bài, PadMap chạm cùng một chuỗi chỗ. Bật tên nút trên game không làm Android chặn chạm (đã đo trên app khác). CHƯA thử trên máy thật và tay cầm thật.
  · Bài thử mới trong CI: `f_new` (màn mới, giữ thẻ, ghi macro), `g_engine` (tay cầm nhiều hãng, kết quả ở `engine.txt`); tay cầm ảo tạo bằng `.github/pads/make.py`.
  · Cần người dùng thử: (1) eFootball vẫn đá như cũ, (2) giữ thẻ, (3) turbo + macro trong trận, (4) kích hoạt có lên bình thường sau khi cập nhật không, tên nút trên game có làm chậm game không, (5) ai có tay PS / Xbox thì thử.
- **build-73 (23/12) GIAO DIỆN MỚI** – làm lại toàn bộ sau khi người dùng chê khung chữ nhật quanh icon vuông (lỗi mình kéo khung theo bề ngang chữ):
  · Trang chủ: "sân khấu" ở đầu màn đổi màu theo trạng thái (đêm = chưa kích hoạt, bình minh = sẵn sàng, cam rực có vòng sóng = đang chạy). Tay cầm chớp mắt, mắt nhìn theo cần analog thật, buồn khi chưa nối tay cầm. Hai ô nhỏ (Đã kích hoạt / tên tay cầm) bấm được. Lỗi kích hoạt hiện ngay ở đó kèm nút "Mở Gỡ lỗi không dây" / "Chi tiết lỗi".
  · Thẻ game kiểu bìa: nền pha từ chính màu icon, icon vuông tràn viền, nút ▶ trắng. Giữ thẻ thì cả thẻ phủ xám đều rồi nhấc lên (sửa lỗi xám loang dở).
  · Trang trò chơi: ảnh nền theo game, nút Chơi + Đặt nút, thẻ Đá AI hình sân cỏ, các mục còn lại gom vào 3 dòng.
  · Hộp thoại nào cũng là tờ trượt từ dưới lên; chọn bố cục mẫu có hình thu nhỏ từng thể loại.
  · Màn chỉnh trên game: chữ trong chấm = nút tay cầm (A, RT, RB+A…), chọn chấm thì đầu mũi tên ghi nút của từng hướng. Menu nút nổi và nút AI tự nhích vào khi sát mép màn.
  · Phông Be Vietnam Pro, biểu tượng Phosphor, icon app cùng nét với linh vật trong app.
  · Đi trong app bằng tay cầm: D‑pad di chuyển, A bấm, B quay lại, có viền rõ quanh chỗ đang chọn.
  · Sửa thêm: bấm Kích hoạt rồi thoát ngay bị văng app; màn ngang nút chính bị che; cỡ chữ máy to bị cắt chữ.
  · LỖI NẶNG tìm ra khi chạy thử thật trên máy ảo: gỡ app cài lại (hoặc xóa dữ liệu) mà không khởi động lại máy thì kích hoạt luôn thất bại, vì phần chạy nền cũ còn chiếm cổng mà lệnh tắt nó sai tên. Đã sửa. Quan trọng cho lúc đổi khóa ký để bán (mọi người phải gỡ rồi cài lại).
  · Đã soi trên máy ảo: Android 15 và Android 9, sáng / tối, chữ to, máy nhỏ 360dp, tablet, màn ngang, tay cầm ảo tên GameSir. CHƯA thử trên máy thật.
  · Đã chạy thật đầu cuối trên máy ảo Android 15 với tay cầm ảo: tự kích hoạt → Bắt đầu; bấm A = chạm đúng nút Chuyền (0.766, 0.823), RB + A = vuốt trái, cần trái = kéo joystick, bấm Dừng = hết chạm; nút Chơi mở đúng app; "Tự bật khi mở game" bật và tắt đúng.
  · Cách soi: đẩy lên nhánh `ui2` là CI tự mở máy ảo, chụp ~100 màn, đưa ảnh vào nhánh `ui-shots` (Android 15) và `ui-shots-28` (Android 9). Có cả bài chạy thật đầu cuối: server quyền shell + tay cầm ảo tự bấm, ghi lại chỗ PadMap chạm (`real.txt`).
- build-72 (23/12): màn chính kiểu Mantis: thanh 3 tab dưới đáy (Trang chủ / Trò chơi / Cài đặt), thanh trên gọn (logo + đổi nền + ?), thẻ trạng thái mới (tiêu đề Sẵn sàng / Đang chạy, 2 dòng chấm màu Kích hoạt + Tay cầm), hàng game chơi nhanh ở Trang chủ (chạm = chơi, giữ = thiết lập), thẻ "Mới dùng PadMap?". Cài đặt + Trợ giúp gộp thành danh sách phẳng có nhóm, thêm dòng Phiên bản. Nút Back ở tab khác về Trang chủ.
- build-71 (23/12): bù chỗ thua Mantis cho trò tự tạo (eFootball không đổi):
  · Xoay camera bằng cần phải (vùng xoay, gạt nhẹ chậm / mạnh nhanh, hết tầm tự đặt lại tay; chỉnh tốc độ + tầm trong màn đặt nút).
  · Ngắm chiêu (smart cast): giữ nút + gạt cần phải, nhả là tung; không gạt = bấm thường.
  · Chuột ảo chung: Select bật/tắt (đổi được Start/L3/R3/tắt), cần phải di, A/RT bấm (giữ để kéo), B tắt; đổi layout tự tắt.
  · D-pad thay cần trái (tuỳ chọn).
  · Nút "bấm xong chuyển layout" (vd Lên xe → Lái xe, Xuống xe → Đi bộ).
  · Tạo trò: chọn game trên máy → chọn bố cục mẫu (tự đề xuất theo game): Bắn súng (2 layout Đi bộ/Lái xe), MOBA, Bóng đá, Nhập vai. "Mặc định" trong màn đặt nút = về bố cục mẫu. Trang trò chơi có mục "Tay cầm & bố cục".
  · "+ Nút" trong màn đặt nút hỏi: Nút bấm / Nút chiêu / Vùng xoay camera.
- build-70 (23/12): thẻ trò chơi ở màn chính: giữ ~0,2 giây rồi kéo luôn → thẻ nhấc lên theo ngón tay, các thẻ khác dạt ra, thả là xong (lưu thứ tự). Giữ yên rồi thả → menu Đổi tên / Xóa (hỏi lại trước khi xóa); eFootball gốc: Ẩn. Bỏ kiểu "lên 1 ô / xuống 1 ô".
- build-69 (23/12): nút "Chụp bố cục" / "Khoanh vùng" có ✕, kéo đi được, kéo vào vòng ✕ để tắt, tự tắt khi rời game (về PadMap, màn chính, app khác) hoặc sau 10 phút; màn xem lại kết quả chụp, khung khoanh vùng, menu nút nổi cũng tự đóng khi rời game; nút nổi linh vật chỉ hiện khi đang ở đúng game của bộ phím (ẩn ở màn chính, trong PadMap, app khác). Giữ lâu thẻ trò chơi: Đưa lên đầu / Lên trước / Xuống sau / Đổi tên / Xóa; eFootball gốc thì "Ẩn" (Cài đặt › Hiện lại eFootball gốc). Sao lưu giữ cả thứ tự, giao diện.
- build-67 (23/12): chạm vào dòng không còn hiện ô vuông vàng (hiệu ứng mờ bo góc); thẻ bo góc không lòi góc vuông; mỗi mục một icon riêng (nét mảnh, cùng màu); màn chính chỉ còn "Cài đặt" (Kích hoạt, Bấm thử tay cầm + danh sách thiết bị, Shizuku, Giao diện, Sao lưu, Tắt hẳn) và "Trợ giúp" (Hướng dẫn sử dụng, Hướng dẫn nhanh, Hỗ trợ & góp ý, Điều khoản); nút mặt trăng / mặt trời góc trên phải cạnh "?" để đổi tối / sáng (giữ lâu = theo máy); nhóm gập ở trang trò chơi xoay mũi tên thay vì thêm chữ ⌄.
- build-65 (23/12): logo mới = linh vật tay cầm mặt cười (icon app, icon đơn sắc Android, đầu màn chính); thẻ trạng thái dùng biểu cảm: cười = đang chạy, buồn = chưa thấy tay cầm, ngủ = đang tắt; nút nổi trong game là linh vật (đổi biểu cảm theo trạng thái), chạm mở menu: Sửa vị trí nút / Chụp bố cục / Bật-Dừng Đá AI / Bật-Tắt map phím / Ẩn nút (kéo vào ✕ vẫn ẩn được); Công cụ: Giao diện Tối / Sáng / Theo máy, Hỗ trợ & góp ý (loại, nội dung, email, kèm thông tin máy + nhật ký → mở app email tới padmap.hotro@gmail.com, không có app email thì chia sẻ qua Zalo…), Điều khoản sử dụng (3 ý + bản đầy đủ; hàm Terms.show(needAgree) sẵn cho bước mua); thêm game PUBG / Liên Quân / Free Fire / CODM / Tốc Chiến / MLBB… hiện cảnh báo phải tích "Tôi hiểu" mới thêm, thẻ game có dấu "!"; bật Đá AI eFootball lần đầu hiện cảnh báo khóa nick. Màu mới: nền #101317, cam #FF7A1A, chữ cam dễ đọc trên nền sáng. Chưa làm theo bản vẽ phần bố cục (3 tab dưới, trang game kiểu ảnh bìa) – để đợt sau.
- build-63 (22/12): Đá AI giữ màn sáng khi đang chạy; gỡ kẹt (đứng yên 3 phút ngoài trận / 20 phút sau To Match → đọc chữ Close/OK/Yes/Continue/Back, rồi phím Back, rồi báo kẹt + rung chuông, 5 phút sau thử lại); game văng (tiến trình mất ngay lúc rời game) → tự mở lại đúng bản (cả Thư mục bảo mật), tối đa 5 lần; bảng lỗi mạng → bấm Retry (đọc chữ); màn tiêu đề mới nhận bằng chữ "User ID" (mẫu hình cũ không khớp ảnh 2027); báo rung + chuông khi xong hết / kẹt (tắt được); tóm tắt "Lần trước: … trận · thời gian" ở thẻ Đá AI; tùy chọn giảm độ sáng khi tự đá (tạm dừng / rời game / dừng thì sáng lại). Tự bật map khi mở game (bật riêng từng trò ở Dùng nhanh, thoát game tự tắt). Game khác: thẻ "Tự bấm theo hình (auto click)" + nút Thêm / sửa các bước. Màn chính → Công cụ → Sao lưu / khôi phục (1 file JSON). Đã thử mẫu hình trên video mở game 22/12: Login Bonus, Festive, bảng quảng cáo có X, Home → Match đều nhận đúng.
- build-62: 📷 Tự đặt nút (trang trò → Dùng nhanh): mở game, hiện nút nổi "📷 Chụp bố cục"; ở màn Button Configuration (tab Attacking hoặc Defending) bấm → đọc chữ Pass / Through / Shoot (Clear) / Dash (hoặc Switch / Match-up / Tackle / Dash & Pressure) → tâm nút, đo bán kính 8 hướng, joystick = mảng xám sáng lớn nhất dưới trái → màn xem lại vẽ vòng cam → Ghi vào bộ hiện tại / Lưu thành trò mới "eFootball N" / Chụp lại. Ghi cả các layout D‑pad (khóa @layout), độ dài vuốt = 1,2 × bán kính trung bình. Thử phần đo trên ảnh S25 Ultra: tâm khớp bộ mặc định, bán kính 0,10H (Dash 0,117H), joystick 0,153/0,762. Phần đọc chữ chưa thử (chỉ chạy trên Android).
- build-61: Đá AI đọc CHỮ (ML Kit Latin, offline, trong app; phần chạy nền gửi ảnh JPEG qua lệnh "shot", app báo lại "hit <bước> x y"): Skip (chỉ chữ Skip, nửa trên bên phải; bỏ mẫu hình Skip cũ), Tap to Close, OK (nền sáng), Continue nền sáng, Event - VS AI, Events, Next / To Match (góc dưới phải). Mẫu hình vẫn chạy song song (thẻ Continue/Enter, tích, X, Match, tiêu đề, Replay). Có khóa để 2 bên không bấm chồng. Trang trò chơi gọn: Dùng nhanh (▶ Chơi ngay / Chọn game, Đặt nút lên game) + Đá AI (Bắt đầu, Bật thủ công) + nhóm Nâng cao gập: Tinh chỉnh nút, Đá AI nâng cao, Game ảnh & màn hình, Chia sẻ bộ phím. Chưa làm: Chụp bố cục tự đặt nút (chờ ảnh Button Configuration).
- build-59: cần phải đẩy chậm / giữ = giữ và kéo chậm ở nút Dash (nhấc ngón Dash đang giữ nếu có), buông = nhấc. Đẩy nhanh = flick như cũ. Người dùng chưa test build-58.
- build-58: Đá AI bấm Skip khi ăn mừng bàn thắng; tự vào game: màn tiêu đề (chạm), Login Bonus / Festive Campaign (Continue trắng), Home → Match → Events → Event - VS AI → danh sách; vuốt thẻ có tích chỉ khi đang ở danh sách (có nút Continue/Enter); Enter/Continue ngưỡng chặt hơn. Thử chính code Kotlin trên 25 ảnh: đúng hết (0,3–1 s/ảnh trên máy tính, điện thoại có thể chậm hơn). Thứ 2 & 5 có sự kiện: chờ video nút X. Cần phải: đẩy nhanh (lên mạnh < 70 ms) = flick như cũ; đẩy chậm / giữ = kéo giữ từ nút Chuyền của layout đang dùng (bán kính 15% chiều cao, buông = nhấc); chỉnh ở Độ nhạy chung.
- build-57: cần trái bớt nhạy khi đẩy nhẹ (joyCurve 1.3, có thanh "Độ nhạy khi đẩy nhẹ" ở Độ nhạy chung + màn chỉnh nổi; 1.0 = như cũ), vùng chết 0.15 → 0.17. Dữ liệu cần trái 20/12: gần hết trôi, còn đôi khi.
- build-56 (sửa tổng 20/12): bảng chỉnh mờ khi kéo chấm, thả tay tự sang phía không che, kéo bảng bằng tiêu đề ⠿; thanh trên rộng hết màn (Lưu luôn hiện); nút ✎ nhớ cạnh + tỉ lệ cao, lọt ngoài màn thì tự về mép; Bố trí nút có bảng D‑pad 4 hướng (+ Tạo: sao chép / mới tinh; chạm lại / giữ: đổi tên, đổi hướng (đổi chỗ), sao chép sang hướng khác, xóa) + "Áp dụng thay đổi cho cả" khi sửa thao tác; công tắc Tùy chỉnh nâng cao sáng màu; hướng dẫn từng bước (coach mark) ở màn chính, kích hoạt, trang trò, Bố trí nút, Tùy chỉnh nâng cao, Bấm thử tay cầm, màn chỉnh nổi; nút ? mỗi màn; Bỏ qua / Bỏ qua tất cả; trang Hướng dẫn sử dụng viết lại + "Xem lại hướng dẫn từ đầu". Người dùng đã xác nhận Đá AI ổn (build-54). Joystick test 21/12.
- build-54: bộ nhận diện mới – mẫu tính theo chiều cao màn (không méo trên tablet/màn khác tỉ lệ), dò thô trên ảnh thu nhỏ cả vùng rộng rồi so kỹ; Continue/Enter: bấm nút đầu tiên (từ trái) mà thẻ chưa có tích (tích ở góc trên phải, +0,192H/−0,634H); Back nhận bằng hình (dự phòng vị trí cũ); OK so phần chữ bỏ màu nền (trắng/xanh nhạt). Đã chạy thử chính code Kotlin trên 16 ảnh thật: đúng hết, 50–300ms/ảnh trên máy tính. Chưa thử tablet thật.
- build-52: bản eFootball trong Thư mục bảo mật không bấm To Match vì nút lệch 2–3px so với mẫu (mẫu chữ lưới 36x6 rất nhạy lệch) → cho To Match/Next/Tap to Close/Replay dò lệch ±0,4% ngang, ±0,6% dọc; To Match/Next ngưỡng 8 (thử: đúng ≤3,3, nhầm ≥15).
- build-51: dò rời game theo app đang focus (mFocusedApp), bỏ qua thanh quay màn/bàn phím; kéo thông báo/khóa màn vẫn tính rời game. Báo "màn đen" nếu không chụp được màn game. Nhật ký ghi rõ bước trước To Match. Bật thủ công: bấm Tiếp tục thì bắt đầu lại từ đầu (To Match đầu tiên → Back ra danh sách).
- build-50: dò app đang dùng theo cửa sổ focus (tắt/khóa màn = rời game; nút AI ẩn ngay khi tắt màn, chỉ hiện khi xác nhận trong game); Tap to Close bấm vào chữ + bước bấm X bảng thông tin; nút tròn kiểu cũ (AI / 2 sọc trắng khi tạm dừng, menu ▶ / 2 sọc / ■ Dừng hẳn / Đóng); "Bật thủ công" cho nhiều acc (bấm Tiếp tục trong game nào thì theo dõi game đó).
- build-48: màn sau trận (Next hết hiệp/hết trận/kết quả, Tap to Close, OK), tách Next ≠ To Match, tự dừng khi vuốt 8 lần liền toàn thẻ có tích, bỏ hỏi số trận (giới hạn trong Tùy chỉnh nâng cao), viên "Tự đá" mới. Người dùng xác nhận (build-47): Back → xem tích → Continue → vào trận chạy được.
- build-47: Đá AI gọn (Bắt đầu / Giấu tay cầm / Tùy chỉnh nâng cao ›). Sau trận thấy To Match mà không vừa bấm Continue/Next (<90s) → bấm Back ra danh sách kiểm tra tích. Nút AI nổi (tạm dừng/tiếp tục/dừng), rời game tự tạm dừng + ẩn, vào lại chạy tiếp. Bắt đầu tự mở game. Không cần tay cầm. Chưa biết: sau trận game về đâu, tích có hiện ngay không.
- build-46: tự đá theo quy tắc so mẫu ảnh. Bộ eFootball có sẵn: tích xanh → vuốt sang thẻ sau; Continue thẻ đầu; nút xanh góc dưới phải (To Match/Next, đếm trận, 1 lần/2 phút); Replay → chạm liên tục. Người dùng tự thêm (khoanh vùng + chọn chạm/chạm liên tục/vuốt), bật/tắt, đổi tên, đếm trận, nới/siết, đưa lên, xóa, về bộ có sẵn. Mẫu lấy từ video 2340x1080, máy tỉ lệ khác có thể phải khoanh lại.
- build-45: joystick mới (nhấc ngón khi buông nhanh, bỏ qua nảy) + "Gửi dữ liệu cần trái"; layout theo D-pad (tạo bằng Sao chép/Mới tinh, chuyển cấu hình cũ); "Áp dụng thay đổi cho cả"; Back hỏi Lưu/Bỏ; Mặc định rồi Hủy; nút ✎ bong bóng; Về ảnh mặc định; RT phạt góc trong Cố định; Hướng dẫn sử dụng; Đá AI (giấu tay cầm, tự bấm qua màn hết trận).
- (Theo dõi, không ưu tiên) Chạm tay lên màn hình cùng lúc với tay cầm — người dùng không chạm khi chơi.
- Đã test OK (18/12 23:30): tự kích hoạt sau khởi động máy (build-42).
- Đã test OK (18/12): bắt lại tay cầm, lật 180°, thoát màn chỉnh không kẹt, ▶ Chơi (tạm ổn, còn ý kiến).

## Để sau
- (cũ) Bắt đầu tự đá → mở game → tự đi từ màn đầu tới danh sách sự kiện AI rồi chạy tiếp như hiện tại. Sau reset 9h sáng: đóng thông báo/sự kiện/box cầu thủ bằng nút X, nhận quà đăng nhập. Cần 2 video: mở game lúc không có gì, và lúc có thông báo/quà. Nút X dò khắp màn (vị trí khác nhau). Đường vào sự kiện có thể đổi theo mùa → ưu tiên nhận các nút chung (tab Events, Tour Event…). Lỗi thì người dùng dùng Bật thủ công.
- Thẻ trạng thái: bỏ chữ kỹ thuật (trục, /dev/input…); chữ "Sẵn sàng" dễ hiểu nhầm → "Đã kích hoạt · chưa bật map phím", và cho biết tay cầm đã kết nối chưa.
- Làm đẹp: màn chính, thẻ trò chơi, màn chỉnh nổi, icon, hiệu ứng.
- Trước khi bán: repo Private + khóa ký mới; đổi URL báo bản mới (Updater.kt). Đăng ký nhà phát triển + đăng ký app (package + khóa ký mới) qua Play Console 25 USD để máy vivo/Xiaomi/OPPO không chặn cài.

## Đã xong
- build-44/45 (trùng tu 19/12): toàn bộ mục Chờ sửa cũ (joystick, layout D-pad + sao chép + áp dụng cho layout khác, Mặc định/Hủy, hộp xác nhận chữ đỏ, ✎ bong bóng + thụt mép, RT phạt góc, Xem mã nút gộp vào Bấm thử, Về ảnh mặc định, Hướng dẫn sử dụng, Đá AI).
- build-42 (trùng tu): joystick "Dừng gọn khi buông" (ngón ảo đi theo cần về giữa khi buông nhanh, không nhấc ngón; 0% = như cũ); kích hoạt tự tắt/bật lại Gỡ lỗi không dây, bỏ 6s chờ thừa, thử lại 2 phút sau khởi động, ghi chi tiết lỗi, nút "Mở Gỡ lỗi qua Wi‑Fi"; Mặc định tổng 2 mức + Mặc định từng điểm; vòng tròn to theo tablet; thẻ trạng thái dễ hiểu + báo tay cầm; ảnh trò từ thư viện.
- Đợt 1: bắt lại tay cầm, tự kích hoạt sau khởi động, miễn tối ưu pin, ẩn log lỗi, chấm trạng thái ✎.
- Đợt 2: sửa kẹt màn chỉnh, chụm 2 ngón, chọn game đã cài + ▶ Chơi, xuất/nhập bộ phím, bấm thử tay cầm, báo bản mới, hướng dẫn nhanh, nhắc đặt vị trí lần đầu.
- build-41: Mặc định đưa cả biên độ + cỡ vòng về gốc, nút ↺ từng thông số, chỉnh cỡ vòng tròn.
