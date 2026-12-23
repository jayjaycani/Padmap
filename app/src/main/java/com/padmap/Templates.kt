package com.padmap

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bố cục mẫu cho các thể loại game phổ biến. Vị trí canh theo giao diện mặc định của game
 * trên điện thoại ~20:9; mỗi người chỉnh HUD một kiểu nên chỉ là điểm xuất phát: vào game kéo cho khớp.
 */
object Templates {
    class T(val id: String, val name: String, val games: String, val desc: String)

    val list = listOf(
        T("fcmobile", "FC Mobile", "Bản Garena Việt Nam và bản quốc tế",
            "A chuyền, Y chọc khe, B sút, X chuyền bổng, RT tăng tốc. Giữ RB, LB hoặc LT rồi bấm A, B, X, Y ra cứa lòng, sút lốp, sút uy lực, giả sút… Cần phải là kỹ thuật."),
        T("shooter", "Bắn súng", "PUBG, Free Fire, CODM, Blood Strike…",
            "Cần trái đi, cần phải xoay camera. RT bắn, LT ngắm, A nhảy, B ngồi, X nạp đạn. Có layout Đi bộ (D-pad ↑) và Lái xe (D-pad ↓)."),
        T("moba", "MOBA", "Liên Quân, Mobile Legends, Vương Giả…",
            "A đánh thường. Giữ LB / RB / LT + gạt cần phải để ngắm chiêu 1 / 2 / 3, nhả là tung. Y bổ trợ, X hồi máu, B về nhà."),
        T("football", "Bóng đá", "Các game bóng đá khác",
            "A chuyền, Y chọc khe, B sút, RT chạy nhanh. Phòng ngự dùng chung các nút này."),
        T("action", "Nhập vai hành động", "Genshin, Wuthering Waves, Zenless…",
            "Cần phải xoay camera. RT đánh, A nhảy, B lướt, X kỹ năng, Y tuyệt kỹ, D-pad đổi nhân vật."),
    )

    fun byId(id: String?) = list.firstOrNull { it.id == id }

    /** Màu của từng thể loại, dùng cho hình xem trước. */
    val COLORS = mapOf(
        "fcmobile" to (0xFF12233F.toInt() to 0xFF1C8F74.toInt()),
        "shooter" to (0xFF3F4C22.toInt() to 0xFF9A8431.toInt()), "moba" to (0xFF1D3488.toInt() to 0xFF6E43D8.toInt()),
        "football" to (0xFF0D4A30.toInt() to 0xFF1F8E5A.toInt()), "action" to (0xFF5B3FB6.toInt() to 0xFFCF76B0.toInt()))

