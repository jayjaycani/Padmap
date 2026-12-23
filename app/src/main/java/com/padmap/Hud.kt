package com.padmap

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import org.json.JSONObject

/**
 * Lớp hiện trên game khi đang chơi: nhãn nút cạnh từng nút của game (bật / tắt được, chỉnh độ mờ)
 * và tên layout hiện một nhịp mỗi khi đổi. Không nhận chạm, chạm vẫn đi thẳng vào game.
 */
class Hud(private val c: Context) {
    private val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
    private val ui = Handler(Looper.getMainLooper())
    private var labels: View? = null
    private var chip: View? = null
    private var layoutId = ""
    /** Layout đang dùng, "" nếu chưa biết. */
    val layout get() = layoutId
    private var visible = true
    private var last = ""

    /** Android chặn chạm đi qua lớp phủ đậm hơn 80%, nên lớp này luôn dưới mức đó. */
    private fun params(w: Int, h: Int, a: Float) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, android.graphics.PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START; alpha = a
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    /** Phần chạy nền báo layout đang dùng. Lần đầu (mới bật map) thì không hiện tên. */
    fun onLayout(id: String, name: String) {
        val first = layoutId.isEmpty(); val same = id == layoutId
        layoutId = id; last = ""
        refresh()
        if (first || same) return
        if (prefs.getBoolean("layoutChip", true)) showChip(name)
        if (prefs.getBoolean("layoutBuzz", false)) buzz()
    }

    /** Dừng map: lần chạy sau tính là mới bật. */
    fun reset() { layoutId = ""; hideLabels() }

    /** Rung tay cầm nếu nó có mô-tơ, không thì rung điện thoại. */
    @Suppress("DEPRECATION")
    private fun buzz() {
        val pad = try { PadLabel.device()?.vibrator?.takeIf { it.hasVibrator() } } catch (_: Throwable) { null }
        val v = pad ?: c.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
        try { v.vibrate(android.os.VibrationEffect.createOneShot(45, android.os.VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Throwable) {}
    }

    private val dropChip = Runnable {
        val v = chip ?: return@Runnable
        v.animate().alpha(0f).setDuration(200).withEndAction { runCatching { wm.removeView(v) }; if (chip === v) chip = null }.start()
    }

    private fun showChip(name: String) {
        ui.removeCallbacks(dropChip)
        chip?.let { runCatching { wm.removeView(it) } }; chip = null
        if (!visible) return
        val v = Ui.text(c, name, 15f, android.graphics.Color.WHITE, true).apply {
            background = Ui.bg(android.graphics.Color.rgb(24, 20, 18), 100f, null, c); includeFontPadding = false
            setPadding(Ui.dp(c, 18f), Ui.dp(c, 10f), Ui.dp(c, 18f), Ui.dp(c, 10f)); alpha = 0f
        }
        val lp = params(-2, -2, .78f).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = Ui.dp(c, 18f) }
        runCatching { wm.addView(v, lp) }.onSuccess { chip = v; v.animate().alpha(1f).setDuration(120).start(); ui.postDelayed(dropChip, 1100) }
    }

    fun labelsOn() = prefs.getBoolean("labels", false)
    fun setLabels(on: Boolean) { prefs.edit().putBoolean("labels", on).apply(); last = ""; refresh() }

    /** Game đang hiện trên cùng hay không (rời game thì giấu nhãn). */
    fun setVisible(v: Boolean) { if (v != visible) { visible = v; last = ""; refresh() } }

    fun hideLabels() { labels?.let { runCatching { wm.removeView(it) } }; labels = null; last = "" }
    fun hideAll() { hideLabels(); ui.removeCallbacks(dropChip); chip?.let { runCatching { wm.removeView(it) } }; chip = null }

    private var ticking = false
    /** Khi nhãn đang bật: theo dõi để giấu lúc rời game, lúc dừng map, lúc xoay dọc. */
    private val tick = object : Runnable {
        override fun run() {
            if (!labelsOn() || !Bridge.running) { ticking = false; hideLabels(); return }
            kotlin.concurrent.thread { val away = GameApps.away(c); ui.post { setVisible(!away); refresh() } }
            ui.postDelayed(this, 1500)
        }
    }

    /** Vẽ lại nhãn khi đổi layout, đổi cấu hình, xoay màn, bật / tắt. */
    fun refresh() {
        if (labelsOn() && Bridge.running && !ticking) { ticking = true; ui.postDelayed(tick, 1500) }
        val size = realSize(); val on = labelsOn() && visible && Bridge.running && size.first > size.second
        if (!on) { hideLabels(); return }
        val key = "$layoutId|$size|${prefs.getInt("labelAlpha", 60)}|${ConfigStore.activeId(c)}"
        if (labels != null && key == last) return
        hideLabels(); last = key
        val cfg = ConfigStore.load(c); val pos = ConfigStore.fitPos(c, cfg)
        val list = marks(cfg, pos, layoutId, size)
        if (list.isEmpty()) return
        val h = Ui.dp(c, 21f) * (minOf(size.first, size.second) / c.resources.displayMetrics.density / 400f).coerceIn(1f, 1.6f)
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(150, 0, 0, 0) }
        val v = object : View(c) {
            val loc = IntArray(2)
            override fun onDraw(cv: Canvas) {
                getLocationOnScreen(loc)
                for (m in list) {
                    val w = KeyArt.comboWidth(c, m.combo, h)
                    val x = (m.x - loc[0] - w / 2).coerceIn(4f, width - w - 4f); val y = (m.y - loc[1]).coerceIn(h, height - h)
                    cv.drawRoundRect(x - 3, y - h / 2 - 3, x + w + 3, y + h / 2 + 3, h, h, shade)
                    KeyArt.drawCombo(cv, c, m.combo, x, y, h, android.graphics.Color.WHITE)
                }
            }
        }
        val a = (prefs.getInt("labelAlpha", 60) / 100f).coerceIn(.2f, .78f)
        runCatching { wm.addView(v, params(-1, -1, a)) }.onSuccess { labels = v }
    }

    private fun realSize(): Pair<Int, Int> {
        val d = (c.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val p = android.graphics.Point(); @Suppress("DEPRECATION") d.getRealSize(p); return p.x to p.y
    }

    private class Mark(val combo: String, val x: Float, val y: Float)

    /** Mỗi chỗ chạm một nhãn: ưu tiên thao tác chạm thường. Nhãn nằm lệch góc để không che hình nút của game. */
    private fun marks(cfg: JSONObject, pos: JSONObject, layout: String, size: Pair<Int, Int>): List<Mark> {
        val acts = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            .filter { val m = it.optString("mode", "all"); m == "all" || layout.isEmpty() || m == layout }
        val out = ArrayList<Mark>(); val seen = HashSet<String>()
        for (a in acts.sortedBy { if (it.optString("dir", "tap") in setOf("tap", "aim")) 0 else 1 }) {
            val at = a.optString("at"); val c0 = ConfigStore.combos(a).firstOrNull() ?: continue
            if (at.isEmpty() || !seen.add(at)) continue
            val p = pos.optJSONArray(at) ?: continue
            val r = Ui.dp(c, 26f) * (cfg.optJSONObject("sizes")?.optDouble(at, 1.0) ?: 1.0).toFloat() * .78f
            out += Mark(c0, p.optDouble(0).toFloat() * size.first + r, p.optDouble(1).toFloat() * size.second + r)
        }
        return out
    }
}
