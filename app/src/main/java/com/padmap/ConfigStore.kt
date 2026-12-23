package com.padmap

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Đọc/ghi cấu hình trong app (dùng chung cho mọi màn hình). */
object ConfigStore {
    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    // ----- Nhiều trò chơi: mỗi trò một bộ cấu hình riêng -----

    const val EFOOTBALL = "efootball"

    class Game(val id: String, val name: String)

    fun games(c: Context): List<Game> {
        val arr = try { JSONArray(prefs(c).getString("games", null) ?: "[]") } catch (_: Exception) { JSONArray() }
        val out = ArrayList<Game>()
        out.add(Game(EFOOTBALL, "eFootball"))
        for (i in 0 until arr.length()) {
            val g = arr.getJSONObject(i)
            if (g.optString("id") != EFOOTBALL) out.add(Game(g.getString("id"), g.optString("name", "Trò mới")))
        }
        // Thứ tự người dùng tự sắp (giữ lâu thẻ trò chơi ở màn chính)
        val order = try { JSONArray(prefs(c).getString("gameOrder", null) ?: "[]") } catch (_: Exception) { JSONArray() }
        val pos = (0 until order.length()).associate { order.optString(it) to it }
        val sorted = out.withIndex().sortedWith(compareBy({ pos[it.value.id] ?: (1000 + it.index) })).map { it.value }
        // eFootball gốc có thể ẩn (khi đã có trò khác)
        return if (prefs(c).getBoolean("hideEfb", false) && sorted.size > 1) sorted.filter { it.id != EFOOTBALL } else sorted
    }

    /** Đổi chỗ trò chơi trong danh sách: delta = -1 lên trước, +1 xuống sau, Int.MIN_VALUE = lên đầu. */
    fun moveGame(c: Context, id: String, delta: Int) {
        val ids = games(c).map { it.id }.toMutableList()
        val i = ids.indexOf(id); if (i < 0) return
        ids.removeAt(i)
        val j = if (delta == Int.MIN_VALUE) 0 else (i + delta).coerceIn(0, ids.size)
        ids.add(j, id)
        prefs(c).edit().putString("gameOrder", JSONArray(ids).toString()).apply()
    }

    fun setOrder(c: Context, ids: List<String>) { prefs(c).edit().putString("gameOrder", JSONArray(ids).toString()).apply() }

    fun setEfbHidden(c: Context, hide: Boolean) { prefs(c).edit().putBoolean("hideEfb", hide).apply() }
    fun efbHidden(c: Context) = prefs(c).getBoolean("hideEfb", false)

    private fun saveGames(c: Context, list: List<Game>) {
        val arr = JSONArray()
        for (g in list) if (g.id != EFOOTBALL) arr.put(JSONObject().put("id", g.id).put("name", g.name))
        prefs(c).edit().putString("games", arr.toString()).apply()
    }

    fun activeId(c: Context): String {
        val id = prefs(c).getString("activeGame", EFOOTBALL) ?: EFOOTBALL
        val list = games(c)
        return if (list.any { it.id == id }) id else list.first().id
    }

    fun activeGame(c: Context): Game = games(c).first { it.id == activeId(c) }

    fun setActive(c: Context, id: String) { prefs(c).edit().putString("activeGame", id).apply() }

    fun addGame(c: Context, name: String, text: String = Config.blank()): Game {
        val g = Game("g" + System.currentTimeMillis().toString(36), name.trim().ifEmpty { "Trò mới" })
        saveGames(c, games(c) + g)
        prefs(c).edit().putString(key(g.id), text).putInt(verKey(g.id), Config.VERSION).apply()
        return g
    }

    fun renameGame(c: Context, id: String, name: String) {
        if (id == EFOOTBALL) return
        saveGames(c, games(c).map { if (it.id == id) Game(id, name.trim().ifEmpty { it.name }) else it })
    }

    /** Thể loại mẫu của một trò (null nếu tạo trống). */
    /** Mã bố cục mẫu mà trò này dùng ("" = tự làm từ đầu). */
    fun templateId(c: Context, id: String): String = try { JSONObject(prefs(c).getString(key(id), null) ?: "{}").optString("template") } catch (_: Exception) { "" }

    fun templateName(c: Context, id: String): String? = try {
        prefs(c).getString(key(id), null)?.let { Templates.byId(JSONObject(it).optString("template"))?.name }
    } catch (_: Exception) { null }

