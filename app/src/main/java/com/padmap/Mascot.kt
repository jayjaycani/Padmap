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

/**
 * Nét vẽ linh vật PadMap: tay cầm trắng, hai cần analog làm mắt, đế cam. Hệ toạ độ 400×300.
 * Dùng chung cho sân khấu ở Trang chủ (có chuyển động), nút nổi trong game và icon.
 */
class MascotArt {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Path().apply {
        moveTo(112f, 62f); cubicTo(140f, 53f, 260f, 53f, 288f, 62f); cubicTo(333f, 66f, 355f, 102f, 363f, 150f)
        cubicTo(370f, 194f, 373f, 246f, 337f, 251f); cubicTo(309f, 255f, 297f, 224f, 279f, 206f); cubicTo(269f, 196f, 257f, 192f, 242f, 192f)
        lineTo(158f, 192f); cubicTo(143f, 192f, 131f, 196f, 121f, 206f); cubicTo(103f, 224f, 91f, 255f, 63f, 251f)
        cubicTo(27f, 246f, 30f, 194f, 37f, 150f); cubicTo(45f, 102f, 67f, 66f, 112f, 62f); close()
    }
    private val rim = Path().apply { moveTo(114f, 68f); cubicTo(142f, 59f, 258f, 59f, 286f, 68f) }
    private val bodyFill = LinearGradient(0f, 55f, 0f, 252f, intArrayOf(Color.WHITE, 0xFFFFF6EF.toInt(), 0xFFFFDCC2.toInt()), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
    private val baseFill = LinearGradient(0f, 70f, 0f, 267f, 0xFFF0651A.toInt(), 0xFFA83A06.toInt(), Shader.TileMode.CLAMP)
    private val earFill = LinearGradient(0f, 32f, 0f, 76f, 0xFFFFE7D6.toInt(), 0xFFFFC59E.toInt(), Shader.TileMode.CLAMP)
    private val capFill = RadialGradient(-8f, -12f, 50f, intArrayOf(0xFF5A5049.toInt(), 0xFF2A2420.toInt(), 0xFF120E0B.toInt()), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
    private val r = RectF()
    private val path = Path()

    /**
     * lookX / lookY: hướng nhìn -1..1 · lid: 0 mở mắt … 1 nhắm (chớp) · led: màu đèn trên trán (0 = tắt).
     */
    fun draw(c: Canvas, mood: Mascot.Mood, lookX: Float = 0f, lookY: Float = 0f, lid: Float = 0f, led: Int = 0) {
        p.shader = null; p.style = Paint.Style.FILL; p.alpha = 255
        ear(c, 122f, -6f); ear(c, 278f, 6f)
        c.save(); c.translate(0f, 15f); p.shader = baseFill; c.drawPath(body, p); c.restore()
        p.shader = bodyFill; c.drawPath(body, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 5f; p.color = Color.WHITE; c.drawPath(rim, p)
        p.style = Paint.Style.FILL
        // Đèn báo như tay cầm thật
        p.color = if (led == 0) 0xFFD8CCC2.toInt() else led
        r.set(186f, 80f, 214f, 88f); c.drawRoundRect(r, 4f, 4f, p)
        // Má hồng
        p.color = Color.argb(97, 255, 154, 92)
        r.set(72f, 155f, 112f, 177f); c.drawOval(r, p); r.set(288f, 155f, 328f, 177f); c.drawOval(r, p)
        if (mood == Mascot.Mood.SLEEP) { lash(c, 145f); lash(c, 255f) } else { eye(c, 145f, lookX, lookY, lid); eye(c, 255f, lookX, lookY, lid) }
        mouth(c, mood)
    }

    private fun ear(c: Canvas, cx: Float, deg: Float) {
        c.save(); c.rotate(deg, cx, 56f)
        p.color = 0xFFB5440A.toInt(); r.set(cx - 40f, 38f, cx + 40f, 82f); c.drawRoundRect(r, 20f, 20f, p)
        p.shader = earFill; r.set(cx - 40f, 32f, cx + 40f, 76f); c.drawRoundRect(r, 20f, 20f, p); p.shader = null
        c.restore()
    }

    private fun lash(c: Canvas, cx: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 8.5f; p.color = 0xFF2B2521.toInt()
        path.reset(); path.moveTo(cx - 24f, 130f); path.quadTo(cx, 148f, cx + 24f, 130f); c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    private fun eye(c: Canvas, cx: Float, lx: Float, ly: Float, lid: Float) {
        val cy = 128f
        c.save(); if (lid > 0f) c.scale(1f, 1f - lid * .93f, cx, cy + 6f)
        p.color = 0xFF17130F.toInt(); c.drawCircle(cx, cy, 38f, p)
        c.translate(cx + lx * 7.5f, cy + ly * 7.5f)
        p.color = Color.argb(140, 0, 0, 0); c.drawCircle(0f, 3f, 30f, p)
        p.shader = capFill; c.drawCircle(0f, 0f, 30f, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 3.4f; p.color = 0xFFFF8A2A.toInt(); c.drawCircle(0f, 0f, 22.2f, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawCircle(-10f, -11f, 7.2f, p)
        p.color = Color.argb(191, 255, 255, 255); c.drawCircle(9f, 10f, 3.2f, p)
        c.restore()
    }

    private fun mouth(c: Canvas, mood: Mascot.Mood) {
        val y = 171f
        path.reset()
        when (mood) {
            Mascot.Mood.HAPPY -> {
                path.moveTo(176f, y - 5); path.quadTo(200f, y - 1, 224f, y - 5); path.quadTo(222f, y + 17, 200f, y + 17); path.quadTo(178f, y + 17, 176f, y - 5); path.close()
                p.color = 0xFF6B2205.toInt(); c.drawPath(path, p)
                path.reset(); path.moveTo(186f, y + 12); path.quadTo(200f, y + 3, 214f, y + 12); path.quadTo(208f, y + 17, 200f, y + 17); path.quadTo(192f, y + 17, 186f, y + 12); path.close()
                p.color = 0xFFFF7A3A.toInt(); c.drawPath(path, p)
            }
            Mascot.Mood.SLEEP -> { p.color = 0xFFE8590C.toInt(); r.set(193.5f, y - 3.5f, 206.5f, y + 11.5f); c.drawOval(r, p) }
            else -> {
                if (mood == Mascot.Mood.READY) { path.moveTo(181f, y); path.quadTo(200f, y + 15, 219f, y) }
                else { path.moveTo(184f, y + 11); path.quadTo(200f, y - 3, 216f, y + 11) }
                p.style = Paint.Style.STROKE; p.strokeWidth = 7.5f; p.color = 0xFFE8590C.toInt(); c.drawPath(path, p); p.style = Paint.Style.FILL
            }
        }
    }
}

/**
 * Linh vật dạng hình tĩnh (nút nổi trong game, chỗ nhỏ). HAPPY = đang chạy, READY = sẵn sàng,
 * SAD = mất tay cầm, SLEEP = đang tắt / tạm dừng. withBg = kèm ô vuông bo góc màu cam.
 */
class Mascot(var mood: Mood = Mood.HAPPY, private val withBg: Boolean = true) : Drawable() {
    enum class Mood { HAPPY, READY, SAD, SLEEP }

    private val art = MascotArt()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgShader = LinearGradient(0f, 0f, 1024f, 1024f, intArrayOf(0xFFFF9A3A.toInt(), 0xFFF56A16.toInt(), 0xFFD9480A.toInt()),
        floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0) return
        c.save()
        c.translate(b.left.toFloat(), b.top.toFloat())
        if (withBg) {
            c.scale(b.width() / 1024f, b.height() / 1024f)
            p.shader = bgShader; c.drawRoundRect(RectF(0f, 0f, 1024f, 1024f), 240f, 240f, p); p.shader = null
            if (mood == Mood.SLEEP) {
                p.color = Color.WHITE; p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                p.textSize = 120f; c.drawText("z", 770f, 260f, p); p.alpha = 180; p.textSize = 80f; c.drawText("z", 860f, 180f, p); p.alpha = 255
            }
            c.translate(112f, 236f); c.scale(2f, 2f)
        } else {
            val s = minOf(b.width() / 400f, b.height() / 300f)
            c.translate((b.width() - 400f * s) / 2, (b.height() - 300f * s) / 2); c.scale(s, s)
        }
        art.draw(c, mood, led = when (mood) { Mood.HAPPY, Mood.READY -> LED_ON; Mood.SAD -> LED_SEEK; else -> 0 })
        c.restore()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        const val LED_ON = 0xFF35D07F.toInt()
        const val LED_SEEK = 0xFFFF9A3C.toInt()
    }
}
