package com.padmap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast

/** Hướng dẫn sử dụng: danh sách mục ngắn, bấm mục nào thì mở chi tiết mục đó. */
class GuideActivity : Activity() {

    private class Part(val icon: Int, val title: String, val short: String, val detail: String)

    private val parts = listOfNotNull(
        Part(R.drawable.ic_intro, "Bắt đầu nhanh", "Kích hoạt, kết nối tay cầm, đặt nút, chơi",
            "1. Kích hoạt (làm 1 lần): ở Trang chủ bấm nút cam lớn, làm theo 4 bước.\n" +
            "2. Kết nối tay cầm bằng Bluetooth như bình thường. Vào Cài đặt › Bấm thử tay cầm xem nút có sáng không.\n" +
            "3. Đặt nút cho khớp máy bạn, làm một lần: vào game, bấm nút tay cầm nổi. eFootball bấm Chụp bố cục, game khác bấm Đặt nút nhanh rồi chạm lần lượt vào từng nút của game.\n" +
            "4. Bấm nút tròn trên thẻ trò chơi: PadMap bật map phím rồi mở game."),
        Part(R.drawable.ic_bolt, "Kích hoạt", "Cấp quyền một lần, không cần máy tính hay root",
            "• Bước 1: Thông tin điện thoại › Thông tin phần mềm › chạm 7 lần \"Số hiệu bản tạo\".\n" +
            "• Bước 2: Tùy chọn nhà phát triển › bật \"Gỡ lỗi không dây\" › Cho phép. Cần bật Wi‑Fi, có mạng hay không đều được.\n" +
            "• Bước 3: Bấm \"Bắt đầu ghép nối\" › \"Ghép nối thiết bị bằng mã\" › kéo thanh thông báo, bấm \"Nhập mã\" ở thông báo PadMap, gõ 6 số.\n" +
            "• Bước 4: Bấm \"Kích hoạt ngay\".\n\n" +
            "Sau khi khởi động lại máy, PadMap tự kích hoạt lại trong 10 đến 60 giây. Không được thì bật Gỡ lỗi không dây rồi bấm Kích hoạt.\n" +
            "Trên một số máy, tắt Gỡ lỗi không dây là PadMap dừng theo."),
        Part(R.drawable.ic_home, "Trang chủ", "Nhìn màu là biết PadMap đang ở trạng thái nào",
            "• Màu đêm: chưa kích hoạt. Màu bình minh: sẵn sàng. Màu cam rực: đang chạy.\n" +
            "• Tay cầm buồn: chưa kết nối tay cầm thật. Đẩy cần analog thì mắt nó nhìn theo.\n" +
            "• Nút cam lớn: kích hoạt (lần đầu), hoặc bật và tắt map phím.\n" +
            "• Thẻ trò chơi: nút tròn để chơi luôn, chạm vào thẻ để thiết lập.\n" +
            "• Lỗi kích hoạt: bấm \"Chi tiết lỗi\" hoặc \"Mở Gỡ lỗi không dây\" hiện ngay trên đó."),
        Part(R.drawable.ic_move, "Đặt nút lên game", "Kéo các chấm tới đúng nút trên màn game",
            "• Đặt nút nhanh (game khác eFootball): vào trận, bấm nút tay cầm nổi › Đặt nút nhanh. PadMap hỏi nút nào thì chạm đúng nút đó của game, giữ rồi rê để canh cho trúng giữa.\n" +
            "• Nút tay cầm nổi trên game: chạm để mở menu Hiện tên nút, Bảng phím, Sửa vị trí nút, Chụp bố cục, Đá AI, Bật hoặc tắt map phím.\n" +
            "• Kéo nút nổi đi đâu cũng được, thả ra nó dính mép. Kéo vào vòng ✕ ở dưới để ẩn. Hiện lại: trang trò chơi › Đặt nút.\n" +
            "• Trong màn chỉnh: giữ chấm và kéo để đặt. Mũi tên quanh chấm là hướng vuốt.\n" +
            "• Chạm vào chấm để mở bảng chỉnh: gán nút, tổ hợp, hướng vuốt, độ nhạy riêng, cỡ vòng. Giữ dòng tiêu đề để kéo bảng đi chỗ khác.\n" +
            "• 2 ngón chụm hoặc kéo ra trên chấm đang chọn: co giãn biên độ.\n" +
            "• Hai chấm đè nhau: PadMap hỏi bạn muốn chọn chấm nào.\n" +
            "• Kéo chấm thì có kính lúp phóng to đúng chỗ đang đặt. Bấm mũi tên cong để hoàn tác.\n" +
            "• Dùng tay cầm: bấm nút nào là nhảy tới chấm của nút đó, D‑pad nhích từng chút.\n" +
            "• + Nút: thêm nút bấm, nút chiêu hoặc vùng xoay camera.\n" +
            "• Bấm Hủy hoặc phím Back: PadMap hỏi lưu hay bỏ thay đổi."),
        Part(R.drawable.ic_keys, "Gán nút và tổ hợp", "Bấm nút thật trên tay cầm để gán",
            "• Vào trang trò chơi › Gán nút, bấm vào một thao tác rồi bấm nút trên tay cầm.\n" +
            "• Tổ hợp: giữ nút phụ (RB, LB, LT…) rồi bấm nút chính, ví dụ RB + A.\n" +
            "• Một thao tác gán được nhiều tổ hợp. Tổ hợp đang dùng chỗ khác thì PadMap hỏi có chuyển sang không.\n" +
            "• Một chấm có thể có nhiều hướng (chạm, vuốt lên, xuống, trái, phải), mỗi hướng gán nút riêng.\n" +
            "• Phần Cố định: các nút PadMap dùng sẵn."),
        Part(R.drawable.ic_macro, "Kiểu bấm và macro", "Liên tục, bấm để giữ, nhiều lần, lần lượt, cả chuỗi nút",
            "Vào Gán nút, bấm một thao tác rồi chọn Kiểu bấm:\n" +
            "• Liên tục: giữ nút thì chạm lặp lại 3 đến 20 lần mỗi giây.\n" +
            "• Bấm để giữ: bấm một lần là giữ, bấm lần nữa mới nhả. Hợp để ngắm, ngồi, chạy.\n" +
            "• Nhiều lần: bấm một lần mà chạm 2 đến 5 lần.\n" +
            "• Lần lượt: mỗi lần bấm chạm sang chỗ kế tiếp, ví dụ đổi súng 1, 2, 3.\n" +
            "• Vẽ đường vuốt: trong màn chỉnh, chạm chấm › Thêm hướng › Vẽ đường vuốt, rồi vẽ bằng ngón tay. PadMap vuốt lại đúng hình, đúng nhịp.\n\n" +
            "Macro: Gán nút › Thêm thao tác › Macro. Bấm Ghi, bấm tay cầm đúng như lúc chơi, rồi chọn nút kích hoạt. Chạy một lần, lặp khi giữ, hoặc bấm để chạy và dừng. Chạm từng bước để chỉnh thời gian giữ và nghỉ.\n" +
            "Vài game cấm bấm tự động khi đấu xếp hạng, bạn tự cân nhắc."),
        Part(R.drawable.ic_card, "Tên nút và bảng phím", "Xem nút nào làm gì, ngay trong game",
            "• Bấm nút tay cầm nổi › Hiện tên nút: ký hiệu nút hiện cạnh từng nút của game. Chỉnh độ đậm ở trang trò chơi › Hiển thị khi chơi.\n" +
            "• Trang trò chơi › Bảng phím: bấm nút thật (hoặc chạm nút trên hình) là thấy nó làm gì, còn trống thì gán luôn. Có nút Gửi ảnh để gửi bạn bè.\n" +
            "• Trong game: nút tay cầm nổi › Bảng phím để xem nhanh.\n" +
            "• Đổi layout thì tên layout hiện một nhịp ở đầu màn hình, có thể bật thêm rung.\n" +
            "• Ký hiệu tự theo tay cầm: A B X Y, ✕ ○ □ △ hoặc kiểu Nintendo. Đổi ở Bấm thử tay cầm › Ký hiệu nút."),
        Part(R.drawable.ic_tile, "Bật nhanh", "Không cần mở app",
            "• Cài đặt › Ô bật nhanh: thêm nút PadMap vào thanh cài đặt nhanh của máy, chạm để bật hoặc tắt map.\n" +
            "• Giữ thẻ trò chơi › Đưa ra màn hình chính: một chạm là bật map và vào thẳng game đó.\n" +
            "• Trang trò chơi › Tự bật khi mở game: vào game là chạy, thoát thì tắt."),
        Part(R.drawable.ic_layout, "Layout theo D‑pad", "Mỗi hướng D‑pad là một bộ nút riêng",
            "• Trong game bấm D‑pad để đổi, ví dụ ↑ Đá thường, → Phạt góc, ↓ Penalty.\n" +
            "• Ở màn Gán nút: chạm ô để xem nút của layout đó. Ô \"+ Tạo\" để tạo mới, sao chép hoặc để trống.\n" +
            "• Chạm lại ô đang chọn: đổi tên, đổi hướng, sao chép, xóa.\n" +
            "• Bản sao là bản riêng: sửa layout này không đổi layout kia, trừ khi bạn chọn áp dụng cho cả hai."),
        Part(R.drawable.ic_tune, "Độ nhạy", "Chỉnh chung cho mọi nút hoặc riêng từng nút",
            "• Vùng chết: tăng nếu cần tự trôi. Cần trái và cần phải chỉnh riêng.\n" +
            "• Độ sâu cò: bóp tới mức nào thì tính là bấm.\n" +
            "• Dừng gọn khi buông: càng cao cầu thủ dừng càng nhanh khi thả cần.\n" +
            "• Độ dài vuốt và thời gian vuốt: chỉnh cho đường chuyền, cú sút mạnh hay nhẹ.\n" +
            "• Nút nào có độ nhạy riêng thì không theo thanh chung. Bấm \"Về độ nhạy chung\" để bỏ."),
        Part(R.drawable.ic_pad, "FC Mobile", "Bộ phím dựng sẵn, đặt nút một lần là chơi",
            "• Máy cài FC Mobile thì trò tự hiện trong danh sách. Chưa thấy thì bấm Thêm › FC Mobile.\n" +
            "• A chuyền, X chuyền bổng, Y chọc khe, B sút, RT giữ để chạy, LB đổi người. Lúc thủ: B xoạc, Y gọi hậu vệ thứ hai.\n" +
            "• Kiểu sút: RB + B cứa lòng, LB + B lốp, LT + B uy lực, LT + X giả sút.\n" +
            "• Kỹ thuật: gạt cần phải theo hướng, hoặc bấm R3. Đang chạy vẫn gạt được.\n" +
            "• Đủ mọi tổ hợp: trang trò chơi › Bảng phím.\n" +
            "• Nhà phát hành cấm phần mềm thứ ba và có khóa nick, nên thử ở tài khoản phụ trước."),
        Part(R.drawable.ic_mouse, "Chuột ảo và game khác", "Bắn súng, MOBA, nhập vai",
            "• Thêm game: tab Trò chơi › Thêm, chọn game trên máy rồi chọn bố cục mẫu.\n" +
            "• Chuột ảo: bấm Select để hiện con trỏ, cần phải để di, A hoặc RT để bấm (giữ để kéo), B để tắt.\n" +
            "• Nút chiêu: giữ nút rồi gạt cần phải để chọn hướng, nhả nút là tung.\n" +
            "• Vùng xoay camera: gạt cần phải để xoay góc nhìn. Chỉnh tốc độ trong bảng của vùng đó."),
        Part(R.drawable.ic_ball, "Đá AI", "Máy tự đá hết sự kiện, không cần tay cầm",
            "• Bấm Bật ở thẻ Đá AI: PadMap mở game, chọn sự kiện chưa xong, tự bấm qua mọi màn giữa các trận, nhận thưởng, rồi đá tiếp tới khi hết.\n" +
            "• Trong trận dùng chế độ máy tự đá có sẵn của game.\n" +
            "• Nút AI nổi: bấm để Tạm dừng, Tiếp tục, Dừng hẳn. Số trên nút là số trận.\n" +
            "• Rời game hoặc tắt màn thì tự tạm dừng, vào lại game thì chạy tiếp.\n" +
            "• Game xoay mãi quá 20 giây: PadMap tự tắt Wi-Fi rồi bật lại. Không thích thì tắt ở Tùy chọn Đá AI.\n" +
            "• Sự kiện phải chọn đội: PadMap chọn bừa một đội. Sự kiện không đá tiếp được thì bỏ qua, sang sự kiện sau.\n" +
            "• Máy có nhiều tài khoản: trang trò chơi › Tùy chọn Đá AI › Bật thủ công.\n" +
            "• Các bước tự bấm: bật, tắt từng bước, giới hạn số trận, tự thêm bước bằng cách khoanh hình trên màn game."),
        Part(R.drawable.ic_share, "Chia sẻ và đổi máy", "Gửi bộ phím cho bạn bè, sao lưu tất cả",
            "• Một trò: trang trò chơi › Chia sẻ bộ phím › gửi mã qua Zalo, Messenger. Người nhận dán mã ở mục Nhập bộ phím.\n" +
            "• Tất cả: Cài đặt › Sao lưu và khôi phục, lưu ra 1 file rồi mở ở máy mới.\n" +
            "• Tự canh theo màn hình: vị trí nút tự đổi khi dùng trên máy khác cỡ."),
        if (Cloud.on) Part(R.drawable.ic_user, "Tài khoản và đổi máy", "Dùng thử, mở khóa, chuyển sang máy khác",
            "• Dùng thử tính từ lần chơi đầu tiên, đủ mọi tính năng, không cần đăng nhập.\n" +
            "• Mở khóa: Cài đặt › Mua PadMap. Đăng nhập bằng email, lưu ảnh QR, chuyển khoản đúng nội dung. Tiền về là mở khóa.\n" +
            "• Đổi điện thoại: cài PadMap ở máy mới, đăng nhập cùng email, bấm Bắt đầu rồi chọn Chuyển và chơi.\n" +
            "• Mỗi lúc chỉ chơi trên một máy. Số lượt chuyển máy trong 30 ngày xem ở Cài đặt › Tài khoản. Hai máy chung Wi‑Fi thì chuyển qua lại không tính lượt.\n" +
            "• Đăng xuất rồi đăng nhập lại trên cùng một máy không mất lượt.\n" +
            "• Mất mạng vài ngày vẫn chơi được bản đã mua.") else null,
        Part(R.drawable.ic_tool, "Gặp lỗi", "Thử theo thứ tự từ trên xuống",
            "• Tay cầm không nhận: Bấm thử tay cầm xem nút có sáng không. Không sáng thì chuyển sang chế độ Android hoặc X‑input.\n" +
            "• Nút sáng sai chỗ: ở màn Bấm thử, bấm \"Nút sáng sai chỗ?\", chạm nút đó trên hình rồi bấm nút thật. PadMap nhớ cho riêng tay cầm này.\n" +
            "• Không thấy nút nổi trong game: trang trò chơi › Đặt nút để hiện lại.\n" +
            "• Màn chỉnh bị kẹt: kéo thanh thông báo, bấm \"Đóng màn chỉnh\".\n" +
            "• Cần trái bị trôi: Bấm thử tay cầm › Gửi dữ liệu cần trái.\n" +
            "• Đá AI đứng im: Bấm thử tay cầm › Nhật ký phần chạy nền, chụp lại rồi gửi cho PadMap.\n" +
            (if (Cloud.on) "• Còn vướng: Cài đặt › Nhắn cho PadMap. Gửi được cả ảnh, câu trả lời hiện ngay ở đó." else "• Còn vướng: Cài đặt › Hỗ trợ và góp ý. Câu trả lời hiện ngay trong PadMap.")),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val card = Ui.card(this)
        parts.forEachIndexed { i, p -> card.addView(item(p, i < parts.size - 1)) }
        body.addView(card, Ui.lp(top = Ui.dp(this, 4f)))
        body.addView(Ui.button(this, "Bật lại hướng dẫn từng bước") {
            Coach.reset(this)
            Toast.makeText(this, "Đã bật lại: mỗi màn sẽ hiện hướng dẫn như lúc mới cài", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }, Ui.lp(h = Ui.dp(this, 52f), top = Ui.dp(this, 16f)))
        Ui.screen(this, "Hướng dẫn sử dụng", body)
    }

    private fun item(p: Part, divider: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val more = Ui.text(context, p.detail, 14.5f, Ui.MUTED).apply {
            visibility = View.GONE; setLineSpacing(0f, 1.24f); setPadding(Ui.dp(context, 57f), 0, Ui.dp(context, 20f), Ui.dp(context, 18f))
        }
        lateinit var chev: ImageView
        val row = Ui.row(context, p.icon, p.title, p.short, divider = false) {
            val open = more.visibility != View.VISIBLE
            more.visibility = if (open) View.VISIBLE else View.GONE
            chev.animate().rotation(if (open) 90f else 0f).setDuration(160).start()
        }
        chev = row.getChildAt(row.childCount - 1) as ImageView
        addView(row); addView(more)
        if (divider) background = Ui.hair(context, 57f)
        gravity = Gravity.TOP
    }
}
