package com.padmap

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.text.InputType
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.hypot

/**
 * Bút nổi ✎ trên game. Kéo đi đâu cũng được; kéo xuống dấu X đỏ ở cuối màn hình để ẩn.
 * Bấm vào thì mở trình chỉnh ngay trên game: kéo điểm chạm, thêm nút (một nút nhiều hướng vuốt),
 * gán tổ hợp bằng tay cầm, đổi tên, chia nút theo layout (đá thường, phạt góc, penalty…).
 */
class LayoutEditor(private val ctx: Context) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private var floater: View? = null
    private var trash: View? = null
    private var editor: View? = null

    private fun overlayParams(w: Int, h: Int, touchable: Boolean, focusable: Boolean = false) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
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
        if (focusable) softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
    }

    private fun realSize(): Pair<Int, Int> {
        val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        val p = android.graphics.Point()
        @Suppress("DEPRECATION") d.getRealSize(p)
        return p.x to p.y
    }

    private fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    // =====================================================================
    // Bút nổi
    // =====================================================================

    /** Hiện bút nổi. force = người dùng chủ động mở (hiện lại cả khi đã kéo vào X trước đó). */
    @SuppressLint("ClickableViewAccessibility")
    fun showFloater(force: Boolean = false) {
        if (force) prefs.edit().putBoolean("floaterOn", true).apply()
        if (!prefs.getBoolean("floaterOn", true)) return
        if (floater != null || editor != null) return
        val size = Ui.dp(ctx, 52f)
        val v = TextView(ctx).apply {
            text = "✎"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Ui.ON_ACCENT)
            background = Ui.bg(Ui.ACCENT, 26f, null, ctx)
            contentDescription = "Chỉnh nút trên game"
        }
        val lp = overlayParams(size, size, true).apply {
            x = prefs.getInt("floaterX", Ui.dp(ctx, 12f)); y = prefs.getInt("floaterY", Ui.dp(ctx, 120f))
        }
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && hypot(e.rawX - downX, e.rawY - downY) > slop) { dragging = true; showTrash() }
                    if (dragging) {
                        lp.x = startX + (e.rawX - downX).toInt(); lp.y = startY + (e.rawY - downY).toInt()
                        runCatching { wm.updateViewLayout(v, lp) }
                        trashHot(overTrash(lp, size))
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val drop = overTrash(lp, size)
                        hideTrash()
                        if (drop) {
                            prefs.edit().putBoolean("floaterOn", false).apply()
                            runCatching { wm.removeView(v) }; floater = null
                            toast("Đã ẩn bút chỉnh. Muốn hiện lại: vào trò chơi > Chỉnh vị trí & thông số.")
                        } else prefs.edit().putInt("floaterX", lp.x).putInt("floaterY", lp.y).apply()
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) openEditor()
                }
            }
            true
        }
        runCatching { wm.addView(v, lp) }.onSuccess { floater = v; pollStatus(v) }
    }

    /** Chấm trạng thái trên nút ✎: xanh = đang map, vàng = mất tay cầm (đang chờ), xám = đang tắt. */
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    private fun pollStatus(v: TextView) {
        val r = object : Runnable {
            override fun run() {
                if (floater !== v) return
                val s = Bridge.svc
                thread {
                    val st = if (s == null || !Bridge.running) "stopped" else try { s.status() } catch (_: Throwable) { "stopped" }
                    ui.post {
                        val dot = when (st) { "running" -> Color.rgb(76, 214, 120); "waiting" -> Color.rgb(255, 205, 70); else -> Color.rgb(140, 148, 160) }
                        val base = Ui.bg(Ui.ACCENT, 26f, null, ctx)
                        val mark = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(dot)
                            setStroke(Ui.dp(ctx, 2f), Color.rgb(22, 27, 34))
                        }
                        val sz = Ui.dp(ctx, 52f); val d = Ui.dp(ctx, 15f)
                        v.background = android.graphics.drawable.LayerDrawable(arrayOf(base, mark)).apply {
                            setLayerInset(1, sz - d, 0, 0, sz - d)
                        }
                    }
                }
                ui.postDelayed(this, 2000)
            }
        }
        ui.post(r)
    }

    fun hideAll() {
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        hideTrash()
        editor?.let { runCatching { wm.removeView(it) } }; editor = null
    }

    // ----- Dấu X đỏ ở cuối màn hình: thả bút vào đây để ẩn -----

    private var trashLp: WindowManager.LayoutParams? = null
    private var trashIsHot = false

    private fun showTrash() {
        if (trash != null) return
        val (sw, sh) = realSize()
        val size = Ui.dp(ctx, 72f)
        val v = object : View(ctx) {
            val circle = Paint(Paint.ANTI_ALIAS_FLAG)
            val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; strokeWidth = Ui.dp(ctx, 3f).toFloat(); strokeCap = Paint.Cap.ROUND
            }
            override fun onDraw(c: Canvas) {
                val r = width / 2f
                circle.color = if (trashIsHot) Color.argb(220, 230, 50, 50) else Color.argb(110, 230, 50, 50)
                c.drawCircle(r, r, if (trashIsHot) r else r * 0.82f, circle)
                val k = r * 0.32f
                cross.alpha = if (trashIsHot) 255 else 170
                c.drawLine(r - k, r - k, r + k, r + k, cross); c.drawLine(r + k, r - k, r - k, r + k, cross)
            }
        }
        val lp = overlayParams(size, size, false).apply { x = (sw - size) / 2; y = sh - size - Ui.dp(ctx, 28f) }
        trashLp = lp; trashIsHot = false
        runCatching { wm.addView(v, lp) }.onSuccess { trash = v }
    }

    private fun trashHot(hot: Boolean) {
        if (hot == trashIsHot) return
        trashIsHot = hot; trash?.invalidate()
    }

    private fun overTrash(lp: WindowManager.LayoutParams, size: Int): Boolean {
        val t = trashLp ?: return false
        val ts = Ui.dp(ctx, 72f)
        return hypot((lp.x + size / 2f) - (t.x + ts / 2f), (lp.y + size / 2f) - (t.y + ts / 2f)) < ts * 0.8f
    }

    private fun hideTrash() {
        trash?.let { runCatching { wm.removeView(it) } }; trash = null; trashLp = null
    }

    // =====================================================================
    // Trình chỉnh trên game
    // =====================================================================

    private class Pt(val key: String, val label: String, val linkTo: String?) {
        /** Các thao tác bắt đầu ở điểm này (trỏ thẳng vào cấu hình, chỉnh là đổi luôn). */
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
            Param("joyReleaseMag", "Dừng gọn khi buông (0 = tắt)", 0.0, 0.8, 0.05, "%", 0.5),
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

    /** Điểm cố định: không đổi tên / thêm hướng / xóa. */
    private val fixedKeys = setOf("joystick", "dash", "aim", "pen")

    private val dirs = listOf("tap" to "Chạm / giữ", "up" to "Vuốt lên ↑", "down" to "Vuốt xuống ↓",
        "left" to "Vuốt trái ←", "right" to "Vuốt phải →", "to" to "Vuốt A → B")
    private fun dirName(d: String) = dirs.firstOrNull { it.first == d }?.second ?: d

    private lateinit var cfg: JSONObject
    /** Layout đang xem: null = tất cả. */
    private var tab: String? = null
    private var selected: String? = null
    private var pts: List<Pt> = emptyList()
    private var pausedMapping = false
    /** Bản đang chỉnh dở khi màn chỉnh bị đóng tự động (xoay dọc, tắt màn hình). */
    private var draft: JSONObject? = null
    private val pad = PadCapture()

    private lateinit var canvasView: View
    private lateinit var panel: ScrollView
    private lateinit var panelBox: LinearLayout
    private lateinit var tabsBox: LinearLayout
    private lateinit var modal: FrameLayout

    private fun pos(): JSONObject = cfg.optJSONObject("pos") ?: JSONObject().also { cfg.put("pos", it) }
    private fun fx(k: String) = pos().optJSONArray(k)?.optDouble(0, 0.5)?.toFloat() ?: 0.5f
    private fun fy(k: String) = pos().optJSONArray(k)?.optDouble(1, 0.5)?.toFloat() ?: 0.5f
    private fun setPos(k: String, x: Float, y: Float) =
        pos().put(k, JSONArray(listOf(Math.round(x * 1000) / 1000.0, Math.round(y * 1000) / 1000.0)))

    private fun sizes(): JSONObject = cfg.optJSONObject("sizes") ?: JSONObject().also { cfg.put("sizes", it) }
    private fun sizeOf(k: String) = (cfg.optJSONObject("sizes")?.optDouble(k, 1.0) ?: 1.0).toFloat()
    /** Giá trị mặc định của một thông số (theo bộ mặc định của trò). */
    private fun defOf(key: String, fallback: Double) = JSONObject(ConfigStore.defaultText(ctx)).optDouble(key, fallback)

    private fun allActs(): List<JSONObject> = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    private fun visible(a: JSONObject): Boolean {
        val t = tab ?: return true
        val m = a.optString("mode", "all")
        return m == "all" || m == t
    }

    /** Các điểm hiện ở layout đang xem. */
    private fun buildPoints(): List<Pt> {
        val p = pos()
        val order = LinkedHashMap<String, Pt>()
        fun add(k: String, link: String? = null): Pt? {
            if (!p.has(k)) return null
            return order.getOrPut(k) { Pt(k, ConfigStore.pointName(cfg, k), link) }
        }
        add("joystick")
        for (a in allActs()) {
            if (!visible(a)) continue
            val at = a.optString("at"); if (at.isEmpty()) continue
            val to = a.optString("to").takeIf { a.optString("dir") == "to" && it.isNotEmpty() }
            val pt = order[at] ?: add(at, to) ?: continue
            pt.acts.add(a)
            if (to != null) add(to)
        }
        // Mũi tên A -> B: điểm A có thể đã được thêm trước khi biết điểm B
        val links = allActs().filter { visible(it) && it.optString("dir") == "to" }.associate { it.optString("at") to it.optString("to") }
        val out = order.values.map { pt -> if (pt.linkTo == null && links[pt.key] != null) Pt(pt.key, pt.label, links[pt.key]).also { it.acts.addAll(pt.acts) } else pt }
            .toMutableList()
        if (tab == null || tab == "corner") add("aim")?.let { if (out.none { o -> o.key == "aim" }) out.add(it) }
        if (tab == null || tab == "penalty") add("pen")?.let { if (out.none { o -> o.key == "pen" }) out.add(it) }
        return out
    }

    /** Thứ co giãn được bằng 2 ngón ở điểm [k]: (đối tượng, khóa, giá trị gốc) + khoảng cho phép. */
    private fun pinchTargets(k: String): Pair<List<Triple<JSONObject, String, Double>>, Pair<Double, Double>> {
        fun c(key: String, def: Double) = Triple(cfg, key, cfg.optDouble(key, def))
        return when (k) {
            "joystick" -> listOf(c("joystickRadius", 0.16)) to (0.05 to 0.30)
            "aim" -> listOf(c("aimRadiusX", 0.3), c("aimRadiusY", 0.45)) to (0.05 to 0.70)
            "pen" -> listOf(c("penRadiusX", 0.3), c("penRadiusY", 0.5)) to (0.10 to 0.80)
            "dash" -> (if (ConfigStore.isEfootball(ctx)) listOf(c("flickDist", 0.2)) else emptyList()) to (0.05 to 0.40)
            else -> {
                val g = cfg.optDouble("swipeDist", 0.12)
                // Cả cụm hướng vuốt của điểm này cùng co giãn
                val swipes = (pts.firstOrNull { it.key == k }?.acts ?: emptyList<JSONObject>())
                    .filter { it.optString("dir", "tap") in setOf("up", "down", "left", "right") }
                    .map { Triple(it, "dist", it.optDouble("dist", g)) }
                // Nút chỉ chạm (không có mũi tên): 2 ngón co giãn vòng tròn
                if (swipes.isEmpty()) listOf(Triple(sizes(), k, sizeOf(k).toDouble())) to (0.5 to 3.0)
                else swipes to (0.03 to 0.40)
            }
        }
    }

    private fun refresh() {
        pts = buildPoints()
        if (selected != null && pts.none { it.key == selected }) hidePanel()
        renderTabs()
        selected?.let { k -> pts.firstOrNull { it.key == k }?.let { showPanel(it) } }
        canvasView.invalidate()
    }

    // ----- Mở / đóng -----

    @SuppressLint("ClickableViewAccessibility")
    private fun openEditor() {
        realSize().let { (w, h) ->
            if (w < h) { toast("Mở game (màn hình ngang) rồi bấm ✎ để chỉnh"); return }
        }
        floater?.let { runCatching { wm.removeView(it) } }; floater = null
        // Tạm dừng map phím: để tay cầm gửi nút cho trình chỉnh (gán tổ hợp) và không chạm nhầm vào game
        val s = Bridge.svc
        if (Bridge.running && s != null) {
            pausedMapping = true; Bridge.running = false
            thread { try { s.stop() } catch (_: Throwable) {} }
        }
        val d = draft; draft = null
        if (d != null) { cfg = d; toast("Đã mở lại bản đang chỉnh dở") }
        else { cfg = ConfigStore.load(ctx); cfg.put("pos", ConfigStore.fitPos(ctx, cfg)) }
        tab = null; selected = null
        val (sw, sh) = realSize()
        val portrait = sw < sh
        // Màn to (tablet) thì vòng tròn to theo, cho khớp cỡ nút trong game
        val shortDp = minOf(sw, sh) / ctx.resources.displayMetrics.density
        val dot = Ui.dp(ctx, 26f) * (shortDp / 400f).coerceIn(1f, 1.8f)

        canvasView = object : View(ctx) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 255, 154, 60) }
            val fillSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(210, 80, 170, 255) }
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat() }
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = Ui.dp(ctx, 13f).toFloat(); textAlign = Paint.Align.CENTER
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
            }
            val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(230, 255, 214, 150); strokeWidth = Ui.dp(ctx, 3f).toFloat(); strokeCap = Paint.Cap.ROUND
            }
            val range = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(200, 120, 200, 255); style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat()
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 12f), 0f)
            }
            val loc = IntArray(2)
            var dragging: String? = null
            var downX = 0f; var downY = 0f; var moved = false
            var ambiguous: List<Pt> = emptyList()

            fun sx(k: String): Float { getLocationOnScreen(loc); return fx(k) * sw - loc[0] }
            fun sy(k: String): Float { getLocationOnScreen(loc); return fy(k) * sh - loc[1] }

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
                for (p in pts) p.linkTo?.let { k -> if (pos().has(k)) drawArrow(c, sx(p.key), sy(p.key), sx(k), sy(k)) }
                val gSwipe = cfg.optDouble("swipeDist", 0.12)
                for (p in pts) for (a in p.acts) {
                    val v = dirOf(a.optString("dir", "tap")); if (v[0] == 0f && v[1] == 0f) continue
                    val len = (a.optDouble("dist", gSwipe) * minOf(sw, sh)).toFloat()
                    drawArrow(c, sx(p.key) + v[0] * dot, sy(p.key) + v[1] * dot, sx(p.key) + v[0] * len, sy(p.key) + v[1] * len)
                }
                selected?.let { k ->
                    val (rx, ry) = when (k) {
                        "joystick" -> cfg.optDouble("joystickRadius", 0.16) * sh to cfg.optDouble("joystickRadius", 0.16) * sh
                        "aim" -> cfg.optDouble("aimRadiusX", 0.3) * sw to cfg.optDouble("aimRadiusY", 0.45) * sh
                        "pen" -> cfg.optDouble("penRadiusX", 0.3) * sw to cfg.optDouble("penRadiusY", 0.5) * sh
                        "dash" -> if (ConfigStore.isEfootball(ctx)) cfg.optDouble("flickDist", 0.2) * sh to cfg.optDouble("flickDist", 0.2) * sh else 0.0 to 0.0
                        else -> 0.0 to 0.0
                    }
                    if (rx > 0) c.drawOval(sx(k) - rx.toFloat(), sy(k) - ry.toFloat(), sx(k) + rx.toFloat(), sy(k) + ry.toFloat(), range)
                }
                // Nút đang chọn vẽ sau cùng (nằm trên) và khác màu
                for (p in pts.sortedBy { it.key == selected }) {
                    val x = sx(p.key); val y = sy(p.key)
                    val rr = dot * sizeOf(p.key)
                    c.drawCircle(x, y, rr, if (p.key == selected) fillSel else fill); c.drawCircle(x, y, rr, ring)
                    c.drawText(p.label, x, y + rr + label.textSize + 4, label)
                }
            }

            // Chụm / kéo 2 ngón: co giãn biên độ của điểm đang chọn
            var pinch0 = 0f
            var pinchBase: List<Triple<JSONObject, String, Double>> = emptyList()
            var pinchRange = 0.0 to 1.0
            fun span(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

            fun pinchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        dragging = null; moved = true; ambiguous = emptyList()
                        val k = selected
                        if (k == null) { if (pinch0 == 0f) toast("Chạm chọn một điểm trước, rồi dùng 2 ngón để co giãn"); pinch0 = -1f; return true }
                        val t = pinchTargets(k)
                        pinchBase = t.first; pinchRange = t.second
                        pinch0 = if (pinchBase.isEmpty()) -1f else span(e)
                    }
                    MotionEvent.ACTION_MOVE -> if (pinch0 > 0f && e.pointerCount >= 2) {
                        val f = span(e) / pinch0
                        for ((o, key, base) in pinchBase)
                            o.put(key, Math.round((base * f).coerceIn(pinchRange.first, pinchRange.second) * 1000) / 1000.0)
                        invalidate()
                    }
                    MotionEvent.ACTION_POINTER_UP -> if (pinch0 > 0f) {
                        pinch0 = 0f
                        pts.firstOrNull { it.key == selected }?.let { if (panel.visibility == View.VISIBLE) showPanel(it) }
                    }
                }
                return true
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (portrait) return true
                if (e.pointerCount >= 2 || e.actionMasked == MotionEvent.ACTION_POINTER_UP) return pinchEvent(e)
                if (e.actionMasked == MotionEvent.ACTION_DOWN) pinch0 = 0f
                if (pinch0 != 0f) { if (e.actionMasked == MotionEvent.ACTION_UP) { pinch0 = 0f; dragging = null }; return true }
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val cands = pts.map { it to hypot(fx(it.key) * sw - e.rawX, fy(it.key) * sh - e.rawY) }
                            .filter { it.second < dot * 1.8f * maxOf(1f, sizeOf(it.first.key)) }.sortedBy { it.second }.map { it.first }
                        ambiguous = emptyList()
                        dragging = when {
                            cands.isEmpty() -> null
                            cands.any { it.key == selected } -> selected
                            cands.size == 1 -> cands[0].key
                            else -> { ambiguous = cands; null }
                        }
                        downX = e.rawX; downY = e.rawY; moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (hypot(e.rawX - downX, e.rawY - downY) > dot / 2) moved = true
                        val k = dragging
                        if (k == null && moved && ambiguous.isNotEmpty()) {
                            // Kéo luôn ở chỗ hai nút đè nhau: hỏi muốn kéo nút nào
                            val list = ambiguous; ambiguous = emptyList()
                            chooser(list, e.rawX, e.rawY)
                        }
                        if (k != null && moved) { setPos(k, (e.rawX / sw).coerceIn(0f, 1f), (e.rawY / sh).coerceIn(0f, 1f)); invalidate() }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val k = dragging
                        when {
                            k != null && !moved -> pts.firstOrNull { it.key == k }?.let { selected = k; showPanel(it) }
                            k == null && ambiguous.isNotEmpty() -> chooser(ambiguous, e.rawX, e.rawY)
                            k == null && !moved -> hidePanel()
                        }
                        ambiguous = emptyList()
                        dragging = null
                        invalidate()
                    }
                }
                return true
            }
        }

        // Gốc cửa sổ: nhận nút tay cầm để gán tổ hợp (và nuốt nút B để không thành nút Back)
        val root = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (pad.handleKey(e)) return true
                // Nút Back luôn thoát được: đóng hộp / bảng trước, rồi tới màn chỉnh
                if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (e.action == KeyEvent.ACTION_UP) when {
                        modal.visibility == View.VISIBLE -> hideModal()
                        panel.visibility == View.VISIBLE -> { hidePanel(); canvasView.invalidate() }
                        else -> autoClose()
                    }
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
            override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
                super.onSizeChanged(w, h, ow, oh)
                // Thoát game / màn hình về dọc: tự đóng để không kẹt, giữ bản đang chỉnh
                if (w in 1 until h) post { autoClose() }
            }
            override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean =
                if (pad.handleMotion(e)) true else super.dispatchGenericMotionEvent(e)
        }
        root.isFocusable = true; root.isFocusableInTouchMode = true
        root.addView(canvasView)

        panel = ScrollView(ctx).apply {
            visibility = View.GONE
            background = Ui.bg(Color.argb(240, 22, 27, 34), 14f, Ui.ACCENT, ctx)
            panelBox = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = Ui.dp(ctx, 14f); setPadding(p, p, p, p)
            }
            addView(panelBox)
        }
        root.addView(panel, FrameLayout.LayoutParams(Ui.dp(ctx, 320f), (minOf(sw, sh) * 0.74f).toInt(),
            Gravity.START or Gravity.BOTTOM).apply { leftMargin = Ui.dp(ctx, 16f); rightMargin = Ui.dp(ctx, 16f); bottomMargin = Ui.dp(ctx, 12f) })

        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            val p = Ui.dp(ctx, 8f); setPadding(p, p, p, p)
            background = Ui.bg(Color.argb(230, 22, 27, 34), 14f, Ui.LINE, ctx)
        }
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(Ui.text(ctx, if (portrait) "Hãy mở game (màn hình ngang) rồi bấm ✎ lại."
            else "${ConfigStore.activeGame(ctx).name}: kéo để đặt · chạm để chỉnh", 13f),
            Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 10f) })
        fun barBtn(t: String, primary: Boolean = false, f: () -> Unit) =
            bar.addView(Ui.button(ctx, t, primary, f).apply { minHeight = Ui.dp(ctx, 40f); textSize = 14f },
                Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
        if (!portrait) {
            barBtn("+ Nút") { addPoint() }
            barBtn("Mặc định") { askResetAll() }
        }
        barBtn("Hủy") { close(false) }
        if (!portrait) barBtn("Lưu", true) { close(true) }
        top.addView(bar)
        if (!portrait) {
            tabsBox = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(tabsBox) },
                Ui.lp(w = WRAP_CONTENT, top = Ui.dp(ctx, 6f)))
        } else tabsBox = LinearLayout(ctx)
        root.addView(top, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = Ui.dp(ctx, 10f) })

        modal = FrameLayout(ctx).apply {
            visibility = View.GONE
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            isClickable = true
            setOnClickListener { hideModal() }
        }
        root.addView(modal, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val lp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, true, focusable = true)
        runCatching { wm.addView(root, lp) }.onSuccess { editor = root; root.requestFocus() }
        refresh()
    }

    /** Đóng màn chỉnh mà không mất gì: giữ bản đang chỉnh để mở lại. Gọi từ Back, xoay dọc, tắt màn hình, thông báo. */
    fun autoClose() {
        if (editor == null) return
        if (::cfg.isInitialized) draft = cfg
        close(false)
        if (draft != null) toast("Đã đóng màn chỉnh. Bấm ✎ để chỉnh tiếp (chưa lưu).")
    }

    fun editorOpen() = editor != null

    private fun close(save: Boolean) {
        pad.onCombo = null
        editor?.let { runCatching { wm.removeView(it) } }; editor = null
        if (save) {
            draft = null
            ConfigStore.syncModes(cfg)
            cfg.optJSONObject("pos")?.let { ConfigStore.storePos(ctx, cfg, it) }
            ConfigStore.save(ctx, cfg)
            toast("Đã lưu")
        }
        if (pausedMapping) {
            pausedMapping = false
            Bridge.running = true
            thread { Bridge.reload(ctx) }
        }
        showFloater()
    }

    /** Mặc định tổng: hỏi về mức nào. */
    private fun askResetAll() {
        val b = box()
        b.addView(Ui.text(ctx, "Đưa về mặc định", 16f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "Chọn mức. Chưa lưu cho tới khi bấm Lưu; bấm Hủy là bỏ.", 14f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 14f)) })
        b.addView(Ui.button(ctx, "Vị trí và thông số", true) { hideModal(); resetPositions() }, Ui.lp())
        b.addView(Ui.text(ctx, "Vị trí, biên độ, cỡ vòng, độ nhạy từng hướng về gốc. Giữ nút đã gán và nút tự tạo.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 12f)) })
        b.addView(Ui.button(ctx, "Toàn bộ như mới cài") { hideModal(); resetEverything() }, Ui.lp())
        b.addView(Ui.text(ctx, "Xóa cả nút tự tạo, layout thêm và nút đã gán lại; trò về đúng bộ gốc.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 10f)) })
        b.addView(Ui.button(ctx, "Thôi") { hideModal() }, Ui.lp())
        showModal(b)
    }

    /** Toàn bộ về bộ gốc của trò (eFootball: bộ có sẵn; trò tự tạo: trống). */
    private fun resetEverything() {
        val def = JSONObject(ConfigStore.defaultText(ctx))
        def.put("pos", ConfigStore.fitPos(ctx, def))
        // Giữ nhận dạng tay cầm / thiết bị, còn lại thay hết
        for (k in listOf("deviceName", "axes", "buttons")) cfg.opt(k)?.let { def.put(k, it) }
        cfg = def
        hidePanel(); tab = null
        renderTabs()
        toast("Đã đưa toàn bộ về như mới cài (bấm Lưu để giữ, Hủy để bỏ)")
        refresh()
    }

    /** Mặc định riêng một điểm: vị trí, thông số, cỡ vòng, độ nhạy các hướng của nó. */
    private fun resetPoint(p: Pt) {
        ConfigStore.fitPos(ctx, JSONObject(ConfigStore.defaultText(ctx))).optJSONArray(p.key)
            ?.let { setPos(p.key, it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) }
        params[p.key]?.forEach { pr -> cfg.put(pr.key, defOf(pr.key, pr.def)) }
        cfg.optJSONObject("sizes")?.remove(p.key)
        for (a in p.acts) { a.remove("dist"); a.remove("timeMs") }
        toast("Đã đưa \"${p.label}\" về mặc định")
        refresh()
        pts.firstOrNull { it.key == p.key }?.let { showPanel(it) }
    }

    private fun resetPositions() {
        val def = ConfigStore.fitPos(ctx, JSONObject(ConfigStore.defaultText(ctx)))
        for (p in pts) def.optJSONArray(p.key)?.let { setPos(p.key, it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) }
        // Biên độ joystick / phạt góc / pen / flick và cỡ vòng tròn cũng về mặc định
        for (list in params.values) for (pr in list) cfg.put(pr.key, defOf(pr.key, pr.def))
        cfg.remove("sizes")
        for (a in allActs()) { a.remove("dist"); a.remove("timeMs") }
        toast("Đã đưa vị trí, biên độ và cỡ vòng tròn về mặc định (bấm Hủy nếu muốn bỏ)")
        refresh()
    }

    // ----- Hộp nổi (gán tổ hợp, hỏi xác nhận, chọn nút bị đè) -----

    private fun box(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(ctx, 18f); setPadding(p, p, p, p)
        background = Ui.bg(Ui.CARD, 16f, Ui.LINE, ctx)
        isClickable = true // chạm trong hộp không đóng hộp
    }

    private fun showModal(content: View, x: Float? = null, y: Float? = null) {
        modal.removeAllViews()
        val lp = if (x == null || y == null) FrameLayout.LayoutParams(Ui.dp(ctx, 360f), WRAP_CONTENT, Gravity.CENTER)
        else FrameLayout.LayoutParams(Ui.dp(ctx, 240f), WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            val (sw, sh) = realSize()
            leftMargin = (x.toInt() + Ui.dp(ctx, 20f)).coerceAtMost(sw - Ui.dp(ctx, 250f)).coerceAtLeast(0)
            topMargin = (y.toInt() - Ui.dp(ctx, 60f)).coerceIn(0, (sh - Ui.dp(ctx, 220f)).coerceAtLeast(0))
        }
        modal.addView(content, lp)
        modal.visibility = View.VISIBLE
    }

    private fun hideModal() {
        pad.onCombo = null
        modal.visibility = View.GONE; modal.removeAllViews()
    }

    private fun confirm(title: String, msg: String, yes: String, onYes: () -> Unit) {
        val b = box()
        b.addView(Ui.text(ctx, title, 16f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, msg, 14f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 14f)) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Ui.button(ctx, "Thôi") { hideModal() }, Ui.lp(w = 0, weight = 1f))
        row.addView(LinearLayout(ctx), Ui.lp(w = Ui.dp(ctx, 10f)))
        row.addView(Ui.button(ctx, yes, true) { hideModal(); onYes() }, Ui.lp(w = 0, weight = 1f))
        b.addView(row)
        showModal(b)
    }

    /** Hai nút đè lên nhau: hiện tên từng nút để chọn đúng nút muốn kéo / chỉnh. */
    private fun chooser(cands: List<Pt>, x: Float, y: Float) {
        val b = box()
        b.addView(Ui.text(ctx, "Bạn muốn chọn nút nào?", 15f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "Nút được chọn sẽ nằm trên cùng, kéo ở chỗ chồng nhau sẽ di chuyển nút đó.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 8f)) })
        for (p in cands) b.addView(Ui.button(ctx, p.label) {
            hideModal(); selected = p.key; showPanel(p); canvasView.invalidate()
        }, Ui.lp(top = Ui.dp(ctx, 6f)))
        showModal(b, x, y)
    }

    // ----- Thanh layout -----

    private fun renderTabs() {
        tabsBox.removeAllViews()
        fun chip(t: String, on: Boolean, f: () -> Unit) {
            val v = TextView(ctx).apply {
                text = t; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
                background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD, 10f, if (on) null else Ui.LINE, ctx)
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 6f), Ui.dp(ctx, 12f), Ui.dp(ctx, 6f))
                setOnClickListener { f() }
            }
            tabsBox.addView(v, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
        }
        chip("Tất cả", tab == null) { tab = null; refresh() }
        for (l in ConfigStore.layoutList(cfg)) {
            val id = l.getString("id")
            val key = l.optString("key").takeIf { it.isNotEmpty() }?.let { " · " + ConfigStore.prettyKey(it) } ?: ""
            chip(l.optString("name", id) + key + if (tab == id) "  ✎" else "", tab == id) {
                if (tab == id) layoutPanel(l) else { tab = id; refresh() }
            }
        }
        chip("+ Layout", false) { addLayout() }
    }

    private val dpadKeys = listOf("dup", "dright", "ddown", "dleft")

    private fun keyUsedBy(key: String): JSONObject? =
        allActs().firstOrNull { a -> ConfigStore.combos(a).any { c -> key in c.split("+") } }

    private fun addLayout() {
        val ls = ConfigStore.layouts(cfg)
        if (ls.length() >= 4) { toast("Tối đa 4 layout (4 hướng D-pad)"); return }
        val used = ConfigStore.layoutList(cfg).map { it.optString("key") }.toSet()
        val key = dpadKeys.firstOrNull { it !in used && keyUsedBy(it) == null } ?: ""
        val id = "l" + System.currentTimeMillis().toString(36)
        val l = JSONObject().put("id", id).put("name", "Layout ${ls.length() + 1}").put("key", key)
        ls.put(l)
        ConfigStore.syncModes(cfg)
        tab = id
        if (key.isEmpty()) toast("Các hướng D-pad đều đang được dùng, hãy chọn nút chuyển layout trong bảng bên trái")
        refresh()
        layoutPanel(l)
    }

    /** Bảng chỉnh layout: đổi tên, nút chuyển sang, xóa. */
    private fun layoutPanel(l: JSONObject) {
        selected = null; canvasView.invalidate()
        val bx = panelBox
        bx.removeAllViews()
        header(bx, "Layout: " + l.optString("name"))
        bx.addView(Ui.text(ctx, "Tên layout", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })
        val f = EditText(ctx).apply {
            setText(l.optString("name")); inputType = InputType.TYPE_CLASS_TEXT; setTextColor(Ui.TEXT); setSelectAllOnFocus(true)
        }
        bx.addView(f)
        bx.addView(Ui.button(ctx, "Lưu tên") {
            f.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { l.put("name", it) }
            hideKeyboard(f); refresh(); layoutPanel(l)
        }, Ui.lp(top = Ui.dp(ctx, 4f)))

        bx.addView(Ui.text(ctx, "Nút chuyển sang layout này", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 4f)) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in dpadKeys + "") {
            val on = l.optString("key") == k
            row.addView(TextView(ctx).apply {
                text = if (k.isEmpty()) "Không" else ConfigStore.prettyKey(k).removePrefix("D-pad ")
                textSize = 14f; gravity = Gravity.CENTER
                setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
                background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD, 10f, if (on) null else Ui.LINE, ctx)
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f))
                setOnClickListener {
                    if (k.isNotEmpty()) keyUsedBy(k)?.let {
                        toast("${ConfigStore.prettyKey(k)} đang gán cho \"${it.optString("name")}\". Bỏ gán ở đó trước.")
                        return@setOnClickListener
                    }
                    // Layout khác đang dùng nút này thì đổi chỗ cho nhau
                    ConfigStore.layoutList(cfg).firstOrNull { it !== l && it.optString("key") == k && k.isNotEmpty() }
                        ?.put("key", l.optString("key"))
                    l.put("key", k); ConfigStore.syncModes(cfg); refresh(); layoutPanel(l)
                }
            }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
        }
        bx.addView(HorizontalScrollView(ctx).apply { addView(row) })
        bx.addView(Ui.text(ctx, "Trong game bấm nút này để đổi sang bộ nút của layout. Nút đặt ở \"Mọi layout\" luôn hoạt động.",
            12f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 6f), 0, 0) })

        val n = allActs().count { it.optString("mode") == l.getString("id") }
        bx.addView(Ui.text(ctx, "Xóa layout này", 14f, Color.rgb(255, 110, 110), true).apply {
            setPadding(0, Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 4f))
            setOnClickListener {
                confirm("Xóa layout \"${l.optString("name")}\"?",
                    if (n == 0) "Layout này chưa có thao tác riêng nào." else "$n thao tác chỉ dùng ở layout này sẽ bị xóa theo.", "Xóa") {
                    val id = l.getString("id")
                    val ls = ConfigStore.layouts(cfg)
                    for (i in ls.length() - 1 downTo 0) if (ls.getJSONObject(i).getString("id") == id) ls.remove(i)
                    for (a in allActs().filter { it.optString("mode") == id }) removeAction(a)
                    ConfigStore.syncModes(cfg)
                    tab = null; hidePanel(); refresh()
                }
            }
        })
        showPanelAt(false)
    }

    // ----- Bảng chỉnh của một nút -----

    private fun header(bx: LinearLayout, title: String, onRename: (() -> Unit)? = null) {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(ctx, title, 16f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        if (onRename != null) head.addView(Ui.text(ctx, "Đổi tên", 13f, Ui.ACCENT, true).apply {
            setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 6f), Ui.dp(ctx, 6f), Ui.dp(ctx, 6f)); setOnClickListener { onRename() }
        })
        head.addView(Ui.text(ctx, "✕", 18f, Ui.MUTED, true).apply {
            setPadding(Ui.dp(ctx, 12f), 0, Ui.dp(ctx, 4f), 0)
            setOnClickListener { hidePanel(); canvasView.invalidate() }
        })
        bx.addView(head)
    }

    private fun fmt(v: Double, unit: String) = when (unit) {
        "%" -> "${Math.round(v * 100)}%"; "ms" -> "${Math.round(v)} ms"; else -> String.format("%.2fx", v)
    }

    /** Một thanh kéo. own=false nghĩa là đang theo giá trị chung (ghi "(chung)"). */
    private fun slider(name: String, value: Double, own: Boolean, min: Double, max: Double, step: Double, unit: String,
                       onReset: (() -> Unit)? = null, onChange: (Double) -> Unit) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, Ui.dp(ctx, 6f), 0, 0)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // Nút ↺ bên trái: đưa riêng thông số này về mặc định
        if (onReset != null) top.addView(Ui.text(ctx, "↺", 17f, Ui.ACCENT, true).apply {
            setPadding(0, 0, Ui.dp(ctx, 10f), 0); contentDescription = "Về mặc định"
            setOnClickListener { onReset() }
        })
        top.addView(Ui.text(ctx, name, 13f), Ui.lp(w = 0, weight = 1f))
        val v = Ui.text(ctx, fmt(value, unit) + if (own) "" else " (chung)", 13f, Ui.ACCENT, true)
        top.addView(v, Ui.lp(w = WRAP_CONTENT))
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

    private fun smallBtn(t: String, color: Int = Ui.ACCENT, f: () -> Unit) = Ui.text(ctx, t, 13f, color, true).apply {
        setPadding(0, Ui.dp(ctx, 6f), Ui.dp(ctx, 16f), Ui.dp(ctx, 6f)); setOnClickListener { f() }
    }

    private fun showPanel(p: Pt) {
        selected = p.key
        val bx = panelBox
        bx.removeAllViews()
        val editable = p.key !in fixedKeys && p.acts.isNotEmpty()
        header(bx, p.label, if (editable) ({ renamePoint(p) }) else null)
        bx.addView(Ui.text(ctx, "↺ Mặc định cho điểm này", 13f, Ui.ACCENT, true).apply {
            setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f)); setOnClickListener { resetPoint(p) }
        })

        // Layout của nút (áp cho mọi hướng của nút)
        val lays = ConfigStore.layoutList(cfg)
        if (lays.isNotEmpty() && p.acts.isNotEmpty() && p.key !in setOf("joystick", "aim", "pen")) {
            bx.addView(Ui.text(ctx, "Dùng ở layout", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 4f)) })
            val modes = p.acts.map { it.optString("mode", "all") }.toSet()
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for ((id, name) in listOf("all" to "Mọi layout") + lays.map { it.getString("id") to it.optString("name") }) {
                val on = modes.size == 1 && id in modes
                row.addView(TextView(ctx).apply {
                    text = name; textSize = 13f; gravity = Gravity.CENTER
                    setTextColor(if (on) Ui.ON_ACCENT else Ui.TEXT)
                    background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD, 10f, if (on) null else Ui.LINE, ctx)
                    setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 6f), Ui.dp(ctx, 10f), Ui.dp(ctx, 6f))
                    setOnClickListener {
                        for (a in p.acts) a.put("mode", id)
                        // Đổi layout có thể làm trùng tổ hợp với nút khác: bỏ tổ hợp bị trùng ở nút này
                        var dropped = 0
                        for (a in p.acts) {
                            val keep = ConfigStore.combos(a).filter { c -> ConfigStore.comboOwner(cfg, a, c) == null }
                            dropped += ConfigStore.combos(a).size - keep.size
                            ConfigStore.setCombos(a, keep)
                        }
                        if (dropped > 0) toast("Đã bỏ $dropped tổ hợp bị trùng với nút khác trong layout đó")
                        if (tab != null && id != "all" && id != tab) toast("Nút đã chuyển sang layout \"$name\"")
                        refresh()
                    }
                }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
            }
            bx.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        }

        // Thông số riêng của điểm (joystick, phạt góc, pen, flick)
        params[p.key]?.let { list ->
            if (p.key == "dash" && !ConfigStore.isEfootball(ctx)) return@let
            for (pr in list) {
                val cur = cfg.optDouble(pr.key, pr.def)
                bx.addView(slider(pr.name, cur, true, pr.min, pr.max, pr.step, pr.unit,
                    onReset = { cfg.put(pr.key, defOf(pr.key, pr.def)); canvasView.invalidate(); showPanel(p) }) { x ->
                    if (pr.unit == "ms") cfg.put(pr.key, x.toLong()) else cfg.put(pr.key, x); canvasView.invalidate()
                })
            }
        }
        // Cỡ vòng tròn (chỉ để khớp mắt với nút trong game; điểm chạm vẫn ở tâm)
        bx.addView(slider("Cỡ vòng tròn", sizeOf(p.key).toDouble(), true, 0.5, 3.0, 0.1, "x",
            onReset = { sizes().remove(p.key); canvasView.invalidate(); showPanel(p) }) { x ->
            sizes().put(p.key, x); canvasView.invalidate()
        })

        // Từng hướng của nút: tổ hợp đang gán + độ nhạy
        val gDist = cfg.optDouble("swipeDist", 0.12)
        val gTime = cfg.optDouble("swipeTimeMs", 300.0)
        for (a in p.acts) {
            val dir = a.optString("dir", "tap")
            val isDash = a.optString("id") == "dash"
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f))
                background = Ui.bg(Color.argb(255, 30, 36, 45), 10f, Ui.LINE, ctx)
            }
            card.addView(Ui.text(ctx, if (isDash) "Giữ nút = giữ tay ở nút chạy" else dirName(dir), 14f, Ui.TEXT, true))
            val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val combos = ConfigStore.combos(a)
            if (combos.isEmpty()) chips.addView(Ui.chip(ctx, "Chưa gán", dashed = true))
            combos.forEach { c -> chips.addView(Ui.chip(ctx, ConfigStore.pretty(c)), Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) }) }
            card.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) },
                Ui.lp(top = Ui.dp(ctx, 6f)))
            val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            btns.addView(smallBtn("+ Gán nút") { capture(a) })
            if (combos.isNotEmpty()) btns.addView(smallBtn("Bỏ tổ hợp", Ui.MUTED) { ConfigStore.setCombos(a, emptyList()); showPanel(p) })
            if (!isDash && p.key !in fixedKeys && (p.acts.size > 1 || a.optBoolean("custom", false)))
                btns.addView(smallBtn("Xóa hướng", Color.rgb(255, 110, 110)) {
                    removeAction(a); refresh()
                })
            card.addView(btns)
            if (dir != "tap" && !isDash) {
                if (dir != "to") card.addView(slider("Độ dài vuốt", a.optDouble("dist", gDist), a.has("dist"),
                    0.03, 0.40, 0.01, "%") { x -> a.put("dist", x); canvasView.invalidate() })
                card.addView(slider("Thời gian vuốt hết", a.optDouble("timeMs", gTime), a.has("timeMs"),
                    30.0, 800.0, 10.0, "ms") { x -> a.put("timeMs", x.toLong()) })
                if (a.has("dist") || a.has("timeMs")) card.addView(smallBtn("↺ Về độ nhạy chung") {
                    a.remove("dist"); a.remove("timeMs"); showPanel(p); canvasView.invalidate()
                })
            }
            bx.addView(card, Ui.lp(top = Ui.dp(ctx, 10f)))
        }

        // Thêm hướng cho nút (một nút kéo được nhiều hướng)
        if (p.key !in fixedKeys && p.acts.isNotEmpty()) {
            val have = p.acts.map { it.optString("dir", "tap") }.toSet()
            val free = dirs.filter { it.first !in have || it.first == "to" }
            if (free.isNotEmpty()) {
                bx.addView(Ui.text(ctx, "+ Thêm hướng cho nút này", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 4f)) })
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for ((d, n) in free) row.addView(Ui.chip(ctx, n).apply {
                    setOnClickListener {
                        val a = newAction(p.key, d, p.acts.first().optString("mode", tab ?: "all"))
                        ConfigStore.actions(cfg).put(a)
                        refresh(); capture(a)
                    }
                }, Ui.lp(w = WRAP_CONTENT).apply { marginEnd = Ui.dp(ctx, 6f) })
                bx.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            }
        }

        if (p.key.startsWith("c") && p.acts.isNotEmpty()) bx.addView(Ui.text(ctx, "Xóa nút này", 14f, Color.rgb(255, 110, 110), true).apply {
            setPadding(0, Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 4f))
            setOnClickListener {
                confirm("Xóa nút \"${p.label}\"?", "Xóa nút cùng ${p.acts.size} hướng đã gán.", "Xóa") {
                    for (a in p.acts.toList()) removeAction(a)
                    hidePanel(); refresh()
                }
            }
        })
        if (params[p.key] == null && p.acts.isEmpty())
            bx.addView(Ui.text(ctx, "Điểm B của một thao tác vuốt A → B: chỉ cần kéo đặt vị trí.", 13f, Ui.MUTED)
                .apply { setPadding(0, Ui.dp(ctx, 8f), 0, 0) })

        showPanelAt(fx(p.key) > 0.5f)
    }

    /** Đặt bảng ở phía đối diện với điểm để không che nó. */
    private fun showPanelAt(left: Boolean) {
        (panel.layoutParams as FrameLayout.LayoutParams).gravity = (if (left) Gravity.START else Gravity.END) or Gravity.BOTTOM
        panel.requestLayout()
        panel.visibility = View.VISIBLE
        panel.scrollTo(0, 0)
    }

    private fun hidePanel() { panel.visibility = View.GONE; selected = null }

    private fun hideKeyboard(v: View) {
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun renamePoint(p: Pt) {
        val b = box()
        b.addView(Ui.text(ctx, "Đổi tên nút", 16f, Ui.TEXT, true))
        val f = EditText(ctx).apply {
            setText(p.label); inputType = InputType.TYPE_CLASS_TEXT; setTextColor(Ui.TEXT); setSelectAllOnFocus(true)
        }
        b.addView(f, Ui.lp(top = Ui.dp(ctx, 8f)))
        b.addView(Ui.button(ctx, "Lưu", true) {
            val name = f.text?.toString()?.trim().orEmpty()
            if (name.isNotEmpty()) {
                ConfigStore.setPointName(cfg, p.key, name)
                for (a in p.acts) {
                    a.put("group", name)
                    if (a.optString("id") != "dash") a.put("name", "$name · " + dirName(a.optString("dir", "tap")).substringBefore(" ↑")
                        .substringBefore(" ↓").substringBefore(" ←").substringBefore(" →"))
                }
            }
            hideKeyboard(f); hideModal(); refresh()
        }, Ui.lp(top = Ui.dp(ctx, 10f)))
        showModal(b)
        f.requestFocus()
    }

    // ----- Thêm / xóa -----

    private var seq = 0
    private fun newId() = "c" + System.currentTimeMillis().toString(36) + (seq++)

    private fun newAction(point: String, dir: String, mode: String): JSONObject {
        val name = ConfigStore.pointName(cfg, point)
        val short = dirName(dir).substringBefore(" ↑").substringBefore(" ↓").substringBefore(" ←").substringBefore(" →")
        val a = JSONObject().put("id", newId()).put("name", "$name · $short").put("group", name).put("custom", true)
            .put("mode", mode).put("at", point).put("dir", dir).put("combos", JSONArray())
        if (dir == "to") {
            val to = newId()
            setPos(to, (fx(point) + 0.08f).coerceAtMost(0.97f), fy(point))
            a.put("to", to)
        }
        return a
    }

    private fun addPoint() {
        val custom = allActs().map { it.optString("at") }.filter { it.startsWith("c") }.toSet().size
        val key = newId()
        val name = "Nút ${custom + 1}"
        // Đặt giữa màn hình, lệch dần để nút mới không đè lên nút mới tạo trước đó
        val off = (custom % 5) * 0.04f
        setPos(key, 0.45f + off, 0.40f + off)
        ConfigStore.setPointName(cfg, key, name)
        ConfigStore.actions(cfg).put(newAction(key, "tap", tab ?: "all"))
        selected = key
        refresh()
        toast("Đã thêm \"$name\". Kéo tới đúng chỗ, rồi gán nút và thêm hướng vuốt ở bảng bên cạnh.")
    }

    private fun removeAction(a: JSONObject) {
        val acts = ConfigStore.actions(cfg)
        for (i in acts.length() - 1 downTo 0) if (acts.getJSONObject(i) === a) acts.remove(i)
        // Chỉ xóa điểm khi không còn thao tác nào khác dùng nó
        val used = allActs().flatMap { listOf(it.optString("at"), it.optString("to")) }.toSet()
        for (k in listOf(a.optString("at"), a.optString("to"))) if (k.startsWith("c") && k !in used) {
            pos().remove(k); cfg.optJSONObject("names")?.remove(k)
        }
    }

    // ----- Gán tổ hợp bằng tay cầm -----

    private fun capture(a: JSONObject) {
        val b = box()
        b.addView(Ui.text(ctx, "Bấm trên tay cầm", 17f, Ui.TEXT, true))
        b.addView(Ui.text(ctx, "Cho: ${a.optString("name")}", 14f, Ui.ACCENT, true).apply { setPadding(0, Ui.dp(ctx, 4f), 0, 0) })
        b.addView(Ui.text(ctx, "Bấm một nút, hoặc giữ nút phụ (RB, LB, LT…) rồi bấm nút chính.", 13f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 14f)) })
        b.addView(Ui.button(ctx, "Hủy") { hideModal() })
        showModal(b)
        editor?.requestFocus()
        pad.onCombo = { combo -> hideModal(); assign(a, combo) }
    }

    private fun assign(a: JSONObject, combo: String) {
        val reserved = ConfigStore.reservedKeys(cfg)
        combo.split("+").firstOrNull { it in reserved }?.let { toast(reserved[it]!!); return }
        if (a.optString("id") == "dash" && combo.contains("+")) { toast("Dash chỉ gán được 1 nút (giữ nút đó để chạy)"); return }
        if (combo in ConfigStore.combos(a)) return
        val owner = ConfigStore.comboOwner(cfg, a, combo)
        val doIt = {
            owner?.let { ConfigStore.setCombos(it, ConfigStore.combos(it) - combo) }
            ConfigStore.setCombos(a, ConfigStore.combos(a) + combo)
            refresh()
        }
        if (owner == null) doIt()
        else confirm("Tổ hợp đã được dùng",
            "${ConfigStore.pretty(combo)} đang dùng cho \"${owner.optString("name")}\". Chuyển sang \"${a.optString("name")}\"?",
            "Chuyển") { doIt() }
    }
}