    fun deleteGame(c: Context, id: String) {
        if (id == EFOOTBALL) return
        saveGames(c, games(c).filter { it.id != id })
        prefs(c).edit().remove(key(id)).remove(verKey(id)).apply()
        if (activeId(c) == id) setActive(c, EFOOTBALL)
    }

    fun isEfootball(c: Context) = activeId(c) == EFOOTBALL

    /** Trò có nút tăng tốc nhận vuốt (điểm "dash", vd eFootball, FC Mobile): cần phải gạt ra kỹ thuật. */
    fun hasFlick(j: JSONObject) = j.optJSONObject("pos")?.has("dash") == true

    /** Bộ mặc định của trò đang chọn: eFootball có bộ phím sẵn, trò tự tạo thì trống. */
    fun defaultText(c: Context): String {
        if (isEfootball(c)) return Config.DEFAULT
        // Trò tạo từ bố cục mẫu: "mặc định" là bố cục mẫu đó
        val t = try { JSONObject(prefs(c).getString(key(activeId(c)), null) ?: "").optString("template") } catch (_: Exception) { "" }
        return Templates.build(t) ?: Config.blank()
    }

    /** Thay toàn bộ nút của trò đang chọn bằng bố cục mẫu [id] (giữ nhận dạng tay cầm). */
    fun applyTemplate(c: Context, id: String) {
        val t = JSONObject(Templates.build(id) ?: return)
        val cur = try { load(c) } catch (_: Exception) { null }
        if (cur != null) for (k in listOf("deviceName", "axes", "buttons", "hidePad")) cur.opt(k)?.let { t.put(k, it) }
        saveText(c, t.toString(2))
    }

    // eFootball giữ khóa cũ "config" để không mất cấu hình đã chỉnh
    private fun key(id: String) = if (id == EFOOTBALL) "config" else "config_$id"
    private fun verKey(id: String) = if (id == EFOOTBALL) "cfgVersion" else "cfgVersion_$id"

    fun loadText(c: Context): String {
        val p = prefs(c)
        val id = activeId(c)
        val saved = p.getInt(verKey(id), 0)
        if (id == EFOOTBALL && saved < Config.VERSION) {
            p.edit().putString(key(id), Config.upgrade(p.getString(key(id), null), saved))
                .putInt(verKey(id), Config.VERSION).apply()
        }
        val text = p.getString(key(id), null) ?: defaultText(c)
        // Layout riêng: tách các nút đang dùng chung cho mọi layout thành bản riêng của từng layout (chỉ làm 1 lần)
        val j = try { JSONObject(text) } catch (_: Exception) { return text }
        if (splitLayouts(j)) { val t = j.toString(); p.edit().putString(key(id), t).apply(); return t }
        return text
    }

    private val KEEP_SHARED = setOf("dash")

    /** Khóa điểm của bản sao trong layout [layout]: "pass" -> "pass@l2". */
    private fun copyKey(j: JSONObject, k: String, layout: String, first: Boolean): String {
        if (first) return k
        val nk = k.substringBefore("@") + "@" + layout
        val pos = j.optJSONObject("pos") ?: JSONObject().also { j.put("pos", it) }
        if (!pos.has(nk)) pos.optJSONArray(k)?.let { pos.put(nk, JSONArray(it.toString())) }
        j.optJSONObject("names")?.let { n -> if (!n.has(nk) && n.has(k)) n.put(nk, n.get(k)) }
        j.optJSONObject("sizes")?.let { s -> if (!s.has(nk) && s.has(k)) s.put(nk, s.get(k)) }
        return nk
    }

    /** Bản sao riêng của một thao tác cho layout [layout] (nhớ "origin" để biết các bản anh em). */
    fun copyAction(j: JSONObject, a: JSONObject, layout: String): JSONObject {
        val c = JSONObject(a.toString())
        val origin = a.optString("origin").ifEmpty { a.optString("id") }
        c.put("id", a.optString("id").substringBefore("@") + "@" + layout + "_" + System.nanoTime().toString(36).takeLast(4))
        c.put("mode", layout); c.put("origin", origin)
        c.optString("at").takeIf { it.isNotEmpty() }?.let { c.put("at", copyKey(j, it, layout, false)) }
        c.optString("to").takeIf { it.isNotEmpty() }?.let { c.put("to", copyKey(j, it, layout, false)) }
        c.optJSONArray("seq")?.let { q -> c.put("seq", JSONArray((0 until q.length()).map { copyKey(j, q.getString(it), layout, false) })) }
        return c
    }

