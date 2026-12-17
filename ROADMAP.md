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
- Không gửi lại file/tài liệu cho người dùng. Người dùng báo "ok phần N" → tự nhắc bước tiếp theo.
- Người dùng báo lỗi / đề xuất → chỉ ghi vào đây, xác nhận ngắn. Nói "sửa" mới sửa, gom cả đợt.
- Ưu tiên chạy ổn, mượt, tiện; làm đẹp giao diện để sau.

## Chờ sửa
- Nút "Mặc định" trên thanh trên màn chỉnh = đưa TOÀN BỘ trò về ban đầu (vị trí, biên độ, cỡ vòng, độ nhạy riêng từng hướng…). Cần hỏi: có xóa cả nút đã gán / nút tự tạo không.
- Bảng chỉnh từng điểm có nút "Mặc định" riêng = chỉ điểm đó về gốc (vị trí, biên độ, cỡ vòng, độ nhạy các hướng).
- Tablet: vòng tròn ở màn chỉnh to theo màn hình; nhắc chỉnh lại Độ nhạy nếu đổi cỡ nút trong eFootball.
- Đổi ảnh đại diện trò từ thư viện ảnh (chọn từ app đã cài thì đã có).

- [QUAN TRỌNG NHẤT – điểm ăn tiền] Joystick: buông cần mà cầu thủ vẫn rê tiếp theo hướng cũ một đoạn (video 1000044522, cuối đoạn Olise). Kiểm tra: nhấc ngón ngay khi cần về giữa, độ mượt khi buông, vùng chết lúc cần bật về. KHÔNG được làm hỏng kiểu kéo–thả joystick nhanh để cầu thủ rê/đảo hướng (đã chỉnh rất lâu: trễ 30ms khi chạm + lướt 60ms). Sửa thận trọng, đo trên log trước, cho người dùng so sánh trước/sau.

- Tự kích hoạt sau khởi động máy THẤT BẠI (18/12 1:20, thông báo "chưa tự kích hoạt được" ngay sau khi bật máy). Nghi: (1) Starter.ensure thấy adb_wifi_enabled=1 sẵn (keepWireless) nên không chờ/thử lại; (2) chạy quá sớm, adbd/mDNS chưa sẵn sàng → cần thử lại nhiều lần trong ~2 phút; (2b) Bấm Kích hoạt thủ công sau khởi động cũng lỗi "Chưa bật Gỡ lỗi không dây" sau ~8s (video 1000044539) → nghi adb_wifi_enabled vẫn =1 sau reboot nhưng adbd không chạy; sửa: nếu đã =1 mà không nối được thì tắt rồi bật lại; (2c) Video 1000044542: ĐÍNH CHÍNH: sau khởi động công tắc Gỡ lỗi qua Wi‑Fi vẫn BẬT nhưng không nối được; người dùng tắt rồi bật lại công tắc, bấm Kích hoạt → OK. ⇒ Đúng giả thuyết 2b: nếu =1 mà không nối được thì PadMap tự tắt rồi bật lại (putInt 0 → chờ → 1). Sửa: ghi vào Chi tiết lỗi kết quả putInt + giá trị sau 1s; thử lại nhiều lần trong 2 phút; nếu vẫn không bật được thì hiện nút mở thẳng mục Gỡ lỗi qua Wi‑Fi (nháy sáng) thay vì chỉ báo chữ; kiểm tra "Luôn cho phép trên mạng này"; (3) mở app bấm Kích hoạt khá lâu (~vài giây) → rút ngắn.

## Chờ người dùng test
- Chạm tay lên màn hình cùng lúc với tay cầm.
- Tự kích hoạt sau khởi động máy; tắt Gỡ lỗi không dây có làm tắt PadMap không.
- Đã test OK (18/12): bắt lại tay cầm, lật 180°, thoát màn chỉnh không kẹt, ▶ Chơi (tạm ổn, còn ý kiến).

## Để sau
- Thẻ trạng thái: bỏ chữ kỹ thuật (trục, /dev/input…); chữ "Sẵn sàng" dễ hiểu nhầm → "Đã kích hoạt · chưa bật map phím", và cho biết tay cầm đã kết nối chưa.
- Làm đẹp: màn chính, thẻ trò chơi, màn chỉnh nổi, icon, hiệu ứng.
- Trước khi bán: repo Private + khóa ký mới; đổi URL báo bản mới (Updater.kt).

## Đã xong (build-38 → 41)
- Đợt 1: bắt lại tay cầm, tự kích hoạt sau khởi động, miễn tối ưu pin, ẩn log lỗi, chấm trạng thái ✎.
- Đợt 2: sửa kẹt màn chỉnh, chụm 2 ngón, chọn game đã cài + ▶ Chơi, xuất/nhập bộ phím, bấm thử tay cầm, báo bản mới, hướng dẫn nhanh, nhắc đặt vị trí lần đầu.
- build-41: Mặc định đưa cả biên độ + cỡ vòng về gốc, nút ↺ từng thông số, chỉnh cỡ vòng tròn.
