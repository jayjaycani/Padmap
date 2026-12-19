package com.padmap

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Hướng dẫn sử dụng: mỗi mục có 1-2 câu ngắn, bấm "Xem chi tiết" để mở thêm. */
class GuideActivity : Activity() {

    private val sections = listOf(
        Triple("1. Kích hoạt PadMap",
            "Làm 1 lần: Cài đặt → Tùy chọn nhà phát triển → bật Gỡ lỗi qua Wi‑Fi → ghép bằng mã. Sau đó mỗi lần mở máy PadMap tự kích hoạt.",
            "• Vào màn \"Kích hoạt\", làm theo từng bước, mã ghép nối nhập ngay trên thông báo.\n" +
            "• Khởi động lại máy: PadMap tự bật lại, có thể mất 10–60 giây.\n" +
            "• Không tắt Gỡ lỗi qua Wi‑Fi: trên một số máy tắt đi là PadMap dừng.\n" +
            "• Báo lỗi: ở màn chính bấm \"Chi tiết lỗi\" hoặc \"Mở Gỡ lỗi qua Wi‑Fi\"."),
        Triple("2. Đặt nút lên màn game (nút ✎)",
            "Vào game, bấm nút ✎ nổi để mở màn chỉnh. Kéo từng chấm tới đúng nút trên game rồi bấm Lưu.",
            "• Kéo nút ✎ đi đâu cũng được, thả ra nó tự dính mép và thu gọn.\n" +
            "• Muốn ẩn ✎: kéo vào vòng ✕ ở dưới màn hình.\n" +
            "• Chấm xanh/vàng/xám trên ✎ = đang chạy / chờ tay cầm / tắt.\n" +
            "• Dùng 2 ngón kéo to/nhỏ một chấm để đổi cỡ vòng tròn.\n" +
            "• Thoát bằng phím Back sẽ hỏi Lưu hay Bỏ thay đổi."),
        Triple("3. Gán nút và tổ hợp",
            "Bấm vào một chấm → chọn nút tay cầm. Có thể gán tổ hợp như LB+A.",
            "• Một nút tay cầm có thể dùng cho nhiều hướng (kiểu nút đa hướng).\n" +
            "• \"Bỏ tổ hợp\" để xóa tổ hợp.\n" +
            "• Trang \"Phím đã gán\" liệt kê tất cả, kể cả nút cố định (cần trái, cần phải, RT phạt góc)."),
        Triple("4. Layout và D‑pad",
            "Mỗi hướng D‑pad là một layout riêng (vd ↑ Mặc định, → Ba lô). Bấm D‑pad trong game để đổi layout.",
            "• Tạo layout: chọn hướng trống → \"Sao chép\" một layout có sẵn hoặc \"Mới tinh\".\n" +
            "• Mỗi layout có vị trí và tổ hợp riêng. Cần trái, nút chạy, ngắm và điểm bút dùng chung.\n" +
            "• Đổi tên layout trong bảng layout.\n" +
            "• Khi chỉnh một nút, mục \"Áp dụng thay đổi cho cả\" cho phép sửa luôn nút đó ở các layout khác. \"(đang khác)\" nghĩa là layout đó đang để khác."),
        Triple("5. Độ nhạy",
            "Mở bảng thông số trong màn chỉnh để chỉnh độ nhạy cần trái, tốc độ và các thông số khác.",
            "• Mỗi thanh có nút ↺ để về mặc định.\n" +
            "• \"Dừng gọn khi buông\": càng cao càng nhạy với việc thả cần, cầu thủ dừng nhanh hơn.\n" +
            "• Mỗi nút có thể có độ nhạy riêng, bấm \"Về độ nhạy chung\" để bỏ."),
        Triple("6. ▶ Chơi",
            "Bấm ▶ Chơi trên thẻ game để PadMap bật map phím rồi mở game luôn.",
            "• Chọn app game trong trang của trò để nút ▶ mở đúng game.\n" +
            "• Đổi ảnh trò bằng \"Chọn ảnh từ thư viện\", về lại bằng \"Về ảnh mặc định\"."),
        Triple("7. Đá AI",
            "Trong trang của trò bấm \"Bắt đầu tự đá\": PadMap mở game, tự bấm qua mọi màn giữa các trận và đá tới khi xong hết sự kiện. Không cần tay cầm.",
            "• eFootball có sẵn: sự kiện có tích xanh thì vuốt sang sự kiện sau, Continue, To Match, Next (cả hết hiệp, hết trận), nhận thưởng (Tap to Close, OK), bỏ qua Replay. Đá xong trận thì Back ra ngoài xem sự kiện đã đủ chưa.\n" +
            "• Nút AI nổi trong game: bấm để Tạm dừng / Tiếp tục hoặc Dừng hẳn. Rời game thì tự tạm dừng và ẩn đi, vào lại thì chạy tiếp.\n" +
            "• Máy có nhiều bản eFootball (nhiều acc): bấm \"Bật thủ công\", tự vào bản muốn đá rồi bấm nút AI → Tiếp tục.\n" +
            "• Muốn chỉ đá vài trận: Tùy chỉnh nâng cao → Giới hạn số trận.\n" +
            "• Tùy chỉnh nâng cao: bật/tắt từng bước, tự thêm bước bằng cách khoanh vùng trên màn game.\n" +
            "• Giấu tay cầm khỏi game (thử nghiệm): dùng khi vừa cầm tay cầm vừa để máy đá."),
        Triple("8. Chia sẻ bộ phím",
            "Xuất bộ phím thành đoạn mã để gửi bạn bè, nhập mã để dùng bộ phím của người khác.",
            "• Màn hình khác cỡ vẫn dùng được nhờ tự căn vị trí theo kiểu màn hình."),
        Triple("9. Gặp lỗi",
            "Thử theo thứ tự: Bấm thử tay cầm → kiểm tra thẻ trạng thái → kích hoạt lại.",
            "• Tay cầm không nhận: vào \"Bấm thử tay cầm\" xem nút có sáng không.\n" +
            "• Cần trái bị trôi: \"Bấm thử tay cầm\" → \"Chi tiết kỹ thuật\" → \"Gửi dữ liệu cần trái\" rồi gửi cho người hỗ trợ.\n" +
            "• Màn chỉnh bị kẹt: kéo thanh thông báo → \"Đóng màn chỉnh\"."),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Hướng dẫn sử dụng"))
        for ((title, short, detail) in sections) {
            val card = Ui.card(this)
            val p = Ui.dp(this, 14f)
            card.setPadding(p, p, p, p)
            card.addView(Ui.text(this, title, 16f, Ui.TEXT, true))
            card.addView(Ui.text(this, short, 14f, Ui.TEXT).apply { setPadding(0, Ui.dp(this@GuideActivity, 6f), 0, 0) })
            val more = Ui.text(this, detail, 14f, Ui.MUTED).apply {
                visibility = android.view.View.GONE
                setPadding(0, Ui.dp(this@GuideActivity, 8f), 0, 0); setLineSpacing(0f, 1.15f)
            }
            val toggle: TextView = Ui.text(this, "Xem chi tiết ›", 14f, Ui.ACCENT, true).apply {
                setPadding(0, Ui.dp(this@GuideActivity, 8f), 0, 0)
            }
            toggle.setOnClickListener {
                val open = more.visibility != android.view.View.VISIBLE
                more.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
                toggle.text = if (open) "Thu gọn ‹" else "Xem chi tiết ›"
            }
            card.addView(more); card.addView(toggle)
            body.addView(card, Ui.lp(top = Ui.dp(this, 12f)))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
    }
}
