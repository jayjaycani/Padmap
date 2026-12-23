package com.padmap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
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
        body.addView(Ui.text(this, "PadMap nhìn màn hình: thấy thứ nào trong danh sách thì làm việc của thứ đó. Thường không cần chỉnh gì.", 14.5f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4f), 0, Ui.dp(context, 4f), 0) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
        val steps = listOf(
            Coach.Step(null, "Các bước tự bấm", "Khi tự đá, PadMap chụp màn hình liên tục: thấy thứ nào trong danh sách thì làm việc của thứ đó. Thường không cần chỉnh gì."),
            Coach.Step("c:more", "Thêm và giới hạn", "Giới hạn số trận: mặc định đá tới khi xong hết sự kiện.\nThêm bước: chọn việc (bấm, bấm liên tục, vuốt), mở game tới đúng màn, bấm \"Khoanh vùng\" rồi kéo khung ôm sát thứ cần nhận ra."),
            Coach.Step("c:rules", "Danh sách bước", "Công tắc bên phải: bật hoặc tắt từng bước.\nBấm vào tên: đổi tên, dùng bước đó để đếm trận, xóa."),
        )
        Ui.screen(this, "Các bước tự bấm", body, help = { Coach.show(window.decorView as android.view.ViewGroup, "autorules", steps) })
        Coach.auto(this, "autorules", steps)
    }

    override fun onResume() { super.onResume(); build() }

    private fun build() {
        list.removeAllViews()
        val arr = AutoRules.load(this)
        val more = Ui.card(this).apply { tag = "c:more" }
        val limit = ConfigStore.load(this).optInt("autoLimit", 0)
        val efb = ConfigStore.isEfootball(this)
        more.addView(Ui.row(this, R.drawable.ic_plus, "Thêm bước", "Khoanh một hình trên màn game, chọn việc làm khi thấy nó") { add() })
        more.addView(Ui.row(this, R.drawable.ic_stop, "Giới hạn số trận", if (efb) "Mặc định đá tới khi xong hết sự kiện" else "Tự dừng khi đủ số lần", value = if (limit > 0) "$limit trận" else "Không", divider = efb) {
            val f = Ui.field(this, "Để trống là không giới hạn", if (limit > 0) "$limit" else "").apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; typeface = Ui.font(context, 400) }
            Dlg(this).setTitle("Đá tối đa bao nhiêu trận?").setView(f)
                .setPositiveButton("Lưu") { _, _ ->
                    val c = ConfigStore.load(this); c.put("autoLimit", f.text.toString().toIntOrNull()?.coerceIn(0, 999) ?: 0)
                    ConfigStore.save(this, c); build()
                }.setNegativeButton("Hủy", null).show()
        })
        if (efb) more.addView(Ui.row(this, R.drawable.ic_backup, "Về mặc định", "Xóa các bước tự thêm, dùng lại bộ có sẵn", divider = false) {
            Dlg(this).setTitle("Về mặc định?").setMessage("Các bước bạn tự thêm sẽ bị xóa.")
                .setPositiveButton("Về mặc định") { _, _ -> AutoRules.reset(this); build() }
                .setNegativeButton("Hủy", null).show()
        })
        list.addView(more, Ui.lp(top = Ui.dp(this, 16f)))

        val shown = (0 until arr.length()).filter { !arr.getJSONObject(it).optBoolean("helper") }
        if (shown.isEmpty()) return
        list.addView(Ui.header(this, "Khi thấy thì làm"))
        val card = Ui.card(this).apply { tag = "c:rules" }
        shown.forEachIndexed { k, i ->
            val r = arr.getJSONObject(i)
            val sw = Ui.toggle(this, r.optBoolean("on", true)).apply {
                contentDescription = r.optString("name")
                setOnCheckedChangeListener { _, on -> r.put("on", on); AutoRules.save(this@AutoRulesActivity, arr) }
            }
            card.addView(Ui.row(this, 0, r.optString("name"), (if (r.optBoolean("preset")) "Có sẵn" else "Tự thêm") + if (r.optBoolean("counts")) " · dùng để đếm trận" else "",
                divider = k < shown.size - 1, trailing = sw) { edit(i) })
        }
        list.addView(card)
    }

    private fun edit(i: Int) {
        val arr = AutoRules.load(this); val r = arr.getJSONObject(i)
        val counts = r.optBoolean("counts")
        Dlg(this).setTitle(r.optString("name"))
            .setItems(listOf("Đổi tên", if (counts) "Không dùng để đếm trận" else "Dùng để đếm trận", "Xóa"), intArrayOf(R.drawable.ic_edit, R.drawable.ic_check, R.drawable.ic_trash)) { _, w ->
                when (w) {
                    0 -> { val f = Ui.field(this, "Tên bước", r.optString("name"))
                        Dlg(this).setTitle("Tên").setView(f)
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
        Dlg(this).setTitle("Khi thấy nó thì làm gì?")
            .setItems(actNames.values.toTypedArray()) { _, w ->
                val f = Ui.field(this, "Vd: Nút OK sau trận")
                Dlg(this).setTitle("Đặt tên").setView(f)
                    .setPositiveButton("Tiếp") { _, _ ->
                        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_PICK_POINT)
                            .putExtra("act", keys[w]).putExtra("name", f.text.toString().ifBlank { actNames[keys[w]] }))
                    }.setNegativeButton("Hủy", null).show()
            }.show()
    }
}
