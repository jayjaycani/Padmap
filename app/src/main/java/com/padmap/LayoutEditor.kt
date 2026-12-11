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
import android.widget.ScrollView
import android.widget.SeekBar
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
        /** Các thao tác dùng điểm này (trỏ thẳng vào cấu hình, chỉnh là đổi luôn). */
        val acts = ArrayList<JSONObject>()
    }

    /** Thông số chỉnh được của một điểm đặc biệt. */
    private class Param(val key: String, val name: String, val min: Double, val max: Double, val step: Double,
                        val unit: String, val def: Double)

    private val params = mapOf(
        "joystick" to listOf(
            Param("joystickRadius", "Biên độ", 0.05, 0.30, 0.01, "%", 0.16),
            Param("joySmoothMs", "Độ mượt", 0.0, 200.0, 10.0, "ms", 60.0),
            Param("deadzone", "Vùng chết", 0.05, 0.40, 0.01, "%", 0.15),
        ),
        "dash" to listOf(
            Param("flickDist", "Độ dài flick (cần phải)", 0.05, 0.40, 0.01, "%", 0.20),
            Param("flickTimeMs", "Thời gian flick", 20.0, 300.0, 10.0, "ms", 120.0),
        ),
        "aim" to listOf(
            Param("aimRadiusX", "Biên độ ngang", 0.05, 0.50, 0.01, "%", 0.30),
            Param("aimRadiusY", "Biên độ dọc", 0.10, 0.70, 0.01, "%", 0.45),
            Param("cursorSpeed", "Tốc độ con trỏ", 0.3, 4.0, 0.1, "x", 1.5),
        ),
        "pen" to listOf(
            Param("penRadiusX", "Biên độ ngang", 0.10, 0.70, 0.01, "%", 0.30),
            Param("penRadiusY", "Biên độ dọc", 0.10, 0.80, 0.01, "%", 0.50),
            Param("penFlickExtra", "Đoạn lướt khi thả", 0.0, 0.40, 0.01, "%", 0.15),
            Param("penReleaseRatio", "Độ nhạy buông cần", 0.2, 0.9, 0.05, "x", 0.6),
        ),
    )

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
            p.acts.add(a)
        }
        return out
    }

    private fun realSize(): Pair<Int, Int> {
        val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        val p = android.graphics.Point()
        @Suppress("DEPRECATION") d.getRealSize(p)
        return p.x to p.y
    }

    private val dirName = mapOf("tap" to "Chạm / giữ", "up" to "Vuốt lên ↑", "down" to "Vuốt xuống ↓",
        "left" to "Vuốt trái ←", "right" to "Vuốt phải →", "to" to "Vuốt A → B")

    /** Bảng chỉnh của điểm vừa chạm: thông số riêng của điểm + độ nhạy từng thao tác. */
    private var panel: ScrollView? = null
    private var selected: Pt? = null

    private fun fmt(v: Double, unit: String) = when (unit) {
        "%" -> "${Math.round(v * 100)}%"; "ms" -> "${Math.round(v)} ms"; else -> String.format("%.2fx", v)
    }

    /** Một thanh kéo. own=false nghĩa là đang theo giá trị chung (ghi "(chung)"). */
    private fun slider(name: String, value: Double, own: Boolean, min: Double, max: Double, step: Double, unit: String,
                       onChange: (Double) -> Unit) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, Ui.dp(ctx, 6f), 0, 0)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(Ui.text(ctx, name, 13f), Ui.lp(w = 0, weight = 1f))
        val v = Ui.text(ctx, fmt(value, unit) + if (own) "" else " (chung)", 13f, Ui.ACCENT, true)
        top.addView(v, Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(top)
        addView(SeekBar(ctx).apply {
            this.max = Math.round((max - min) / step).toInt()
            progress = Math.round((value.coerceIn(min, max) - min) / step).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val x = Math.round((min + p * step) * 1000) / 1000.0
                    v.text = fmt(x, unit); onChange(x)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        })
    }

    private fun showPanel(p: Pt, cfg: JSONObject, sw: Int, redraw: () -> Unit) {
        selected = p
        val sp = panel ?: return
        val box = sp.getChildAt(0) as LinearLayout
        box.removeAllViews()
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(ctx, p.label, 16f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        head.addView(Ui.text(ctx, "✕", 18f, Ui.MUTED, true).apply {
            setPadding(Ui.dp(ctx, 12f), 0, Ui.dp(ctx, 4f), 0)
            setOnClickListener { hidePanel(); redraw() }
        })
        box.addView(head)

        // Thông số riêng của điểm (joystick, phạt góc, pen, flick)
        params[p.key]?.let { list ->
            if (p.key == "dash" && !ConfigStore.isEfootball(ctx)) return@let
            for (pr in list) {
                val cur = cfg.optDouble(pr.key, pr.def)
                box.addView(slider(pr.name, cur, true, pr.min, pr.max, pr.step, pr.unit) { x ->
                    if (pr.unit == "ms") cfg.put(pr.key, x.toLong()) else cfg.put(pr.key, x); redraw()
                })
            }
        }

        // Từng thao tác ở điểm này
        val gDist = cfg.optDouble("swipeDist", 0.12)
        val gTime = cfg.optDouble("swipeTimeMs", 300.0)
        for (a in p.acts) {
            val dir = a.optString("dir", "tap")
            val combos = ConfigStore.combos(a).joinToString(" / ") { ConfigStore.pretty(it) }.ifEmpty { "chưa gán" }
            box.addView(Ui.text(ctx, a.optString("name"), 14f, Ui.TEXT, true).apply { setPadding(0, Ui.dp(ctx, 12f), 0, 0) })
            box.addView(Ui.text(ctx, "${dirName[dir] ?: dir} · $combos", 12f, Ui.MUTED))
            if (dir == "tap" || a.optString("id") == "dash") continue
            val own = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            fun build() {
                own.removeAllViews()
                if (dir != "to") own.addView(slider("Độ dài vuốt", a.optDouble("dist", gDist), a.has("dist"),
                    0.03, 0.40, 0.01, "%") { x -> a.put("dist", x); redraw() })
                own.addView(slider("Thời gian vuốt hết", a.optDouble("timeMs", gTime), a.has("timeMs"),
                    30.0, 800.0, 10.0, "ms") { x -> a.put("timeMs", x.toLong()) })
                if (a.has("dist") || a.has("timeMs")) own.addView(Ui.text(ctx, "↺ Về độ nhạy chung", 13f, Ui.ACCENT, true).apply {
                    setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 2f))
                    setOnClickListener { a.remove("dist"); a.remove("timeMs"); build(); redraw() }
                })
            }
            build()
            box.addView(own)
        }
        if (params[p.key] == null && p.acts.isEmpty())
            box.addView(Ui.text(ctx, "Điểm này không có thông số để chỉnh.", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        if (p.acts.isNotEmpty())
            box.addView(Ui.text(ctx, "Đổi nút, đổi tên, thêm thao tác: vào Bố trí nút trong app.", 12f, Ui.MUTED)
                .apply { setPadding(0, Ui.dp(ctx, 10f), 0, 0) })

        // Đặt bảng ở phía đối diện với điểm để không che nó
        (sp.layoutParams as FrameLayout.LayoutParams).gravity =
            (if (p.fx > 0.5f) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
        sp.requestLayout()
        sp.visibility = View.VISIBLE
        sp.scrollTo(0, 0)
    }

    private fun hidePanel() { panel?.visibility = View.GONE; selected = null }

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
            val range = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(200, 120, 200, 255); style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat()
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 12f), 0f)
            }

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
                val gSwipe = cfg.optDouble("swipeDist", 0.12)
                for (p in pts) for (a in p.acts) {
                    val v = dirOf(a.optString("dir", "tap")); if (v[0] == 0f && v[1] == 0f) continue
                    val len = (a.optDouble("dist", gSwipe) * minOf(sw, sh)).toFloat()
                    drawArrow(c, sx(p) + v[0] * dot, sy(p) + v[1] * dot, sx(p) + v[0] * len, sy(p) + v[1] * len)
                }
                // Biên độ của điểm đang chọn (vòng tròn / elip)
                selected?.let { p ->
                    val (rx, ry) = when (p.key) {
                        "joystick" -> cfg.optDouble("joystickRadius", 0.16) * sh to cfg.optDouble("joystickRadius", 0.16) * sh
                        "aim" -> cfg.optDouble("aimRadiusX", 0.3) * sw to cfg.optDouble("aimRadiusY", 0.45) * sh
                        "pen" -> cfg.optDouble("penRadiusX", 0.3) * sw to cfg.optDouble("penRadiusY", 0.5) * sh
                        "dash" -> if (ConfigStore.isEfootball(ctx)) cfg.optDouble("flickDist", 0.2) * sh to cfg.optDouble("flickDist", 0.2) * sh else 0.0 to 0.0
                        else -> 0.0 to 0.0
                    }
                    if (rx > 0) c.drawOval(sx(p) - rx.toFloat(), sy(p) - ry.toFloat(), sx(p) + rx.toFloat(), sy(p) + ry.toFloat(), range)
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
                        if (p != null && !moved) showPanel(p, cfg, sw) { invalidate() }
                        else if (p == null) hidePanel()
                        invalidate()
                        dragging = null
                    }
                }
                return true
            }
        }

        val root = FrameLayout(ctx)
        root.addView(canvasView)
        selected = null
        val sp = ScrollView(ctx).apply {
            visibility = View.GONE
            background = Ui.bg(Color.argb(240, 22, 27, 34), 14f, Ui.ACCENT, ctx)
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = Ui.dp(ctx, 14f); setPadding(p, p, p, p)
            }
            addView(box)
        }
        panel = sp
        root.addView(sp, FrameLayout.LayoutParams(Ui.dp(ctx, 300f), (minOf(sw, sh) * 0.78f).toInt(),
            Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.dp(ctx, 16f); rightMargin = Ui.dp(ctx, 16f); topMargin = Ui.dp(ctx, 40f) })
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val p = Ui.dp(ctx, 10f); setPadding(p, p, p, p)
            background = Ui.bg(Color.argb(230, 22, 27, 34), 14f, Ui.LINE, ctx)
            addView(Ui.text(ctx, if (portrait) "Hãy mở game (màn hình ngang) rồi bấm ✎ lại."
                else "${ConfigStore.activeGame(ctx).name}: kéo để đặt vị trí · chạm để chỉnh thông số", 14f),
                Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 12f) })
            if (!portrait) addView(Ui.button(ctx, "Mặc định") {
                val def = JSONObject(ConfigStore.defaultText(ctx)).optJSONObject("pos") ?: JSONObject()
                for (p in pts) def.optJSONArray(p.key)?.let { p.fx = it.getDouble(0).toFloat(); p.fy = it.getDouble(1).toFloat() }
                hidePanel()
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
        android.widget.Toast.makeText(ctx, "Đã lưu vị trí và thông số", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun round3(v: Float) = Math.round(v * 1000) / 1000.0
}
