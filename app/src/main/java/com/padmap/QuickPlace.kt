package com.padmap

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Đặt nút nhanh: đang ở trong trận, PadMap hỏi lần lượt từng nút, người chơi chỉ việc chạm vào đúng nút đó trên màn game.
 * Không phải kéo chấm, dùng được cho mọi game, mọi cỡ màn và mọi kiểu tự chỉnh nút trong game.
 */
class QuickPlace(private val ctx: Context, private val host: LayoutEditor) {
    class Step(val key: String, val name: String, val combo: String?)

    companion object {
        /** Đã đặt nút cho trò này trên cỡ màn này chưa. */
        fun doneKey(c: Context) = "quick_${ConfigStore.activeId(c)}_${ConfigStore.bucketNow(c)}"
        fun done(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE).getBoolean(doneKey(c), false)
        fun markDone(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE).edit().putBoolean(doneKey(c), true).apply()

        private val ORDER = listOf("a", "b", "x", "y", "lb", "rb", "lt", "rt", "l3", "r3", "select", "start", "dup", "dright", "ddown", "dleft")

        /** Những chỗ cần đặt của layout [lay]: cần xoay trước, rồi tới từng nút, mỗi chỗ một lần. */
        fun steps(cfg: JSONObject, lay: String?): List<Step> {
            val pos = cfg.optJSONObject("pos") ?: return emptyList()
            val acts = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                .filter { val m = it.optString("mode", "all"); (m == "all" || lay == null || m == lay) && it.optString("dir") !in setOf("macro", "look") && ConfigStore.combos(it).isNotEmpty() }
            val at = LinkedHashMap<String, String>() // chỗ chạm -> nút tay cầm ghi kèm (ưu tiên nút đơn của thao tác chạm)
            fun rank(a: JSONObject, c: String) = (if ('+' in c) 100 else 0) + (if (a.optString("dir", "tap") == "tap") 0 else 50) + ORDER.indexOf(c.substringAfterLast('+')).let { if (it < 0) 40 else it }
            val best = HashMap<String, Int>()
            for (a in acts) for (c in ConfigStore.combos(a)) {
                val k = a.optString("at"); if (k == "joystick" || !pos.has(k)) continue
                val r = rank(a, c); if (r < (best[k] ?: 999)) { best[k] = r; at[k] = c }
            }
            val out = ArrayList<Step>()
            if (pos.has("joystick")) out += Step("joystick", "giữa cần xoay", "ls:")
            for ((k, c) in at.entries.sortedBy { best[it.key] }) out += Step(k, ConfigStore.pointName(cfg, k), c)
            // Điểm kéo tới (vuốt A tới B) và các chỗ 2, 3… của kiểu bấm lần lượt
            for (a in acts) {
                if (a.optString("dir") == "to" && pos.has(a.optString("to")) && out.none { it.key == a.optString("to") }) out += Step(a.optString("to"), "${a.optString("name")}, chỗ kéo tới", null)
                if (a.optString("press") == "seq") a.optJSONArray("seq")?.let { q -> for (i in 0 until q.length()) if (pos.has(q.getString(i))) out += Step(q.getString(i), "${ConfigStore.pointName(cfg, a.optString("at"))}, chỗ ${i + 2}", null) }
            }
            return out
        }

        /** Ghi chỗ mới của [key]; nút cùng chỗ cũ ở layout khác (vd Bắn khi đi bộ và khi lái xe) đi theo. */
        fun put(cfg: JSONObject, key: String, x: Double, y: Double) {
            val pos = cfg.getJSONObject("pos"); val old = pos.optJSONArray(key)
            fun r(v: Double) = Math.round(v.coerceIn(0.0, 1.0) * 10000) / 10000.0
            val base = key.substringBefore('@')
            for (k in pos.keys().asSequence().toList()) {
                if (k == key || k.substringBefore('@') != base) continue
                val o = pos.optJSONArray(k) ?: continue
                if (old != null && abs(o.getDouble(0) - old.getDouble(0)) < .004 && abs(o.getDouble(1) - old.getDouble(1)) < .004) pos.put(k, JSONArray(listOf(r(x), r(y))))
            }
            pos.put(key, JSONArray(listOf(r(x), r(y))))
        }
    }

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private var root: FrameLayout? = null
    private var stopWatch: (() -> Unit)? = null
    private var paused = false
    private lateinit var cfg: JSONObject
    private var steps: List<Step> = emptyList()
    private var i = 0
    private val was = HashMap<Int, String>() // vị trí trước mỗi bước, để lùi lại
    val open get() = root != null

