package com.padmap

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Hướng dẫn từng bước ngay trên màn: nền tối mờ, khoét sáng đúng chỗ đang nói, ô chú thích.
 * Nút: Tiếp · Bỏ qua (màn này) · Bỏ qua tất cả (mọi màn). Tự hiện lần đầu vào mỗi màn.
 */
object Coach {
    /** tag: tìm View có tag này để khoét sáng; rect: hoặc tự tính vùng (toạ độ màn hình); cả hai null = giữa màn. */
    class Step(val tag: String?, val title: String, val text: String, val rect: (() -> RectF?)? = null)

    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    fun off(c: Context) = prefs(c).getBoolean("coachOff", false)
    fun seen(c: Context, screen: String) = prefs(c).getBoolean("coach_$screen", false)

    /** Xem lại hướng dẫn từ đầu: như mới cài, mọi màn sẽ hiện lại. */
    fun reset(c: Context) {
        val p = prefs(c); val e = p.edit()
        for (k in p.all.keys) if (k.startsWith("coach")) e.remove(k)
        e.apply()
    }

    /** Hiện lần đầu (nếu chưa xem và chưa Bỏ qua tất cả). */
    fun auto(a: Activity, screen: String, steps: List<Step>) {
        if (off(a) || seen(a, screen)) return
        val root = a.window.decorView as ViewGroup
        root.postDelayed({ if (!a.isFinishing) show(root, screen, steps) }, 450)
    }

    fun autoIn(root: ViewGroup, screen: String, steps: List<Step>) {
        val c = root.context
        if (off(c) || seen(c, screen)) return
        root.postDelayed({ if (root.isAttachedToWindow) show(root, screen, steps) }, 450)
    }

    private class Dim(c: Context) : View(c) {
        var hole: RectF? = null
        private val dim = Paint().apply { color = Color.argb(185, 0, 0, 0) }
        private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Ui.ACCENT; strokeWidth = Ui.dp(c, 2.5f).toFloat() }
        init { setLayerType(LAYER_TYPE_HARDWARE, null) }
        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
            val r = Ui.dp(context, 26f).toFloat()
            hole?.let { val k = minOf(r, it.height() / 2); c.drawRoundRect(it, k, k, clear); c.drawRoundRect(it, k, k, ring) }
        }
        override fun onTouchEvent(e: MotionEvent) = true // chặn chạm xuống màn bên dưới
    }

    fun show(root: ViewGroup, screen: String, steps: List<Step>) {
        if (steps.isEmpty()) return
        val c = root.context
        root.findViewWithTag<View>("coach-layer")?.let { root.removeView(it) }
        val layer = FrameLayout(c).apply { tag = "coach-layer"; elevation = 100f }
        val dim = Dim(c)
        layer.addView(dim, FrameLayout.LayoutParams(-1, -1))
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(c, 20f); setPadding(p, p, p, Ui.dp(c, 14f))
            background = Ui.bg(Ui.CARD, 26f, null, c); elevation = Ui.dp(c, 12f).toFloat(); isClickable = true
        }
        val title = Ui.text(c, "", 19f, Ui.TEXT, true)
        val body = Ui.text(c, "", 15f, Ui.MUTED).apply { setPadding(0, Ui.dp(c, 7f), 0, Ui.dp(c, 12f)); setLineSpacing(0f, 1.18f) }
        val count = Ui.text(c, "", 13f, Ui.MUTED, true)
        card.addView(title); card.addView(body)
        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun link(t: String, color: Int, f: () -> Unit) = Ui.text(c, t, 14f, color, true).apply {
            setPadding(Ui.dp(c, 4f), Ui.dp(c, 10f), Ui.dp(c, 12f), Ui.dp(c, 10f)); setOnClickListener { f() }
        }
        var i = 0
        fun finish(all: Boolean) {
            prefs(c).edit().putBoolean("coach_$screen", true).apply { if (all) putBoolean("coachOff", true) }.apply()
            root.removeView(layer)
        }
        val next = Ui.button(c, "Tiếp", true) {}.apply { minHeight = Ui.dp(c, 44f); setPadding(Ui.dp(c, 22f), 0, Ui.dp(c, 22f), 0) }
        btns.addView(link("Bỏ qua", Ui.MUTED) { finish(false) })
        btns.addView(link("Bỏ qua tất cả", Ui.DANGER) { finish(true) })
        btns.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f))
        btns.addView(count, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = Ui.dp(c, 10f) })
        btns.addView(next, LinearLayout.LayoutParams(-2, Ui.dp(c, 44f)))
        card.addView(btns)
        val cardW = minOf(Ui.dp(c, 360f), (root.width * 0.9f).toInt().takeIf { it > 0 } ?: Ui.dp(c, 360f))
        layer.addView(card, FrameLayout.LayoutParams(cardW, -2))
        root.addView(layer, ViewGroup.LayoutParams(-1, -1))

        fun place() {
            val s = steps[i]
            title.text = s.title; body.text = s.text
            count.text = "${i + 1}/${steps.size}"
            next.text = if (i == steps.size - 1) "Xong" else "Tiếp"
            val target = s.tag?.let { root.findViewWithTag<View>(it) }?.takeIf { it.isShown }
            // cuộn tới chỗ đó nếu đang nằm trong danh sách cuộn
            target?.let { t ->
                var p = t.parent
                while (p != null && p !is ScrollView) p = p.parent
                (p as? ScrollView)?.let { sv ->
                    val r = android.graphics.Rect(); t.getDrawingRect(r); sv.offsetDescendantRectToMyCoords(t, r)
                    sv.scrollTo(0, (r.top - sv.height / 4).coerceAtLeast(0))
                }
            }
            layer.post {
                val off = IntArray(2); layer.getLocationOnScreen(off)
                val hole: RectF? = s.rect?.invoke()?.let { RectF(it.left - off[0], it.top - off[1], it.right - off[0], it.bottom - off[1]) }
                    ?: target?.let { t ->
                        val l = IntArray(2); t.getLocationOnScreen(l)
                        val pad = Ui.dp(c, 6f).toFloat()
                        RectF(l[0] - off[0] - pad, l[1] - off[1] - pad, l[0] - off[0] + t.width + pad, l[1] - off[1] + t.height + pad)
                    }
                dim.hole = hole; dim.invalidate()
                val lp = card.layoutParams as FrameLayout.LayoutParams
                card.measure(View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
                val ch = card.measuredHeight; val H = layer.height; val W = layer.width
                val m = Ui.dp(c, 12f)
                if (hole == null) { lp.gravity = Gravity.CENTER; lp.leftMargin = 0; lp.topMargin = 0 }
                else {
                    lp.gravity = Gravity.TOP or Gravity.START
                    lp.leftMargin = (hole.centerX() - cardW / 2f).toInt().coerceIn(m, maxOf(m, W - cardW - m))
                    lp.topMargin = when {
                        hole.bottom + m + ch < H - m -> (hole.bottom + m).toInt()
                        hole.top - m - ch > m -> (hole.top - m - ch).toInt()
                        else -> ((H - ch) / 2).coerceAtLeast(m)
                    }
                }
                card.layoutParams = lp
            }
        }
        next.setOnClickListener { if (i < steps.size - 1) { i++; place() } else finish(false) }
        place()
    }
}
