# Khóa của PadMap

| Tệp | Là gì |
|---|---|
| `bi-mat.enc` | Gói khóa đã mã hóa: khóa ký app khách, khóa ký vé, khóa trang quản lý, muối băm. Mở bằng secret `PADMAP_KHOA` |
| `ve-cong-khai.txt` | Khóa công khai để app kiểm tra vé. Không phải bí mật |
| `may-chu.txt` | Địa chỉ máy chủ, quy trình đưa máy chủ lên tự ghi. Chưa có tệp này thì app chạy không cần máy chủ |
| `mo/` | Khóa đã mở, chỉ có trên máy build, không bao giờ đưa lên kho |

Mở gói (CI làm bằng `khoa/mo-khoa.sh`):

    openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -in khoa/bi-mat.enc -pass env:PADMAP_KHOA

**Mất `PADMAP_KHOA` là mất luôn khả năng cập nhật app cho khách** (Android chỉ nhận bản mới ký cùng một khóa). Chủ app giữ một bản ở nơi an toàn ngoài GitHub.
