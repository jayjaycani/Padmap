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
        val tiles = Ui.card(this).apply { tag = "c:setup" }
        tiles.addView(MainActivity.tile(this, R.drawable.ic_pad, "Bố trí nút", "Tạo nút mới, gán tổ hợp, đổi tên", true) { openBindings() })
        tiles.addView(MainActivity.tile(this, R.drawable.ic_move, "Chỉnh vị trí & thông số",
            "Đặt điểm chạm và chỉnh độ nhạy ngay trên game", true) { openLayoutEditor() })
        tiles.addView(MainActivity.tile(this, R.drawable.ic_tune, "Độ nhạy chung", "Giá trị gốc cho mọi nút chưa chỉnh riêng", false) {
            startActivity(Intent(this, SensitivityActivity::class.java))
        })
        body.addView(tiles)

        // Game trên máy: icon thật + mở thẳng game
        body.addView(Ui.header(this, "Game trên máy"))
        val app = Ui.card(this).apply { tag = "c:app" }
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
        aiBox = Ui.card(this).apply { tag = "c:ai" }
        body.addView(aiBox)
        buildAi()

        body.addView(Ui.header(this, "Chia sẻ bộ phím"))
        val share = Ui.card(this).apply { tag = "c:share" }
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
        val fit = Ui.card(this).apply { tag = "c:fit" }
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
        Coach.auto(this, "game", coachSteps())
        Coach.helpButton(this, "game") { coachSteps() }
    }

    private fun coachSteps() = listOf(
        Coach.Step(null, "Trang của trò chơi", "Mọi thứ của riêng trò này nằm ở đây: nút, vị trí, độ nhạy, đá AI, chia sẻ bộ phím."),
        Coach.Step("c:setup", "Thiết lập nút", "• Bố trí nút: danh sách thao tác, gán nút / tổ hợp (vd RB + A), tạo và quản lý layout theo D‑pad.\n• Chỉnh vị trí & thông số: mở game rồi kéo các chấm tới đúng nút trên màn game, chỉnh biên độ ngay trên game.\n• Độ nhạy chung: tốc độ vuốt, độ nhạy cần trái… cho mọi nút."),
        Coach.Step("c:app", "Game trên máy", "• Chọn game đã cài: để ▶ Chơi mở thẳng game và lấy icon thật.\n• ▶ Chơi ngay: bật map phím rồi mở game.\n• Đổi ảnh: chọn ảnh riêng cho thẻ trò chơi."),
        Coach.Step("c:ai", "Đá AI", "• Bắt đầu tự đá: PadMap mở game và tự bấm qua mọi màn giữa các trận (Continue, To Match, Next, nhận thưởng, bỏ qua Replay), đá tới khi xong hết sự kiện.\n• Bật thủ công: cho máy có nhiều bản eFootball — tự vào game rồi bấm Tiếp tục trên nút AI.\n• Nút AI nổi trong game: Tạm dừng / Tiếp tục / Dừng hẳn.\n• Tùy chỉnh nâng cao: bật tắt từng bước, tự thêm bước."),
        Coach.Step("c:share", "Chia sẻ bộ phím", "Xuất ra một đoạn mã để gửi bạn bè hoặc lưu khi đổi máy. Nhập mã của người khác để dùng bộ phím của họ."),
        Coach.Step("c:fit", "Tự canh theo màn hình", "Bật thì vị trí nút tự quy đổi khi dùng bộ phím trên máy khác cỡ (điện thoại ↔ tablet)."),
    )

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

    private lateinit var aiBox: LinearLayout
    private var autoOn = false
    private var autoStatus = ""

    private fun buildAi() {
        aiBox.removeAllViews()
        val hide = ConfigStore.load(this).optBoolean("hidePad", false)
        aiBox.addView(MainActivity.tile(this, R.drawable.ic_bolt, if (autoOn) "■ Dừng tự đá" else "▶ Bắt đầu tự đá",
            autoStatus.ifEmpty { "Đá tới khi xong hết sự kiện rồi tự dừng. Không cần tay cầm." }, true) { toggleAuto() })
        if (!autoOn) aiBox.addView(MainActivity.tile(this, R.drawable.ic_bolt, "Bật thủ công",
            "Cho máy có nhiều bản eFootball: tự vào game muốn đá rồi bấm Tiếp tục trên nút AI", true) { toggleAuto(manual = true) })
        aiBox.addView(MainActivity.tile(this, R.drawable.ic_pad, "Giấu tay cầm khỏi game: " + if (hide) "BẬT" else "TẮT",
            "Bật nếu vừa cầm tay cầm vừa để máy đá AI", true) {
            val c = ConfigStore.load(this); c.put("hidePad", !hide); ConfigStore.save(this, c)
            thread { Bridge.reload(this) }; buildAi()
        })
        aiBox.addView(MainActivity.tile(this, R.drawable.ic_tool, "Tùy chỉnh nâng cao ›", "Thêm hoặc tắt các bước tự bấm", false) {
            startActivity(Intent(this, AutoRulesActivity::class.java))
        })
    }

    private fun toggleAuto(manual: Boolean = false) {
        val s = Bridge.svc ?: run { Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước", Toast.LENGTH_LONG).show(); return }
        if (autoOn) { thread { val r = try { s.auto("stop") } catch (e: Throwable) { "Lỗi: $e" }; runOnUiThread { autoOn = false; autoStatus = r; buildAi() } }; return }
        val arr = AutoRules.load(this)
        if ((0 until arr.length()).none { arr.getJSONObject(it).optBoolean("on", true) }) {
            Toast.makeText(this, "Chưa có bước tự bấm nào đang bật (xem Tùy chỉnh nâng cao)", Toast.LENGTH_LONG).show(); return
        }
        if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "Cần quyền hiển thị trên ứng dụng khác", Toast.LENGTH_LONG).show(); return }
        val pkg = if (manual) null else GameApps.pkgOf(this, ConfigStore.activeId(this))?.takeIf { GameApps.installed(this, it) }
        val limit = ConfigStore.load(this).optInt("autoLimit", 0)
        val json = org.json.JSONObject().put("matches", limit).put("rules", arr).put("pkg", pkg ?: "").put("manual", manual).toString()
        if (manual) Toast.makeText(this, "Vào bản game muốn đá, rồi bấm nút AI → Tiếp tục", Toast.LENGTH_LONG).show()
        else if (pkg == null) Toast.makeText(this, "Chưa chọn app game: PadMap sẽ không tự tạm dừng khi bạn rời game", Toast.LENGTH_LONG).show()
        thread {
            val r = try { s.auto("start $json") } catch (e: Throwable) { "Lỗi: $e" }
            runOnUiThread {
                autoOn = r.startsWith("Đang"); autoStatus = r; buildAi()
                if (autoOn) {
                    startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_AUTO_BUBBLE))
                    pkg?.let { GameApps.launch(this, it) }
                } else Toast.makeText(this, r, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Bridge.resumeAfterEdit(this)
        if (::aiBox.isInitialized) buildAi()
        Bridge.svc?.let { sv -> thread {
            val st = try { sv.auto("status") } catch (_: Throwable) { "" }
            runOnUiThread { autoOn = st.startsWith("Đang tự"); autoStatus = st.takeIf { it != "Đang tắt" } ?: ""; if (::aiBox.isInitialized) buildAi() }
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
