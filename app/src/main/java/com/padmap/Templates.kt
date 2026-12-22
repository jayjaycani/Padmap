package com.padmap

import org.json.JSONArray
import org.json.JSONObject

/**
 * Bố cục mẫu cho các thể loại game phổ biến. Vị trí canh theo giao diện mặc định của game
 * trên điện thoại ~20:9; mỗi người chỉnh HUD một kiểu nên chỉ là điểm xuất phát: vào game kéo cho khớp.
 */
object Templates {
    class T(val id: String, val name: String, val games: String, val desc: String)

    val list = listOf(
        T("shooter", "Bắn súng", "PUBG, Free Fire, CODM, Blood Strike…",
            "Cần trái đi, cần phải xoay camera. RT bắn, LT ngắm, A nhảy, B ngồi, X nạp đạn. Có layout Đi bộ (D-pad ↑) và Lái xe (D-pad ↓)."),
        T("moba", "MOBA", "Liên Quân, Mobile Legends, Vương Giả…",
            "A đánh thường. Giữ LB / RB / LT + gạt cần phải để ngắm chiêu 1 / 2 / 3, nhả là tung. Y bổ trợ, X hồi máu, B về nhà."),
        T("football", "Bóng đá", "FC Mobile, Dream League…",
            "A chuyền, Y chọc khe, B sút, RT chạy nhanh. Phòng ngự dùng chung các nút này."),
        T("action", "Nhập vai hành động", "Genshin, Wuthering Waves, Zenless…",
            "Cần phải xoay camera. RT đánh, A nhảy, B lướt, X kỹ năng, Y tuyệt kỹ, D-pad đổi nhân vật."),
    )

    fun byId(id: String?) = list.firstOrNull { it.id == id }

