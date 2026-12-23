package com.padmap

import android.app.Activity
import android.app.Dialog
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Việc chung của macro: mô tả, tìm tên thao tác của từng bước. */
object Macros {
    const val MAX = 64
    val REPEAT = listOf("once" to "Chạy một lần", "hold" to "Lặp khi giữ nút", "toggle" to "Bấm để chạy, bấm nữa để dừng")

    fun steps(a: JSONObject): List<JSONObject> = a.optJSONArray("steps")?.let { q -> (0 until q.length()).map { q.getJSONObject(it) } } ?: emptyList()

    fun totalMs(st: List<JSONObject>): Int { var t = 0; var end = 0; for (s in st) { end = maxOf(end, t + s.optInt("hold", 60)); t += s.optInt("next", 120) }; return end }

    fun sec(ms: Int) = if (ms < 1000) "$ms ms" else String.format("%.1f giây", ms / 1000f).replace('.', ',')

    fun describe(a: JSONObject): String {
        val st = steps(a); if (st.isEmpty()) return "Chưa có bước nào"
        return "${st.size} bước, " + sec(totalMs(st)) + when (a.optString("repeat")) { "hold" -> ", lặp khi giữ"; "toggle" -> ", bấm để chạy hoặc dừng"; else -> "" }
    }

    /** Thao tác mà tổ hợp [k] đang làm trong layout [mode]. */
    fun nameOf(cfg: JSONObject, k: String, mode: String): String {
        if (k.contains(":")) return "Gạt ${if (k[0] == 'l') "cần trái" else "cần phải"} ${PadLabel.arrow(k.substring(3))}"
        ConfigStore.layoutList(cfg).firstOrNull { it.optString("key") == k }?.let { return "Chuyển layout ${it.optString("name")}" }
        val acts = ConfigStore.actions(cfg)
        for (i in 0 until acts.length()) { val a = acts.getJSONObject(i); val m = a.optString("mode", "all")
            if (a.optString("dir") != "macro" && (m == "all" || mode == "all" || m == mode) && k in ConfigStore.combos(a)) return a.optString("name") }
        return "Chưa gán gì cho nút này"
    }
}

