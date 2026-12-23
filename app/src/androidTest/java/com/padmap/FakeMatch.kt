package com.padmap

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View

/** Cảnh một trận bóng tự vẽ, làm nền để soi nút nổi và màn chỉnh (không dùng hình của game thật). */
class FakeMatch(c: Context, private val pts: List<Pair<Float, Float>>) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h * .3f, Color.rgb(26, 32, 58), Color.rgb(70, 84, 128), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h * .26f, p)
        val rnd = java.util.Random(4)
        p.shader = null
        for (i in 0 until 1600) { p.color = Color.argb(150, 90 + rnd.nextInt(160), 80 + rnd.nextInt(130), 80 + rnd.nextInt(150)); c.drawCircle(rnd.nextFloat() * w, h * (.05f + rnd.nextFloat() * .17f), 5f, p) }
        for (i in 0 until 9) {
            val a = h * .24f + h * .76f * (i / 9f) * (i / 9f) * .55f + h * .76f * i / 9f * .45f; val b = h * .24f + h * .76f * ((i + 1) / 9f) * ((i + 1) / 9f) * .55f + h * .76f * (i + 1) / 9f * .45f
            p.color = if (i % 2 == 0) Color.rgb(54, 128, 58) else Color.rgb(62, 142, 66); c.drawRect(0f, a, w, b + 1, p)
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 6f; p.color = Color.argb(190, 255, 255, 255)
        c.drawPath(Path().apply { moveTo(w * .18f, h * .30f); lineTo(w * .82f, h * .30f); moveTo(w * .5f, h * .30f); lineTo(w * .46f, h) }, p)
        c.drawOval(w * .37f, h * .47f, w * .60f, h * .73f, p)
        p.style = Paint.Style.FILL
        for (k in 0 until 14) {
            val x = w * (.14f + rnd.nextFloat() * .72f); val y = h * (.34f + rnd.nextFloat() * .5f); val s = 18f + 34f * (y / h)
            p.color = Color.argb(70, 0, 0, 0); c.drawOval(x - s, y + s * 1.7f, x + s * 1.6f, y + s * 2.1f, p)
            p.color = if (k % 2 == 0) Color.rgb(214, 40, 48) else Color.rgb(240, 240, 250); c.drawRoundRect(x - s * .45f, y - s * .5f, x + s * .45f, y + s * .7f, 10f, 10f, p)
            p.color = Color.rgb(38, 40, 70); c.drawRect(x - s * .4f, y + s * .7f, x + s * .4f, y + s * 1.1f, p)
            p.color = Color.rgb(196, 144, 110); c.drawCircle(x, y - s * .85f, s * .32f, p); c.drawRect(x - s * .35f, y + s * 1.1f, x - s * .1f, y + s * 1.8f, p); c.drawRect(x + s * .1f, y + s * 1.1f, x + s * .35f, y + s * 1.8f, p)
        }
        p.color = Color.argb(150, 12, 14, 26); c.drawRoundRect(w * .39f, 18f, w * .61f, 82f, 14f, 14f, p)
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 38f; c.drawText("ĐỎ  2 : 1  TRẮNG   67:24", w * .5f, 63f, p)
        for ((x, y) in pts) {
            p.style = Paint.Style.FILL; p.color = Color.argb(70, 255, 255, 255); c.drawCircle(x * w, y * h, 82f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = Color.argb(190, 255, 255, 255); c.drawCircle(x * w, y * h, 82f, p)
        }
    }
}