    /** Chuyển dạng cũ (nút dùng chung "mọi layout") sang dạng mới: mỗi layout một bộ riêng. Trả true nếu có đổi. */
    fun splitLayouts(j: JSONObject): Boolean {
        Config.ensureLayouts(j)
        val lays = layoutList(j)
        if (lays.isEmpty()) return false
        val acts = actions(j)
        val shared = (0 until acts.length()).map { acts.getJSONObject(it) }
            .filter { it.optString("mode", "all") == "all" && it.optString("id") !in KEEP_SHARED }
        if (shared.isEmpty()) return false
        val first = lays[0].getString("id")
        for (a in shared) { a.put("mode", first); if (!a.has("origin")) a.put("origin", a.optString("id")) }
        for (l in lays.drop(1)) for (a in shared) acts.put(copyAction(j, a, l.getString("id")))
        return true
    }

    /** Tạo bộ nút cho layout mới [dst] bằng cách sao chép layout [src] (bản riêng). */
    fun copyLayout(j: JSONObject, src: String, dst: String) {
        val acts = actions(j)
        val from = (0 until acts.length()).map { acts.getJSONObject(it) }.filter { it.optString("mode") == src }
        for (a in from) acts.put(copyAction(j, a, dst))
    }

    /** Các bản anh em (sao chép từ cùng một nút) của [a] ở layout khác. */
    fun siblings(j: JSONObject, a: JSONObject): List<JSONObject> {
        val o = a.optString("origin").ifEmpty { return emptyList() }
        val acts = actions(j)
        return (0 until acts.length()).map { acts.getJSONObject(it) }
            .filter { it !== a && it.optString("origin") == o && it.optString("mode") != a.optString("mode") }
    }

    fun load(c: Context): JSONObject =
        (try { JSONObject(loadText(c)) } catch (_: Exception) { JSONObject(defaultText(c)) }).also { Config.ensureLayouts(it) }

    /** Trò này có các chế độ riêng của eFootball (phạt góc, pen) không. */
    fun hasMode(j: JSONObject, mode: String): Boolean {
        val m = j.optJSONObject("modes") ?: return true
        return m.keys().asSequence().any { m.optString(it) == mode }
    }

    fun save(c: Context, j: JSONObject) = saveText(c, j.toString(2))

    fun saveText(c: Context, text: String) {
        val id = activeId(c)
        prefs(c).edit().putString(key(id), text).putInt(verKey(id), Config.VERSION).apply()
    }

    /** Kích thước màn hình theo chiều ngang (game chạy ngang): rộng > cao. */
    fun screen(c: Context): Pair<Int, Int> {
        val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        return max(w, h) to min(w, h)
    }

    /** Cấu hình gửi cho service: thêm kích thước màn hình. */
    fun prepared(c: Context, text: String = loadText(c)): String {
        val j = JSONObject(text)
        val (w, h) = screen(c)
        j.put("screenW", w); j.put("screenH", h)
        j.put("pos", fitPos(c, j))
        j.put("padCal", PadCal.all(c))
        return Cloud.stamp(c, j).toString()
    }

    // ----- Tự canh vị trí theo màn hình (điện thoại dài / màn rộng / tablet) -----

    fun autoFit(c: Context) = prefs(c).getBoolean("autoFit", true)
    fun setAutoFit(c: Context, on: Boolean) = prefs(c).edit().putBoolean("autoFit", on).apply()
    fun bucketNow(c: Context) = screen(c).let { Fit.bucket(it.first.toDouble(), it.second.toDouble()) }