/** Soạn macro: ghi trực tiếp bằng tay cầm hoặc thêm từng bước, chỉnh thời gian giữ và khoảng cách. */
class MacroActivity : Activity(), NeedsPad {
    private lateinit var cfg: JSONObject
    private lateinit var a: JSONObject
    private lateinit var body: LinearLayout
    private val idle = PadCapture() // nuốt nút tay cầm để B không thành Back
    private val mode get() = a.optString("mode", "all")

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        cfg = ConfigStore.load(this)
        val id = intent.getStringExtra("id")
        val acts = ConfigStore.actions(cfg)
        a = (0 until acts.length()).map { acts.getJSONObject(it) }.firstOrNull { it.optString("id") == id } ?: run { finish(); return }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.screen(this, "Macro", body, Ui.footer(this, Ui.button(this, "Xóa macro") { askDelete() }, Ui.button(this, "Xong", primary = true) { finish() }))
        render()
    }

    override fun onPause() { super.onPause(); if (::a.isInitialized) ConfigStore.save(this, cfg) }

    private fun setSteps(l: List<JSONObject>) { a.put("steps", JSONArray(l.take(Macros.MAX))); render() }

    private fun render() {
        body.removeAllViews()
        val head = Ui.card(this).apply { val p = Ui.dp(context, 18f); setPadding(p, p, p, p) }
        head.addView(Ui.field(this, "Tên macro (vd: Rê rồi sút)", a.optString("name")).apply {
            inputType = InputType.TYPE_CLASS_TEXT; typeface = Ui.font(context, 600)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable) { s.toString().trim().takeIf { it.isNotEmpty() }?.let { a.put("name", it) } }
                override fun beforeTextChanged(s: CharSequence, x: Int, y: Int, z: Int) {}
                override fun onTextChanged(s: CharSequence, x: Int, y: Int, z: Int) {}
            })
        })
        head.addView(Ui.text(this, "Nút kích hoạt", 14f, Ui.MUTED, true).apply { setPadding(0, Ui.dp(context, 18f), 0, Ui.dp(context, 8f)) })
        val combos = ConfigStore.combos(a)
        for (c in combos) head.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ComboView(context, c, 38f), Ui.lp(w = -2)); addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(Ui.iconButton(context, R.drawable.ic_x, "Bỏ ${ConfigStore.pretty(c)}", Ui.MUTED, pad = 13f) { ConfigStore.setCombos(a, ConfigStore.combos(a) - c); render() })
        })
        head.addView(Ui.pill(this, R.drawable.ic_pad, if (combos.isEmpty()) "Chọn nút kích hoạt" else "Thêm nút khác", Ui.CARD2, Ui.TEXT, 48f, 15f) { PadAsk(this) { assign(it) }.ask() },
            Ui.lp(h = Ui.dp(this, 48f), top = Ui.dp(this, if (combos.isEmpty()) 0f else 8f)))
        head.addView(Ui.text(this, "Cách chạy", 14f, Ui.MUTED, true).apply { setPadding(0, Ui.dp(context, 18f), 0, Ui.dp(context, 8f)) })
        head.addView(Ui.choices(this, Macros.REPEAT.map { it.second }, Macros.REPEAT.indexOfFirst { it.first == a.optString("repeat", "once") }.coerceAtLeast(0)) { a.put("repeat", Macros.REPEAT[it].first) })
        body.addView(head, Ui.lp(top = Ui.dp(this, 6f)))

        val st = Macros.steps(a)
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(context, 4f), Ui.dp(context, 22f), 0, Ui.dp(context, 10f)) }
        top.addView(Ui.text(this, if (st.isEmpty()) "Các bước" else "Các bước, dài ${Macros.sec(Macros.totalMs(st))}", 14f, Ui.MUTED, true), Ui.lp(w = 0, weight = 1f))
        body.addView(top)
        if (st.isEmpty()) {
            val c = Ui.card(this).apply { val p = Ui.dp(context, 20f); setPadding(p, Ui.dp(context, 22f), p, Ui.dp(context, 22f)) }
            c.addView(Ui.even(Ui.text(this, "Bấm Ghi rồi bấm tay cầm đúng như lúc chơi, gạt cần cũng được. PadMap nhớ thứ tự, thời gian giữ và nhịp nghỉ giữa các nút.", 15f, Ui.MUTED)).apply { gravity = Gravity.CENTER })
            body.addView(c)
        } else {
            val c = Ui.card(this)
            st.forEachIndexed { i, s -> c.addView(stepRow(i, s, i < st.size - 1)) }
            body.addView(c)
        }
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(Ui.pill(this, R.drawable.ic_rec, if (st.isEmpty()) "Ghi" else "Ghi lại", if (st.isEmpty()) Ui.ACCENT else Ui.CARD2, if (st.isEmpty()) Ui.ON_ACCENT else Ui.TEXT, 52f, 16f) { record() }, LinearLayout.LayoutParams(0, Ui.dp(this, 52f), 1f))
        btns.addView(Ui.pill(this, R.drawable.ic_plus, "Thêm bước", Ui.CARD2, Ui.TEXT, 52f, 16f) { addStep() }, LinearLayout.LayoutParams(0, Ui.dp(this, 52f), 1f).apply { marginStart = Ui.dp(this@MacroActivity, 10f) })
        body.addView(btns, Ui.lp(top = Ui.dp(this, 14f)))
        body.addView(Ui.text(this, "Macro bấm hộ đúng các nút đã gán, nên đổi chỗ nút thì macro tự theo. " + Press.FAIR, 13f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), Ui.dp(context, 16f), Ui.dp(context, 4f), 0) })
    }

    private fun stepRow(i: Int, s: JSONObject, divider: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dp(context, 62f)
        setPadding(Ui.dp(context, 18f), Ui.dp(context, 10f), Ui.dp(context, 14f), Ui.dp(context, 10f))
        if (divider) background = Ui.hair(context, 18f)
        foreground = Ui.ripple(context); isClickable = true; isFocusable = true
        val k = s.optString("k")
        addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START; addView(ComboView(context, k, 32f)) }, LinearLayout.LayoutParams(Ui.dp(context, 104f), -2))
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Ui.text(context, Macros.nameOf(cfg, k, mode), 15f, Ui.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        val hold = s.optInt("hold", 60); val next = s.optInt("next", 120)
        col.addView(Ui.text(context, "Giữ ${Macros.sec(hold)}" + when { !divider -> ""; next < hold -> ", bấm chồng nút sau"; else -> ", nghỉ ${Macros.sec(next - hold)}" }, 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 2f), 0, 0) })
        addView(col, Ui.lp(w = 0, weight = 1f))
        setOnClickListener { editStep(i) }
    }

    private fun assign(combo: String) {
        val res = ConfigStore.reservedKeys(cfg)
        combo.split("+").firstOrNull { it in res }?.let { toast(res[it]!!); return }
        val owner = ConfigStore.comboOwner(cfg, a, combo)
        val go = { owner?.let { ConfigStore.setCombos(it, ConfigStore.combos(it) - combo) }; ConfigStore.setCombos(a, (ConfigStore.combos(a) + combo).distinct()); render() }
        if (owner == null) go() else Dlg(this).setTitle("Nút đã được dùng").setMessage("${ConfigStore.pretty(combo)} đang dùng cho \"${owner.optString("name")}\". Chuyển sang macro này?")
            .setPositiveButton("Chuyển") { _, _ -> go() }.setNegativeButton("Thôi", null).show()
    }

    private fun addStep() {
        if (Macros.steps(a).size >= Macros.MAX) { toast("Tối đa ${Macros.MAX} bước"); return }
        pickKey { k -> setSteps(Macros.steps(a) + JSONObject().put("k", k).put("hold", 60).put("next", 160)) }
    }

    /** Chọn nút cho một bước: bấm thật trên tay cầm, hoặc chọn hướng gạt cần. */
    private fun pickKey(done: (String) -> Unit) = Dlg(this).setTitle("Bước này làm gì?")
        .setItems(listOf("Bấm một nút hoặc tổ hợp", "Gạt cần phải", "Gạt cần trái"), intArrayOf(R.drawable.ic_pad, R.drawable.ic_stick, R.drawable.ic_stick)) { _, w ->
            if (w == 0) PadAsk(this) { done(it) }.ask() else {
                val dirs = listOf("up" to "Lên", "down" to "Xuống", "left" to "Trái", "right" to "Phải", "up-left" to "Lên trái", "up-right" to "Lên phải", "down-left" to "Xuống trái", "down-right" to "Xuống phải")
                Dlg(this).setTitle(if (w == 1) "Hướng cần phải" else "Hướng cần trái").setItems(dirs.map { PadLabel.arrow(it.first) + "  " + it.second }.toTypedArray()) { _, d -> done((if (w == 1) "rs:" else "ls:") + dirs[d].first) }.show()
            }
        }.show()

    private fun editStep(i: Int) {
        val st = Macros.steps(a).toMutableList(); val s = st.getOrNull(i) ?: return
        var gap = s.optInt("next", 120) - s.optInt("hold", 60)
        val pad = Ui.dp(this, 22f)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, 0, pad, Ui.dp(context, 6f)) }
        fun put() { s.put("next", (s.optInt("hold", 60) + gap).coerceAtLeast(16)) }
        box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ComboView(context, s.optString("k"), 40f)); addView(Ui.text(context, Macros.nameOf(cfg, s.optString("k"), mode), 15f, Ui.MUTED).apply { setPadding(Ui.dp(context, 14f), 0, 0, 0) }, Ui.lp(w = 0, weight = 1f))
        })
        // Gạt cần trái để chạy thì có khi cần giữ rất lâu
        val far = s.optString("k").startsWith("ls:") || s.optInt("hold", 60) > 1500
        box.addView(Press.slider(this, "Giữ trong", s.optInt("hold", 60).toDouble(), if (far) 50.0 else 20.0, if (far) 10_000.0 else 1500.0, if (far) 50.0 else 10.0, { Macros.sec(it.roundToInt()) }) { s.put("hold", it.roundToInt()); put() })
        if (i < st.size - 1 || a.optString("repeat", "once") != "once")
            box.addView(Press.slider(this, if (gap < 0) "Bấm chồng / nghỉ trước nút sau" else "Nghỉ trước nút sau", gap.toDouble(), minOf(0.0, (gap / 10) * 10.0), 1500.0, 10.0,
                { if (it < 0) "chồng ${Macros.sec(-it.roundToInt())}" else Macros.sec(it.roundToInt()) }) { gap = it.roundToInt(); put() })
        lateinit var d: Dlg
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun act(icon: Int, t: String, danger: Boolean = false, last: Boolean = false, f: () -> Unit) = card.addView(Ui.row(this, icon, t, divider = !last, chevron = false, danger = danger) { d.closeThen(f) })
        act(R.drawable.ic_pad, "Đổi nút") { pickKey { k -> s.put("k", k); setSteps(st) } }
        if (i > 0) act(R.drawable.ic_up, "Đưa lên trước") { st.removeAt(i); st.add(i - 1, s); setSteps(st) }
        if (i < st.size - 1) act(R.drawable.ic_down, "Đưa xuống sau") { st.removeAt(i); st.add(i + 1, s); setSteps(st) }
        act(R.drawable.ic_trash, "Xóa bước này", danger = true, last = true) { st.removeAt(i); setSteps(st) }
        val all = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(box); addView(card, Ui.lp(top = Ui.dp(context, 8f)).apply { val m = Ui.dp(context, 4f); marginStart = m; marginEnd = m }) }
        d = Dlg(this).setTitle("Bước ${i + 1}").setView(all).setPositiveButton("Xong") { _, _ -> }.setOnDismissListener { setSteps(st) }
        d.show()
    }

    private fun askDelete() = Dlg(this).setTitle("Xóa \"${a.optString("name")}\"?").setMessage("Các bước của macro này sẽ mất hẳn.").setPositiveButton("Xóa") { _, _ ->
        val acts = ConfigStore.actions(cfg)
        for (i in acts.length() - 1 downTo 0) if (acts.getJSONObject(i) === a) acts.remove(i)
        ConfigStore.save(this, cfg); finish()
    }.setNegativeButton("Thôi", null).show()

    // ---------- Ghi bằng tay cầm ----------

    private fun record() {
        val go = { Recorder().begin() }
        if (Macros.steps(a).isEmpty()) go() else Dlg(this).setTitle("Ghi lại từ đầu?").setMessage("Các bước đang có sẽ bị thay.").setPositiveButton("Ghi lại") { _, _ -> go() }.setNegativeButton("Thôi", null).show()
    }

    private inner class Recorder : Dialog(this@MacroActivity) {
        private inner class Hit(val k: String, val t0: Long) { var t1 = 0L }
        private val hits = ArrayList<Hit>()
        private val holding = HashMap<String, Hit>() // nút đang giữ -> bước của nó
        private val waitMod = LinkedHashMap<String, Long>() // nút phụ đang giữ, chưa biết bấm riêng hay làm tổ hợp
        private val usedMod = HashSet<String>()
        private val on = HashSet<String>()
        /** Hướng đang gạt của mỗi cần: bước đang ghi và số thứ tự hướng (0 = phải, theo chiều kim đồng hồ). */
        private val sticks = HashMap<String, Pair<Hit, Int>>()
        private val dirs = listOf("right", "down-right", "down", "down-left", "left", "up-left", "up", "up-right")
        private fun stick(s: String, x: Float, y: Float) {
            val mag = hypot(x, y); val t = SystemClock.uptimeMillis(); val cur = sticks[s]
            if (mag < .4f) { if (cur != null) { cur.first.t1 = t; sticks.remove(s) }; return }
            if (mag < .7f) return
            val deg = (Math.toDegrees(Math.atan2(y.toDouble(), x.toDouble())) + 360) % 360; val d = ((deg + 22.5) / 45).toInt() % 8
            if (cur != null) {
                // Xoay cần: chỉ sang hướng mới khi lệch hẳn, đứng giữa hai hướng thì không nhảy qua lại
                val off = Math.abs((deg - cur.second * 45 + 540) % 360 - 180); if (d == cur.second || off < 31) return
                cur.first.t1 = t
            }
            sticks[s] = add("$s:${dirs[d]}", t) to d
        }
        private val bound = HashSet<String>(); private val mods = HashSet<String>()
        private lateinit var flow: Flow; private lateinit var info: TextView

        fun begin() {
            val acts = ConfigStore.actions(cfg)
            for (i in 0 until acts.length()) { val x = acts.getJSONObject(i); val m = x.optString("mode", "all")
                if (x === a || !(m == "all" || mode == "all" || m == mode)) continue
                for (c in ConfigStore.combos(x)) { bound.add(c); if ('+' in c) mods.add(c.substringBefore('+')) } }
            setCancelable(true); setCanceledOnTouchOutside(false)
            setContentView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; val p = Ui.dp(context, 24f); setPadding(p, p, p, p); background = Ui.bg(Ui.CARD, 28f, null, context)
                addView(Ui.text(context, "Đang ghi", 21f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
                info = Ui.text(context, "Bấm tay cầm đúng như lúc chơi", 15f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 6f), 0, Ui.dp(context, 16f)) }
                addView(info)
                flow = Flow(context, Ui.dp(context, 8f), center = true)
                addView(ScrollView(context).apply { addView(flow); isVerticalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, Ui.dp(context, 128f)))
                addView(Ui.footer(context, Ui.button(context, "Hủy") { dismiss() }, Ui.button(context, "Xong", primary = true) { save() }).apply { background = null; setPadding(0, Ui.dp(context, 14f), 0, 0) })
            })
            window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            show()
            window?.setLayout(minOf(resources.displayMetrics.widthPixels - Ui.dp(context, 40f), Ui.dp(context, 380f)), -2)
        }

        private fun add(k: String, t: Long): Hit {
            val h = Hit(k, t); if (hits.size < Macros.MAX) { hits.add(h); flow.addView(ComboView(context, k, 34f)); (flow.parent as ScrollView).post { (flow.parent as ScrollView).fullScroll(View.FOCUS_DOWN) } }
            info.text = "Đã ghi ${hits.size} bước" + if (hits.size >= Macros.MAX) " (tối đa)" else ""
            return h
        }

        private fun key(n: String, down: Boolean) {
            val t = SystemClock.uptimeMillis()
            if (down) {
                if (!on.add(n)) return
                val m = waitMod.keys.firstOrNull { it != n && "$it+$n" in bound }
                when { m != null -> { usedMod.add(m); holding[n] = add("$m+$n", t) }; n in mods -> waitMod[n] = t; else -> holding[n] = add(n, t) }
            } else {
                if (!on.remove(n)) return
                holding.remove(n)?.let { it.t1 = t }
                val t0 = waitMod.remove(n)
                if (t0 != null && !usedMod.remove(n)) add(n, t0).t1 = t // nút phụ bấm riêng
            }
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            val n = PadLabel.nameOf(e) ?: return super.dispatchKeyEvent(e)
            if ((n == "lt" || n == "rt") && n in axisSeen) return true
            if (e.repeatCount == 0) key(n, e.action == KeyEvent.ACTION_DOWN)
            return true
        }

        private val axisSeen = HashSet<String>()
        override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
            if (e.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return super.dispatchGenericMotionEvent(e)
            for (n in listOf("lt", "rt")) { val v = PadCapture.trigger(e, n); if (v > .05f) axisSeen.add(n); if (n in axisSeen) { if (v > .5f) key(n, true) else if (v < .3f) key(n, false) } }
            val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
            for ((n, d) in listOf("dleft" to (hx < -.5f), "dright" to (hx > .5f), "dup" to (hy < -.5f), "ddown" to (hy > .5f))) if (d) { hat.add(n); key(n, true) } else if (hat.remove(n)) key(n, false)
            val (x, y) = PadCapture.right(e); stick("rs", x, y)
            stick("ls", e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y))
            return true
        }
        private val hat = HashSet<String>()

        private fun save() {
            val now = SystemClock.uptimeMillis()
            for (h in hits) if (h.t1 == 0L) h.t1 = now
            fun r(v: Long) = ((v + 5) / 10 * 10).toInt()
            val l = hits.sortedBy { it.t0 }
            dismiss()
            if (l.isEmpty()) { toast("Chưa bấm nút nào"); return }
            setSteps(l.mapIndexed { i, h ->
                val hold = r(h.t1 - h.t0).coerceIn(20, 10_000)
                JSONObject().put("k", h.k).put("hold", hold).put("next", l.getOrNull(i + 1)?.let { r(it.t0 - h.t0).coerceIn(16, 10_000) } ?: (hold + 100))
            })
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = if (currentFocus !is EditText && idle.handleKey(e)) true else super.dispatchKeyEvent(e)
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = if (idle.handleMotion(e)) true else super.dispatchGenericMotionEvent(e)

    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()
}
