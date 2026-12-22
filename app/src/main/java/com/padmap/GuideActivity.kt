package com.padmap

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Hướng dẫn sử dụng: mỗi mục có 1-2 câu ngắn, bấm "Xem chi tiết" để mở thêm. */
class GuideActivity : Activity() {

    private val sections = listOf(
        Triple("Bắt đầu nhanh (người mới đọc mục này trước)",
            "Làm theo thứ tự: 1) Kích hoạt → 2) Kết nối tay cầm → 3) Đặt nút lên game → 4) Bấm ▶ Chơi.",
            "1. Kích hoạt (làm 1 lần): màn chính → nút cam lớn → làm theo 4 bước (bật Tùy chọn nhà phát triển, bật Gỡ lỗi không dây, ghép nối bằng mã, kích hoạt).\n" +
            "2. Kết nối tay cầm với điện thoại bằng Bluetooth như bình thường. Vào \"Bấm thử tay cầm\" xem nút có sáng không.\n" +
            "3. Màn chính → chạm thẻ trò chơi (vd eFootball) → \"Chỉnh vị trí & thông số\" → mở game → bấm nút ✎ nổi → kéo từng chấm cam tới đúng nút trên game → Lưu.\n" +
            "4. Bấm ▶ Chơi trên thẻ trò chơi: PadMap bật map phím rồi mở game. Chơi bằng tay cầm."),
        Triple("1. Kích hoạt PadMap",
            "Android chỉ cho app chạm thay bạn khi được cấp quyền qua Gỡ lỗi không dây. Làm 1 lần, không cần máy tính hay root.",
            "• Bước 1: Cài đặt → Thông tin điện thoại → Thông tin phần mềm → chạm 7 lần \"Số hiệu bản tạo\".\n" +
            "• Bước 2: Tùy chọn nhà phát triển → bật \"Gỡ lỗi không dây\" → Cho phép. Cần bật Wi‑Fi (không cần có mạng).\n" +
            "• Bước 3: Bấm \"Bắt đầu ghép nối\" → chọn \"Ghép nối thiết bị bằng mã\" → kéo thanh thông báo, bấm \"Nhập mã\" ở thông báo PadMap, gõ 6 số.\n" +
            "• Bước 4: Bấm \"Kích hoạt ngay\".\n" +
            "• Sau khi khởi động lại máy: PadMap tự kích hoạt lại (10–60 giây). Không được thì bật Gỡ lỗi không dây rồi bấm Kích hoạt.\n" +
            "• Đừng tắt Gỡ lỗi không dây: trên một số máy tắt đi là PadMap dừng.\n" +
            "• Lỗi: màn chính → \"Chi tiết lỗi\" hoặc \"Mở Gỡ lỗi qua Wi‑Fi\"."),
        Triple("2. Màn chính",
            "Thẻ trạng thái ở trên cùng, các trò chơi ở giữa, công cụ ở dưới.",
            "• Thẻ trạng thái: chấm xanh = đang chạy, vàng = chờ tay cầm, xám = tắt. Có ghi tay cầm đã kết nối chưa.\n" +
            "• Nút cam lớn: kích hoạt (lần đầu) hoặc bật / tắt map phím.\n" +
            "• Thẻ trò chơi: chạm để vào cài đặt của trò đó; ▶ Chơi để bật map phím và mở game.\n" +
            "• + Tạo trò mới: chọn từ các game đã cài trong máy.\n" +
            "• Công cụ: Hướng dẫn kích hoạt, Bấm thử tay cầm, Hướng dẫn sử dụng (trang này)."),
        Triple("3. Đặt nút lên game (nút ✎ và màn chỉnh nổi)",
            "Mở game, bấm nút ✎ nổi, kéo các chấm cam tới đúng nút của game rồi bấm Lưu.",
            "• Nút ✎ luôn nổi trên game. Kéo đi đâu cũng được, thả ra nó dính mép và thu gọn. Kéo vào vòng ✕ ở dưới để ẩn; muốn hiện lại: trang trò chơi → Chỉnh vị trí & thông số.\n" +
            "• Chấm nhỏ trên ✎: xanh = đang chạy, vàng = chờ tay cầm, xám = tắt.\n" +
            "• Trong màn chỉnh: giữ chấm và kéo để đặt. Mũi tên quanh chấm là hướng vuốt.\n" +
            "• Chạm vào chấm: mở bảng chỉnh (gán nút, tổ hợp, thêm hướng vuốt, độ nhạy riêng, cỡ vòng, ↺ về mặc định). Giữ dòng tiêu đề ⠿ để kéo bảng; đang kéo chấm thì bảng tự mờ để không che.\n" +
            "• 2 ngón chụm / kéo ra trên chấm đang chọn: co giãn biên độ và cỡ vòng.\n" +
            "• Hai chấm đè nhau: PadMap hỏi bạn muốn kéo chấm nào.\n" +
            "• + Nút: thêm điểm chạm mới. Mặc định: về vị trí / thông số gốc hoặc như mới cài.\n" +
            "• Lưu để giữ thay đổi. Hủy hoặc phím Back: PadMap hỏi Lưu hay Bỏ.\n" +
            "• Bấm ? trên thanh trên cùng để xem lại hướng dẫn màn này."),
        Triple("4. Gán nút và tổ hợp (màn Bố trí nút)",
            "Trang trò chơi → Bố trí nút. Bấm vào một thao tác rồi bấm nút thật trên tay cầm để gán.",
            "• Tổ hợp: giữ nút phụ (RB, LB, LT…) rồi bấm nút chính, vd RB + A.\n" +
            "• Một thao tác gán được nhiều tổ hợp, hiện \"A hoặc LB\".\n" +
            "• Tổ hợp đang dùng chỗ khác: PadMap hỏi có chuyển sang không.\n" +
            "• Một chấm có thể có nhiều hướng (chạm, vuốt lên / xuống / trái / phải), mỗi hướng gán nút riêng.\n" +
            "• + Thêm thao tác: tạo nút chạm, vuốt theo hướng, vuốt từ A tới B, nhấn giữ — dùng cho game khác.\n" +
            "• Phần Cố định: các nút PadMap dùng sẵn (cần trái, cần phải, D‑pad đổi layout, LT / RT khi phạt góc)."),
        Triple("5. Layout theo D‑pad",
            "Mỗi hướng D‑pad là một bộ nút riêng. Trong game bấm D‑pad để đổi, vd ↑ Đá thường, → Phạt góc, ↓ Penalty.",
            "• Ở Bố trí nút: bảng 4 hướng giống D‑pad. Chạm ô để xem nút của layout đó.\n" +
            "• Ô \"+ Tạo\": tạo layout mới — Sao chép từ layout có sẵn hoặc Mới tinh (trống).\n" +
            "• Chạm lại ô đang chọn (hoặc giữ): Đổi tên, Đổi hướng D‑pad (nếu hướng đó có layout thì hai bên đổi chỗ), Sao chép sang hướng khác, Xóa.\n" +
            "• Bản sao là bản riêng: sửa layout này không đổi layout kia, trừ khi tích \"Áp dụng thay đổi cho cả…\".\n" +
            "• Cần trái, nút chạy, ngắm và điểm bút dùng chung cho mọi layout.\n" +
            "• Trong màn chỉnh nổi cũng có thanh layout và \"+ Layout\" để chỉnh nhanh khi đang chơi."),
        Triple("6. Độ nhạy",
            "Trang trò chơi → Độ nhạy chung (cho mọi nút). Từng nút có thể có độ nhạy riêng trong bảng chỉnh.",
            "• Mỗi thanh có ↺ để về mặc định.\n" +
            "• \"Dừng gọn khi buông\" (cần trái): càng cao cầu thủ dừng càng nhanh khi thả cần.\n" +
            "• Độ dài vuốt, thời gian vuốt: chỉnh cho đường chuyền / sút mạnh nhẹ.\n" +
            "• \"Về độ nhạy chung\": bỏ độ nhạy riêng của một nút."),
        Triple("7. ▶ Chơi và ảnh trò chơi",
            "Chọn app game trong trang trò chơi để ▶ Chơi mở thẳng game.",
            "• Game trên máy → Chọn game đã cài: lấy icon thật và cho phép mở thẳng.\n" +
            "• ▶ Chơi (thẻ ở màn chính hoặc trong trang trò): bật map phím rồi mở game.\n" +
            "• Chọn ảnh từ thư viện / Về ảnh mặc định: đổi ảnh thẻ trò chơi."),
        Triple("8. Đá AI tự động",
            "Trang trò chơi → Bắt đầu tự đá: PadMap mở game, tự bấm qua mọi màn giữa các trận và đá tới khi xong hết sự kiện. Không cần tay cầm.",
            "• PadMap tự: chọn sự kiện chưa có tích xanh (Continue / Enter), vuốt qua sự kiện đã xong, bấm To Match, Next (hết hiệp, hết trận), nhận thưởng (Tap to Close, OK, nút X), bỏ qua Replay. Đá xong trận thì Back ra ngoài xem sự kiện đã đủ chưa.\n" +
            "• Trong trận: bật chế độ máy tự đá có sẵn của game.\n" +
            "• Nút AI nổi (xanh = chạy, cam = tạm dừng, số = số trận): bấm để Tạm dừng / Tiếp tục / Dừng hẳn.\n" +
            "• Rời game, tắt màn hoặc khóa màn: tự tạm dừng và ẩn nút; vào lại game thì chạy tiếp.\n" +
            "• Máy có nhiều bản eFootball (nhiều acc, Thư mục bảo mật): bấm \"Bật thủ công\", tự vào bản muốn đá rồi bấm nút AI → Tiếp tục.\n" +
            "• Tùy chỉnh nâng cao: bật / tắt từng bước, giới hạn số trận, tự thêm bước (chọn việc → mở game tới đúng màn → \"📍 Khoanh vùng\" → kéo khung ôm sát thứ cần nhận ra).\n" +
            "• Giấu tay cầm khỏi game (thử nghiệm): dùng khi vừa cầm tay cầm vừa để máy đá."),
        Triple("9. Chia sẻ bộ phím, đổi máy",
            "Xuất bộ phím thành đoạn mã để gửi bạn bè, nhập mã để dùng bộ phím của người khác.",
            "• Trang trò chơi → Xuất bộ phím → gửi qua Zalo, Messenger…\n" +
            "• Nhập bộ phím: dán mã bắt đầu bằng PADMAP1: (thay bộ phím hiện tại).\n" +
            "• Tự canh theo màn hình: bật để vị trí nút tự quy đổi khi dùng trên máy khác cỡ (điện thoại ↔ tablet)."),
        Triple("10. Gặp lỗi",
            "Thử theo thứ tự: Bấm thử tay cầm → thẻ trạng thái → kích hoạt lại.",
            "• Tay cầm không nhận: Bấm thử tay cầm xem nút có sáng không; không sáng thì chuyển tay cầm sang chế độ Android / X‑input.\n" +
            "• Cần trái bị trôi: Bấm thử tay cầm → Chi tiết kỹ thuật → \"Gửi dữ liệu cần trái\" và gửi cho người hỗ trợ.\n" +
            "• Màn chỉnh bị kẹt: kéo thanh thông báo → \"Đóng màn chỉnh\".\n" +
            "• Không thấy nút ✎: trang trò chơi → Chỉnh vị trí & thông số để hiện lại.\n" +
            "• Đá AI đứng im: xem Nhật ký phần chạy nền (Bấm thử tay cầm → Chi tiết kỹ thuật), chụp lại gửi hỗ trợ."),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Hướng dẫn sử dụng"))
        body.addView(Ui.text(this, "Bấm \"Xem chi tiết\" ở từng mục để đọc từng bước.", 13f, Ui.MUTED))
        body.addView(Ui.button(this, "Xem lại hướng dẫn từ đầu", primary = true) {
            Coach.reset(this)
            android.widget.Toast.makeText(this, "Đã bật lại: mọi màn sẽ hiện hướng dẫn như lúc mới cài", android.widget.Toast.LENGTH_LONG).show()
            startActivity(android.content.Intent(this, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }, Ui.lp(top = Ui.dp(this, 12f)))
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
            val toggle: TextView = Ui.text(this, "Xem chi tiết ›", 14f, Ui.ACCENT_TEXT, true).apply {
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