    /** Vị trí dùng cho màn hình hiện tại: đã chỉnh riêng cho loại màn này thì dùng, không thì tự quy đổi. */
    fun fitPos(c: Context, j: JSONObject): JSONObject {
        val pos = j.optJSONObject("pos") ?: JSONObject()
        if (!autoFit(c)) return pos
        val (w, h) = screen(c).let { it.first.toDouble() to it.second.toDouble() }
        val b = Fit.bucket(w, h)
        val ref = j.optJSONObject("posRef")
        // Bộ mặc định được canh trên điện thoại ~20:9
        val rw = ref?.optDouble("w", 2400.0) ?: 2400.0
        val rh = ref?.optDouble("h", 1080.0) ?: 1080.0
        val out = JSONObject()
        val same = Fit.bucket(rw, rh) == b
        for (k in pos.keys()) {
            val a = pos.optJSONArray(k) ?: continue
            out.put(k, if (same) a else JSONArray(listOf(Fit.mapX(a.getDouble(0), rw, rh, w, h), a.getDouble(1))))
        }
        j.optJSONObject("posBy")?.optJSONObject(b)?.let { own -> for (k in own.keys()) out.put(k, own.get(k)) }
        return out
    }

    /** Lưu vị trí vừa chỉnh trên màn hình này (nhớ riêng cho loại màn này). */
    fun storePos(c: Context, j: JSONObject, pos: JSONObject) {
        val (w, h) = screen(c)
        val b = Fit.bucket(w.toDouble(), h.toDouble())
        val by = j.optJSONObject("posBy") ?: JSONObject().also { j.put("posBy", it) }
        // Giữ lại bộ cũ cho loại màn nó được canh, trước khi thay
        val ref = j.optJSONObject("posRef")
        val refB = Fit.bucket(ref?.optDouble("w", 2400.0) ?: 2400.0, ref?.optDouble("h", 1080.0) ?: 1080.0)
        if (refB != b && !by.has(refB)) j.optJSONObject("pos")?.let { by.put(refB, JSONObject(it.toString())) }
        j.put("pos", pos)
        j.put("posRef", JSONObject().put("w", w).put("h", h))
        if (autoFit(c)) by.put(b, JSONObject(pos.toString()))
    }


    // ----- Tiện ích cho danh sách thao tác -----

    fun actions(j: JSONObject): JSONArray = j.optJSONArray("actions") ?: JSONArray().also { j.put("actions", it) }

    fun combos(a: JSONObject): MutableList<String> {
        val arr = a.optJSONArray("combos") ?: return ArrayList()
        return (0 until arr.length()).map { arr.getString(it) }.toMutableList()
    }

    fun setCombos(a: JSONObject, list: List<String>) { a.put("combos", JSONArray(list)) }

    // ----- Layout (bộ nút theo hoàn cảnh) -----

    fun layouts(j: JSONObject): JSONArray { Config.ensureLayouts(j); return j.getJSONArray("layouts") }

    fun layoutList(j: JSONObject): List<JSONObject> = layouts(j).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    /** Ghi lại "modes" (nút -> layout) cho khớp với danh sách layout. */
    fun syncModes(j: JSONObject) {
        val m = JSONObject()
        for (l in layoutList(j)) l.optString("key").takeIf { it.isNotEmpty() }?.let { m.put(it, l.getString("id")) }
        j.put("modes", m)
    }

