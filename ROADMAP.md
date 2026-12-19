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
- Ý tưởng / vấn đề Claude tự nghĩ ra: chỉ GỢI Ý cho người dùng, không tự ghi vào "Chờ sửa", không tự sửa. Người dùng duyệt mới ghi.
- Không gửi lại file/tài liệu cho người dùng. Người dùng báo "ok phần N" → tự nhắc bước tiếp theo.
- Người dùng báo lỗi / đề xuất → chỉ ghi vào đây, xác nhận ngắn. Nói "sửa" mới sửa, gom cả đợt.
- Ưu tiên chạy ổn, mượt, tiện; làm đẹp giao diện để sau.

## Chờ sửa
- LỖI Đá AI (ảnh Messenger 19:37): bật bằng "Bắt đầu tự đá" (tự mở game), tắt màn hình rồi mở lại → viên "Tự đá · trận 2" vẫn hiện, chấm xanh (đang chạy) dù đang ở Messenger, nghĩa là PadMap không nhận ra đã rời game → vẫn chụp màn và có thể bấm nhầm trong app khác. Nghi: lệnh dò app đang mở (grep -m1 topResumedActivity|mResumedActivity trong dumpsys activity) lấy nhầm dòng của task game / không cập nhật sau khi tắt-mở màn. Sửa: dò theo cửa sổ đang focus (dumpsys window: mCurrentFocus / mFocusedApp), coi màn tắt / màn khóa cũng là "rời game"; không dò được thì coi như rời game (an toàn) thay vì cứ chạy.
- Đá AI (video 1000044637): ở màn "Tap to Close" PadMap chạm GIỮA màn → trúng ô phần thưởng → mở bảng thông tin vật phẩm (eFootball Coins, Random Skill Token) có nút X xanh → mất vài giây mới thoát. Sửa: chạm ngay vào chữ "Tap to Close" (hoặc khoảng trống phía dưới), không chạm giữa; thêm bước dự phòng: thấy bảng thông tin có nút X tròn xanh góc trên phải → bấm X. Phần còn lại cả vòng chạy đúng (hết trận → Next… → Back → Continue → To Match → trận 2).
- Nút nổi Tự đá (build-48 viên tối + 2 nút tròn): người dùng thấy xấu → quay lại kiểu cũ build-47 (nút tròn xanh/cam có số trận, menu chữ Tạm dừng / Dừng hẳn / Đóng) GIỮ icon ▶ và ■; riêng ⏸ (emoji có nền vàng/cam) thay bằng 2 sọc trắng không nền (vẽ tay hoặc ký tự ❚❚), cả trong menu và trên nút tròn lúc tạm dừng.
- Đá AI – nhiều acc (2 eFootball trên 1 máy, app nhân bản): ngoài "Bắt đầu tự đá" (tự mở game) thêm cách bật thủ công: hiện viên Tự đá ở trạng thái TẠM DỪNG, không mở game; người dùng tự vào bản game muốn đá rồi bấm Tiếp tục. Lưu ý: tự tạm dừng khi rời game đang dò theo tên gói game đã chọn → bản nhân bản có tên gói khác (hoặc cùng tên gói nhưng user 999) sẽ bị coi là "rời game". Cách làm: khi bấm Tiếp tục thì lấy app đang mở lúc đó làm game cần theo dõi.

## Gợi ý chờ người dùng duyệt
- Quy tắc sau trận cho eFootball: cần video màn hết trận → về màn sự kiện.
- Cần trái / nút chạy / ngắm / điểm bút đang dùng chung mọi layout. Nếu cần khác nhau theo layout thì tách riêng.

