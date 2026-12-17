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

## Việc chờ làm (ghi 16/12)
- Chụm/kéo 2 ngón ở màn chỉnh để co giãn biên độ: joystick, độ dài vuốt (cả cụm hoặc hướng đang chọn), elip pen/phạt góc. Giữ thanh kéo để chỉnh tinh.
- Đổi ảnh đại diện cho từng trò: chọn từ app đã cài (lấy icon thật của game, kèm nút mở game) hoặc chọn ảnh trong thư viện. Hiện chỉ là chữ cái đầu.
- Tablet: vòng tròn ở màn chỉnh nên to theo màn hình; nhắc người dùng chỉnh lại Độ nhạy nếu đổi cỡ nút trong eFootball.
- LỖI (17/12): đang mở màn chỉnh (✎) mà thoát game / tắt màn hình → màn chỉnh phủ kín ở màn dọc, không bấm được gì, phải khởi động lại máy. Sửa: màn dọc thì tự đóng (hoặc thu về), nút Back / nút Đóng luôn bấm được, tự đóng khi tắt màn hình hoặc rời game, thêm nút "Đóng màn chỉnh" ở thông báo PadMap.
- THỨ TỰ (17/12): ưu tiên app chạy ổn, mượt, tiện trước; làm đẹp giao diện (màn chính, màn chỉnh nổi, icon, hiệu ứng) để sau. Chỉ sửa khi người dùng nói "sửa"; còn lại ghi vào đây.
- CHỜ SỬA (17/12, video 1000044521): Nút "Mặc định" trên thanh trên = đưa TOÀN BỘ trò về ban đầu (vị trí, biên độ, cỡ vòng, độ nhạy riêng từng hướng…). Bảng chỉnh từng điểm (bên trái) có nút "Mặc định" riêng = đưa riêng điểm đó về gốc (vị trí, biên độ, cỡ vòng, độ nhạy các hướng của nó). Hỏi lại: Mặc định tổng có xóa cả nút gán / nút tự tạo không.
