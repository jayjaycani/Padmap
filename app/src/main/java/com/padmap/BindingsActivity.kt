package com.padmap

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * Màn "Bố trí nút": liệt kê mọi thao tác, gán tổ hợp bằng cách bấm thật trên tay cầm,
 * thêm thao tác tự tạo (chạm 1 điểm, vuốt theo hướng, vuốt từ A tới B, nhấn giữ).
 */
class BindingsActivity : Activity(), NeedsPad {
    private lateinit var cfg: JSONObject
    private lateinit var list: LinearLayout

    // ----- Bắt tổ hợp từ tay cầm -----
    private val pad = PadCapture()

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        cfg = ConfigStore.load(this)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.screen(this, "Gán nút", list, Ui.footer(this, Ui.button(this, "Mặc định") { confirmReset() }.apply { tag = "c:reset" },
            Ui.button(this, "Thêm thao tác", primary = true) { addCustom() }.apply { tag = "c:add" }), help = { Coach.show(window.decorView as android.view.ViewGroup, "bind", coachSteps()) })
        showLayout = intent.getStringExtra("layout")
        render()
        // Mở từ bảng phím: vào thẳng thao tác vừa chạm
        val want = if (savedInstanceState == null) intent.getStringExtra("edit") else null
        val act = ConfigStore.actions(cfg).let { q -> (0 until q.length()).map { q.getJSONObject(it) } }.firstOrNull { it.optString("id") == want }
        if (act != null) { if (act.optString("dir") == "macro") openMacro(act) else edit(act) } else Coach.auto(this, "bind", coachSteps())
    }

    private fun save() = ConfigStore.save(this, cfg)

    // ---------- Danh sách ----------

    /** Layout đang xem (mỗi layout có bộ nút riêng). */
    private var showLayout: String? = null

    private fun render() {
        list.removeAllViews()
        val lays = ConfigStore.layoutList(cfg)
        if (showLayout == null || lays.none { it.getString("id") == showLayout }) showLayout = lays.firstOrNull()?.getString("id")
        list.addView(Ui.text(this, "Bấm vào một thao tác rồi bấm nút thật trên tay cầm. Map phím tạm dừng khi ở màn này.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, Ui.dp(context, 4f), 0) })
        if (Cloud.free(this)) list.addView(Ui.card(this).apply {
            val p = Ui.dp(context, 16f); setPadding(p, p, p, p)
            addView(Ui.text(context, "Bản miễn phí", 16f, bold = true))
            addView(Ui.text(context, "Đang chạy: chạm, cần trái, giữ chạy và bộ nút đầu tiên. Vuốt, tổ hợp (RB + A…), turbo, macro, các bộ nút khác vẫn sửa được nhưng chỉ chạy khi mở khóa.", 14f, Ui.MUTED), Ui.lp(top = Ui.dp(context, 4f)))
            addView(Ui.button(context, "Mở khóa", primary = true) { startActivity(android.content.Intent(context, BuyActivity::class.java)) }, Ui.lp(top = Ui.dp(context, 12f)))
        }, Ui.lp(top = Ui.dp(this, 16f)))
        list.addView(dpadCard(lays).apply { tag = "c:dpad" }, Ui.lp(top = Ui.dp(this, 16f)))
        val acts = ConfigStore.actions(cfg)
        val groups = LinkedHashMap<String, MutableList<JSONObject>>()
        for (i in 0 until acts.length()) {
            val a = acts.getJSONObject(i)
            val m = a.optString("mode", "all")
            if (showLayout != null && m != "all" && m != showLayout) continue
            groups.getOrPut(a.optString("group", "Khác")) { ArrayList() }.add(a)
        }
        var firstCard = true
        fun group(g: String, items: List<JSONObject>) {
            if (items.isEmpty()) return
            list.addView(Ui.header(this, g))
            val card = Ui.card(this)
            if (firstCard) { card.tag = "c:acts"; firstCard = false }
            items.forEachIndexed { i, a -> card.addView(row(a, i < items.size - 1)) }
            list.addView(card)
        }
        // Nhóm chỉ có một nút trùng tên nhóm thì gom chung một thẻ cho gọn
        val solo = groups.filter { (g, its) -> its.size == 1 && its[0].optString("name") == g }
        group("Các nút", solo.values.map { it[0] })
        for ((g, items) in groups) if (g !in solo) group(g, items)
        list.addView(Ui.header(this, "Cố định"))
        val fixed = Ui.card(this)
        val rows = ArrayList<Pair<String, String>>()
        rows.add("Cần trái" to "Joystick")
        if (ConfigStore.isEfootball(this)) rows.add("Cần phải" to "Flick skill, tay ảo phạt góc, sút pen")
        else if (ConfigStore.hasFlick(cfg)) rows.add("Cần phải" to "Kỹ thuật: gạt hướng nào thì vuốt nút ${ConfigStore.pointName(cfg, "dash")} hướng đó")
        for (l in ConfigStore.layoutList(cfg)) l.optString("key").takeIf { it.isNotEmpty() }?.let {
            rows.add(ConfigStore.prettyKey(it) to "Chuyển sang layout \"${l.optString("name")}\"")
        }
        if (ConfigStore.isEfootball(this)) {
            rows.add("${PadLabel.of("lt")} (phạt góc)" to "Bật / tắt con trỏ")
            rows.add("Cần phải (phạt góc)" to "Con trỏ bật: di con trỏ. Con trỏ tắt: tay ảo kéo hướng đá")
            rows.add("${PadLabel.of("rt")} (phạt góc)" to "Chạm vào chỗ con trỏ đang đứng (khi con trỏ bật)")
        }
        for ((k, v) in rows) fixed.addView(infoRow(k, v))
        list.addView(fixed)
        if (!ConfigStore.isEfootball(this) && ConfigStore.actions(cfg).length() == 0)
            list.addView(Ui.text(this, "Trò này chưa có thao tác nào. Bấm \"Thêm thao tác\" để tạo nút chạm, vuốt hoặc giữ.",
                15f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 4f), Ui.dp(context, 16f), 0, 0) }, 1)
    }

    private fun coachSteps() = listOf(
        Coach.Step("c:dpad", "Layout theo D‑pad", "Mỗi hướng D‑pad là một bộ nút riêng (layout), vd ↑ Đá thường, → Phạt góc, ↓ Penalty. Trong game bấm D‑pad để đổi.\n• Chạm ô để xem nút của layout đó.\n• Chạm lần nữa hoặc giữ: Đổi tên, Đổi hướng (đổi chỗ với layout khác), Sao chép sang hướng khác, Xóa.\n• Ô \"+ Tạo\": tạo layout mới, sao chép từ layout có sẵn hoặc mới tinh."),
        Coach.Step("c:acts", "Thao tác và nút", "Mỗi dòng là một thao tác (chạm, vuốt lên/xuống/trái/phải…). Bấm vào để:\n• Gán nút: bấm thật trên tay cầm. Giữ nút phụ (RB, LB…) rồi bấm nút chính để gán tổ hợp như RB + A.\n• Một thao tác gán được nhiều tổ hợp (\"A hoặc LB\").\n• Áp dụng thay đổi cho cả layout khác có cùng nút."),
        Coach.Step("c:add", "Thêm thao tác", "Tạo nút mới cho game: chạm, giữ, vuốt, hoặc macro (bấm một nút, tay cầm tự bấm cả chuỗi). Sau đó bấm \"Đặt nút\" ở trang trò chơi để đặt chỗ chạm trên game."),
        Coach.Step("c:reset", "Mặc định", "Đưa toàn bộ nút về như ban đầu (có hỏi lại trước khi làm)."),
    )

    // ---------- Layout theo D-pad ----------

    /** 4 hướng D-pad như tay cầm: mỗi hướng là một layout (hoặc ô trống để tạo). */
    private fun dpadCard(lays: List<JSONObject>): LinearLayout {
        val card = Ui.card(this)
        val p = Ui.dp(this, 16f); card.setPadding(p, p, p, p)
        card.addView(Ui.text(this, "Layout theo D‑pad", 17f, Ui.TEXT, true).apply { setPadding(Ui.dp(context, 2f), 0, 0, 0) })
        card.addView(Ui.text(this, "Bấm D‑pad trong game để đổi. Chạm ô đang chọn để đổi tên, sao chép, xóa", 13f, Ui.MUTED)
            .apply { setPadding(Ui.dp(context, 2f), Ui.dp(context, 3f), 0, Ui.dp(context, 12f)) })
        fun tile(k: String): android.view.View {
            val l = LayoutOps.byKey(cfg, k)
            val on = l != null && l.getString("id") == showLayout
            return TextView(this).apply {
                text = LayoutOps.arrow(k) + "\n" + (l?.optString("name") ?: "+ Tạo")
                textSize = 13.5f; gravity = Gravity.CENTER; maxLines = 2; typeface = Ui.font(context, 600)
                setTextColor(if (on) Ui.ON_ACCENT else if (l == null) Ui.MUTED else Ui.TEXT)
                background = Ui.bg(if (on) Ui.ACCENT else Ui.CARD2, 18f, null, context); foreground = Ui.ripple(context, 18f)
                setPadding(Ui.dp(context, 6f), Ui.dp(context, 11f), Ui.dp(context, 6f), Ui.dp(context, 11f)); setLineSpacing(0f, 1.1f)
                setOnClickListener {
                    when {
                        l == null -> createAt(k)
                        on -> layoutMenu(l)
                        else -> { showLayout = l.getString("id"); render() }
                    }
                }
                if (l != null) setOnLongClickListener { layoutMenu(l); true }
            }
        }
        fun row(vararg cells: String?) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (c in cells) addView(if (c == null) android.view.View(context) else tile(c),
                Ui.lp(w = 0, weight = 1f).apply { setMargins(Ui.dp(context, 3f), Ui.dp(context, 3f), Ui.dp(context, 3f), Ui.dp(context, 3f)) })
        }
        card.addView(row(null, "dup", null))
        card.addView(row("dleft", null, "dright"))
        card.addView(row(null, "ddown", null))
        // Layout không gắn nút D-pad (nếu có)
        val loose = lays.filter { it.optString("key") !in LayoutOps.dpadKeys }
        for (l in loose) card.addView(Ui.button(this, l.optString("name") + " (chưa gắn nút)", l.getString("id") == showLayout) {
            if (showLayout == l.getString("id")) layoutMenu(l) else { showLayout = l.getString("id"); render() }
        }, Ui.lp(top = Ui.dp(this, 6f)))
        return card
    }

    private fun createAt(key: String) {
        LayoutOps.keyUsedBy(cfg, key)?.let {
            toast("${ConfigStore.prettyKey(key)} đang gán cho \"${it.optString("name")}\". Bỏ gán ở đó trước."); return
        }
        val lays = ConfigStore.layoutList(cfg)
        val opts = ArrayList<Pair<String, String?>>()
        if (lays.isEmpty() && (0 until ConfigStore.actions(cfg).length()).map { ConfigStore.actions(cfg).getJSONObject(it) }
                .any { it.optString("mode", "all") == "all" && it.optString("id") != "dash" }) opts.add("Dùng các nút đang có" to "*")
        for (l in lays) opts.add("Sao chép \"${l.optString("name")}\" ${LayoutOps.arrow(l.optString("key"))}" to l.getString("id"))
        opts.add("Mới tinh (trống)" to null)
        Dlg(this).setTitle("Layout mới ở ${LayoutOps.arrow(key)} ${LayoutOps.dirName(key)}")
            .setItems(opts.map { it.first }.toTypedArray()) { _, w ->
                askName("Tên layout", "Layout ${lays.size + 1}") { name ->
                    val l = LayoutOps.create(cfg, key, opts[w].second, name)
                    save(); showLayout = l.getString("id"); render()
                    toast("Đã tạo \"$name\". Bấm ${ConfigStore.prettyKey(key)} trong game để chuyển sang.")
                }
            }.setNegativeButton("Hủy", null).show()
    }

    private fun askName(title: String, cur: String, f: (String) -> Unit) {
        val e = Ui.field(this, "Tên", cur).apply { inputType = InputType.TYPE_CLASS_TEXT; typeface = Ui.font(context, 400) }
        Dlg(this).setTitle(title).setView(e)
            .setPositiveButton("Lưu") { _, _ -> f(e.text.toString().trim().ifEmpty { cur }) }
            .setNegativeButton("Hủy", null).show()
    }

    private fun layoutMenu(l: JSONObject) {
        val name = l.optString("name")
        Dlg(this).setTitle("${LayoutOps.arrow(l.optString("key"))} $name")
            .setItems(arrayOf("Đổi tên", "Đổi hướng D-pad", "Sao chép sang hướng khác", "Xóa layout")) { _, w ->
                when (w) {
                    0 -> askName("Tên layout", name) { l.put("name", it); save(); render() }
                    1 -> pickKey("Chuyển \"$name\" sang hướng", l, allowTaken = true) { k ->
                        LayoutOps.setKey(cfg, l, k)?.let { toast(it) } ?: run { save(); render() }
                    }
                    2 -> pickKey("Sao chép \"$name\" sang hướng", l, allowTaken = false) { k ->
                        LayoutOps.keyUsedBy(cfg, k)?.let { toast("${ConfigStore.prettyKey(k)} đang gán cho \"${it.optString("name")}\". Bỏ gán ở đó trước."); return@pickKey }
                        askName("Tên layout mới", "$name (bản sao)") { n ->
                            val c = LayoutOps.create(cfg, k, l.getString("id"), n); save(); showLayout = c.getString("id"); render()
                        }
                    }
                    3 -> Dlg(this).setTitle("Xóa layout \"$name\"?")
                        .setMessage("Xóa cả các nút riêng của layout này. Không ảnh hưởng layout khác.")
                        .setPositiveButton("Xóa") { _, _ -> LayoutOps.delete(cfg, l.getString("id")); save(); showLayout = null; render() }
                        .setNegativeButton("Hủy", null).show()
                }
            }.setNegativeButton("Đóng", null).show()
    }

    /** Chọn hướng D-pad. allowTaken: cho chọn hướng đã có layout (hai layout đổi chỗ). */
    private fun pickKey(title: String, self: JSONObject, allowTaken: Boolean, f: (String) -> Unit) {
        val keys = LayoutOps.dpadKeys.filter { it != self.optString("key") && (allowTaken || LayoutOps.byKey(cfg, it) == null) }
        if (keys.isEmpty()) { toast("Không còn hướng D-pad trống"); return }
        val labels = keys.map { k -> "${LayoutOps.arrow(k)} ${LayoutOps.dirName(k)}" +
            (LayoutOps.byKey(cfg, k)?.let { " — đổi chỗ với \"${it.optString("name")}\"" } ?: " — trống") }
        Dlg(this).setTitle(title).setItems(labels.toTypedArray()) { _, w -> f(keys[w]) }
            .setNegativeButton("Hủy", null).show()
    }

    /** Phần cần nói thêm ngoài tên: kiểu vuốt, độ nhạy riêng, dùng ở mọi layout. Không có gì đặc biệt thì để trống. */
    private fun describe(a: JSONObject, title: String): String {
        val kind = when (a.optString("dir", "tap")) {
            "up" -> "Vuốt lên"; "down" -> "Vuốt xuống"; "left" -> "Vuốt trái"; "right" -> "Vuốt phải"
            "to" -> "Vuốt từ A tới B"; "path" -> "Vuốt theo đường vẽ"; "aim" -> "Giữ rồi gạt cần phải để ngắm"; "look" -> "Gạt cần phải để xoay góc nhìn"; else -> ""
        }
        val out = ArrayList<String>()
        if (a.optString("dir") == "macro") return Macros.describe(a)
        if (a.optString("id") == "dash") out.add("Giữ nút là giữ tay ở nút chạy")
        else if (kind.isNotEmpty() && !title.contains(kind, true)) out.add(kind)
        Press.summary(a).takeIf { it.isNotEmpty() }?.let { out.add(it.replaceFirstChar { ch -> ch.lowercase() }) }
        if (a.optString("dir") !in setOf("aim", "look") && (a.has("dist") || a.has("timeMs"))) out.add("độ nhạy riêng")
        if (a.optString("mode", "all") == "all" && ConfigStore.layoutList(cfg).size > 1) out.add("mọi layout")
        return out.joinToString(" · ").replaceFirstChar { it.uppercase() }
    }

    private fun row(a: JSONObject, divider: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = Ui.dp(context, 58f)
        val p = Ui.dp(context, 18f)
        setPadding(p, Ui.dp(context, 11f), Ui.dp(context, 14f), Ui.dp(context, 11f))
        if (divider) background = Ui.hair(context, 18f)
        foreground = Ui.ripple(context)

        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // Tên nhóm đã ghi ở trên thẻ, không nhắc lại ("Chuyền · Vuốt lên" thành "Vuốt lên")
        val name = a.optString("name", "?").removePrefix(a.optString("group") + " · ")
        left.addView(Ui.text(context, name, 15.5f, Ui.TEXT, true))
        describe(a, name).takeIf { it.isNotEmpty() }?.let { left.addView(Ui.even(Ui.text(context, it, 13f, Ui.MUTED)).apply { setPadding(0, Ui.dp(context, 2f), Ui.dp(context, 8f), 0) }) }
        addView(left, Ui.lp(w = 0, weight = 1f))

        val right = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val combos = ConfigStore.combos(a)
        if (a.optString("dir") == "look") right.addView(Ui.chip(context, "Cần phải"))
        else if (combos.isEmpty()) right.addView(Ui.chip(context, "Gán nút", dashed = true))
        else {
            // Nhiều hơn hai tổ hợp thì chỉ hiện hai cái đầu, bấm vào dòng là thấy đủ
            combos.take(2).forEachIndexed { i, c -> right.addView(ComboView(context, c, 29f), Ui.lp(w = WRAP_CONTENT).apply { if (i > 0) marginStart = Ui.dp(context, 10f) }) }
            if (combos.size > 2) right.addView(Ui.text(context, "+${combos.size - 2}", 13f, Ui.MUTED, true).apply { setPadding(Ui.dp(context, 6f), 0, 0, 0) })
        }
        addView(right, Ui.lp(w = WRAP_CONTENT))
        setOnClickListener { if (a.optString("dir") == "macro") openMacro(a) else edit(a) }
    }

    private fun infoRow(k: String, v: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        val p = Ui.dp(context, 18f)
        setPadding(p, Ui.dp(context, 11f), p, Ui.dp(context, 11f))
        addView(Ui.text(context, k, 14f, Ui.TEXT, true), Ui.lp(w = Ui.dp(context, 118f)))
        addView(Ui.text(context, v, 14f, Ui.MUTED), Ui.lp(w = 0, weight = 1f))
    }

    // ---------- Sửa một thao tác ----------

    private fun edit(a: JSONObject) {
        val custom = a.optBoolean("custom", false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(context, 22f); setPadding(p, 0, p, Ui.dp(context, 6f))
        }
        fun label(s: String) = Ui.text(this, s, 14f, Ui.MUTED, true).apply { setPadding(0, Ui.dp(context, 18f), 0, Ui.dp(context, 8f)) }
        val nameField: EditText
        var kindPick = -1
        val kinds = listOf("tap" to "Chạm / giữ", "up" to "Vuốt lên", "down" to "Vuốt xuống",
            "left" to "Vuốt trái", "right" to "Vuốt phải", "to" to "Vuốt từ A tới B")

        nameField = Ui.field(this, "Tên thao tác (vd: Sút xoáy)", a.optString("name")).apply { inputType = InputType.TYPE_CLASS_TEXT; typeface = Ui.font(context, 400) }
        box.addView(nameField, Ui.lp(top = Ui.dp(this, 4f)))
        if (custom) {
            box.addView(label("Kiểu chạm"))
            box.addView(Ui.choices(this, kinds.map { it.second }, kinds.indexOfFirst { it.first == a.optString("dir", "tap") }) { kindPick = it })
        }

        // Áp dụng thay đổi cho cùng nút ở layout khác (bản sao từ cùng một nút)
        val sibs = ConfigStore.siblings(cfg, a)
        val applyTo = HashSet<JSONObject>()
        if (sibs.isNotEmpty()) {
            box.addView(label("Áp dụng thay đổi cho cả"))
            for (x in sibs) box.addView(Ui.check(this, ConfigStore.layoutName(cfg, x.optString("mode")) + if (ConfigStore.combos(x) == ConfigStore.combos(a)) "" else "  (đang khác)").apply {
                setOnCheckedChangeListener { _, c -> if (c) applyTo.add(x) else applyTo.remove(x) }
            })
        } else if (ConfigStore.layoutList(cfg).size > 1 && a.optString("mode", "all") != "all") {
            box.addView(Ui.button(this, "Thêm thao tác này vào layout khác") {
                val others = ConfigStore.layoutList(cfg).filter { it.getString("id") != a.optString("mode") }
                Dlg(this).setTitle("Thêm vào layout").setItems(others.map { it.optString("name") }.toTypedArray()) { _, w ->
                    ConfigStore.actions(cfg).put(ConfigStore.copyAction(cfg, a, others[w].getString("id")))
                    if (!a.has("origin")) a.put("origin", a.optString("id"))
                    save(); toast("Đã thêm vào \"${others[w].optString("name")}\"")
                }.show()
            }, Ui.lp(top = Ui.dp(this, 10f)))
        }

        box.addView(label("Nút trên tay cầm"))
        val comboBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(comboBox)

        fun refreshCombos() {
            comboBox.removeAllViews()
            val combos = ConfigStore.combos(a)
            if (combos.isEmpty()) comboBox.addView(Ui.text(this, "Chưa gán nút nào", 15f, Ui.TEXT).apply { setPadding(0, 0, 0, Ui.dp(context, 4f)) })
            for (c in combos) {
                comboBox.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    addView(ComboView(context, c, 38f), Ui.lp(w = WRAP_CONTENT))
                    addView(LinearLayout(context), Ui.lp(w = 0, weight = 1f))
                    addView(Ui.iconButton(context, R.drawable.ic_x, "Bỏ ${ConfigStore.pretty(c)}", Ui.MUTED, pad = 13f) {}.apply {
                        setOnClickListener { ConfigStore.setCombos(a, ConfigStore.combos(a) - c); save(); refreshCombos() }
                    })
                })
            }
        }
        refreshCombos()
        box.addView(Ui.pill(this, R.drawable.ic_pad, "Bấm nút trên tay cầm", Ui.CARD2, Ui.TEXT, 50f, 15.5f) {
            capture { combo -> assign(a, combo) { refreshCombos() } }
        }, Ui.lp(h = Ui.dp(this, 50f), top = Ui.dp(this, 8f)))
        box.addView(Ui.text(this, "Giữ nút phụ (RB, LB, LT…) rồi bấm nút chính để gán tổ hợp.", 13f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(context, 8f), 0, 0) })

        if (Press.can(a)) {
            box.addView(label("Kiểu bấm"))
            box.addView(Press.section(this, cfg, a) {})
        }

        if (a.optString("id") != "dash" && a.optString("dir") !in setOf("aim", "look", "path") && (custom || a.optString("dir", "tap") != "tap")) {
            box.addView(label("Độ nhạy riêng"))
            val sens = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(sens)
            fun buildSens() {
                sens.removeAllViews()
                if (a.optString("dir", "tap") != "to")
                    sens.addView(ownSlider(a, "dist", "swipeDist", "Độ dài vuốt", 0.03, 0.40, 0.01, "%", 0.12))
                sens.addView(ownSlider(a, "timeMs", "swipeTimeMs", "Thời gian vuốt hết", 30.0, 800.0, 10.0, "ms", 300.0))
                sens.addView(Ui.button(this, "Về độ nhạy chung") {
                    a.remove("dist"); a.remove("timeMs"); buildSens()
                }, Ui.lp(top = Ui.dp(this, 4f)))
            }
            buildSens()

        }

        val b = Dlg(this)
            .setTitle(a.optString("name"))
            .setView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(box) })
            .setPositiveButton("Xong") { _, _ ->
                nameField.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { a.put("name", it) }
                if (custom) {
                    if (kindPick >= 0) a.put("dir", kinds[kindPick].first)
                }
                for (x in applyTo) {
                    x.put("name", a.optString("name"))
                    for (c in ConfigStore.combos(a)) ConfigStore.comboOwner(cfg, x, c)?.takeIf { it !== a }?.let { o -> ConfigStore.setCombos(o, ConfigStore.combos(o) - c) }
                    ConfigStore.setCombos(x, ConfigStore.combos(a))
                    for (k in listOf("dist", "timeMs") + Press.KEYS) if (a.has(k)) x.put(k, a.get(k)) else x.remove(k)
                    if (a.optString("press") == "seq") Press.setSpots(cfg, x, (a.optJSONArray("seq")?.length() ?: 1) + 1)
                    if (custom) x.put("dir", a.optString("dir"))
                }
                save(); render()
            }
        if (custom) b.setNeutralButton("Xóa thao tác") { _, _ -> removeAction(a) }
        b.show()
    }

    /** Thanh kéo độ nhạy riêng: chưa kéo thì hiện giá trị chung kèm chữ "(chung)". */
    private fun ownSlider(a: JSONObject, key: String, globalKey: String, label: String,
                          min: Double, max: Double, step: Double, unit: String, def: Double) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(context, 6f), 0, 0)
            val global = cfg.optDouble(globalKey, def)
            fun fmt(v: Double) = if (unit == "%") "${Math.round(v * 100)}%" else "${Math.round(v)} ms"
            fun show(v: Double, own: Boolean) = fmt(v) + if (own) "" else " (chung)"
            val cur = (if (a.has(key)) a.getDouble(key) else global).coerceIn(min, max)
            val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            top.addView(Ui.text(context, label, 14f), Ui.lp(w = 0, weight = 1f))
            val value = Ui.text(context, show(cur, a.has(key)), 14f, Ui.ACCENT_TEXT, true)
            top.addView(value, Ui.lp(w = WRAP_CONTENT))
            addView(top)
            addView(android.widget.SeekBar(context).apply {
                Ui.styleSeek(this)
                this.max = Math.round((max - min) / step).toInt()
                progress = Math.round((cur - min) / step).toInt()
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val v = Math.round((min + p * step) * 1000) / 1000.0
                        if (unit == "ms") a.put(key, v.toLong()) else a.put(key, v)
                        value.text = show(v, true)
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
                })
            }, Ui.lp().apply { val m = -Ui.dp(context, 12f); marginStart = m; marginEnd = m })
        }

    /** Gán tổ hợp cho thao tác; nếu đang dùng ở thao tác khác thì hỏi chuyển sang. */
    private fun assign(a: JSONObject, combo: String, done: () -> Unit) {
        val reserved = ConfigStore.reservedKeys(cfg)
        combo.split("+").firstOrNull { it in reserved }?.let { toast(reserved[it]!!); return }
        if (a.optString("id") == "dash" && combo.contains("+")) { toast("Dash chỉ gán được 1 nút (giữ nút đó để chạy)"); return }
        if (combo in ConfigStore.combos(a)) { done(); return }
        val owner = ConfigStore.comboOwner(cfg, a, combo)
        val doIt = {
            owner?.let { ConfigStore.setCombos(it, ConfigStore.combos(it) - combo) }
            ConfigStore.setCombos(a, ConfigStore.combos(a) + combo)
            save(); done(); render()
        }
        if (owner == null) doIt()
        else Dlg(this)
            .setTitle("Tổ hợp đã được dùng")
            .setMessage("${ConfigStore.pretty(combo)} đang dùng cho \"${owner.optString("name")}\". Chuyển sang thao tác này?")
            .setPositiveButton("Chuyển") { _, _ -> doIt() }
            .setNegativeButton("Thôi", null)
            .show()
    }

    private fun removeAction(a: JSONObject) {
        val acts = ConfigStore.actions(cfg)
        for (i in acts.length() - 1 downTo 0) if (acts.getJSONObject(i) === a) acts.remove(i)
        // Chỉ xóa điểm khi không còn thao tác nào khác dùng nó (một điểm có thể có nhiều hướng)
        val used = (0 until acts.length()).map { acts.getJSONObject(it) }.flatMap { listOf(it.optString("at"), it.optString("to")) }.toSet()
        Press.set(cfg, a, "") // bỏ luôn các chỗ chạm lần lượt
        cfg.optJSONObject("pos")?.let { pos -> a.optString("at").takeIf { it.startsWith("c") && it !in used }?.let { pos.remove(it) }
            a.optString("to").takeIf { it.startsWith("c") && it !in used }?.let { pos.remove(it) } }
        save(); render()
    }

    private fun addCustom() {
        Dlg(this).setTitle("Thêm thao tác")
            .setItems(listOf("Nút chạm, giữ hoặc vuốt", "Macro: tự bấm cả chuỗi nút"), intArrayOf(R.drawable.ic_touch, R.drawable.ic_macro)) { _, w ->
                if (w == 0) addTouch() else {
                    val n = ConfigStore.actions(cfg).let { q -> (0 until q.length()).count { q.getJSONObject(it).optString("dir") == "macro" } } + 1
                    val a = JSONObject().put("id", "m" + System.currentTimeMillis().toString(36)).put("name", "Macro $n").put("group", "Macro").put("custom", true)
                        .put("mode", showLayout ?: "all").put("dir", "macro").put("combos", org.json.JSONArray()).put("steps", org.json.JSONArray()).put("repeat", "once")
                    ConfigStore.actions(cfg).put(a); save(); openMacro(a)
                }
            }.show()
    }

    private fun openMacro(a: JSONObject) { save(); startActivity(android.content.Intent(this, MacroActivity::class.java).putExtra("id", a.optString("id"))) }

    /** Quay lại từ màn macro: nạp lại vì màn đó tự lưu. */
    override fun onRestart() { super.onRestart(); cfg = ConfigStore.load(this); render() }

    private fun addTouch() {
        val acts = ConfigStore.actions(cfg)
        val n = (0 until acts.length()).count { acts.getJSONObject(it).optBoolean("custom", false) } + 1
        val id = "c" + System.currentTimeMillis().toString(36)
        val pos = cfg.optJSONObject("pos") ?: JSONObject().also { cfg.put("pos", it) }
        pos.put(id, org.json.JSONArray(listOf(0.5, 0.5)))
        pos.put(id + "_to", org.json.JSONArray(listOf(0.6, 0.5)))
        val a = JSONObject().put("id", id).put("name", "Thao tác $n").put("group", "Tự tạo").put("custom", true)
            .put("mode", showLayout ?: "all").put("at", id).put("to", id + "_to").put("dir", "tap").put("combos", org.json.JSONArray())
        acts.put(a); save(); render(); edit(a)
    }

    private fun confirmReset() {
        Dlg(this)
            .setTitle("Khôi phục bộ phím mặc định?")
            .setMessage(if (ConfigStore.isEfootball(this))
                "Các tổ hợp đã gán và thao tác tự tạo sẽ bị thay bằng bộ phím eFootball mặc định. Vị trí các điểm giữ nguyên."
                else "Xóa hết các thao tác của trò này?")
            .setPositiveButton("Khôi phục") { _, _ ->
                cfg.put("actions", JSONObject(ConfigStore.defaultText(this)).getJSONArray("actions"))
                save(); render()
            }
            .setNegativeButton("Thôi", null).show()
    }

    // ---------- Đọc tay cầm ----------

    private fun capture(cb: (String) -> Unit) = PadAsk(this, cb = cb).ask()

    private fun handleKey(e: KeyEvent) = pad.handleKey(e)
    private fun handleMotion(e: MotionEvent) = pad.handleMotion(e)

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = if (handleKey(e)) true else super.dispatchKeyEvent(e)

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean =
        if (handleMotion(e)) true else super.dispatchGenericMotionEvent(e)

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
