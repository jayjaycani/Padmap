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
- Màn chỉnh nổi – bảng tùy chỉnh che chấm khi kéo (video 1000044689): kéo chấm từ phải sang trái thì chui xuống dưới bảng tùy chỉnh (bảng nằm bên trái) → không kéo tiếp được. Có lúc bảng tự nhảy sang phải, phải đóng mở lại; có lúc giật lag. Sửa: khi đang kéo chấm thì bảng mờ hẳn và cho chạm xuyên qua (hoặc ẩn tạm), thả tay thì hiện lại; bảng luôn mở ở phía đối diện với chấm đang chọn và tự đổi phía khi chấm kéo sang cùng phía; cho kéo bảng bằng thanh tiêu đề. Kiểm tra lag khi kéo (cập nhật vị trí ít hơn / không dựng lại bảng mỗi lần di chuyển). Người dùng xác nhận bên trái cũng bị y hệt (bảng bên phải, kéo chấm sang/xuống chỗ bảng là kẹt) → cách sửa áp dụng mọi phía.
- Quản lý layout ở màn "Bố trí nút" (trong app, ảnh 1000044685/87): hiện chỉ có chip ↑ Đá thường / → Phạt góc / ↓ Penalty để lọc. Cần đủ như màn chỉnh nổi: hiện cả 4 hướng D‑pad (↑ ← → ↓), hướng trống là "+ Tạo layout" (Sao chép từ layout nào / Mới tinh); bấm giữ hoặc ⋯ trên chip: Đổi tên, Đổi hướng D‑pad (vd ↑ chuyển sang →, nếu hướng đó đã có thì đổi chỗ), Sao chép sang hướng khác, Xóa. Khi sửa tổ hợp một thao tác cũng có "Áp dụng cho cả layout…" như màn nổi. Màn nổi trong game vẫn giữ các chức năng này (để thêm nút / chỉnh biên độ nhanh khi đang chơi).
- Nút ✎ nổi (video 1000044683): ở màn dọc (trong PadMap) thì hiện, sang game màn ngang thì lúc có lúc mất. Nghi: vị trí lưu theo toạ độ màn dọc + thu vào mép (tuck nửa ngoài màn) → sang ngang bị đẩy ra hẳn ngoài màn / sau tai thỏ. Sửa: lưu vị trí theo tỉ lệ + cạnh (trái/phải), khi xoay màn đặt lại cho nằm trong màn; tuck không bao giờ quá nửa nút; khi màn chỉnh đóng thì hiện lại ✎ chắc chắn.
- Nút Lưu bị mất (video 1000044684): sau "Mặc định → Toàn bộ như mới cài" (bớt Layout 4) hoặc đổi layout, thanh trên cùng hẹp lại theo hàng chip layout → nút Lưu bên phải bị cắt mất. Sửa: thanh trên tự rộng theo hàng nút (+Nút, Mặc định, Hủy, Lưu) – không phụ thuộc hàng chip; hàng chip dài thì cuộn ngang.
- HƯỚNG DẪN cho người mới tinh (người dùng thấy hiện tại quá sơ sài):
  (1) Hướng dẫn từng bước ngay trên từng màn (kiểu "coach mark"): nền tối mờ, khoét sáng đúng nút/vùng đang nói, ô chú thích ngắn + mũi tên; nút "Tiếp" (sang bước sau), "Bỏ qua" (bỏ hướng dẫn của màn này), "Bỏ qua tất cả" (tắt hướng dẫn ở MỌI màn còn lại), có số bước (2/7). Tự hiện lần đầu vào mỗi màn; mỗi màn có nút "?" để xem lại màn đó. Trong trang Hướng dẫn sử dụng có nút "Xem lại hướng dẫn từ đầu": đặt lại như mới cài (mọi màn sẽ hiện hướng dẫn lại, kể cả đã Bỏ qua tất cả).
  Các màn: màn chính (kích hoạt, thẻ trạng thái, thẻ game, ▶ Chơi, công cụ), Kích hoạt (từng bước gỡ lỗi Wi‑Fi), trang trò (chỉnh vị trí, độ nhạy chung, chọn app game, ảnh, chia sẻ, Đá AI), màn chỉnh bố cục nổi (nút ✎, kéo chấm, bấm chấm → gán nút/tổ hợp/đa hướng, chụm 2 ngón đổi cỡ, bảng layout + D‑pad + sao chép + áp dụng cho layout khác, độ nhạy & ↺, Lưu/Back), Phím đã gán (lọc layout, cố định, thêm thao tác), Đá AI (Bắt đầu, Bật thủ công, nút AI nổi, Tùy chỉnh nâng cao, Khoanh vùng), Bấm thử tay cầm.
  (2) Trang Hướng dẫn sử dụng viết lại chi tiết từng bước cho người mới (có thể kèm ảnh minh họa), từ cài đặt → kích hoạt → đặt nút → chơi → đá AI → xử lý lỗi.

## Gợi ý chờ người dùng duyệt
- Quy tắc sau trận cho eFootball: cần video màn hết trận → về màn sự kiện.
- Cần trái / nút chạy / ngắm / điểm bút đang dùng chung mọi layout. Nếu cần khác nhau theo layout thì tách riêng.

## Chờ người dùng test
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
