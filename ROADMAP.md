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
- ĐÃ DUYỆT: nút ✎ khi dính mép, vài giây không dùng thì thụt vào một nửa + mờ đi; chạm là trồi ra lại.
- Bố trí nút > Cố định: thiếu dòng "RT (phạt góc) = chạm vào chỗ con trỏ" (và ghi rõ cần phải di con trỏ khi con trỏ bật).
- LAYOUT THEO D-PAD (chốt 18/12): tối đa 4 layout, mỗi layout gắn 1 hướng D-pad (↑ → ↓ ←); ↑ là mặc định nhưng người dùng đổi được. Mỗi layout có TÊN tự đặt (vd ↑ Mặc định, → Ba lô, ↓ Ô tô). Tạo layout ở 1 hướng D-pad trống: chọn "Mới tinh" hoặc "Sao chép từ" (hiện các layout đã có, vd sao chép ↑ / → / ↓). Bản sao là bản RIÊNG hoàn toàn: thêm/bớt/kéo/gán/độ nhạy gì cũng không ảnh hưởng layout gốc. Trong trận bấm hướng D-pad nào thì dùng layout đó. Cần tách vị trí + thao tác theo từng layout (hiện vị trí dùng chung theo điểm). Giữ bộ eFootball hiện có: ↑ Đá thường, → Phạt góc, ↓ Penalty (chuyển sang dạng mới không mất gì).
- "Xem mã nút" bấm vào tưởng không có gì (log hiện tận cuối trang, phải cuộn; chỉ có chữ khi đang chạy). ĐÃ DUYỆT: bỏ khỏi màn chính, gộp vào "Bấm thử tay cầm" dạng "Chi tiết kỹ thuật".
- Hướng dẫn: viết dễ hiểu, ngắn gọn trước; mỗi mục có "Xem chi tiết" để mở phần dài hơn khi cần (gộp với việc làm trang Hướng dẫn sử dụng).
- Nút ✎ kiểu bong bóng chat Messenger (video 1000044582): kéo thì hiện vòng ✕ mảnh, trong suốt phía dưới; tới gần thì ✕ phóng to và nút bị hút (nam châm) vào giữa ✕; thả → nút thu nhỏ biến mất có hiệu ứng. Thả chỗ khác → nút tự trượt dính vào mép trái/phải màn hình.
- Ảnh trò: thêm lựa chọn rõ ràng "Về ảnh mặc định" (icon eFootball / chữ cái), không giấu trong thao tác giữ lâu.
- [ƯU TIÊN 1] JOYSTICK build-42 chưa đạt (video 1000044575): vẫn trôi khi buông; thêm lỗi mới: cần bật về giữa bị nảy/lắc qua lại, ngón ảo (chế độ "đi theo cần" mới) bám theo cú nảy nên hướng chạy bị lắc. Hướng sửa: (a) khi phát hiện buông nhanh thì NHẤC ngón ngay và bỏ qua cần cho tới khi cần đứng yên ở giữa (~50–80ms dưới vùng chết) — không bám theo cú nảy; (b) phân biệt đảo hướng thật: sau khi buông mà trong ~40ms cần bị đẩy mạnh (>0.6) sang hướng khác và giữ ở đó thì mới chạm lại; (c) làm thêm "ghi lại cần trái" (lưu giá trị thô 2 giây quanh lúc buông) để người dùng gửi, đo đúng kiểu nảy của GameSir rồi chỉnh số. Tạm thời: bảo người dùng kéo "Dừng gọn khi buông" về 0% để về như cũ.
- LỖI (video 1000044574): bấm Mặc định (hộp 2 mức) là áp + LƯU luôn; bấm Hủy vẫn không bỏ được. Phải: chỉ áp tạm trên màn chỉnh, Lưu mới lưu, Hủy là bỏ hết. Kiểm tra setPos / draft / reload có ghi thẳng cấu hình không.
- Hộp Mặc định: bỏ nút "Thôi" to; thay bằng chữ nhỏ màu đỏ, gạch chân, ở góc dưới (vd "Không đổi gì, quay lại"), đủ lớn để bấm. Áp dụng kiểu này cho các hộp xác nhận khác của màn chỉnh.
- Đá AI: game thấy tay cầm thì tự chuyển sang điều khiển tay cầm mặc định (chỉ bấm, không vuốt). Hướng: giấu tay cầm khỏi game (InputManager.disableInputDevice từ phần chạy nền, vẫn đọc /dev/input) → game chỉ thấy cảm ứng. Cần thử trên máy, chưa chắc quyền shell làm được.
- Tự đá AI liên tục: game có sẵn chế độ máy tự đá; cần tự bấm qua màn hết trận để vào trận tiếp. Hướng: người dùng chấm các nút "Tiếp/OK/Đá tiếp" + PadMap chụp màn (screencap từ phần chạy nền) mỗi vài giây, thấy đúng màn đó (so màu/vùng ảnh đã lưu) thì chạm; đếm số trận, dừng sau N trận. Không bấm mù theo giờ.
- Trang "Hướng dẫn sử dụng" đầy đủ trong app (để người dùng quên thì vào xem): kích hoạt & sau khởi động lại, đặt vị trí bằng ✎, gán nút/tổ hợp, nút nhiều hướng, layout + D-pad, độ nhạy (chung/riêng, Dừng gọn khi buông), chụm 2 ngón, ▶ Chơi, xuất/nhập bộ phím, bấm thử tay cầm, xử lý lỗi thường gặp. Chia mục, có tìm/nhảy nhanh; có thể kèm ảnh minh họa khi làm đẹp.