    /** Nút dùng để chuyển layout -> lý do không gán được. */
    fun reservedKeys(j: JSONObject): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        layoutList(j).filter { it.optString("key").isNotEmpty() }
            .forEach { m[it.getString("key")] = "${prettyKey(it.getString("key"))} dùng để chuyển sang layout \"${it.optString("name")}\"" }
        mouseKey(j).takeIf { it.isNotEmpty() }?.let { m[it] = "${prettyKey(it)} dùng để bật / tắt chuột ảo (đổi trong trang trò chơi)" }
        if (j.optBoolean("dpadJoy", false)) for (d in listOf("dup", "ddown", "dleft", "dright"))
            if (d !in m) m[d] = "D-pad đang dùng thay cần trái (tắt trong trang trò chơi)"
        return m
    }

    /** Nút bật chuột ảo của trò này ("" = không có), cùng quy tắc với Config.mouseToggle. */
    fun mouseKey(j: JSONObject): String {
        if (j.has("mouseToggle")) return j.optString("mouseToggle", "")
        if (j.optJSONObject("pos")?.has("dash") == true) return ""
        val acts = actions(j)
        for (i in 0 until acts.length()) if (combos(acts.getJSONObject(i)).any { c -> c.split("+").any { it.trim() == "select" } }) return ""
        return "select"
    }

    fun layoutName(j: JSONObject, id: String): String =
        layoutList(j).firstOrNull { it.getString("id") == id }?.optString("name") ?: "Mọi layout"

    /** Hai thao tác có cùng lúc hoạt động không (cùng layout, hoặc một bên dùng cho mọi layout). */
    fun sameScope(a: JSONObject, b: JSONObject): Boolean {
        val x = a.optString("mode", "all"); val y = b.optString("mode", "all")
        return x == "all" || y == "all" || x == y
    }

    /** Thao tác khác đang dùng tổ hợp này trong cùng layout. */
    fun comboOwner(j: JSONObject, a: JSONObject, combo: String): JSONObject? {
        val acts = actions(j)
        return (0 until acts.length()).map { acts.getJSONObject(it) }
            .firstOrNull { it !== a && combo in combos(it) && sameScope(it, a) }
    }

    // ----- Tên điểm chạm (một điểm có thể có nhiều hướng vuốt) -----

    private val SHARED = mapOf("joystick" to "Joystick", "dash" to "Dash", "pass" to "Chuyền", "through" to "Chọc khe",
        "shoot" to "Sút", "aim" to "Tay ảo phạt góc", "pen" to "Pen (đặt ở quả bóng)")

    fun pointName(j: JSONObject, key: String): String {
        j.optJSONObject("names")?.optString(key)?.takeIf { it.isNotEmpty() }?.let { return it }
        SHARED[key]?.let { return it }
        val acts = actions(j)
        for (i in 0 until acts.length()) {
            val a = acts.getJSONObject(i)
            if (a.optString("at") == key) return a.optString("group").takeIf { it.isNotEmpty() && it != "Tự tạo" } ?: a.optString("name", key)
            if (a.optString("to") == key && a.optString("dir") == "to") return a.optString("name", key) + " → điểm B"
        }
        return key
    }

    fun setPointName(j: JSONObject, key: String, name: String) {
        val n = j.optJSONObject("names") ?: JSONObject().also { j.put("names", it) }
        n.put(key, name)
    }

    /** Tên hiển thị của một nút / tổ hợp, vd "rb+a" -> "RB + A". */
    fun pretty(combo: String): String = combo.split("+").joinToString(" + ") { prettyKey(it.trim()) }

    /** Theo ký hiệu của tay cầm đang dùng (Xbox, PlayStation, Nintendo). */
    fun prettyKey(k: String): String = PadLabel.of(k)
}

/** Kết nối tới service điều khiển (dùng chung giữa các màn hình trong app). */
object Bridge {
    @Volatile var svc: IMapperService? = null
    /** Đang map phím (người dùng đã bấm Chạy và chưa Dừng). */
    @Volatile var running = false

    /** Tên gói của các bản PadMap (bản khách, bản Test, bản cũ): không tính là game. */
    fun ours(pkg: String) = pkg.startsWith("vn.padmap") || pkg.startsWith("com.padmap")

    /** Nạp lại cấu hình mới nếu đang chạy. Gọi ngoài luồng giao diện. */
    fun reload(c: Context): String? {
        val s = svc ?: return null
        if (!running) return null
        return try { s.start(ConfigStore.prepared(c)).also { if (it.startsWith("HET")) running = false } } catch (e: Throwable) { "Lỗi: $e" }
    }

    /** Nối lại với phần chạy nền: nó có thể vẫn đang map từ trước khi app bị hệ thống tắt. */
    fun attach(s: SocketMapper) {
        svc = s
        try { if (s.status() != "stopped") { s.setCallback(OverlayService.callback); running = true } } catch (_: Throwable) {}
    }

    /** Tạm dừng map để màn trong app đọc được tay cầm. Về trang trò chơi hoặc Trang chủ thì chạy tiếp. */
    fun pauseForEdit(c: Context) {
        val s = svc ?: return
        if (!running) return
        c.getSharedPreferences("padmap", Context.MODE_PRIVATE).edit().putBoolean("resumeAfterEdit", true).apply()
        running = false
        OverlayService.instance?.hud?.reset()
        Thread { try { s.stop() } catch (_: Throwable) {} }.start()
    }

    /** Quay lại sau màn Bố trí nút (đã tạm dừng map phím) thì chạy tiếp. Trả thông báo nếu có. */
    fun resumeAfterEdit(c: Context): Boolean {
        val p = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)
        if (!p.getBoolean("resumeAfterEdit", false)) return false
        p.edit().putBoolean("resumeAfterEdit", false).apply()
        running = true
        Thread { reload(c) }.start()
        return true
    }
}
