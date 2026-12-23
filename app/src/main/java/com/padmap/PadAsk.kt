package com.padmap

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * Khung chờ bấm nút thật trên tay cầm, trả về một nút hoặc tổ hợp ("a", "rb+a").
 * Phải tự đọc tay cầm: hộp thoại thường bị Android cho tay cầm điều khiển (A chọn, B thoát) nên app không nhận được nút.
 */
class PadAsk(private val a: Activity, private val note: String = "Bấm một nút, hoặc giữ nút phụ (${PadLabel.of("rb")}, ${PadLabel.of("lb")}, ${PadLabel.of("lt")}…) rồi bấm nút chính.",
             private val cb: (String) -> Unit) : Dialog(a) {
    private val pad = PadCapture()

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = if (pad.handleKey(e)) true else super.dispatchKeyEvent(e)
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = if (pad.handleMotion(e)) true else super.dispatchGenericMotionEvent(e)

    fun ask() {
        if (a.isFinishing || a.isDestroyed) return
        pad.onCombo = { combo -> try { dismiss() } catch (_: Throwable) {}; cb(combo) }
        setContentView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(context, 24f); setPadding(p, p, p, p); background = Ui.bg(Ui.CARD, 28f, null, context)
            addView(ImageView(context).apply { setImageDrawable(Mascot(Mascot.Mood.READY, withBg = false)) },
                LinearLayout.LayoutParams(Ui.dp(context, 104f), Ui.dp(context, 78f)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = Ui.dp(context, 14f) })
            addView(Ui.text(context, "Bấm trên tay cầm", 21f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
            addView(Ui.even(Ui.text(context, note, 15f, Ui.MUTED)).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 6f), 0, Ui.dp(context, 18f)) })
            addView(Ui.button(context, "Hủy") { dismiss() })
        })
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setOnDismissListener { pad.onCombo = null }
        show()
        window?.setLayout(minOf(a.resources.displayMetrics.widthPixels - Ui.dp(a, 56f), Ui.dp(a, 340f)), -2)
    }
}
