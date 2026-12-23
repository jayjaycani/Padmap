package com.padmap

import android.app.Activity
import android.widget.LinearLayout

/**
 * Điều khoản: 3 ý ngắn, mỗi ý một ô tích (khi cần đồng ý, vd trước khi mua),
 * kèm bản đầy đủ. Ghi chung "các game", không nêu tên game cụ thể.
 */
object Terms {
    private val points = listOf(
        "PadMap chỉ dùng cho điện thoại và máy tính bảng Android.",
        "Các game có thể cập nhật, chặn tay cầm hoặc tính năng tự động, và có thể khóa tài khoản khi phát hiện app bên thứ ba. Bạn tự chịu trách nhiệm với tài khoản game của mình.",
        "Các trường hợp ở ý 2 không được hoàn tiền.",
    )

    private const val FULL = "ĐIỀU KHOẢN SỬ DỤNG PADMAP\n\n" +
        "1. PadMap là gì\nPadMap chuyển nút tay cầm thành thao tác chạm trên màn hình, và có tính năng tự bấm theo hình. PadMap không sửa file game, không can thiệp máy chủ game, không đọc hay thay đổi dữ liệu tài khoản game.\n\n" +
        "2. Thiết bị\nChỉ dùng cho Android. Một số máy cần bật Gỡ lỗi không dây để kích hoạt; PadMap hướng dẫn từng bước trong app.\n\n" +
        "3. Rủi ro tài khoản game\nMỗi game có điều khoản riêng. Nhiều game cấm phần mềm bên thứ ba hoặc tự động chơi. Game có thể cập nhật bất cứ lúc nào để chặn tay cầm, chặn tính năng tự động hoặc khóa tài khoản. Bạn tự quyết định và tự chịu trách nhiệm khi dùng PadMap với tài khoản của mình.\n\n" +
        "4. Dùng thử, mua và đổi máy\nDùng thử tính theo máy, gỡ ra cài lại không được tính lại từ đầu. Bản quyền gắn với email. Mỗi tài khoản chơi trên một máy tại một thời điểm; chuyển sang máy khác có giới hạn số lần trong 30 ngày, xem ở mục Tài khoản. Không cho mượn, bán lại hay chia sẻ tài khoản.\n\n" +
        "5. Hoàn tiền\nNếu PadMap lỗi do chính app (không kích hoạt được, không nhận tay cầm, chạy sai) trong 7 ngày đầu kể từ khi mua và chưa sửa được, bạn được hoàn tiền. " +
        "Không hoàn tiền với: tài khoản game bị khóa, game cập nhật làm tính năng không còn dùng được, máy không phải Android.\n\n" +
        "6. Dữ liệu PadMap lưu\nMã máy đã băm một chiều (để tính dùng thử), đời máy, bản Android, email khi bạn đăng nhập, đơn hàng và tin nhắn bạn gửi. Bộ phím, macro và ảnh màn hình chỉ nằm trên máy bạn. Không bán dữ liệu, không gắn quảng cáo theo dõi. Muốn xóa thì nhắn trong app.\n\n" +
        "7. Hỗ trợ\nNhắn ngay trong app: Cài đặt, mục Trợ giúp.\n\n" +
        "8. Thay đổi\nĐiều khoản có thể được cập nhật; bản mới hiện trong app."

    /** needAgree = true: phải tích đủ 3 ý mới bấm được Đồng ý. */
    fun show(a: Activity, needAgree: Boolean, onAgree: () -> Unit = {}) {
        val side = Ui.dp(a, if (needAgree) 18f else 22f)
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(side, 0, side, 0) }
        val cbs = if (needAgree) points.map { Ui.check(a, it) } else emptyList()
        if (needAgree) cbs.forEach { box.addView(it) }
        else points.forEachIndexed { i, t ->
            box.addView(LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, Ui.dp(a, 8f), 0, Ui.dp(a, 8f))
                addView(Ui.text(a, "${i + 1}", 15f, Ui.ACCENT_TEXT, true), LinearLayout.LayoutParams(Ui.dp(a, 24f), -2))
                addView(Ui.text(a, t, 15f, Ui.TEXT).apply { setLineSpacing(0f, 1.15f) }, Ui.lp(w = 0, weight = 1f))
            })
        }
        val d = Dlg(a).setTitle("Điều khoản sử dụng").setView(box)
        box.addView(Ui.text(a, "Xem bản đầy đủ", 14.5f, Ui.ACCENT_TEXT, true).apply {
            setPadding(Ui.dp(a, if (needAgree) 8f else 24f), Ui.dp(a, 12f), 0, Ui.dp(a, 8f))
            setOnClickListener {
                Dlg(a).setTitle("Điều khoản đầy đủ").setView(Dlg.note(a, FULL).apply { setTextColor(Ui.TEXT); setLineSpacing(0f, 1.25f) })
                    .setPositiveButton("Đóng", null).show()
            }
        })
        if (needAgree) d.setPositiveButton("Đồng ý") { _, _ ->
            a.getSharedPreferences("padmap", Activity.MODE_PRIVATE).edit().putBoolean("termsOk", true).apply(); onAgree()
        }.setNegativeButton("Hủy", null).setOnShowListener {
            val b = d.getButton(Dlg.BUTTON_POSITIVE); Ui.enable(b, false)
            cbs.forEach { cb -> cb.setOnCheckedChangeListener { _, _ -> Ui.enable(b, cbs.all { it.isChecked }) } }
        } else d.setPositiveButton("Đóng", null)
        d.show()
    }
}