## Chờ người dùng test
- build-48: màn sau trận (Next hết hiệp/hết trận/kết quả, Tap to Close, OK), tách Next ≠ To Match, tự dừng khi vuốt 8 lần liền toàn thẻ có tích, bỏ hỏi số trận (giới hạn trong Tùy chỉnh nâng cao), viên "Tự đá" mới. Người dùng xác nhận (build-47): Back → xem tích → Continue → vào trận chạy được.
- build-47: Đá AI gọn (Bắt đầu / Giấu tay cầm / Tùy chỉnh nâng cao ›). Sau trận thấy To Match mà không vừa bấm Continue/Next (<90s) → bấm Back ra danh sách kiểm tra tích. Nút AI nổi (tạm dừng/tiếp tục/dừng), rời game tự tạm dừng + ẩn, vào lại chạy tiếp. Bắt đầu tự mở game. Không cần tay cầm. Chưa biết: sau trận game về đâu, tích có hiện ngay không.
- build-46: tự đá theo quy tắc so mẫu ảnh. Bộ eFootball có sẵn: tích xanh → vuốt sang thẻ sau; Continue thẻ đầu; nút xanh góc dưới phải (To Match/Next, đếm trận, 1 lần/2 phút); Replay → chạm liên tục. Người dùng tự thêm (khoanh vùng + chọn chạm/chạm liên tục/vuốt), bật/tắt, đổi tên, đếm trận, nới/siết, đưa lên, xóa, về bộ có sẵn. Mẫu lấy từ video 2340x1080, máy tỉ lệ khác có thể phải khoanh lại.
- build-45: joystick mới (nhấc ngón khi buông nhanh, bỏ qua nảy) + "Gửi dữ liệu cần trái"; layout theo D-pad (tạo bằng Sao chép/Mới tinh, chuyển cấu hình cũ); "Áp dụng thay đổi cho cả"; Back hỏi Lưu/Bỏ; Mặc định rồi Hủy; nút ✎ bong bóng; Về ảnh mặc định; RT phạt góc trong Cố định; Hướng dẫn sử dụng; Đá AI (giấu tay cầm, tự bấm qua màn hết trận).
- (Theo dõi, không ưu tiên) Chạm tay lên màn hình cùng lúc với tay cầm — người dùng không chạm khi chơi.
- Đã test OK (18/12 23:30): tự kích hoạt sau khởi động máy (build-42).
- Đã test OK (18/12): bắt lại tay cầm, lật 180°, thoát màn chỉnh không kẹt, ▶ Chơi (tạm ổn, còn ý kiến).

## Để sau
- (Mai, chờ video) Bắt đầu tự đá → mở game → tự đi từ màn đầu tới danh sách sự kiện AI rồi chạy tiếp như hiện tại. Sau reset 9h sáng: đóng thông báo/sự kiện/box cầu thủ bằng nút X, nhận quà đăng nhập. Cần 2 video: mở game lúc không có gì, và lúc có thông báo/quà. Nút X dò khắp màn (vị trí khác nhau). Đường vào sự kiện có thể đổi theo mùa → ưu tiên nhận các nút chung (tab Events, Tour Event…). Lỗi thì người dùng dùng Bật thủ công.
- Thẻ trạng thái: bỏ chữ kỹ thuật (trục, /dev/input…); chữ "Sẵn sàng" dễ hiểu nhầm → "Đã kích hoạt · chưa bật map phím", và cho biết tay cầm đã kết nối chưa.
- Làm đẹp: màn chính, thẻ trò chơi, màn chỉnh nổi, icon, hiệu ứng.
- Trước khi bán: repo Private + khóa ký mới; đổi URL báo bản mới (Updater.kt).

## Đã xong
- build-44/45 (trùng tu 19/12): toàn bộ mục Chờ sửa cũ (joystick, layout D-pad + sao chép + áp dụng cho layout khác, Mặc định/Hủy, hộp xác nhận chữ đỏ, ✎ bong bóng + thụt mép, RT phạt góc, Xem mã nút gộp vào Bấm thử, Về ảnh mặc định, Hướng dẫn sử dụng, Đá AI).
- build-42 (trùng tu): joystick "Dừng gọn khi buông" (ngón ảo đi theo cần về giữa khi buông nhanh, không nhấc ngón; 0% = như cũ); kích hoạt tự tắt/bật lại Gỡ lỗi không dây, bỏ 6s chờ thừa, thử lại 2 phút sau khởi động, ghi chi tiết lỗi, nút "Mở Gỡ lỗi qua Wi‑Fi"; Mặc định tổng 2 mức + Mặc định từng điểm; vòng tròn to theo tablet; thẻ trạng thái dễ hiểu + báo tay cầm; ảnh trò từ thư viện.
- Đợt 1: bắt lại tay cầm, tự kích hoạt sau khởi động, miễn tối ưu pin, ẩn log lỗi, chấm trạng thái ✎.
- Đợt 2: sửa kẹt màn chỉnh, chụm 2 ngón, chọn game đã cài + ▶ Chơi, xuất/nhập bộ phím, bấm thử tay cầm, báo bản mới, hướng dẫn nhanh, nhắc đặt vị trí lần đầu.
- build-41: Mặc định đưa cả biên độ + cỡ vòng về gốc, nút ↺ từng thông số, chỉnh cỡ vòng tròn.
