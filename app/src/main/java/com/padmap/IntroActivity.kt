package com.padmap

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Hướng dẫn nhanh cho người mới: vài trang, bấm Tiếp. */
class IntroActivity : Activity() {
    private val pages = listOf(
        "🎮" to ("PadMap là gì?" to "Biến nút tay cầm thành thao tác chạm trên màn hình, để chơi game cảm ứng (như eFootball) bằng tay cầm. Bấm nhanh hay giữ lâu rồi nhả sẽ ra cú vuốt nhanh hay chậm."),
        "⚡" to ("Kích hoạt một lần" to "Lần đầu cần bật Gỡ lỗi không dây và ghép mã 6 số (app hướng dẫn từng bước). Sau đó PadMap tự kích hoạt lại, kể cả khi khởi động lại máy (cần Wi‑Fi)."),
        "✎" to ("Đặt vị trí khớp với game" to "Mở game, bấm nút ✎ màu cam nổi trên màn hình. Kéo các vòng tròn đè đúng lên nút trong game rồi Lưu. Chạm vào một vòng để đổi tên, gán nút, thêm hướng vuốt. Dùng 2 ngón để co giãn biên độ."),
        "🕹" to ("Tổ hợp nút" to "Giữ nút phụ (LB, RB, LT…) rồi bấm nút chính, ví dụ RB + A. Nút phụ bấm riêng sẽ chạy khi nhả tay (để phân biệt với tổ hợp), nên hơi trễ một chút là bình thường."),
        "🔀" to ("Layout" to "Một trò có thể có nhiều layout (vd Đá thường / Phạt góc / Penalty). Gán một nút (thường là D-pad) để chuyển layout ngay trong trận."),
    )
    private var i = 0
    private lateinit var icon: TextView
    private lateinit var title: TextView
    private lateinit var text: TextView
    private lateinit var dots: TextView
    private lateinit var next: android.widget.Button

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        Ui.fitInsets(body, Ui.dp(this, 28f))
        body.addView(android.view.View(this), LinearLayout.LayoutParams(1, 0, 1f))
        icon = Ui.text(this, "", 56f).apply { gravity = Gravity.CENTER }
        title = Ui.text(this, "", 24f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 16f), 0, Ui.dp(context, 10f)) }
        text = Ui.text(this, "", 16f, Ui.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) }
        body.addView(icon); body.addView(title); body.addView(text)
        body.addView(android.view.View(this), LinearLayout.LayoutParams(1, 0, 1f))
        dots = Ui.text(this, "", 16f, Ui.ACCENT_TEXT).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, Ui.dp(context, 12f)) }
        body.addView(dots)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Ui.button(this, "Bỏ qua") { done() }, Ui.lp(w = 0, weight = 1f).apply { marginEnd = Ui.dp(this@IntroActivity, 8f) })
        next = Ui.button(this, "Tiếp", primary = true) { if (i < pages.size - 1) { i++; show() } else done() }
        row.addView(next, Ui.lp(w = 0, weight = 1f))
        body.addView(row)
        setContentView(body.apply { setBackgroundColor(Ui.BG) })
        show()
    }

    private fun show() {
        val (ic, tt) = pages[i]
        icon.text = ic; title.text = tt.first; text.text = tt.second
        dots.text = pages.indices.joinToString("  ") { if (it == i) "●" else "○" }
        next.text = if (i == pages.size - 1) "Bắt đầu" else "Tiếp"
    }

    private fun done() {
        getSharedPreferences("padmap", MODE_PRIVATE).edit().putBoolean("introSeen", true).apply()
        finish()
    }
}
