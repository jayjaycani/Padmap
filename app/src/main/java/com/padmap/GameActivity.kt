package com.padmap

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Cài đặt của một trò chơi: bố trí nút, chỉnh vị trí, độ nhạy, đổi tên, xóa. */
class GameActivity : Activity() {
    private lateinit var title: TextView
    private lateinit var sub: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("id")?.let { ConfigStore.setActive(this, it) }
        // Đổi trò khi đang chạy: nạp luôn bộ phím của trò này
        thread { Bridge.reload(this) }

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.text(this, "‹", 30f, Ui.MUTED, true).apply {
            setPadding(0, 0, Ui.dp(context, 14f), Ui.dp(context, 4f)); setOnClickListener { finish() }
        })
        head.addView(MainActivity.gameBadge(this, ConfigStore.activeGame(this).name, 44f,
            GameApps.pkgOf(this, ConfigStore.activeId(this)), ConfigStore.activeId(this)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 12f), 0, 0, 0) }
        title = Ui.text(this, "", 22f, Ui.TEXT, true)
        sub = Ui.text(this, "", 13f, Ui.MUTED)
        col.addView(title); col.addView(sub)
        head.addView(col)
        body.addView(head)

        body.addView(Ui.header(this, "Thiết lập"))
        val tiles = Ui.card(this)
        tiles.addView(MainActivity.tile(this, R.drawable.ic_pad, "Bố trí nút", "Tạo nút mới, gán tổ hợp, đổi tên", true) { openBindings() })
        tiles.addView(MainActivity.tile(this, R.drawable.ic_move, "Chỉnh vị trí & thông số",
            "Đặt điểm chạm và chỉnh độ nhạy ngay trên game", true) { openLayoutEditor() })
        tiles.addView(MainActivity.tile(this, R.drawable.ic_tune, "Độ nhạy chung", "Giá trị gốc cho mọi nút chưa chỉnh riêng", false) {
            startActivity(Intent(this, SensitivityActivity::class.java))
        })
        body.addView(tiles)

        // Game trên máy: icon thật + mở thẳng game
        body.addView(Ui.header(this, "Game trên máy"))
        val app = Ui.card(this)
        val id = ConfigStore.activeId(this)
        val pkg = GameApps.pkgOf(this, id)
        if (pkg != null && GameApps.installed(this, pkg)) app.addView(MainActivity.tile(this, R.drawable.ic_bolt, "▶ Chơi ngay",
            "Bật map phím rồi mở ${GameApps.label(this, pkg)}", true) {
            ConfigStore.setActive(this, id)
            if (Bridge.svc != null) { Bridge.running = true; thread { Bridge.reload(this) }; GameApps.launch(this, pkg) }
            else Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước (hoặc bấm ▶ Chơi trên thẻ trò chơi)", Toast.LENGTH_LONG).show()
        })
        app.addView(MainActivity.tile(this, R.drawable.ic_pad,
            if (pkg != null) "Game: ${GameApps.label(this, pkg)}" else "Chọn game đã cài",
            "Lấy icon thật và cho phép mở thẳng game từ PadMap", true) {
            GameApps.pick(this, "Chọn game cho \"${ConfigStore.activeGame(this).name}\"") { a -> GameApps.setPkg(this, id, a.pkg); recreate() }
        })
        app.addView(MainActivity.tile(this, R.drawable.ic_tune,
            if (GameApps.hasCustomIcon(this, id)) "Đổi ảnh riêng" else "Chọn ảnh từ thư viện",
            "Ảnh hiện trên thẻ trò chơi", GameApps.hasCustomIcon(this, id)) {
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*"), PICK_IMG)
        })
        if (GameApps.hasCustomIcon(this, id)) app.addView(MainActivity.tile(this, R.drawable.ic_tune, "Về ảnh mặc định",
            if (pkg != null) "Dùng lại icon của game" else "Dùng lại chữ cái đầu", false) {
            GameApps.clearCustomIcon(this, id); recreate()
        })
        body.addView(app)

        // ---- Đá AI ----
        body.addView(Ui.header(this, "Đá AI"))
        val ai = Ui.card(this)
        val cfgNow = ConfigStore.load(this)
        val hide = cfgNow.optBoolean("hidePad", false)
        ai.addView(MainActivity.tile(this, R.drawable.ic_pad, "Giấu tay cầm khỏi game: " + if (hide) "BẬT" else "TẮT",
            "Bật khi đá AI: game không thấy tay cầm nên vẫn dùng vuốt và tổ hợp của bạn", true) {
            val c = ConfigStore.load(this); c.put("hidePad", !hide); ConfigStore.save(this, c)
            thread { Bridge.reload(this) }; recreate()
        })
        val taps = cfgNow.optJSONArray("autoTaps")?.length() ?: 0
        ai.addView(MainActivity.tile(this, R.drawable.ic_move, "+ Thêm điểm bấm qua màn hết trận",
            if (taps == 0) "Đánh dấu nút \"Tiếp\", \"OK\"… để PadMap tự bấm" else "Đã có $taps điểm. Điểm đầu tiên được tính là 1 trận.", true) {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "Cần quyền hiển thị trên ứng dụng khác", Toast.LENGTH_LONG).show(); return@tile }
            startForegroundService(android.content.Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_PICK_POINT))
        })
        if (taps > 0) ai.addView(MainActivity.tile(this, R.drawable.ic_tool, "Xóa các điểm đã đánh dấu ($taps)", "Làm lại từ đầu", true) {
            val c = ConfigStore.load(this); c.remove("autoTaps"); ConfigStore.save(this, c); recreate()
        })
        autoTile = MainActivity.tile(this, R.drawable.ic_bolt, "▶ Bắt đầu tự đá", "Bật chế độ máy tự đá trong game trước, rồi bấm đây", false) { toggleAuto() }
        ai.addView(autoTile)
        body.addView(ai)

        body.addView(Ui.header(this, "Chia sẻ bộ phím"))
        val share = Ui.card(this)
        share.addView(MainActivity.tile(this, R.drawable.ic_tool, "Xuất bộ phím", "Gửi mã cho bạn bè hoặc lưu lại để đổi máy", true) {
            val code = Share.export(this)
            startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, code), "Gửi bộ phím"))
        })
        share.addView(MainActivity.tile(this, R.drawable.ic_tool, "Nhập bộ phím", "Dán mã bắt đầu bằng PADMAP1: (thay bộ phím hiện tại)", false) {
            val f = EditText(this).apply { hint = "Dán mã vào đây"; minLines = 3 }
            AlertDialog.Builder(this).setTitle("Nhập bộ phím").setView(f)
                .setPositiveButton("Nhập") { _, _ ->
                    val err = Share.import(this, f.text.toString())
                    Toast.makeText(this, err ?: "Đã nhập bộ phím", Toast.LENGTH_LONG).show()
                    if (err == null) { thread { Bridge.reload(this) }; recreate() }
                }.setNegativeButton("Hủy", null).show()
        })
        body.addView(share)

        body.addView(Ui.header(this, "Màn hình"))
        val fit = Ui.card(this)
        val b = Fit.bucketName(ConfigStore.bucketNow(this))
        val on = ConfigStore.autoFit(this)
        fit.addView(MainActivity.tile(this, R.drawable.ic_move,
            "Tự canh theo màn hình: " + if (on) "BẬT" else "TẮT",
            if (on) "Máy này là $b. Vị trí tự quy đổi khi đổi điện thoại ↔ tablet, chỉnh ở máy nào nhớ riêng máy đó."
            else "Dùng y nguyên vị trí đã lưu, không quy đổi.", false) {
            ConfigStore.setAutoFit(this, !on); thread { Bridge.reload(this) }; recreate()
        })
        body.addView(fit)

        if (ConfigStore.activeId(this) != ConfigStore.EFOOTBALL) {
            body.addView(Ui.header(this, "Trò chơi"))
            val more = Ui.card(this)
            more.addView(MainActivity.tile(this, R.drawable.ic_tool, "Đổi tên", "Tên hiển thị của trò này", true) { rename() })
            more.addView(MainActivity.tile(this, R.drawable.ic_tool, "Xóa trò này", "Xóa cả bộ phím và vị trí", false) { delete() })
            body.addView(more)
        }

        body.addView(Ui.text(this, "Khi bấm Bắt đầu ở màn chính, PadMap dùng bộ phím của trò bạn mở gần nhất.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(context, 16f), 0, 0) })

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == PICK_IMG && resultCode == RESULT_OK && uri != null) {
            val ok = GameApps.saveCustomIcon(this, ConfigStore.activeId(this), uri)
            Toast.makeText(this, if (ok) "Đã đổi ảnh" else "Không đọc được ảnh này", Toast.LENGTH_SHORT).show()
            recreate()
        }
    }

    companion object { private const val PICK_IMG = 41 }

    private lateinit var autoTile: android.view.View
    private var autoOn = false

    private fun setAutoTitle(t: String, sub: String) {
        ((autoTile as android.view.ViewGroup).getChildAt(1) as android.view.ViewGroup).let {
            (it.getChildAt(0) as TextView).text = t; (it.getChildAt(1) as TextView).text = sub
        }
    }

    private fun toggleAuto() {
        val s = Bridge.svc ?: run { Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước", Toast.LENGTH_LONG).show(); return }
        if (autoOn) { thread { val r = try { s.auto("stop") } catch (e: Throwable) { "Lỗi: $e" }; runOnUiThread { autoOn = false; refreshAuto(r) } }; return }
        val pts = ConfigStore.load(this).optJSONArray("autoTaps")
        if (pts == null || pts.length() == 0) { Toast.makeText(this, "Thêm ít nhất 1 điểm bấm trước", Toast.LENGTH_LONG).show(); return }
        val f = EditText(this).apply { setText("5"); inputType = android.text.InputType.TYPE_CLASS_NUMBER; setSelectAllOnFocus(true) }
        AlertDialog.Builder(this).setTitle("Đá bao nhiêu trận?").setView(f)
            .setPositiveButton("Bắt đầu") { _, _ ->
                val n = f.text.toString().toIntOrNull()?.coerceIn(1, 99) ?: 5
                val json = org.json.JSONObject().put("matches", n).put("points", pts).toString()
                thread {
                    val r = try { s.auto("start $json") } catch (e: Throwable) { "Lỗi: $e" }
                    runOnUiThread { autoOn = r.startsWith("Đang"); refreshAuto(r) }
                }
            }.setNegativeButton("Hủy", null).show()
    }

    private fun refreshAuto(status: String) {
        if (autoOn) setAutoTitle("■ Dừng tự đá", status) else setAutoTitle("▶ Bắt đầu tự đá", status.ifEmpty { "Bật chế độ máy tự đá trong game trước, rồi bấm đây" })
    }

    override fun onResume() {
        super.onResume()
        Bridge.resumeAfterEdit(this)
        Bridge.svc?.let { sv -> thread {
            val st = try { sv.auto("status") } catch (_: Throwable) { "" }
            runOnUiThread { autoOn = st.startsWith("Đang"); refreshAuto(st.takeIf { it != "Đang tắt" } ?: "") }
        } }
        val g = ConfigStore.activeGame(this)
        title.text = g.name
        val n = ConfigStore.actions(ConfigStore.load(this)).length()
        sub.text = if (n == 0) "Chưa có thao tác nào" else "$n thao tác"
    }

    /** Màn Bố trí nút cần đọc tay cầm trực tiếp: tạm dừng map phím, quay lại thì chạy tiếp. */
    private fun openBindings() {
        val s = Bridge.svc
        if (s != null && Bridge.running) {
            getSharedPreferences("padmap", MODE_PRIVATE).edit().putBoolean("resumeAfterEdit", true).apply()
            Bridge.running = false
            thread { try { s.stop() } catch (_: Throwable) {} }
        }
        startActivity(Intent(this, BindingsActivity::class.java))
    }

    private fun openLayoutEditor() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Bật \"Hiển thị trên ứng dụng khác\" cho PadMap rồi bấm lại", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_EDIT))
        Toast.makeText(this, "Mở game, rồi bấm nút ✎ màu cam nổi trên màn hình", Toast.LENGTH_LONG).show()
    }

    private fun rename() {
        val f = EditText(this).apply { setText(ConfigStore.activeGame(context).name); setSelectAllOnFocus(true) }
        AlertDialog.Builder(this).setTitle("Đổi tên trò chơi").setView(f)
            .setPositiveButton("Lưu") { _, _ ->
                ConfigStore.renameGame(this, ConfigStore.activeId(this), f.text.toString()); recreate()
            }.setNegativeButton("Hủy", null).show()
    }

    private fun delete() {
        AlertDialog.Builder(this).setTitle("Xóa \"${ConfigStore.activeGame(this).name}\"?")
            .setMessage("Bộ phím và vị trí của trò này sẽ mất hẳn.")
            .setPositiveButton("Xóa") { _, _ ->
                ConfigStore.deleteGame(this, ConfigStore.activeId(this)); thread { Bridge.reload(this) }; finish()
            }.setNegativeButton("Thôi", null).show()
    }
}
