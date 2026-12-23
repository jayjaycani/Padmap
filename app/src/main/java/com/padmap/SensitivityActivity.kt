package com.padmap

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.roundToInt

/** Màn "Độ nhạy": thanh kéo cho các thông số chính, thay cho sửa JSON. */
class SensitivityActivity : Activity() {
    private lateinit var cfg: JSONObject

    /** key, tên, min, max, bước, đơn vị ("%" = tỉ lệ màn hình, "ms"), mặc định, giải thích */
    private class Item(val key: String, val name: String, val min: Double, val max: Double, val step: Double,
                       val unit: String, val def: Double, val hint: String)

    private val groups = listOf(
        "Joystick (cần trái)" to listOf(
            Item("joystickRadius", "Biên độ", 0.05, 0.30, 0.01, "%", 0.16, "Kéo xa hơn = cầu thủ chạy nhanh hơn khi gạt hết cỡ"),
            Item("joySmoothMs", "Độ mượt", 0.0, 200.0, 10.0, "ms", 60.0, "Cao hơn = đỡ bị hiểu nhầm là flick sau khi chuyền"),
            Item("deadzone", "Vùng chết", 0.05, 0.40, 0.01, "%", 0.15, "Tăng nếu cần bị trôi khi để yên"),
            Item("joyReleaseMag", "Dừng gọn khi buông", 0.0, 0.8, 0.05, "%", 0.5, "Buông cần là cầu thủ dừng ngay, không rê thêm. 0% = tắt (như bản cũ)"),
            Item("joyCurve", "Độ nhạy khi đẩy nhẹ", 1.0, 2.0, 0.05, "x", 1.3, "Cao hơn = đẩy nhẹ cầu thủ đi chậm hơn, bớt giật. 1.0 = như bản cũ. Đẩy hết cỡ không đổi."),
        ),
        "Cần phải và cò" to listOf(
            Item("deadzoneR", "Vùng chết cần phải", 0.03, 0.40, 0.01, "%", 0.15, "Tăng nếu camera hoặc tay ảo tự trôi, giảm nếu ngắm bị ì"),
            Item("triggerThreshold", "Độ sâu cò", 0.05, 0.90, 0.05, "%", 0.30, "Bóp cò tới mức này mới tính là bấm. Thấp = chạm nhẹ là ăn"),
        ),
        "Vuốt bằng nút" to listOf(
            Item("swipeDist", "Độ dài vuốt", 0.05, 0.30, 0.01, "%", 0.12, "Độ dài các cú vuốt chuyền, sút, chọc khe"),
            Item("swipeTimeMs", "Thời gian vuốt hết", 50.0, 800.0, 10.0, "ms", 300.0, "Giữ nút bằng chừng này thì vuốt hết quãng"),
        ),
        "Flick skill (cần phải)" to listOf(
            Item("flickDist", "Độ dài flick", 0.05, 0.40, 0.01, "%", 0.20, "Dài hơn nếu game không nhận flick"),
            Item("flickTimeMs", "Thời gian flick", 20.0, 300.0, 10.0, "ms", 120.0, "Thấp hơn = flick nhanh và gắt hơn"),
            Item("rDragRadius", "Cần phải giữ: độ dài kéo", 0.05, 0.35, 0.01, "%", 0.15, "Đẩy chậm / giữ cần phải = giữ và kéo chậm ở nút Dash (thả bóng, skill). Buông cần = nhấc tay."),
            Item("rDragDelayMs", "Cần phải: ranh giới flick / kéo giữ", 30.0, 200.0, 10.0, "ms", 70.0, "Đẩy hết cỡ nhanh hơn mức này = flick skill. Chậm hơn = kéo giữ."),
        ),
        "Phạt góc" to listOf(
            Item("aimRadiusX", "Biên độ ngang", 0.05, 0.50, 0.01, "%", 0.30, "Gạt hết cỡ phải đủ để thanh lực đầy"),
            Item("aimRadiusY", "Biên độ dọc", 0.10, 0.70, 0.01, "%", 0.45, ""),
            Item("cursorSpeed", "Tốc độ con trỏ", 0.3, 4.0, 0.1, "x", 1.5, ""),
        ),
        "Đá pen" to listOf(
            Item("penRadiusX", "Biên độ ngang", 0.10, 0.70, 0.01, "%", 0.30, "Độ dài vạch ngắm khi đẩy cần hết cỡ"),
            Item("penRadiusY", "Biên độ dọc", 0.10, 0.80, 0.01, "%", 0.50, ""),
            Item("penFlickExtra", "Đoạn lướt khi thả", 0.0, 0.40, 0.01, "%", 0.15, "Tăng nếu cú sút còn yếu"),
            Item("penReleaseRatio", "Độ nhạy buông cần", 0.2, 0.9, 0.05, "x", 0.6, "Thấp hơn = phải buông hẳn mới sút"),
        ),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        cfg = ConfigStore.load(this)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(Ui.text(this, "Áp dụng cho ${ConfigStore.activeGame(this).name}. Tự lưu khi bạn bấm Xong hoặc quay lại.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, 0, 0) })
        val efb = ConfigStore.isEfootball(this)
        for ((g, items) in groups) {
            if (!efb && (g.startsWith("Flick") && !ConfigStore.hasFlick(cfg) || g == "Phạt góc" || g == "Đá pen")) continue
            body.addView(Ui.header(this, g))
            val card = Ui.card(this).apply { val p = Ui.dp(context, 6f); setPadding(0, p, 0, p) }
            for (it in items) if (!it.key.startsWith("rDrag") || cfg.optBoolean("rDrag", true)) card.addView(slider(it))
            body.addView(card)
        }
        Ui.screen(this, "Độ nhạy", body, Ui.footer(this, Ui.button(this, "Mặc định") {
            Dlg(this).setTitle("Về độ nhạy mặc định?").setMessage("Mọi thanh kéo ở màn này trở về mức ban đầu.")
                .setPositiveButton("Về mặc định") { _, _ ->
                    for ((_, items) in groups) for (it in items) cfg.put(it.key, it.def)
                    ConfigStore.save(this, cfg); recreate()
                }.setNegativeButton("Hủy", null).show()
        }, Ui.button(this, "Xong", primary = true) { finish() }))
    }

    override fun onPause() {
        super.onPause()
        ConfigStore.save(this, cfg)
        Thread { Bridge.reload(this) }.start()
    }

    private fun format(it: Item, v: Double): String = when (it.unit) {
        "%" -> "${(v * 100).roundToInt()}%"
        "ms" -> "${v.roundToInt()} ms"
        else -> String.format("%.2fx", v)
    }

    private fun slider(it: Item) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(context, 18f)
        setPadding(p, Ui.dp(context, 11f), p, Ui.dp(context, 11f))
        val steps = ((it.max - it.min) / it.step).roundToInt()
        // Cần phải chưa chỉnh riêng thì đang theo cần trái
        val cur = cfg.optDouble(it.key, if (it.key == "deadzoneR") cfg.optDouble("deadzone", it.def) else it.def).coerceIn(it.min, it.max)

        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(Ui.text(context, it.name, 15.5f, Ui.TEXT, true), Ui.lp(w = 0, weight = 1f))
        val value: TextView = Ui.text(context, format(it, cur), 14.5f, Ui.ACCENT_TEXT, true)
        top.addView(value, Ui.lp(w = android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(top)

        addView(SeekBar(context).apply {
            Ui.styleSeek(this)
            max = steps
            progress = ((cur - it.min) / it.step).roundToInt()
            contentDescription = it.name
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, prog: Int, fromUser: Boolean) {
                    val v = Math.round((it.min + prog * it.step) * 1000) / 1000.0
                    cfg.put(it.key, v)
                    value.text = format(it, v)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }, Ui.lp(top = Ui.dp(context, 3f)).apply { val m = -Ui.dp(context, 12f); marginStart = m; marginEnd = m })
        if (it.hint.isNotEmpty()) addView(Ui.text(context, it.hint, 13f, Ui.MUTED))
    }
}
