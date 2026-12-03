package com.padmap

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot

/**
 * Trình chỉnh vị trí: một nút ✎ nổi trên game; bấm vào thì hiện các điểm chạm đè lên màn hình game
 * để kéo vào đúng chỗ, rồi Lưu.
 */
class LayoutEditor(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var floater: View? = null
    private var editor: View? = null

    private fun overlayParams(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** Hiện nút ✎ nổi. */
    fun showFloater() {
        if (floater != null || editor != null) return
        val size = Ui.dp(ctx, 52f)
        val v = TextView(ctx).apply {
            text = "✎"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Ui.ON_ACCENT)
            background = Ui.bg(Ui.ACCENT, 26f, null, ctx)
            contentDescription = "Chỉnh vị trí"
            setOnClickListener { openEditor() }
        }
        val lp = overlayParams(size, size, true).apply { x = Ui.dp(ctx, 12f); y = Ui.dp(ctx, 120f) }
        runCatching { wm.addView(v, lp) }.onSuccess { floater = v }
    }

    fun hideAll() {
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        editor?.let { runCatching { wm.removeView(it) } }; editor = null
    }

    // ---------- Các điểm ----------

    private class Pt(val key: String, val label: String, var fx: Float, var fy: Float, val linkTo: String?) {
        /** Các thao tác dùng điểm này: (tên, hướng, tổ hợp). */
        val acts = ArrayList<Triple<String, String, String>>()
        /** Độ dài vuốt riêng (tỉ lệ), -1 = theo độ nhạy chung. */
        val dists = ArrayList<Float>()
    }

    private fun points(cfg: JSONObject): List<Pt> {
        val pos = cfg.optJSONObject("pos") ?: JSONObject()
        val labels = LinkedHashMap<String, String>()
        val links = HashMap<String, String>()
        labels["joystick"] = "Joystick"; labels["dash"] = "Dash"
        val acts = ConfigStore.actions(cfg)
        val shared = mapOf("pass" to "Chuyền", "through" to "Chọc khe", "shoot" to "Sút")
        for (i in 0 until acts.length()) {
            val a = acts.getJSONObject(i)
            val at = a.optString("at")
            if (at.isEmpty()) continue
            if (at !in labels) labels[at] = shared[at] ?: a.optString("name", at)
            if (a.optString("dir") == "to") {
                val to = a.optString("to")
                if (to.isNotEmpty()) { labels[to] = a.optString("name", to) + " → điểm B"; links[at] = to }
            }
        }
        labels["aim"] = "Tay ảo phạt góc"; labels["pen"] = "Pen (đặt ở quả bóng)"
        val out = labels.mapNotNull { (k, label) ->
            val arr = pos.optJSONArray(k) ?: return@mapNotNull null
            Pt(k, label, arr.getDouble(0).toFloat(), arr.getDouble(1).toFloat(), links[k])
        }
        for (i in 0 until acts.length()) {
            val a = acts.getJSONObject(i)
            val p = out.firstOrNull { it.key == a.optString("at") } ?: continue
            val combos = ConfigStore.combos(a).joinToString(" hoặc ") { ConfigStore.pretty(it) }
            p.acts.add(Triple(a.optString("name"), a.optString("dir", "tap"), combos.ifEmpty { "chưa gán" }))
            p.dists.add(if (a.has("dist")) a.getDouble("dist").toFloat() else -1f)
        }
        return out
    }

    private fun realSize(): Pair<Int, Int> {
        val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        val p = android.graphics.Point()
        @Suppress("DEPRECATION") d.getRealSize(p)
        return p.x to p.y
    }

    /** Bảng hiện các thao tác của điểm vừa chạm. */
    private val info: TextView by lazy {
        TextView(ctx).apply {
            textSize = 14f; setTextColor(Ui.TEXT)
            val p = Ui.dp(ctx, 14f); setPadding(p, p, p, p)
            background = Ui.bg(Color.argb(235, 22, 27, 34), 12f, Ui.ACCENT, ctx)
        }
    }

    private val dirName = mapOf("tap" to "Chạm", "up" to "Vuốt lên ↑", "down" to "Vuốt xuống ↓",
        "left" to "Vuốt trái ←", "right" to "Vuốt phải →", "to" to "Vuốt A → B")

    private fun showInfo(p: Pt) {
        val lines = if (p.acts.isEmpty()) listOf("Điểm cố định (không gán tổ hợp ở đây)")
            else p.acts.map { (name, dir, combos) -> "${dirName[dir] ?: dir}: $combos  ($name)" }
        info.text = p.label + "\n" + lines.joinToString("\n")
        info.visibility = View.VISIBLE
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openEditor() {
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        val cfg = ConfigStore.load(ctx)
        val pts = points(cfg)
        val (sw, sh) = realSize()
        val portrait = sw < sh

        val dot = Ui.dp(ctx, 26f).toFloat()
        val canvasView = object : View(ctx) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 255, 154, 60) }
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat() }
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 255, 255); strokeWidth = Ui.dp(ctx, 2f).toFloat() }
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = Ui.dp(ctx, 13f).toFloat(); textAlign = Paint.Align.CENTER
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
            }
            val loc = IntArray(2)
            var dragging: Pt? = null
            var downX = 0f
            var downY = 0f
            var moved = false

            fun sx(p: Pt): Float { getLocationOnScreen(loc); return p.fx * sw - loc[0] }
            fun sy(p: Pt): Float { getLocationOnScreen(loc); return p.fy * sh - loc[1] }

            val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(230, 255, 214, 150); strokeWidth = Ui.dp(ctx, 3f).toFloat(); strokeCap = Paint.Cap.ROUND
            }
            val swipe = (cfg.optDouble("swipeDist", 0.12) * minOf(sw, sh)).toFloat()

            fun drawArrow(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
                c.drawLine(x0, y0, x1, y1, arrow)
                val ang = Math.atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
                val hl = Ui.dp(ctx, 12f).toFloat()
                for (d in listOf(2.6, -2.6)) {
                    c.drawLine(x1, y1, (x1 + hl * Math.cos(ang + d)).toFloat(), (y1 + hl * Math.sin(ang + d)).toFloat(), arrow)
                }
            }

            override fun onDraw(c: Canvas) {
                c.drawColor(Color.argb(60, 0, 0, 0))
                if (portrait) return
                for (p in pts) p.linkTo?.let { k -> pts.firstOrNull { it.key == k }?.let { q -> drawArrow(c, sx(p), sy(p), sx(q), sy(q)) } }
                // Mũi tên = hướng và độ dài vuốt của từng thao tác
                for (p in pts) p.acts.forEachIndexed { i, (_, dir, _) ->
                    val v = dirOf(dir); if (v[0] == 0f && v[1] == 0f) return@forEachIndexed
                    val len = p.dists[i].let { if (it > 0) it * minOf(sw, sh) else swipe }
                    drawArrow(c, sx(p) + v[0] * dot, sy(p) + v[1] * dot, sx(p) + v[0] * len, sy(p) + v[1] * len)
                }
                for (p in pts) {
                    val x = sx(p); val y = sy(p)
                    c.drawCircle(x, y, dot, fill); c.drawCircle(x, y, dot, ring)
                    c.drawText(p.label, x, y + dot + label.textSize + 4, label)
                }
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (portrait) return true
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dragging = pts.minByOrNull { hypot(it.fx * sw - e.rawX, it.fy * sh - e.rawY) }
                            ?.takeIf { hypot(it.fx * sw - e.rawX, it.fy * sh - e.rawY) < dot * 2.2f }
                        downX = e.rawX; downY = e.rawY; moved = false
                    }
                    MotionEvent.ACTION_MOVE -> dragging?.let {
                        if (hypot(e.rawX - downX, e.rawY - downY) > dot / 2) moved = true
                        if (moved) { it.fx = (e.rawX / sw).coerceIn(0f, 1f); it.fy = (e.rawY / sh).coerceIn(0f, 1f); invalidate() }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val p = dragging
                        // Chạm (không kéo) vào một điểm: hiện các thao tác của điểm đó
                        if (p != null && !moved) showInfo(p) else if (p == null) info.visibility = View.GONE
                        dragging = null
                    }
                }
                return true
            }
        }

        val root = FrameLayout(ctx)
        root.addView(canvasView)
        info.visibility = View.GONE
        (info.parent as? android.view.ViewGroup)?.removeView(info)
        root.addView(info, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START).apply { topMargin = Ui.dp(ctx, 90f); leftMargin = Ui.dp(ctx, 24f) })
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dp(ctx, 10f); setPadding(p, p, p, p)
            background = Ui.bg(Color.argb(230, 22, 27, 34), 14f, Ui.LINE, ctx)
            addView(Ui.text(ctx, if (portrait) "Hãy mở game (màn hình ngang) rồi bấm ✎ lại." else "Kéo các vòng tròn vào đúng nút trong game", 14f),
                Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 12f) })
            if (!portrait) addView(Ui.button(ctx, "Mặc định") {
                val def = JSONObject(Config.DEFAULT).optJSONObject("pos") ?: JSONObject()
                for (p in pts) def.optJSONArray(p.key)?.let { p.fx = it.getDouble(0).toFloat(); p.fy = it.getDouble(1).toFloat() }
                info.visibility = View.GONE
                canvasView.invalidate()
            }, Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 8f) })
            addView(Ui.button(ctx, "Hủy") { close(false, cfg, pts) }, Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 8f) })
            if (!portrait) addView(Ui.button(ctx, "Lưu", primary = true) { close(true, cfg, pts) }, Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dp(ctx, 16f) })

        val lp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, true)
        runCatching { wm.addView(root, lp) }.onSuccess { editor = root }
    }

    private fun close(save: Boolean, cfg: JSONObject, pts: List<Pt>) {
        editor?.let { runCatching { wm.removeView(it) } }; editor = null
        if (!save) return
        val pos = cfg.optJSONObject("pos") ?: JSONObject().also { cfg.put("pos", it) }
        for (p in pts) pos.put(p.key, JSONArray(listOf(round3(p.fx), round3(p.fy))))
        ConfigStore.save(ctx, cfg)
        Thread { Bridge.reload(ctx) }.start()
        android.widget.Toast.makeText(ctx, "Đã lưu vị trí", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun round3(v: Float) = Math.round(v * 1000) / 1000.0
}
