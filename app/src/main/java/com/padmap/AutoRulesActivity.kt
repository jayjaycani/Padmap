package com.padmap

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import org.json.JSONArray

/** Tùy chỉnh nâng cao: các bước tự bấm khi đá AI. */
class AutoRulesActivity : Activity() {
    private lateinit var list: LinearLayout

    private val actNames = linkedMapOf("tap" to "Bấm vào nó", "repeat" to "Bấm liên tục tới khi nó biến mất",
        "swipeL" to "Vuốt sang trái", "swipeR" to "Vuốt sang phải", "swipeU" to "Vuốt lên", "swipeD" to "Vuốt xuống")

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Tùy chỉnh nâng cao"))
        body.addView(Ui.text(this, "Khi tự đá, PadMap nhìn màn hình: thấy thứ nào trong danh sách thì làm việc của thứ đó. Thường không cần chỉnh gì.", 14f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@AutoRulesActivity, 6f), 0, Ui.dp(this@AutoRulesActivity, 8f))
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
    }

    override fun onResume() { super.onResume(); build() }

    override fun onPostCreate(b: Bundle?) {
        super.onPostCreate(b)
        val steps = listOf(
            Coach.Step(null, "Tùy chỉnh nâng cao", "Khi tự đá, PadMap chụp màn hình liên tục: thấy thứ nào trong danh sách thì làm việc của thứ đó. Thường không cần chỉnh gì."),
            Coach.Step("c:rules", "Các bước tự bấm", "• Công tắc bên phải: bật / tắt từng bước.\n• Bấm vào tên: Đổi tên, dùng bước đó để đếm trận, Xóa.\nBước \"có sẵn\" do PadMap làm cho eFootball."),
            Coach.Step("c:more", "Thêm và giới hạn", "• Giới hạn số trận: mặc định đá tới khi xong hết sự kiện.\n• + Thêm bước tự bấm: chọn việc (bấm, bấm liên tục, vuốt), mở game tới đúng màn, bấm \"📍 Khoanh vùng\" rồi kéo khung ôm sát thứ cần nhận ra.\n• Về mặc định: dùng lại bộ có sẵn."),
        )
        Coach.auto(this, "autorules", steps)
        Coach.helpButton(this, "autorules") { steps }
    }

    private fun build() {
        list.removeAllViews()
        val arr = AutoRules.load(this)
        val card = Ui.card(this).apply { tag = "c:rules" }
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("helper")) continue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                val p = Ui.dp(this@AutoRulesActivity, 14f); setPadding(p, p / 2, p, p / 2)
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(Ui.text(this, r.optString("name"), 15f, Ui.TEXT, true))
            col.addView(Ui.text(this, (if (r.optBoolean("preset")) "Có sẵn" else "Tự thêm") +
                (if (r.optBoolean("counts")) " · dùng để đếm trận" else "") + " · bấm để sửa", 12f, Ui.MUTED))
            col.setOnClickListener { edit(i) }
            row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Switch(this).apply {
                // Màu sáng rõ trên nền tối: bật = cam, tắt = xám sáng
                val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                thumbTintList = android.content.res.ColorStateList(st, intArrayOf(Ui.ACCENT, android.graphics.Color.rgb(200, 205, 214)))
                trackTintList = android.content.res.ColorStateList(st, intArrayOf(android.graphics.Color.argb(150, 255, 154, 60), android.graphics.Color.rgb(90, 98, 112)))
                isChecked = r.optBoolean("on", true)
                setOnCheckedChangeListener { _, on -> r.put("on", on); AutoRules.save(this@AutoRulesActivity, arr) }
            })
            card.addView(row)
        }
        list.addView(card)
        val more = Ui.card(this).apply { tag = "c:more" }
        val limit = ConfigStore.load(this).optInt("autoLimit", 0)
        more.addView(MainActivity.tile(this, R.drawable.ic_bolt, "Giới hạn số trận: " + if (limit > 0) "$limit trận" else "không giới hạn",
            "Mặc định đá tới khi xong hết sự kiện", true) {
            val f = EditText(this).apply { setText(if (limit > 0) "$limit" else ""); hint = "Để trống = không giới hạn"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER }
            AlertDialog.Builder(this).setTitle("Đá tối đa bao nhiêu trận?").setView(f)
                .setPositiveButton("Lưu") { _, _ ->
                    val c = ConfigStore.load(this); c.put("autoLimit", f.text.toString().toIntOrNull()?.coerceIn(0, 999) ?: 0)
                    ConfigStore.save(this, c); build()
                }.setNegativeButton("Hủy", null).show()
        })
        more.addView(MainActivity.tile(this, R.drawable.ic_move, "+ Thêm bước tự bấm", "Khoanh một thứ trên màn game, chọn việc làm khi thấy nó", true) { add() })
        if (ConfigStore.isEfootball(this)) more.addView(MainActivity.tile(this, R.drawable.ic_tool, "Về mặc định", "Xóa các bước tự thêm, dùng lại bộ có sẵn", false) {
            AlertDialog.Builder(this).setTitle("Về mặc định?").setMessage("Các bước bạn tự thêm sẽ bị xóa.")
                .setPositiveButton("Về mặc định") { _, _ -> AutoRules.reset(this); build() }
                .setNegativeButton("Hủy", null).show()
        })
        list.addView(more, Ui.lp(top = Ui.dp(this, 12f)))
    }

    private fun edit(i: Int) {
        val arr = AutoRules.load(this); val r = arr.getJSONObject(i)
        val counts = r.optBoolean("counts")
        AlertDialog.Builder(this).setTitle(r.optString("name"))
            .setItems(arrayOf("Đổi tên", if (counts) "Không dùng để đếm trận" else "Dùng để đếm trận", "Xóa")) { _, w ->
                when (w) {
                    0 -> { val f = EditText(this).apply { setText(r.optString("name")); setSelectAllOnFocus(true) }
                        AlertDialog.Builder(this).setTitle("Tên").setView(f)
                            .setPositiveButton("Lưu") { _, _ -> r.put("name", f.text.toString().ifBlank { "Bước tự bấm" }); AutoRules.save(this, arr); build() }
                            .setNegativeButton("Hủy", null).show() }
                    1 -> { r.put("counts", !counts); AutoRules.save(this, arr); build() }
                    2 -> { arr.remove(i); AutoRules.save(this, arr); build() }
                }
            }.show()
    }

    private fun add() {
        if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "Cần quyền hiển thị trên ứng dụng khác", Toast.LENGTH_LONG).show(); return }
        if (Bridge.svc == null) { Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước", Toast.LENGTH_LONG).show(); return }
        AutoRules.load(this) // đảm bảo đã có bộ có sẵn trước khi thêm
        val keys = actNames.keys.toList()
        AlertDialog.Builder(this).setTitle("Khi thấy nó thì làm gì?")
            .setItems(actNames.values.toTypedArray()) { _, w ->
                val f = EditText(this).apply { hint = "Tên, vd: Nút OK sau trận" }
                AlertDialog.Builder(this).setTitle("Đặt tên").setView(f)
                    .setPositiveButton("Tiếp") { _, _ ->
                        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_PICK_POINT)
                            .putExtra("act", keys[w]).putExtra("name", f.text.toString().ifBlank { actNames[keys[w]] }))
                    }.setNegativeButton("Hủy", null).show()
            }.show()
    }
}
