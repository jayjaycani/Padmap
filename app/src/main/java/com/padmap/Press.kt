package com.padmap

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Kiểu bấm của một thao tác: theo tay, liên tục, bấm để giữ, nhiều lần, lần lượt nhiều chỗ. */
object Press {
    class Kind(val id: String, val name: String, val hint: String)
    val ALL = listOf(
        Kind("", "Thường", "Bấm là chạm, giữ là giữ, nhả là nhấc tay."),
        Kind("turbo", "Liên tục", "Giữ nút thì chạm lặp lại thật nhanh (turbo)."),
        Kind("toggle", "Bấm để giữ", "Bấm một lần là giữ luôn, bấm lần nữa mới nhả. Hợp để ngắm, ngồi, chạy."),
        Kind("multi", "Nhiều lần", "Bấm một lần mà chạm nhiều lần liền."),
        Kind("seq", "Lần lượt", "Mỗi lần bấm chạm sang chỗ kế tiếp rồi quay vòng. Hợp để đổi súng, đổi vật phẩm."),
    )
    /** Vuốt thì không có kiểu lần lượt. */
    fun kinds(a: JSONObject) = if (a.optString("dir", "tap") == "tap") ALL else ALL.filter { it.id != "seq" }
    fun kindOf(a: JSONObject) = ALL.firstOrNull { it.id == a.optString("press", "") } ?: ALL[0]

    /** Thao tác này có chọn kiểu bấm được không (Dash, ngắm chiêu, xoay camera, macro có cách chạy riêng). */
    fun can(a: JSONObject) = a.optString("id") != "dash" && a.optString("dir", "tap") !in setOf("aim", "look", "macro", "path")

    /** Mô tả ngắn để ghi dưới tên, "" nếu là kiểu thường. */
    fun summary(a: JSONObject): String = when (a.optString("press", "")) {
        "turbo" -> "Liên tục ${a.optDouble("rate", 10.0).roundToInt()} lần/giây"
        "toggle" -> "Bấm để giữ"
        "multi" -> "Chạm ${a.optInt("count", 2)} lần"
        "seq" -> "Lần lượt ${(a.optJSONArray("seq")?.length() ?: 0) + 1} chỗ"
        else -> ""
    }

    /** Đổi kiểu bấm; kiểu lần lượt thì đặt sẵn thêm một chỗ cạnh chỗ đầu. */
    fun set(cfg: JSONObject, a: JSONObject, kind: String) {
        if (kind.isEmpty()) a.remove("press") else a.put("press", kind)
        if (kind == "seq") { if ((a.optJSONArray("seq")?.length() ?: 0) == 0) setSpots(cfg, a, 2) }
        else dropSpots(cfg, a)
    }

    /** Số chỗ chạm của kiểu lần lượt (tính cả chỗ đầu). Bớt thì xóa chỗ cuối, thêm thì đặt cạnh chỗ trước. */
    fun setSpots(cfg: JSONObject, a: JSONObject, n: Int) {
        val pos = cfg.optJSONObject("pos") ?: JSONObject().also { cfg.put("pos", it) }
        val cur = a.optJSONArray("seq")?.let { q -> (0 until q.length()).map { q.getString(it) } }?.toMutableList() ?: ArrayList()
        while (cur.size > n - 1) pos.remove(cur.removeAt(cur.size - 1))
        while (cur.size < n - 1) {
            val from = pos.optJSONArray(cur.lastOrNull() ?: a.optString("at"))
            val k = "c" + System.nanoTime().toString(36) + "_q${cur.size + 2}"
            val x = (from?.optDouble(0, .5) ?: .5); val step = if (x < .85) .07 else -.07
            pos.put(k, JSONArray(listOf(Math.round((x + step) * 1000) / 1000.0, from?.optDouble(1, .5) ?: .5)))
            cur.add(k)
        }
        a.put("seq", JSONArray(cur))
    }

