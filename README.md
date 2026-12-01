# PadMap: map tay cầm GameSir Nova 2 Lite thành cảm ứng cho eFootball

## Cài đặt
1. Tay cầm: giữ **Home + A** 2 giây (đèn vàng = Android mode), kết nối Bluetooth "GameSir-Nova 2 Lite".
2. Cài **Shizuku**, rồi Start qua Wireless debugging (mỗi lần khởi động lại máy phải Start lại).
3. Cài APK PadMap → **Kết nối Shizuku** → cấp quyền → **▶ Chạy** → mở eFootball.

Khi PadMap đang chạy, tay cầm bị "giữ riêng" (grab), nên game và Android không nhận trực tiếp. Nhờ vậy nút B không bị hiểu thành nút Back.

## Cơ chế
- **Cần trái**: joystick ảo, chạm giữ + kéo.
- **Nút hành động**: bấm = chạm xuống nút và bắt đầu vuốt; nhả = vuốt nốt + nhấc tay.
  Bấm nhả nhanh = vuốt nhanh, giữ lâu = vuốt chậm/giữ lực. `swipeTimeMs` = thời gian để vuốt hết quãng `swipeDist`.
- **RT**: giữ Dash. **Cần phải**: flick từ nút Dash theo hướng gạt (skill).
- **Tổ hợp**: giữ modifier (RB/LB/LT) trước rồi bấm nút. Bấm gần như cùng lúc (trong `graceMs`) vẫn được.

## Map mặc định (sửa trong phần JSON của app)
| | Pass | Through | Shoot |
|---|---|---|---|
| Chạm | A | X | B |
| Vuốt lên | RB+A | RB+X | RB+B |
| Vuốt xuống | LB+A | LB+X | LB+B |
| Vuốt trái | LT+A | LT+X | LT+B |
| Vuốt phải | Y | RB+Y | LB+Y |

## Nếu nút/trục không đúng
Bấm **Xem mã nút**, nhấn từng nút trên tay cầm để xem `code`, rồi sửa mục `buttons`/`axes` trong JSON.
Tọa độ `pos` tính theo tỉ lệ màn hình (0..1). Muốn đo thì bật Tùy chọn nhà phát triển → "Vị trí con trỏ", chạm vào nút trong game rồi lấy x/rộng, y/cao.