    /** Hộp chọn bố cục mẫu; mẫu đoán được xếp đầu. Trả null = trống (tự thêm nút). */
    fun choose(a: android.app.Activity, guess: String?, title: String = "Chọn bố cục mẫu", onPick: (String?) -> Unit) {
        val order = list.sortedBy { if (it.id == guess) 0 else 1 }
        val box = android.widget.LinearLayout(a).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val p = Ui.dp(a, 18f); setPadding(p, Ui.dp(a, 6f), p, Ui.dp(a, 6f))
        }
        box.addView(Ui.text(a, "Có sẵn nút và gán phím theo kiểu quen tay. Vào game kéo các chấm cho khớp nút của bạn là chơi được.", 13f, Ui.MUTED)
            .apply { setPadding(0, 0, 0, Ui.dp(a, 8f)) })
        val dlg = android.app.AlertDialog.Builder(a).setTitle(title)
            .setView(android.widget.ScrollView(a).apply { addView(box) })
            .setNegativeButton("Hủy", null).create()
        fun row(t: String, sub: String, hl: Boolean, f: () -> Unit) = box.addView(android.widget.LinearLayout(a).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(Ui.dp(a, 14f), Ui.dp(a, 12f), Ui.dp(a, 14f), Ui.dp(a, 12f))
            background = Ui.bg(if (hl) Ui.ACCENT_SOFT else Ui.CARD, 14f, if (hl) Ui.ACCENT else Ui.LINE, a)
            addView(Ui.text(a, t, 16f, if (hl) Ui.ACCENT_TEXT else Ui.TEXT, true)); addView(Ui.text(a, sub, 12.5f, Ui.MUTED))
            isClickable = true; foreground = Ui.ripple(a, 14f)
            setOnClickListener { dlg.dismiss(); f() }
        }, Ui.lp(top = Ui.dp(a, 8f)))
        for (t in order) row(t.name + if (t.id == guess) " · đề xuất" else "", t.games + "\n" + t.desc, t.id == guess) { onPick(t.id) }
        row("Trống", "Tự thêm từng nút (chạm, vuốt, chiêu, xoay camera)", false) { onPick(null) }
        dlg.show()
    }

    private val KEYS = mapOf(
        "shooter" to listOf("pubg", "tencent.ig", "freefire", "free fire", "callofduty", "codm", "call of duty", "bloodstrike",
            "blood strike", "farlight", "standoff", "deltaforce", "delta force", "arenabreakout", "arena breakout", "rules of survival"),
        "moba" to listOf("kgvn", "liên quân", "lien quan", "arena of valor", "mobile.legends", "mobilelegends", "mobile legends", "mlbb",
            "sgame", "honor of kings", "vương giả", "wildrift", "wild rift", "tốc chiến", "pokemonunite", "pokemon unite", "onmyoji arena"),
        "football" to listOf("fifamobile", "fc mobile", "fcmobile", "fifa", "dreamleague", "dream league", "dls", "football", "soccer", "bóng đá"),
        "action" to listOf("genshin", "wuthering", "kurogame", "zenless", "honkai impact", "punishing", "naraka", "tower of fantasy", "toweroffantasy"),
    )

    /** Đoán thể loại từ tên gói / tên game. null = không đoán được. */
    fun guess(vararg hints: String?): String? {
        val s = hints.filterNotNull().joinToString(" ").lowercase()
        if (s.isBlank()) return null
        return KEYS.entries.firstOrNull { (_, ks) -> ks.any { it in s } }?.key
    }

    /** Cấu hình đầy đủ của mẫu [id] (dựa trên trò trống). null nếu không có mẫu này. */
    fun build(id: String?): String? {
        val t = byId(id) ?: return null
        val j = JSONObject(Config.blank())
        j.put("template", t.id)
        j.put("mouseToggle", "select")
        val b = B(j)
        when (t.id) {
            "shooter" -> shooter(b)
            "moba" -> moba(b)
            "football" -> football(b)
            "action" -> action(b)
        }
        return j.toString(2)
    }

    private class B(val j: JSONObject) {
        val pos: JSONObject = j.getJSONObject("pos")
        val names: JSONObject = j.optJSONObject("names") ?: JSONObject().also { j.put("names", it) }
        val acts: JSONArray = j.getJSONArray("actions")
        val layouts: JSONArray = j.getJSONArray("layouts")
        var mode = "all"

        fun layout(id: String, name: String, key: String) {
            layouts.put(JSONObject().put("id", id).put("name", name).put("key", key))
            j.optJSONObject("modes")?.put(key, id) ?: j.put("modes", JSONObject().put(key, id))
        }

        /** Thêm một nút: điểm [key] (tự thêm hậu tố layout), tên, vị trí, các nút tay cầm. */
        fun btn(key: String, name: String, x: Double, y: Double, vararg combos: String,
                dir: String = "tap", dist: Double? = null, speed: Double? = null, switch: String? = null): JSONObject {
            val k = if (mode == "all") key else "$key@$mode"
            pos.put(k, JSONArray(listOf(x, y)))
            names.put(k, name)
            val a = JSONObject().put("id", "t_${k.replace("@", "_")}_$dir").put("name", name).put("group", name)
                .put("custom", true).put("mode", mode).put("at", k).put("dir", dir)
                .put("combos", JSONArray(combos.toList()))
            dist?.let { a.put("dist", it) }
            speed?.let { a.put("speed", it) }
            switch?.let { a.put("switch", it) }
            acts.put(a)
            return a
        }

        fun look(x: Double = 0.66, y: Double = 0.36) = btn("clook", "Xoay camera", x, y, dir = "look", dist = 0.22, speed = 1.0)
    }

    private fun shooter(b: B) {
        b.pos.put("joystick", JSONArray(listOf(0.15, 0.70)))
        b.layout("foot", "Đi bộ", "dup")
        b.layout("car", "Lái xe", "ddown")

        b.mode = "foot"
        b.look()
        b.btn("cfire", "Bắn", 0.86, 0.56, "rt")
        b.btn("cads", "Ngắm (scope)", 0.93, 0.42, "lt")
        b.btn("cjump", "Nhảy", 0.94, 0.70, "a")
        b.btn("ccrouch", "Ngồi", 0.87, 0.87, "b")
        b.btn("cprone", "Nằm", 0.95, 0.88, "r3")
        b.btn("creload", "Nạp đạn", 0.79, 0.90, "x")
        b.btn("cpick", "Nhặt / Mở cửa", 0.62, 0.55, "y")
        b.btn("cnade", "Lựu đạn", 0.70, 0.90, "lb")
        b.btn("cheal", "Hồi máu", 0.62, 0.90, "rb")
        b.btn("cgun1", "Súng 1", 0.44, 0.88, "dleft")
        b.btn("cgun2", "Súng 2", 0.56, 0.88, "dright")
        b.btn("cdrive", "Lên xe", 0.68, 0.44, "l3", switch = "car")
        b.btn("cmap", "Bản đồ", 0.93, 0.07, "start")

        b.mode = "car"
        b.look()
        b.btn("cfire", "Bắn", 0.86, 0.56, "rt")
        b.btn("cads", "Ngắm (scope)", 0.93, 0.42, "lt")
        b.btn("cboost", "Tăng tốc", 0.88, 0.70, "a")
        b.btn("cexit", "Xuống xe", 0.68, 0.30, "b", switch = "foot")
        b.btn("chorn", "Còi", 0.80, 0.86, "x")
        b.btn("cseat", "Đổi ghế", 0.75, 0.16, "y")
        b.btn("cmap", "Bản đồ", 0.93, 0.07, "start")
    }

    private fun moba(b: B) {
        b.pos.put("joystick", JSONArray(listOf(0.15, 0.72)))
        b.btn("catk", "Đánh thường", 0.885, 0.80, "a", "rt")
        b.btn("cs1", "Chiêu 1", 0.75, 0.86, "lb", dir = "aim", dist = 0.14)
        b.btn("cs2", "Chiêu 2", 0.79, 0.66, "rb", dir = "aim", dist = 0.14)
        b.btn("cs3", "Chiêu 3", 0.89, 0.57, "lt", dir = "aim", dist = 0.14)
        b.btn("cspell", "Bổ trợ", 0.655, 0.88, "y", dir = "aim", dist = 0.12)
        b.btn("cheal", "Hồi máu", 0.565, 0.88, "x")
        b.btn("crecall", "Về nhà", 0.475, 0.88, "b")
        b.btn("cshop", "Mua đồ", 0.06, 0.42, "start")
    }

    private fun football(b: B) {
        b.pos.put("joystick", JSONArray(listOf(0.14, 0.72)))
        b.btn("cpass", "Chuyền", 0.79, 0.84, "a")
        b.btn("cthrough", "Chọc khe", 0.80, 0.63, "y")
        b.btn("cshoot", "Sút", 0.91, 0.62, "b")
        b.btn("csprint", "Chạy nhanh", 0.91, 0.84, "rt")
        b.btn("cswitch", "Đổi người", 0.70, 0.88, "lb")
        b.btn("cpause", "Tạm dừng", 0.50, 0.05, "start")
    }

    private fun action(b: B) {
        b.pos.put("joystick", JSONArray(listOf(0.15, 0.70)))
        b.look(0.62, 0.40)
        b.btn("catk", "Đánh", 0.89, 0.81, "rt")
        b.btn("cjump", "Nhảy", 0.95, 0.66, "a")
        b.btn("cdash", "Lướt", 0.80, 0.89, "b")
        b.btn("cskill", "Kỹ năng", 0.80, 0.70, "x")
        b.btn("cult", "Tuyệt kỹ", 0.87, 0.58, "y")
        b.btn("cpick", "Nhặt / Nói chuyện", 0.64, 0.55, "rb")
        b.btn("cp1", "Nhân vật 1", 0.95, 0.24, "dup")
        b.btn("cp2", "Nhân vật 2", 0.95, 0.33, "dright")
        b.btn("cp3", "Nhân vật 3", 0.95, 0.42, "ddown")
        b.btn("cp4", "Nhân vật 4", 0.95, 0.51, "dleft")
        b.btn("cmenu", "Menu", 0.03, 0.06, "start")
    }
}
