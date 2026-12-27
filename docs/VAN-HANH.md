# Tự vận hành PadMap không cần AI

Mọi thứ nằm ở tài khoản của chủ app, không nằm ở Claude:

| Thứ | Ở đâu | Mất thì sao |
|---|---|---|
| Mã nguồn, bản dựng, phát hành | GitHub `jayjaycani/Padmap` | Còn bản sao trên máy ai đã tải về |
| Máy chủ, dữ liệu khách, đơn hàng | Cloudflare (Workers + D1) | Mất khách đã mua: sao lưu D1 định kỳ |
| Mail hỗ trợ, mã đăng nhập | Gmail padmap.hotro@gmail.com | Khách không đăng nhập được |
| Khóa ký app khách | Tệp KHOA-PADMAP + secret `PADMAP_KHOA` | **Không cập nhật app cho khách được nữa** |

## Việc phải làm một lần
1. Bật xác minh 2 bước cho Gmail padmap.hotro, GitHub, Cloudflare.
2. Cất tệp KHOA-PADMAP ở 2 nơi ngoài GitHub (USB và Google Drive riêng). Không gửi qua chat.
3. Chuyển kho GitHub sang riêng tư trước khi bán: Settings › General › Danger Zone › Change visibility.

## Việc hằng ngày, chỉ cần điện thoại
- **Xác nhận tiền, tặng ngày, tạo mã cho shop, đổi giá, đổi số ngày thử, đổi số trận Đá AI miễn phí, gửi thông báo:** trang quản lý `<địa chỉ máy chủ>/quan-ly/`.
- **Phát hành bản mới cho khách:** cài PadMap Test, thử thấy ổn, rồi trang quản lý › Thêm › Phát hành (cho tất cả hoặc 10% trước).
- **Trả lời khách:** đọc mail ở padmap.hotro, trả lời trong trang quản lý (mục tin nhắn).

## Khi cần đến GitHub (trên máy tính hoặc trình duyệt)
- **Đưa máy chủ lên lại / sau khi sửa máy chủ:** Actions › `server.yml` › Run workflow.
- **Quên mã vào trang quản lý:** Actions › `server.yml` › Run workflow, chọn `co` ở ô đặt lại mã. Trang quản lý nhận lại Khóa 2.
- **Dựng lại app:** Actions › `build.yml` › Run workflow. Đẩy lên `main` chỉ ra PadMap Test, khách không nhận gì cho tới khi bấm Phát hành.
- **Sao lưu dữ liệu khách:** cài `wrangler` (`npm i -g wrangler`), đăng nhập Cloudflare (`wrangler login`), rồi trong thư mục `server`: `wrangler d1 export padmap --remote --output sao-luu.sql`. Làm mỗi tháng một lần, cất tệp như tệp khóa.

## Đổi sang AI khác hoặc tài khoản Claude khác
1. Ở tài khoản mới, nối GitHub `jayjaycani` (Claude: Cài đặt › Kết nối › GitHub).
2. Mở kho, bảo AI đọc `ROADMAP.md` (lộ trình, cách làm việc, mọi bản đã làm) và `docs/` trước khi sửa.
3. Quy tắc giữ nguyên: đẩy `main` chỉ ra PadMap Test; khách chỉ nhận khi chủ app bấm Phát hành.

Không cần Claude để bán: trang quản lý, Cloudflare và GitHub chạy độc lập. Chỉ khi muốn sửa app mới cần một AI hoặc lập trình viên.
