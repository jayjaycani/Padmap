package com.padmap

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView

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
        "4. Hoàn tiền\nNếu PadMap lỗi do chính app (không kích hoạt được, không nhận tay cầm, chạy sai) trong 7 ngày đầu kể từ khi mua và chưa sửa được, bạn được hoàn tiền. " +
        "Không hoàn tiền với: tài khoản game bị khóa, game cập nhật làm tính năng không còn dùng được, máy không phải Android.\n\n" +
        "5. Hỗ trợ\nGửi báo lỗi trong app: Màn chính › Công cụ › Hỗ trợ & góp ý.\n\n" +
        "6. Thay đổi\nĐiều khoản có thể được cập nhật; bản mới hiện trong app."

    /** needAgree = true: phải tích đủ 3 ý mới bấm được Đồng ý. */
    fun show(a: Activity, needAgree: Boolean, onAgree: () -> Unit = {}) {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; val p = Ui.dp(a, 20f); setPadding(p, Ui.dp(a, 8f), p, 0) }
        val cbs = points.mapIndexed { i, t ->
            CheckBox(a).apply { text = "${i + 1}. $t"; setTextColor(Ui.TEXT); textSize = 14f; isChecked = !needAgree; isEnabled = needAgree
                setPadding(Ui.dp(a, 6f), Ui.dp(a, 8f), 0, Ui.dp(a, 8f)) }
        }
        cbs.forEach { box.addView(it) }
        box.addView(Ui.text(a, "Xem điều khoản đầy đủ ›", 14f, Ui.ACCENT_TEXT, true).apply {
            setPadding(0, Ui.dp(a, 12f), 0, Ui.dp(a, 4f))
            setOnClickListener {
                AlertDialog.Builder(a).setTitle("Điều khoản đầy đủ")
                    .setView(ScrollView(a).apply { addView(Ui.text(a, FULL, 14f, Ui.TEXT).apply { val p = Ui.dp(a, 20f); setPadding(p, p, p, p); setLineSpacing(0f, 1.25f) }) })
                    .setPositiveButton("Đóng", null).show()
            }
        })
        val d = AlertDialog.Builder(a).setTitle("Điều khoản sử dụng").setView(ScrollView(a).apply { addView(box) })
            .apply {
                if (needAgree) setPositiveButton("Đồng ý") { _, _ ->
                    a.getSharedPreferences("padmap", Activity.MODE_PRIVATE).edit().putBoolean("termsOk", true).apply(); onAgree()
                }.setNegativeButton("Hủy", null)
                else setPositiveButton("Đóng", null)
            }.create()
        if (needAgree) d.setOnShowListener {
            val b = d.getButton(AlertDialog.BUTTON_POSITIVE); b.isEnabled = false
            cbs.forEach { cb -> cb.setOnCheckedChangeListener { _, _ -> b.isEnabled = cbs.all { it.isChecked } } }
        }
        d.show()
    }
}