    fun start(shot: Bitmap?) {
        if (open) return
        hideNudge()
        val (sw, sh) = host.realSize()
        if (sw < sh) { host.toast("Vào trận (màn hình ngang) rồi bấm lại Đặt nút nhanh"); return }
        cfg = ConfigStore.load(ctx); cfg.put("pos", ConfigStore.fitPos(ctx, cfg))
        val lays = ConfigStore.layoutList(cfg).map { it.getString("id") }
        val now = OverlayService.instance?.hud?.layout
        steps = steps(cfg, if (now in lays) now else lays.firstOrNull()); i = 0; was.clear()
        if (steps.isEmpty()) { host.toast("Trò này chưa có nút nào. Bấm Sửa vị trí nút để thêm nút."); return }
        // Tạm dừng map để ngón ảo không bấm nhầm trong lúc chỉ chỗ
        val s = Bridge.svc
        if (Bridge.running && s != null) { paused = true; Bridge.running = false; thread { try { s.stop() } catch (_: Throwable) {} } }
        OverlayService.instance?.hud?.hideAll()
        val v = Board(shot, sw, sh)
        runCatching { wm.addView(v, host.overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, true)) }
            .onSuccess { root = v; stopWatch = host.watchLeave { close(save = i >= steps.size) }; v.show() }
            .onFailure { close(false) }
    }

    /** Thoát. [save] = ghi lại những gì đã đặt. */
    fun close(save: Boolean, then: (() -> Unit)? = null) {
        stopWatch?.invoke(); stopWatch = null
        root?.let { runCatching { wm.removeView(it) } }; root = null
        if (save) { ConfigStore.storePos(ctx, cfg, cfg.getJSONObject("pos")); ConfigStore.save(ctx, cfg); markDone(ctx) }
        if (paused) { paused = false; Bridge.running = true; if (then == null) thread { Bridge.reload(ctx) } }
        if (then != null) then() else host.showFloater()
    }

    /** Lớp phủ trong suốt: phần trống để chỉ chỗ, thẻ hướng dẫn ở trên, nút điều khiển ở dưới. */
    @SuppressLint("ViewConstructor")
    private inner class Board(private val shot: Bitmap?, private val sw: Int, private val sh: Int) : FrameLayout(ctx) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT; alpha = 210 }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat() }
        private val aim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ACCENT; style = Paint.Style.STROKE; strokeWidth = Ui.dp(ctx, 2f).toFloat() }
        private val lens = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val rad = sh * .052f
        private val loc = IntArray(2)
        private var fx = 0f; private var fy = 0f; private var aiming = false
        private val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true
            background = Ui.bg(Ui.CARD, 100f, null, ctx); setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 8f), Ui.dp(ctx, 24f), Ui.dp(ctx, 8f)) }
        private val keys = FrameLayout(ctx)
        private val title = Ui.text(ctx, "", 18f, Ui.TEXT, true)
        private val sub = Ui.text(ctx, "", 13f, Ui.MUTED)
        private val foot = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        private val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; isClickable = true; val p = Ui.dp(ctx, 20f); setPadding(p, p, p, p); background = Ui.bg(Ui.CARD, 28f, null, ctx) }

        init {
            setWillNotDraw(false); setBackgroundColor(Color.argb(64, 0, 0, 0))
            top.addView(keys, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = Ui.dp(ctx, 12f) })
            top.addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(title, LinearLayout.LayoutParams(-2, -2)); addView(sub, LinearLayout.LayoutParams(-2, -2)) })
            addView(top, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dp(ctx, 16f) })
            addView(foot, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dp(ctx, 14f) })
            addView(card, LayoutParams(minOf(Ui.dp(ctx, 360f), (sw * .8f).toInt()), -2, Gravity.CENTER))
        }

        private fun pill(t: String, act: () -> Unit) = foot.addView(Ui.text(ctx, t, 14.5f, Ui.TEXT, true).apply {
            background = Ui.bg(Ui.CARD, 100f, null, ctx); foreground = Ui.ripple(ctx, 100f); includeFontPadding = false; gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 18f), 0); setOnClickListener { act() }
        }, LinearLayout.LayoutParams(-2, Ui.dp(ctx, 44f)).apply { if (foot.childCount > 0) marginStart = Ui.dp(ctx, 10f) })

        fun show() {
            foot.removeAllViews(); card.removeAllViews()
            val end = i >= steps.size
            top.visibility = if (end) GONE else VISIBLE; foot.visibility = top.visibility; card.visibility = if (end) VISIBLE else GONE
            if (end) {
                card.addView(Ui.text(ctx, "Đã đặt ${steps.size} nút", 20f, Ui.TEXT, true))
                card.addView(Ui.text(ctx, "Bấm thử tay cầm xem. Nút nào lệch thì bấm nút nổi, chọn Sửa vị trí nút rồi kéo lại.", 14.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 14f)) })
                card.addView(Ui.button(ctx, "Chơi luôn", true) { close(true); host.toast("Đã lưu chỗ các nút") }, Ui.lp())
                card.addView(LinearLayout(ctx).apply {
                    addView(Ui.button(ctx, "Làm lại") { i = 0; was.clear(); show() }, Ui.lp(w = 0, weight = 1f))
                    addView(Ui.button(ctx, "Chỉnh thêm") { close(true) { host.openEditor() } }, Ui.lp(w = 0, weight = 1f).apply { marginStart = Ui.dp(ctx, 8f) })
                }, Ui.lp(top = Ui.dp(ctx, 8f)))
            } else {
                val s = steps[i]
                keys.removeAllViews(); s.combo?.let { keys.addView(ComboView(ctx, it, 34f)) }
                title.text = if (s.key == "joystick") "Chạm vào ${s.name}" else "Chạm vào nút ${s.name}"
                sub.text = "${i + 1}/${steps.size}" + if (i == 0) "  Giữ rồi rê cho trúng giữa, nhấc tay là xong" else ""
                if (i > 0) pill("Lùi lại") { i--; was.remove(i)?.let { cfg.put("pos", JSONObject(it)) }; show() }
                pill("Bỏ qua nút này") { was[i] = cfg.getJSONObject("pos").toString(); i++; show() }
                pill("Thoát") { close(false); host.toast("Chưa lưu gì") }
            }
            invalidate()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (i >= steps.size) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { fx = e.rawX; fy = e.rawY; aiming = true; invalidate() }
                MotionEvent.ACTION_CANCEL -> { aiming = false; invalidate() }
                MotionEvent.ACTION_UP -> {
                    aiming = false; performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    was[i] = cfg.getJSONObject("pos").toString()
                    put(cfg, steps[i].key, e.rawX.toDouble() / sw, e.rawY.toDouble() / sh); i++; show()
                }
            }
            return true
        }

        override fun onDraw(c: Canvas) {
            super.onDraw(c); getLocationOnScreen(loc)
            val pos = cfg.getJSONObject("pos")
            for (k in 0 until i) {
                val s = steps[k]; val p = pos.optJSONArray(s.key) ?: continue
                val x = p.getDouble(0).toFloat() * sw - loc[0]; val y = p.getDouble(1).toFloat() * sh - loc[1]
                c.drawCircle(x, y, rad, fill); c.drawCircle(x, y, rad, ring)
                s.combo?.let { val h = rad * 1.05f; KeyArt.drawCombo(c, ctx, it, x - KeyArt.comboWidth(ctx, it, h) / 2, y, h, Color.WHITE) }
            }
            if (!aiming) return
            val x = fx - loc[0]; val y = fy - loc[1]
            c.drawCircle(x, y, rad, aim); c.drawLine(x - rad * 1.5f, y, x + rad * 1.5f, y, aim); c.drawLine(x, y - rad * 1.5f, x, y + rad * 1.5f, aim)
            loupe(c, x, y)
        }

        private val clip = Path(); private val src = Rect(); private val dst = RectF()
        /** Kính lúp: ngón tay che mất nút của game nên phóng to chỗ đang chạm lên phía trên. */
        private fun loupe(c: Canvas, x: Float, y: Float) {
            val b = shot ?: return
            val r = Ui.dp(ctx, 56f).toFloat(); val gap = r + Ui.dp(ctx, 60f)
            val up = y - gap - r > 0
            val cx = (if (up) x else if (x > width / 2) x - gap else x + gap).coerceIn(r + 6, width - r - 6); val cy = (if (up) y - gap else y).coerceIn(r + 6, height - r - 6)
            val kx = b.width.toFloat() / sw; val ky = b.height.toFloat() / sh; val half = r / 1.9f
            src.set(((fx - half) * kx).toInt(), ((fy - half) * ky).toInt(), ((fx + half) * kx).toInt(), ((fy + half) * ky).toInt()); dst.set(cx - r, cy - r, cx + r, cy + r)
            c.save(); clip.reset(); clip.addCircle(cx, cy, r, Path.Direction.CW); c.clipPath(clip)
            c.drawColor(Color.BLACK); c.drawBitmap(b, src, dst, lens); c.drawLine(cx - r, cy, cx + r, cy, aim); c.drawLine(cx, cy - r, cx, cy + r, aim); c.restore()
            c.drawCircle(cx, cy, r, ring)
        }
    }

    // ---------- Lời nhắc cạnh nút nổi, cho trò chưa đặt nút lần nào ----------

    private var bubble: View? = null
    private var shown = false // đã nhắc trong lần vào game này
    private val drop = Runnable { hideNudge() }
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    fun hideNudge() { ui.removeCallbacks(drop); bubble?.let { runCatching { wm.removeView(it) } }; bubble = null }

    /** Gọi đều đặn khi nút nổi đang hiện. [fx], [fy]: góc trên trái của nút nổi. */
    fun nudge(fx: Int, fy: Int, size: Int, away: Boolean) {
        val (sw, sh) = host.realSize()
        if (away || sw < sh) { hideNudge(); if (away) shown = false; return }
        if (shown || open || bubble != null || done(ctx)) return
        val c = ConfigStore.load(ctx); if (c.optString("template").isEmpty()) return
        val key = "quickNudge_" + ConfigStore.activeId(ctx); val n = prefs.getInt(key, 0); if (n >= 3) return
        val count = steps(c, ConfigStore.layoutList(c).firstOrNull()?.getString("id")).size; if (count == 0) return
        shown = true; prefs.edit().putInt(key, n + 1).apply()
        val v = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ui.bg(Ui.CARD, 22f, null, ctx); setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.text(ctx, "Đặt nút nhanh", 16f, Ui.ACCENT_TEXT, true))
                addView(Ui.text(ctx, "Vào trận rồi chạm vào đây. $count chạm là xong.", 13.5f, Ui.TEXT).apply { setPadding(0, Ui.dp(ctx, 2f), 0, 0) })
            })
            addView(Ui.iconButton(ctx, R.drawable.ic_x, "Đóng lời nhắc", Ui.MUTED, pad = 13f) { hideNudge() })
            setOnClickListener { hideNudge(); host.openQuick() }
        }
        v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val right = fx + size / 2 > sw / 2; val gap = Ui.dp(ctx, 10f)
        val lp = host.overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, true).apply {
            x = if (right) fx - gap - v.measuredWidth else fx + size + gap; y = (fy + size / 2 - v.measuredHeight / 2).coerceIn(gap, (sh - v.measuredHeight - gap).coerceAtLeast(gap)) }
        runCatching { wm.addView(v, lp) }.onSuccess { bubble = v; ui.postDelayed(drop, 14_000) }
    }
}