    /** Hộp chọn bố cục mẫu; mẫu đoán được xếp đầu. Trả null = trống (tự thêm nút). */
    fun choose(a: android.app.Activity, guess: String?, title: String = "Chọn bố cục mẫu", onPick: (String?) -> Unit) {
        val order = list.sortedBy { if (it.id == guess) 0 else 1 }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(a, 20f); setPadding(p, 0, p, Ui.dp(a, 8f))
        }
        box.addView(Ui.text(a, "Nút và phím đã gán sẵn theo kiểu quen tay. Vào game bấm Đặt nút nhanh, chạm lần lượt vào từng nút là khớp.", 14f, Ui.MUTED)
            .apply { setPadding(Ui.dp(a, 2f), 0, 0, Ui.dp(a, 6f)) })
        val dlg = Dlg(a).setTitle(title).setView(android.widget.ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(box) })
        fun row(id: String?, t: String, sub: String, hl: Boolean) = box.addView(LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
            val m = Ui.dp(a, 10f); setPadding(m, m, Ui.dp(a, 14f), m)
            background = Ui.bg(Ui.CARD2, 22f, null, a).apply { if (hl) setStroke(Ui.dp(a, 2f), Ui.ACCENT) }
            addView(LayoutPreview(a, build(id), COLORS[id]), LinearLayout.LayoutParams(Ui.dp(a, 132f), Ui.dp(a, 62f)))
            val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(a, 14f), 0, 0, 0) }
            if (hl) col.addView(Ui.text(a, "Hợp với game này", 12f, Ui.ACCENT_TEXT, true))
            col.addView(Ui.text(a, t, 16f, Ui.TEXT, true).apply { typeface = Ui.font(a, 700) })
            col.addView(Ui.text(a, sub, 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(a, 2f), 0, 0) })
            addView(col, Ui.lp(w = 0, weight = 1f))
            isClickable = true; isFocusable = true; foreground = Ui.ripple(a, 22f)
            setOnClickListener { dlg.closeThen { onPick(id) } }
            Ui.press(this, .98f)
        }, Ui.lp(top = Ui.dp(a, 10f)))
        for (t in order) row(t.id, t.name, t.games, t.id == guess)
        row(null, "Trống", "Tự thêm từng nút", false)
        dlg.show()
    }

    private val KEYS = linkedMapOf(
        "fcmobile" to listOf("fcmobile", "fifamobile", "fc mobile", "fifa mobile", "ea sports fc"),
        "shooter" to listOf("pubg", "tencent.ig", "freefire", "free fire", "callofduty", "codm", "call of duty", "bloodstrike",
            "blood strike", "farlight", "standoff", "deltaforce", "delta force", "arenabreakout", "arena breakout", "rules of survival"),
        "moba" to listOf("kgvn", "liên quân", "lien quan", "arena of valor", "mobile.legends", "mobilelegends", "mobile legends", "mlbb",
            "sgame", "honor of kings", "vương giả", "wildrift", "wild rift", "tốc chiến", "pokemonunite", "pokemon unite", "onmyoji arena"),
        "football" to listOf("fifa", "dreamleague", "dream league", "dls", "football", "soccer", "bóng đá"),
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
            "fcmobile" -> fcmobile(b)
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

        /** Một kiểu đá trên nút [key] của game: nhiều kiểu chung một chỗ, khác hướng vuốt. [twice] = chạm đúp. */
        fun kick(id: String, key: String, name: String, dir: String, vararg combos: String, twice: Boolean = false) {
            val a = JSONObject().put("id", id).put("name", name).put("group", names.optString(key)).put("custom", true).put("mode", "all")
                .put("at", key).put("dir", dir).put("combos", JSONArray(combos.toList()))
            if (twice) a.put("press", "multi").put("count", 2).put("gap", 110)
            acts.put(a)
        }

        fun look(x: Double = 0.66, y: Double = 0.36) = btn("clook", "Xoay camera", x, y, dir = "look", dist = 0.22, speed = 1.0)
    }

    /**
     * FC Mobile: bốn nút bên phải, mỗi nút chạm, giữ hay vuốt một hướng là một kiểu đá khác nhau. Lúc thủ, game đổi tên nút
     * tại đúng chỗ cũ (Chuyền thành Đổi người, Sút thành Xoạc…) nên một bộ phím dùng được cả hai.
     * Điểm "dash" (nút Tăng tốc) cho RT giữ để chạy và cần phải vuốt ra kỹ thuật, giống cách chạy của eFootball.
     */
    private fun fcmobile(b: B) {
        fun p(k: String, name: String, x: Double, y: Double) { b.pos.put(k, JSONArray(listOf(x, y))); b.names.put(k, name) }
        b.pos.put("joystick", JSONArray(listOf(0.145, 0.74)))
        p("pass", "Chuyền", 0.785, 0.84); p("through", "Chọc khe", 0.80, 0.62); p("shoot", "Sút", 0.90, 0.57); p("dash", "Tăng tốc", 0.895, 0.81)
        b.j.put("rDrag", false).put("flickDist", 0.18).put("swipeDist", 0.13)
        b.acts.put(JSONObject().put("id", "dash").put("name", "Tăng tốc (giữ), tắc bóng").put("group", "Di chuyển").put("mode", "all")
            .put("at", "dash").put("dir", "tap").put("combos", JSONArray(listOf("rt"))))
        b.kick("fc_pass", "pass", "Chuyền, đổi người", "tap", "a", "lb")
        b.kick("fc_lob", "pass", "Chuyền bổng, tạt", "up", "x")
        b.kick("fc_drive", "pass", "Chuyền sệt mạnh", "right", "rb+a")
        b.kick("fc_driveup", "pass", "Chuyền bổng mạnh", "left", "rb+x")
        b.kick("fc_go", "pass", "Chuyền rồi chạy chỗ", "down", "lb+a")
        b.kick("fc_dink", "pass", "Chuyền lốp nhẹ", "tap", "lt+a", twice = true)
        b.kick("fc_thru", "through", "Chọc khe, gọi hậu vệ 2", "tap", "y")
        b.kick("fc_thruup", "through", "Chọc khe bổng", "up", "lb+y")
        b.kick("fc_gk", "through", "Thủ môn lao ra", "down", "rb+y")
        b.kick("fc_thrudink", "through", "Chọc khe lốp nhẹ", "tap", "lt+y", twice = true)
        b.kick("fc_shot", "shoot", "Sút, xoạc, phá bóng", "tap", "b")
        b.kick("fc_curl", "shoot", "Sút cứa lòng", "down", "rb+b")
        b.kick("fc_chip", "shoot", "Sút lốp", "up", "lb+b")
        b.kick("fc_power", "shoot", "Sút uy lực", "right", "lt+b")
        b.kick("fc_fake", "shoot", "Giả sút", "left", "lt+x")
        b.kick("fc_skill", "dash", "Kỹ thuật nhanh", "tap", "r3")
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

/** Hình thu nhỏ của một bố cục: màn game nằm ngang với cần trái, vùng xoay camera và các nút. */
@android.annotation.SuppressLint("ViewConstructor")
class LayoutPreview(c: android.content.Context, cfg: String?, colors: Pair<Int, Int>?, private val keys: Boolean = false) : android.view.View(c) {
    private class Dot(val x: Float, val y: Float, val kind: String, val key: String)
    private var scene = ""
    private val dots = ArrayList<Dot>()
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val col = colors
    private val r = android.graphics.RectF()

    init {
        if (cfg != null) try {
            val j = JSONObject(cfg); val pos = j.getJSONObject("pos")
            fun at(k: String, kind: String, key: String = "") { pos.optJSONArray(k)?.let { dots += Dot(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), kind, key) } }
            scene = j.optString("template")
            at("joystick", "joy")
            val first = j.optJSONArray("layouts")?.optJSONObject(0)?.optString("id")
            val acts = j.getJSONArray("actions")
            for (i in 0 until acts.length()) acts.getJSONObject(i).let { a ->
                val m = a.optString("mode", "all")
                if (m == "all" || m == first) at(a.optString("at"), a.optString("dir", "tap"), a.optJSONArray("combos")?.optString(0).orEmpty())
            }
        } catch (_: Throwable) {}
    }

    override fun onDraw(c: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val rad = Ui.dp(context, 13f).toFloat()
        r.set(0f, 0f, w, h)
        p.style = android.graphics.Paint.Style.FILL
        if (col == null) {
            val i = Ui.dp(context, 1f).toFloat(); r.inset(i, i)
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = i * 1.5f; p.color = Ui.MUTED; p.alpha = 150
            p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(i * 5, i * 4), 0f)
            c.drawRoundRect(r, rad, rad, p); p.pathEffect = null
            p.strokeCap = android.graphics.Paint.Cap.ROUND; p.strokeWidth = i * 2.5f; p.color = Ui.ACCENT_TEXT
            c.drawLine(w / 2 - i * 8, h / 2, w / 2 + i * 8, h / 2, p); c.drawLine(w / 2, h / 2 - i * 8, w / 2, h / 2 + i * 8, p)
            return
        }
        p.shader = android.graphics.LinearGradient(0f, 0f, w, h, col.first, col.second, android.graphics.Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, p); p.shader = null
        val u = h / 62f
        c.save(); clip.reset(); clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW); c.clipPath(clip)
        backdrop(c, w, h, u); c.restore()
        for (d in dots) {
            var x = d.x * w; var y = d.y * h
            p.color = android.graphics.Color.WHITE
            if (keys && d.kind != "joy" && d.kind != "look") {
                // Bản lớn: ghi tên nút tay cầm trong từng chấm
                val q = 5.1f * u; x = x.coerceIn(q * 1.3f, w - q * 1.3f); y = y.coerceIn(q * 1.3f, h - q * 1.3f)
                p.alpha = 245; c.drawCircle(x, y, q, p)
                p.color = col.first; p.textAlign = android.graphics.Paint.Align.CENTER; p.typeface = Ui.font(context, 800)
                val s = when (d.key) { "start" -> "≡"; else -> d.key.uppercase() }
                p.textSize = q * if (s.length > 1) .86f else 1.12f
                c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p); continue
            }
            when (d.kind) {
                "joy" -> { p.alpha = 60; c.drawCircle(x, y, 11f * u, p); p.alpha = 240; c.drawCircle(x, y, 5f * u, p) }
                "look" -> { p.alpha = 34; c.drawCircle(x, y, 16f * u, p) }
                "aim" -> { p.alpha = 70; c.drawCircle(x, y, 7f * u, p); p.alpha = 240; c.drawCircle(x, y, 3.4f * u, p) }
                else -> { p.alpha = 235; c.drawCircle(x, y, 2.9f * u, p) }
            }
        }
        p.alpha = 255
    }

    private val clip = android.graphics.Path()

    /** Nét gợi cảnh của từng thể loại, vẽ mờ phía sau các nút. */
    private fun backdrop(c: android.graphics.Canvas, w: Float, h: Float, u: Float) {
        p.color = android.graphics.Color.WHITE; p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 1.1f * u; p.strokeCap = android.graphics.Paint.Cap.ROUND
        val cx = w * .47f; val cy = h * .46f
        when (scene) {
            "football", "fcmobile" -> {
                p.alpha = 46
                c.drawLine(cx, 0f, cx, h, p); c.drawCircle(cx, h / 2, 13f * u, p)
                c.drawRect(-u, h * .18f, 17f * u, h * .82f, p); c.drawRect(w - 17f * u, h * .18f, w + u, h * .82f, p)
            }
            "shooter" -> {
                p.alpha = 74; c.drawCircle(cx, cy, 8f * u, p)
                for ((dx, dy) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) c.drawLine(cx + dx * 5f * u, cy + dy * 5f * u, cx + dx * 12f * u, cy + dy * 12f * u, p)
            }
            "moba" -> {
                p.alpha = 40; p.strokeWidth = 2.6f * u
                c.drawLine(w * .22f, h * .94f, w * .74f, h * .08f, p)
                clip.reset(); clip.moveTo(w * .22f, h * .94f); clip.lineTo(w * .22f, h * .08f); clip.lineTo(w * .74f, h * .08f); clip.lineTo(w * .74f, h * .94f); clip.close(); c.drawPath(clip, p)
            }
            "action" -> {
                p.style = android.graphics.Paint.Style.FILL; p.alpha = 40
                c.drawCircle(w * .38f, h * .30f, 8f * u, p); p.alpha = 30
                clip.reset(); clip.moveTo(0f, h); clip.lineTo(w * .18f, h * .52f); clip.lineTo(w * .33f, h * .80f); clip.lineTo(w * .52f, h * .38f); clip.lineTo(w * .74f, h * .84f); clip.lineTo(w * .88f, h * .62f); clip.lineTo(w, h * .8f); clip.lineTo(w, h); clip.close()
                c.drawPath(clip, p)
            }
        }
        p.style = android.graphics.Paint.Style.FILL; p.alpha = 255
    }
}
