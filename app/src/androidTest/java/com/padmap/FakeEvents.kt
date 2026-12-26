package com.padmap

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray

/** Bản vẽ lại đơn giản (không dùng hình game) các màn sự kiện, để thử Đá AI bấm thật: danh sách → vòng xoay → chọn đội → hỏi Enter → chặng → To Match. */
class FakeEvents(c: Context, private val online: () -> Boolean) : View(c) {
    var st = "list"; var team = -1; var stage = 0; var scroll = 0f; var spinSince = 0L; var allDark = false; val log = java.util.Collections.synchronizedList(ArrayList<String>())
    private var wentOff = false; private var dx = 0f; private var after = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rules = JSONArray(AutoPresets.EFOOTBALL).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.associateBy { it.getString("id") } }
    private val names = listOf("Manchester Blue", "Arsenal Reds", "Milano United", "Torino Club", "Barcelona Sol")
    private fun go(s: String) { log.add("$st>$s"); st = s; invalidate() }
    private fun spin(next: String) { after = next; spinSince = System.currentTimeMillis(); wentOff = false; go("spin") }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int) { p.shader = null; p.style = Paint.Style.FILL; p.typeface = android.graphics.Typeface.DEFAULT_BOLD; p.textSize = size; p.color = col; c.drawText(s, x, y, p) }
    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, col: Int, rad: Float = 16f) { p.shader = null; p.style = Paint.Style.FILL; p.color = col; c.drawRoundRect(l, t, r, b, rad, rad, p) }
    /** Vẽ nút đúng theo mẫu mà Đá AI đang tìm. */
    private fun mark(c: Canvas, id: String, cx: Float, cy: Float) {
        val r = rules[id]!!; val gw = r.getInt("gw"); val gh = r.getInt("gh"); val d = Base64.decode(r.getString("data"), 0); val h = height
        val w0 = (r.getDouble("wh") * h).toFloat(); val h0 = (r.getDouble("hh") * h).toFloat(); p.shader = null; p.style = Paint.Style.FILL; p.isAntiAlias = false
        for (j in 0 until gh) for (i in 0 until gw) { val o = (j * gw + i) * 3; p.color = Color.rgb(d[o].toInt() and 255, d[o + 1].toInt() and 255, d[o + 2].toInt() and 255)
            c.drawRect(cx - w0 / 2 + i * w0 / gw, cy - h0 / 2 + j * h0 / gh, cx - w0 / 2 + (i + 1) * w0 / gw + 1, cy - h0 / 2 + (j + 1) * h0 / gh + 1, p) }
        p.isAntiAlias = true
    }
    private val bx get() = floatArrayOf(.72f * height + 180f - scroll, .72f * height + 180f + 1.05f * height - scroll)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        when (if (st == "spin") "list" else st) {
            "list" -> { c.drawColor(Color.BLACK)
                for (k in 0..1) { val x = bx[k]; val y = .76f * h
                    box(c, x - .8f * h, y - .655f * h, x + .21f * h, y + .08f * h, Color.rgb(28, 29, 36), 30f)
                    p.shader = LinearGradient(x - .8f * h, 0f, x + .2f * h, .4f * h, if (k == 0) Color.rgb(200, 30, 40) else Color.rgb(20, 120, 70), if (k == 0) Color.rgb(250, 220, 210) else Color.rgb(240, 220, 40), Shader.TileMode.CLAMP)
                    c.drawRect(x - .8f * h, y - .64f * h, x + .2f * h, y - .29f * h, p)
                    text(c, if (k == 0) "Long Road" else "Club Cup", x - .75f * h, y - .16f * h, 50f, Color.WHITE); mark(c, "cont", x, y) }
                mark(c, "back", .163f * w, .909f * h) }
            "team", "ask" -> { c.drawColor(Color.rgb(190, 0, 20)); text(c, "Select Base Team", 306f, 185f, 58f, Color.WHITE)
                names.forEachIndexed { i, n -> val l = 306f + (i % 2) * 870f; val t = 230f + (i / 2) * 228f; box(c, l, t, l + 855f, t + 212f, Color.rgb(30, 29, 34)); text(c, n, l + 320f, t + 120f, 44f, Color.WHITE)
                    if (i == team) text(c, "✓", l + 50f, t + 125f, 60f, Color.rgb(0, 140, 255)) }
                box(c, 938f, 945f, 1400f, 1025f, Color.BLACK); text(c, "Random", 1085f, 1000f, 42f, Color.rgb(0, 140, 255))
                box(c, 1752f, 945f, 2160f, 1025f, if (team >= 0) Color.rgb(0, 130, 250) else Color.rgb(69, 68, 73)); text(c, "Next", 1985f, 1000f, 42f, if (team >= 0) Color.WHITE else Color.rgb(140, 140, 145))
                mark(c, "back", .163f * w, .909f * h)
                if (st == "ask") { c.drawColor(Color.argb(180, 0, 0, 0)); box(c, 618f, 275f, 1722f, 805f, Color.WHITE, 40f); text(c, "Use this club?", 1000f, 390f, 48f, Color.BLACK)
                    box(c, 675f, 630f, 1155f, 745f, Color.rgb(199, 219, 238)); box(c, 1185f, 630f, 1665f, 745f, Color.rgb(199, 219, 238)); text(c, "Cancel", 845f, 705f, 44f, Color.rgb(0, 110, 230)); text(c, "Enter", 1370f, 705f, 44f, Color.rgb(0, 110, 230)) } }
            "stage" -> { c.drawColor(Color.rgb(190, 0, 20))
                for (k in 0..2) { val lit = k == stage && !allDark; val l = 340f + k * 1125f - scroll; box(c, l, 115f, l + 1090f, 905f, Color.rgb(28, 29, 36), 40f)
                    text(c, "Aim for 1 win", l + 50f + if (lit) 0 else 55, 200f, 46f, if (lit) Color.WHITE else Color.rgb(77, 77, 82)); text(c, "Maximum Number of Matches: 1", l + 50f, 265f, 38f, if (lit) Color.rgb(141, 141, 146) else Color.rgb(76, 76, 80)) }
                mark(c, "back", .163f * w, .909f * h) }
            "done" -> { c.drawColor(Color.rgb(20, 60, 30)); text(c, "MATCH", 1000f, 560f, 90f, Color.WHITE) }
        }
        if (st == "spin") { box(c, w / 2 - .111f * h, h / 2 - .111f * h, w / 2 + .111f * h, h / 2 + .111f * h, Color.argb(225, 230, 230, 230), 45f)
            p.style = Paint.Style.STROKE; p.strokeWidth = .035f * h; p.color = Color.BLACK; val a = (System.currentTimeMillis() / 5 % 360).toFloat(); val o = RectF(w / 2 - .05f * h, h / 2 - .05f * h, w / 2 + .05f * h, h / 2 + .05f * h)
            c.drawArc(o, a, 120f, false, p); c.drawArc(o, a + 180, 120f, false, p); p.style = Paint.Style.FILL
            if (after == "team") { if (!online()) wentOff = true else if (wentOff) { log.add("mạng về sau ${(System.currentTimeMillis() - spinSince) / 1000}s"); post { go(after) } } }
            else if (System.currentTimeMillis() - spinSince > 2500) post { if (st == "spin") go(after) }
            postInvalidateDelayed(40) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { dx = e.x; return true }
        if (e.actionMasked != MotionEvent.ACTION_UP) return true
        val x = e.x; val y = e.y; val h = height
        if (dx - x > 200) { log.add("vuốt@$st"); scroll = (scroll + dx - x).coerceAtMost(if (st == "stage") 1480f else 9999f); invalidate(); return true }
        fun inb(l: Float, t: Float, r: Float, b: Float) = x in l..r && y in t..b
        val back = kotlin.math.abs(x - .163f * width) < 200 && y > .86f * h
        when (st) {
            "list" -> { val k = (0..1).firstOrNull { kotlin.math.abs(x - bx[it]) < 170 && kotlin.math.abs(y - .76f * h) < 60 }
                if (k == 0) { scroll = 0f; if (allDark) spin("stage") else spin(if (team < 0) "team" else "stage") } else if (k == 1) go("done") else log.add("bấm trượt@list") }
            "team" -> if (back) go("list") else if (inb(1752f, 945f, 2160f, 1025f)) { if (team >= 0) go("ask") else log.add("bấm Next xám") }
                else (0..4).firstOrNull { inb(306f + (it % 2) * 870f, 230f + (it / 2) * 228f, 1161f + (it % 2) * 870f, 442f + (it / 2) * 228f) }?.let { team = it; log.add("đội $it"); invalidate() }
            "ask" -> if (inb(1185f, 630f, 1665f, 745f)) go("stage") else log.add("bấm trượt@ask")
            "stage" -> if (back) { scroll = 0f; go("list") } else { val k = ((x + scroll - 340f) / 1125f).toInt(); log.add("chặng $k"); if (k == stage && !allDark) go("done") }
            else -> log.add("bấm@$st")
        }
        return true
    }
}
