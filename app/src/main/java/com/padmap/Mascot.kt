package com.padmap

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.sin

/**
 * Linh vật PadMap: tay cầm trắng có hai cần analog làm mắt, trên nền cam.
 * Vẽ trong hệ 1024×1024 rồi co theo khung. Biểu cảm theo trạng thái:
 * HAPPY = đang chạy, SAD = mất tay cầm, SLEEP = đang tắt / tạm dừng.
 */
class Mascot(var mood: Mood = Mood.HAPPY, private val withBg: Boolean = true) : Drawable() {
    enum class Mood { HAPPY, SAD, SLEEP }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Path().apply {
        moveTo(250f, 330f); lineTo(774f, 330f); quadTo(880f, 330f, 900f, 470f); lineTo(930f, 690f)
        quadTo(945f, 790f, 860f, 800f); quadTo(815f, 805f, 780f, 760f); lineTo(720f, 680f); lineTo(304f, 680f)
        lineTo(244f, 760f); quadTo(209f, 805f, 164f, 800f); quadTo(79f, 790f, 94f, 690f); lineTo(124f, 470f)
        quadTo(144f, 330f, 250f, 330f); close()
    }
    private val sheen = Path().apply {
        moveTo(0f, 230f); quadTo(0f, 0f, 230f, 0f); lineTo(794f, 0f); quadTo(1024f, 0f, 1024f, 230f)
        lineTo(1024f, 420f); quadTo(560f, 300f, 0f, 470f); close()
    }
    private val bgShader = LinearGradient(0f, 0f, 1024f, 1024f, intArrayOf(0xFFFF9A3A.toInt(), 0xFFF56A16.toInt(), 0xFFD9480A.toInt()),
        floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
    private val sheenShader = LinearGradient(0f, 0f, 0f, 470f, Color.argb(72, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val bodyShader = LinearGradient(0f, 330f, 0f, 800f, Color.WHITE, 0xFFFFE3CC.toInt(), Shader.TileMode.CLAMP)

    /** Điểm (x, y) trong hệ tay cầm gốc → hệ khung (tay cầm thu 0,8 quanh giữa). */
    private fun px(x: Float) = 512f + (x - 512f) * .8f
    private fun py(y: Float) = 540f + (y - 565f) * .8f

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0) return
        c.save()
        c.translate(b.left.toFloat(), b.top.toFloat())
        c.scale(b.width() / 1024f, b.height() / 1024f)
        if (withBg) {
            p.style = Paint.Style.FILL; p.shader = bgShader
            c.drawRoundRect(RectF(0f, 0f, 1024f, 1024f), 230f, 230f, p)
            p.shader = sheenShader; c.save(); c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, 1024f, 1024f), 230f, 230f, Path.Direction.CW) })
            c.drawPath(sheen, p); c.restore()
        }
        p.shader = null; p.style = Paint.Style.FILL
        // Hai nút vai
        for (x in floatArrayOf(300f, 724f)) {
            val bx = px(x); val by = py(330f)
            p.color = 0xFF9E3305.toInt(); c.drawRoundRect(RectF(bx - 70, by - 30, bx + 70, by + 20), 25f, 25f, p)
            p.color = 0xFFFFE3CC.toInt(); c.drawRoundRect(RectF(bx - 70, by - 38, bx + 70, by + 12), 25f, 25f, p)
        }
        // Thân nổi khối: bóng đổ nhiều lớp rồi mặt trắng
        p.color = 0xFF9E3305.toInt()
        for (i in 9 downTo 1) { c.save(); c.translate(i * 3f, i * 4f); bodyXf(c); c.drawPath(body, p); c.restore() }
        p.shader = bodyShader; c.save(); bodyXf(c); c.drawPath(body, p); c.restore(); p.shader = null

        val lx = px(380f); val rx = px(644f); val ey = py(515f); val mx = px(512f); val my = py(640f)
        if (mood == Mood.SLEEP) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 18f; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFF2A2E35.toInt()
            for (x in floatArrayOf(lx, rx)) c.drawPath(Path().apply { moveTo(x - 48, ey); quadTo(x, ey + 28, x + 48, ey) }, p)
            p.style = Paint.Style.FILL; p.color = 0xFFF0651A.toInt(); c.drawCircle(mx, my + 4, 16f, p)
            if (withBg) {
                p.color = Color.WHITE; p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                p.textSize = 90f; c.drawText("z", 770f, 250f, p)
                p.alpha = 190; p.textSize = 60f; c.drawText("z", 845f, 185f, p); p.alpha = 255
            }
        } else {
            stick(c, lx, ey, 66f); stick(c, rx, ey, 66f)
            p.style = Paint.Style.STROKE; p.strokeWidth = 20f; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFFF0651A.toInt()
            val m = Path()
            if (mood == Mood.HAPPY) { m.moveTo(mx - 46, my - 8); m.quadTo(mx, my + 34, mx + 46, my - 8) }
            else { m.moveTo(mx - 40, my + 18); m.quadTo(mx, my - 16, mx + 40, my + 18) }
            c.drawPath(m, p)
        }
        p.style = Paint.Style.FILL
        c.restore()
    }

    private fun bodyXf(c: Canvas) { c.translate(512f, 540f); c.scale(.8f, .8f); c.translate(-512f, -565f) }

    private fun stick(c: Canvas, cx: Float, cy: Float, r: Float) {
        p.style = Paint.Style.FILL; p.shader = null
        p.color = 0xFF0F1114.toInt(); c.drawCircle(cx, cy, r * 1.13f, p)
        p.shader = RadialGradient(cx - .24f * r, cy - .36f * r, 1.5f * r, intArrayOf(0xFF4A4F58.toInt(), 0xFF22262C.toInt(), 0xFF121418.toInt()),
            floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = r * .07f; p.color = 0xE6FF8A2A.toInt(); c.drawCircle(cx, cy, r * .78f, p)
        p.style = Paint.Style.FILL; p.color = Color.argb(90, 0, 0, 0)
        for (i in 0 until 12) { val a = i * Math.PI / 6; c.drawCircle(cx + r * .62f * cos(a).toFloat(), cy + r * .62f * sin(a).toFloat(), r * .055f, p) }
        p.color = Color.argb(46, 255, 255, 255)
        c.save(); c.rotate(-25f, cx - r * .28f, cy - r * .38f)
        c.drawOval(RectF(cx - r * .66f, cy - r * .58f, cx + r * .10f, cy - r * .18f), p); c.restore()
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { p.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
