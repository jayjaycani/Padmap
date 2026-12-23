package com.padmap

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** Hình tay cầm: bấm nút nào thật thì nút đó sáng cam trên hình, cần gạt nghiêng theo. Hệ 400×276. */
class PadView(c: Context) : View(c) {
    private val on = HashSet<String>()
    private val ax = floatArrayOf(0f, 0f, 0f, 0f)
    private var lt = 0f; private var rt = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Ui.font(c, 700) }
    private val r = RectF()
    private val body = Path().apply {
        moveTo(108f, 62f); cubicTo(150f, 54f, 250f, 54f, 292f, 62f); cubicTo(342f, 66f, 366f, 112f, 376f, 170f)
        cubicTo(384f, 218f, 386f, 262f, 350f, 268f); cubicTo(320f, 272f, 306f, 244f, 288f, 226f); cubicTo(278f, 217f, 266f, 214f, 252f, 214f)
        lineTo(148f, 214f); cubicTo(134f, 214f, 122f, 217f, 112f, 226f); cubicTo(94f, 244f, 80f, 272f, 50f, 268f)
        cubicTo(14f, 262f, 16f, 218f, 24f, 170f); cubicTo(34f, 112f, 58f, 66f, 108f, 62f); close()
    }

    fun set(k: String, v: Boolean) { if (if (v) on.add(k) else on.remove(k)) invalidate() }
    /** Chỉ sáng một nút (màn Bảng phím). */
    fun only(k: String?) { on.clear(); if (k != null) on.add(k); invalidate() }
    fun triggers(l: Float, rr: Float) { lt = l; rt = rr; invalidate() }
    fun sticks(lx: Float, ly: Float, rx: Float, ry: Float) { ax[0] = lx; ax[1] = ly; ax[2] = rx; ax[3] = ry; invalidate() }

    override fun onMeasure(w: Int, h: Int) {
        val ww = MeasureSpec.getSize(w).coerceAtMost(Ui.dp(context, 460f))
        setMeasuredDimension(MeasureSpec.getSize(w), (ww * 276f / 400f).toInt())
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int) {
        tx.textSize = size; tx.color = col; c.drawText(s, x, y - (tx.ascent() + tx.descent()) / 2, tx)
    }

    private fun pill(c: Canvas, k: String, x: Float, y: Float, w: Float, h: Float, s: String, fill: Float = 0f) {
        val hit = k in on
        r.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        p.shader = null; p.style = Paint.Style.FILL; p.color = if (hit) Ui.ACCENT else idle; c.drawRoundRect(r, h * .45f, h * .45f, p)
        if (!hit && fill > .02f) { c.save(); c.clipRect(r.left, r.top, r.left + w * fill, r.bottom); p.color = Color.argb(150, 255, 122, 26); c.drawRoundRect(r, h * .45f, h * .45f, p); c.restore() }
        label(c, s, x, y, h * .5f, if (hit) Ui.ON_ACCENT else Ui.TEXT)
    }

    private fun round(c: Canvas, k: String, x: Float, y: Float, rad: Float, s: String, size: Float) {
        val hit = k in on
        p.shader = null; p.style = Paint.Style.FILL; p.color = if (hit) Ui.ACCENT else key; c.drawCircle(x, y, rad, p)
        val col = if (hit) Ui.ON_ACCENT else keyText
        if (PadLabel.style == PadLabel.PS && k in setOf("a", "b", "x", "y")) KeyArt.shape(c, k, x, y, rad * .36f, rad * .15f, col)
        else label(c, s, x, y, size, col)
    }

    /** Nút trên hình ở điểm chạm (px trong view), "ls" / "rs" cho hai cần. */
    fun keyAt(px: Float, py: Float): String? {
        val s = height / 276f; val x = (px - (width - 400f * s) / 2) / s; val y = py / s
        val spots = listOf(Triple("lt", 78f, 12f), Triple("rt", 322f, 12f), Triple("lb", 88f, 48f), Triple("rb", 312f, 48f), Triple("ls", 100f, 118f), Triple("rs", 246f, 172f),
            Triple("dup", 154f, 149f), Triple("ddown", 154f, 195f), Triple("dleft", 131f, 172f), Triple("dright", 177f, 172f),
            Triple("y", 300f, 88f), Triple("x", 268f, 118f), Triple("b", 332f, 118f), Triple("a", 300f, 148f), Triple("select", 172f, 108f), Triple("start", 228f, 108f))
        return spots.map { it.first to Math.hypot((it.second - x).toDouble(), (it.third - y).toDouble()) }.minByOrNull { it.second }?.takeIf { it.second < 36 }?.first
    }

    private val idle get() = Ui.CARD2
    private val face get() = if (Ui.light) Color.WHITE else Color.rgb(250, 243, 238)
    private val key get() = if (Ui.light) Color.rgb(238, 230, 224) else Color.rgb(233, 220, 210)
    private val keyText = Color.rgb(74, 58, 48)

    private fun stick(c: Canvas, k: String, x: Float, y: Float, dx: Float, dy: Float, s: String) {
        val hit = k in on; val live = dx * dx + dy * dy > .01f
        p.shader = null; p.style = Paint.Style.FILL; p.color = Color.rgb(23, 19, 15); c.drawCircle(x, y, 33f, p)
        val cx = x + dx * 12f; val cy = y + dy * 12f
        p.color = if (hit) Ui.ACCENT else Color.rgb(52, 45, 41); c.drawCircle(cx, cy, 24f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = if (live || hit) Ui.ACCENT else Color.rgb(110, 98, 91); c.drawCircle(cx, cy, 18f, p); p.style = Paint.Style.FILL
        label(c, s, cx, cy, 12.5f, if (hit) Ui.ON_ACCENT else Color.rgb(214, 202, 194))
    }

    override fun onDraw(c: Canvas) {
        val s = height / 276f
        c.save(); c.translate((width - 400f * s) / 2, 0f); c.scale(s, s)
        pill(c, "lt", 78f, 15f, 84f, 28f, PadLabel.of("lt"), lt); pill(c, "rt", 322f, 15f, 84f, 28f, PadLabel.of("rt"), rt)
        pill(c, "lb", 88f, 47f, 104f, 25f, PadLabel.of("lb")); pill(c, "rb", 312f, 47f, 104f, 25f, PadLabel.of("rb"))
        c.save(); c.translate(0f, 7f); p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 60f, 0f, 270f, Color.rgb(240, 101, 26), Color.rgb(168, 58, 6), Shader.TileMode.CLAMP); c.drawPath(body, p); c.restore()
        p.shader = LinearGradient(0f, 60f, 0f, 270f, face, Color.rgb(255, 226, 206), Shader.TileMode.CLAMP); c.drawPath(body, p); p.shader = null
        stick(c, "l3", 100f, 118f, ax[0], ax[1], "L3"); stick(c, "r3", 246f, 172f, ax[2], ax[3], "R3")
        // D-pad
        val dx = 154f; val dy = 172f; val a = 12.5f; val l = 34f
        p.color = key; r.set(dx - a, dy - l, dx + a, dy + l); c.drawRoundRect(r, 7f, 7f, p); r.set(dx - l, dy - a, dx + l, dy + a); c.drawRoundRect(r, 7f, 7f, p)
        p.color = Ui.ACCENT
        if ("dup" in on) { r.set(dx - a, dy - l, dx + a, dy - a + 3); c.drawRoundRect(r, 7f, 7f, p) }
        if ("ddown" in on) { r.set(dx - a, dy + a - 3, dx + a, dy + l); c.drawRoundRect(r, 7f, 7f, p) }
        if ("dleft" in on) { r.set(dx - l, dy - a, dx - a + 3, dy + a); c.drawRoundRect(r, 7f, 7f, p) }
        if ("dright" in on) { r.set(dx + a - 3, dy - a, dx + l, dy + a); c.drawRoundRect(r, 7f, 7f, p) }
        for ((k, x, y) in listOf(Triple("dup", dx, dy - 23), Triple("ddown", dx, dy + 23), Triple("dleft", dx - 23, dy), Triple("dright", dx + 23, dy)))
            label(c, when (k) { "dup" -> "↑"; "ddown" -> "↓"; "dleft" -> "←"; else -> "→" }, x, y, 13f, if (k in on) Ui.ON_ACCENT else keyText)
        round(c, "y", 300f, 88f, 16.5f, PadLabel.of("y"), 17f); round(c, "x", 268f, 118f, 16.5f, PadLabel.of("x"), 17f)
        round(c, "b", 332f, 118f, 16.5f, PadLabel.of("b"), 17f); round(c, "a", 300f, 148f, 16.5f, PadLabel.of("a"), 17f)
        round(c, "select", 172f, 108f, 11.5f, if (PadLabel.style == PadLabel.NINTENDO) "−" else "SE", 9.5f); round(c, "start", 228f, 108f, 11.5f, if (PadLabel.style == PadLabel.NINTENDO) "+" else "ST", 9.5f)
        c.restore()
    }
}