    private fun dropSpots(cfg: JSONObject, a: JSONObject) {
        val q = a.optJSONArray("seq") ?: return
        for (i in 0 until q.length()) cfg.optJSONObject("pos")?.remove(q.getString(i))
        a.remove("seq")
    }

    /** Các khóa cần chép khi áp dụng cho layout khác. */
    val KEYS = listOf("press", "rate", "count", "gap")

    /**
     * Khối chọn kiểu bấm + thanh chỉnh của kiểu đó. Dùng chung cho màn Gán nút và bảng chỉnh trên game.
     * [changed] gọi sau mỗi thay đổi (đổi kiểu thì khối tự vẽ lại).
     */
    fun section(c: Context, cfg: JSONObject, a: JSONObject, inGame: Boolean = false, changed: () -> Unit): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        fun fill() {
            removeAllViews()
            val ks = kinds(a); val k = kindOf(a)
            addView(Ui.choices(c, ks.map { it.name }, ks.indexOf(k).coerceAtLeast(0)) { i -> if (ks[i].id != kindOf(a).id) { set(cfg, a, ks[i].id); changed(); post { fill() } } })
            addView(Ui.text(c, k.hint, 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(c, 8f), 0, 0) })
            when (k.id) {
                "turbo" -> addView(slider(c, "Tốc độ", a.optDouble("rate", 10.0), 3.0, 20.0, 1.0, { "${it.roundToInt()} lần/giây" }) { a.put("rate", it); changed() })
                "multi" -> {
                    addView(slider(c, "Số lần chạm", a.optInt("count", 2).toDouble(), 2.0, 5.0, 1.0, { "${it.roundToInt()} lần" }) { a.put("count", it.roundToInt()); changed() })
                    addView(slider(c, "Nhịp giữa hai lần", a.optDouble("gap", 90.0), 50.0, 400.0, 10.0, { "${it.roundToInt()} ms" }) { a.put("gap", it.roundToInt()); changed() })
                }
                "seq" -> {
                    addView(slider(c, "Số chỗ chạm", (a.optJSONArray("seq")?.length() ?: 1) + 1.0, 2.0, 6.0, 1.0, { "${it.roundToInt()} chỗ" }) { setSpots(cfg, a, it.roundToInt()); changed() })
                    addView(Ui.text(c, if (inGame) "Kéo các chấm 2, 3… tới đúng chỗ trên game." else "Vào Đặt nút để kéo các chấm 2, 3… tới đúng chỗ trên game.", 13f, Ui.MUTED).apply { setPadding(0, Ui.dp(c, 4f), 0, 0) })
                }
            }
            if (k.id == "turbo" || k.id == "multi") addView(Ui.text(c, FAIR, 12.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(c, 6f), 0, 0) })
        }
        fill()
    }

    const val FAIR = "Vài game cấm bấm tự động khi đấu xếp hạng, bạn tự cân nhắc."

    /** Thanh kéo gọn: tên bên trái, giá trị cam bên phải. */
    fun slider(c: Context, name: String, value: Double, min: Double, max: Double, step: Double, fmt: (Double) -> String, onChange: (Double) -> Unit): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; setPadding(0, Ui.dp(c, 10f), 0, 0)
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(Ui.text(c, name, 14f), Ui.lp(w = 0, weight = 1f))
        val v = Ui.text(c, fmt(value), 14f, Ui.ACCENT_TEXT, true); top.addView(v, Ui.lp(w = -2)); addView(top)
        addView(SeekBar(c).apply {
            Ui.styleSeek(this); contentDescription = name
            this.max = ((max - min) / step).roundToInt(); progress = ((value.coerceIn(min, max) - min) / step).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) { if (!fromUser) return; val x = Math.round((min + p * step) * 1000) / 1000.0; v.text = fmt(x); onChange(x) }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }, Ui.lp(top = Ui.dp(c, 2f)).apply { val m = -Ui.dp(c, 12f); marginStart = m; marginEnd = m })
    }
}
