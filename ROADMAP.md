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
4. **Dò nút tay cầm**: tự nhận mã nút/trục cho mọi loại tay cầm (Xbox, PS, 8BitDo…).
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

## Chờ sửa
- (Người dùng đề xuất 22/12, ghi từ chat thị trường) **Hỗ trợ & Góp ý ngay trong app**: một màn có ô gõ nội dung + chọn loại (Báo lỗi / Góp ý / Hoàn tiền / Khác) + email liên hệ + tùy chọn đính kèm ảnh chụp màn hình và nhật ký lỗi; bấm Gửi là tự về email của chủ app. Tự gửi kèm: phiên bản app, đời máy, Android, độ phân giải, tên tay cầm (ghi rõ cho người dùng biết sẽ gửi những gì). Cách gửi đề xuất: qua server license (cùng server SePay) rồi chuyển về Gmail hỗ trợ riêng (chủ app tự tạo, vd padmap.hotro@gmail.com); dự phòng: mở app mail soạn sẵn tới địa chỉ đó. Có lối vào ở màn chính + trong màn Điều khoản/Thanh toán.
- (Người dùng đề xuất 22/12) **Màn điều khoản trước khi mua**: 3 ý ngắn, mỗi ý 1 ô tích: (1) chỉ dùng cho Android; (2) game có thể cập nhật, chặn tay cầm / tính năng tự động, có thể khóa tài khoản — người dùng tự chịu trách nhiệm; (3) các trường hợp ở (2) không hoàn tiền. Ghi chung "các game", không nêu tên game; nêu rõ app không sửa game / không can thiệp máy chủ game. Kèm cam kết sửa lỗi hoặc hoàn tiền nếu lỗi do app trong vài ngày đầu. Có link xem điều khoản đầy đủ (tiếng Việt, chữ rõ).

## Gợi ý chờ người dùng duyệt
- (Gợi ý từ chat thị trường 22/12) Nếu sau này đưa lên Google Play: chính sách Play cấm app tự cập nhật ngoài cơ chế của Play → bản Play phải tắt Updater.kt (báo bản mới / tự tải APK).
- MỤC TIÊU (20/12): máy nào (điện thoại, tablet) tải về là dùng được ngay, không phải chỉnh nhiều. Hướng đề xuất:
  (A) Đá AI nhận theo CHỮ (OCR, ML Kit Text Recognition chạy offline trong máy): tìm đúng chữ "Skip", "Next", "To Match", "Continue", "Enter", "OK", "Tap to Close", "Event - VS AI"… ở bất kỳ đâu → bấm vào chữ đó. Không phụ thuộc độ phân giải, tỉ lệ màn, theme sự kiện. Mẫu hình chỉ giữ cho thứ không có chữ (dấu tích, nút X, icon Match) và cho dò nhiều cỡ (0,7–1,4×). Giải luôn lỗi Skip bấm nhầm.
  (B) Tự đặt nút: nút "Tự nhận vị trí nút" – mở game ở màn Button Configuration (Cài đặt nút trong game) hoặc đang trong trận; PadMap chụp màn, đọc chữ trên các nút (Pass, Through Pass, Shoot, Dash, Match-up, Tackle, Switch…) + tìm vòng joystick → đặt chấm đúng chỗ, cỡ vòng theo cỡ nút thật, độ dài vuốt theo cỡ nút → người dùng xem lại rồi Lưu. Lần đầu mở PadMap: hướng dẫn làm bước này thay cho kéo tay từng chấm.
  Cách dùng người dùng chốt (20/12): có nút nổi "📷 Chụp bố cục" (nút mới hoặc gộp vào ✎). Người dùng vào màn Button Configuration trong game → bấm nút → PadMap tự chụp, tự đặt chấm vào đúng nút → hỏi: lưu thành trò mới (vd "eFootball 2") hay ghi đè bộ mặc định.
  (C) GỌN GIAO DIỆN cho người mới: màn chính chỉ giữ việc dễ dùng (Chơi, Đặt bố cục tự động = nút chụp, Đá AI). Còn lại xếp vào nhóm lớn, bấm vào mới hiện (kiểu A chứa B, C): vd "Tinh chỉnh nút" (Bố trí nút, Chỉnh vị trí, Độ nhạy, layout D‑pad), "Đá AI nâng cao", "Công cụ" (Kích hoạt, Bấm thử tay cầm, Chia sẻ bộ phím, Hướng dẫn). Giữ đủ tính năng, chỉ sắp lại.
  Tablet chưa chạy được thì người dùng chia sẻ mã bộ phím cho nhau (đã có Xuất / Nhập).
  ĐÃ CÓ ảnh Button Configuration (S25 Ultra, eFootball chính, ảnh 1000044723 tab Attacking, 1000044725 chế độ kéo Cancel/Done): nút có chữ "Pass", "Through", "Shoot (Clear)" (2 dòng), "Dash"; joystick là vòng tròn xám không chữ (dưới trái); dưới có Back, ↺, ✥ (chỉnh). Vị trí trên ảnh 2576x1189: joystick (0.153,0.766) r≈0.08H; Through (0.791,0.600) r≈0.10H; Shoot (0.894,0.544); Pass (0.766,0.823); Dash (0.886,0.805) r≈0.115H. Tab Defending (Match-up / Tackle / Switch / Dash & Pressure) cùng vị trí với Attacking (đối chiếu ảnh trong trận) → chỉ cần chụp tab Attacking. Chụp ở màn thường (ảnh 1), không chụp khi đang ở chế độ kéo (chữ bị mờ). Ghép: OCR chữ → tâm nút = tâm vòng tròn xanh quanh chữ (dò viền tròn), bán kính → cỡ vòng & độ dài vuốt; joystick = vòng xám sáng lớn nhất nửa trái dưới.
  Cần (cũ): ảnh màn Button Configuration + ảnh trong trận lúc tấn công và phòng thủ (thấy rõ các nút) trên máy người dùng; nếu được thì ảnh từ máy bạn bè khác cỡ / tablet. App nặng thêm ~5–10 MB.
- MACRO kiểu GameSir (người dùng muốn giống app GameSir): danh sách bước, mỗi bước = nút / tổ hợp bấm cùng lúc + GIỮ bao nhiêu ms + CHỜ bao nhiêu ms tới bước sau. Tạo: Bố trí nút → "+ Macro" → chọn nút kích hoạt (vd nút sau lưng / tổ hợp) → "Ghi": bấm thật trên tay cầm, PadMap ghi lúc nhấn/nhả từng nút → hiện danh sách "1. RB + A · giữ 120 ms · chờ 80 ms"; chạm bước để sửa số ms, xóa, chèn, kéo đổi thứ tự; "Phát thử". Có cả bước cần trái (hướng + giữ ms) để làm macro hành trình. Kiểu chạy: bấm 1 lần chạy 1 lượt / giữ để lặp / bấm lại để dừng. Khi chạy, mỗi nút trong macro đi qua bộ map hiện tại (đúng layout đang dùng). Tối đa ~64 bước, tối thiểu 16 ms. Nút sau lưng phải ra mã riêng (kiểm tra ở Bấm thử tay cầm; nếu không thì gán nút sau lưng thành L3/R3 hoặc nút ít dùng trong app GameSir).
- Quy tắc sau trận cho eFootball: cần video màn hết trận → về màn sự kiện.
- Cần trái / nút chạy / ngắm / điểm bút đang dùng chung mọi layout. Nếu cần khác nhau theo layout thì tách riêng.

## Chờ người dùng test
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