## Gợi ý chờ người dùng duyệt

## Chờ người dùng test
- (Theo dõi, không ưu tiên) Chạm tay lên màn hình cùng lúc với tay cầm — người dùng không chạm khi chơi.
- Đã test OK (18/12 23:30): tự kích hoạt sau khởi động máy (build-42).
- Đã test OK (18/12): bắt lại tay cầm, lật 180°, thoát màn chỉnh không kẹt, ▶ Chơi (tạm ổn, còn ý kiến).

## Để sau
- Thẻ trạng thái: bỏ chữ kỹ thuật (trục, /dev/input…); chữ "Sẵn sàng" dễ hiểu nhầm → "Đã kích hoạt · chưa bật map phím", và cho biết tay cầm đã kết nối chưa.
- Làm đẹp: màn chính, thẻ trò chơi, màn chỉnh nổi, icon, hiệu ứng.
- Trước khi bán: repo Private + khóa ký mới; đổi URL báo bản mới (Updater.kt).

## Đã xong
- build-42 (trùng tu): joystick "Dừng gọn khi buông" (ngón ảo đi theo cần về giữa khi buông nhanh, không nhấc ngón; 0% = như cũ); kích hoạt tự tắt/bật lại Gỡ lỗi không dây, bỏ 6s chờ thừa, thử lại 2 phút sau khởi động, ghi chi tiết lỗi, nút "Mở Gỡ lỗi qua Wi‑Fi"; Mặc định tổng 2 mức + Mặc định từng điểm; vòng tròn to theo tablet; thẻ trạng thái dễ hiểu + báo tay cầm; ảnh trò từ thư viện.
- Đợt 1: bắt lại tay cầm, tự kích hoạt sau khởi động, miễn tối ưu pin, ẩn log lỗi, chấm trạng thái ✎.
- Đợt 2: sửa kẹt màn chỉnh, chụm 2 ngón, chọn game đã cài + ▶ Chơi, xuất/nhập bộ phím, bấm thử tay cầm, báo bản mới, hướng dẫn nhanh, nhắc đặt vị trí lần đầu.
- build-41: Mặc định đưa cả biên độ + cỡ vòng về gốc, nút ↺ từng thông số, chỉnh cỡ vòng tròn.
