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
import org.json.JSONObject

/** Cài đặt của một trò chơi: bố trí nút, chỉnh vị trí, độ nhạy, đổi tên, xóa. */
class GameActivity : Activity() {
    private lateinit var title: TextView
    private lateinit var sub: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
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

        val id = ConfigStore.activeId(this)
        val pkg = GameApps.pkgOf(this, id)

        val efb = ConfigStore.isEfootball(this) || ConfigStore.activeGame(this).name.startsWith("eFootball")
        // ===== Dùng nhanh: 3 việc chính cho người mới =====
        body.addView(Ui.header(this, "Dùng nhanh"))
        val quick = Ui.card(this).apply { tag = "c:quick" }
        if (pkg != null && GameApps.installed(this, pkg)) quick.addView(MainActivity.tile(this, R.drawable.ic_play, "Chơi ngay",
            "Bật map phím rồi mở ${GameApps.label(this, pkg)}", true) {
            ConfigStore.setActive(this, id)
            if (Bridge.svc != null) { Bridge.running = true; thread { Bridge.reload(this) }; GameApps.launch(this, pkg) }
            else Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước (hoặc bấm ▶ Chơi trên thẻ trò chơi)", Toast.LENGTH_LONG).show()
        }) else quick.addView(MainActivity.tile(this, R.drawable.ic_pad, "Chọn game đã cài",
            "Để ▶ Chơi mở thẳng game và lấy icon thật", true) {
            GameApps.pick(this, "Chọn game cho \"${ConfigStore.activeGame(this).name}\"") { a -> Risky.confirm(this, a.pkg, a.label) { GameApps.setPkg(this, id, a.pkg); recreate() } }
        })
        if (ConfigStore.isEfootball(this) || ConfigStore.activeGame(this).name.startsWith("eFootball"))
            quick.addView(MainActivity.tile(this, R.drawable.ic_camera, "Tự đặt nút (chụp từ game)",
                "Vào Cài đặt nút của game, bấm 📷 là PadMap tự đặt đúng chỗ. Dễ nhất cho máy mới, tablet", true) { startCapture() }.apply { tag = "c:capture" })
        quick.addView(MainActivity.tile(this, R.drawable.ic_move, "Đặt nút bằng tay",
            "Mở game, kéo các chấm tới đúng nút trên màn game", true) { openLayoutEditor() })
        val am = AutoMap.isOn(this, id)
        quick.addView(MainActivity.tile(this, R.drawable.ic_bolt, "Tự bật map khi mở game: " + if (am) "BẬT" else "TẮT",
            if (pkg == null) "Chọn game đã cài trước để dùng" else "Mở ${GameApps.label(this, pkg)} là tự bật bộ phím này, thoát game thì tự tắt", false) {
            if (pkg == null) { Toast.makeText(this, "Chọn game đã cài trước (Game, ảnh & màn hình)", Toast.LENGTH_LONG).show(); return@tile }
            AutoMap.set(this, id, !am)
            Toast.makeText(this, if (!am) "Đã bật: mở game là tự chạy map phím" else "Đã tắt tự bật map", Toast.LENGTH_SHORT).show()
            recreate()
        }.apply { tag = "c:automap" })
        body.addView(quick)

        // ---- Tay cầm cho trò tự tạo: chuột ảo, D-pad, bố cục mẫu ----
        if (!efb) {
            body.addView(Ui.header(this, "Tay cầm & bố cục"))
            val pad = Ui.card(this).apply { tag = "c:pad" }
            val cfgNow = ConfigStore.load(this)
            val mk = ConfigStore.mouseKey(cfgNow)
            pad.addView(MainActivity.tile(this, R.drawable.ic_touch, "Chuột ảo: " + if (mk.isEmpty()) "TẮT" else "nút ${ConfigStore.prettyKey(mk)}",
                if (mk.isEmpty()) "Bật để bấm menu, cửa hàng bằng con trỏ"
                else "Bấm ${ConfigStore.prettyKey(mk)} hiện con trỏ · cần phải di · A / RT bấm (giữ để kéo) · B hoặc ${ConfigStore.prettyKey(mk)} để tắt", true) { pickMouseKey() })
            val dj = cfgNow.optBoolean("dpadJoy", false)
            pad.addView(MainActivity.tile(this, R.drawable.ic_move, "D-pad thay cần trái: " + if (dj) "BẬT" else "TẮT",
                "Cho tay cầm cần trái lỏng / hỏng, hoặc thích đi bằng phím. Hướng D-pad đã dùng để đổi layout thì vẫn để đổi layout", true) {
                val c = ConfigStore.load(this)
                val turnOn = !dj
                val used = ConfigStore.actions(c).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                    .filter { x -> ConfigStore.combos(x).any { it.split("+").any { k -> k.trim() in setOf("dup", "ddown", "dleft", "dright") } } }
                val apply = {
                    if (turnOn) for (x in used) ConfigStore.setCombos(x, ConfigStore.combos(x).filter { cb -> cb.split("+").none { k -> k.trim() in setOf("dup", "ddown", "dleft", "dright") } })
                    c.put("dpadJoy", turnOn); ConfigStore.save(this, c); thread { Bridge.reload(this) }; recreate()
                }
                if (turnOn && used.isNotEmpty()) AlertDialog.Builder(this).setTitle("D-pad đang được gán")
                    .setMessage("D-pad đang dùng cho: " + used.joinToString(", ") { it.optString("name") } + ". Bật thì các nút này bỏ gán D-pad.")
                    .setPositiveButton("Bật") { _, _ -> apply() }.setNegativeButton("Hủy", null).show()
                else apply()
            })
            val tpl = Templates.byId(cfgNow.optString("template"))
            pad.addView(MainActivity.tile(this, R.drawable.ic_list, "Bố cục mẫu" + (tpl?.let { ": ${it.name}" } ?: ""),
                "Thay toàn bộ nút bằng bố cục có sẵn cho bắn súng, MOBA, bóng đá, nhập vai", false) {
                Templates.choose(this, tpl?.id ?: Templates.guess(pkg, ConfigStore.activeGame(this).name), "Đổi bố cục mẫu") { t ->
                    AlertDialog.Builder(this).setTitle("Thay toàn bộ nút?")
                        .setMessage("Các nút và vị trí đang có của trò này sẽ bị thay bằng " + (Templates.byId(t)?.let { "bố cục ${it.name}" } ?: "bố cục trống") + ".")
                        .setPositiveButton("Thay") { _, _ ->
                            if (t != null) ConfigStore.applyTemplate(this, t)
                            else { val c = JSONObject(Config.blank()); ConfigStore.load(this).let { o -> for (k in listOf("deviceName", "axes", "buttons")) o.opt(k)?.let { c.put(k, it) } }; ConfigStore.save(this, c) }
                            thread { Bridge.reload(this) }; recreate()
                        }.setNegativeButton("Hủy", null).show()
                }
            })
            body.addView(pad)
        }

        // ---- Đá AI ----
        body.addView(Ui.header(this, if (efb) "Đá AI" else "Tự bấm theo hình (auto click)"))
        aiBox = Ui.card(this).apply { tag = "c:ai" }
        body.addView(aiBox)
        buildAi()

        // ===== Nâng cao: bấm vào nhóm mới hiện ra =====
        body.addView(Ui.header(this, "Nâng cao"))
        val tiles = Ui.card(this)
        tiles.addView(MainActivity.tile(this, R.drawable.ic_pad, "Bố trí nút", "Gán nút / tổ hợp, layout D‑pad, tạo nút mới", true) { openBindings() })
        tiles.addView(MainActivity.tile(this, R.drawable.ic_tune, "Độ nhạy chung", "Cần trái, flick, độ dài vuốt… cho mọi nút", false) {
            startActivity(Intent(this, SensitivityActivity::class.java))
        })
        group(body, "Tinh chỉnh nút", "Bố trí nút, độ nhạy", R.drawable.ic_tune, tiles, "c:setup")

        val aiMore = Ui.card(this)
        val hide = ConfigStore.load(this).optBoolean("hidePad", false)
        aiMore.addView(MainActivity.tile(this, R.drawable.ic_eye_off, "Giấu tay cầm khỏi game: " + if (hide) "BẬT" else "TẮT",
            "Bật nếu vừa cầm tay cầm vừa để máy đá AI", true) {
            val c = ConfigStore.load(this); c.put("hidePad", !hide); ConfigStore.save(this, c)
            thread { Bridge.reload(this) }; recreate()
        })
        aiMore.addView(MainActivity.tile(this, R.drawable.ic_list, "Các bước tự bấm", "Bật / tắt từng bước, tự thêm bước, giới hạn số trận", true) {
            startActivity(Intent(this, AutoRulesActivity::class.java))
        })
        val prefs = getSharedPreferences("padmap", MODE_PRIVATE)
        val dim = prefs.getBoolean("aiDim", false)
        aiMore.addView(MainActivity.tile(this, R.drawable.ic_dim, "Giảm độ sáng khi tự đá: " + if (dim) "BẬT" else "TẮT",
            "Màn tối hẳn cho đỡ nóng máy, đỡ tốn pin. Tạm dừng / rời game / dừng là sáng lại", true) {
            prefs.edit().putBoolean("aiDim", !dim).apply(); recreate()
        })
        val al = prefs.getBoolean("aiAlert", true)
        aiMore.addView(MainActivity.tile(this, R.drawable.ic_bell, "Báo rung + chuông: " + if (al) "BẬT" else "TẮT",
            "Báo khi đá xong hết hoặc khi bị kẹt ở màn lạ", false) {
            prefs.edit().putBoolean("aiAlert", !al).apply(); recreate()
        })
        group(body, if (efb) "Đá AI nâng cao" else "Tự bấm nâng cao", "Giấu tay cầm, các bước tự bấm, giảm sáng, báo", R.drawable.ic_ball, aiMore, "c:aimore")

        val app = Ui.card(this)
        if (pkg != null) app.addView(MainActivity.tile(this, R.drawable.ic_pad, "Game: ${GameApps.label(this, pkg)}",
            "Đổi game mà ▶ Chơi sẽ mở", true) {
            GameApps.pick(this, "Chọn game cho \"${ConfigStore.activeGame(this).name}\"") { a -> Risky.confirm(this, a.pkg, a.label) { GameApps.setPkg(this, id, a.pkg); recreate() } }
        })
        app.addView(MainActivity.tile(this, R.drawable.ic_image,
            if (GameApps.hasCustomIcon(this, id)) "Đổi ảnh riêng" else "Chọn ảnh từ thư viện",
            "Ảnh hiện trên thẻ trò chơi", true) {
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*"), PICK_IMG)
        })
        if (GameApps.hasCustomIcon(this, id)) app.addView(MainActivity.tile(this, R.drawable.ic_image, "Về ảnh mặc định",
            if (pkg != null) "Dùng lại icon của game" else "Dùng lại chữ cái đầu", true) {
            GameApps.clearCustomIcon(this, id); recreate()
        })
        val b = Fit.bucketName(ConfigStore.bucketNow(this))
        val on = ConfigStore.autoFit(this)
        app.addView(MainActivity.tile(this, R.drawable.ic_move,
            "Tự canh theo màn hình: " + if (on) "BẬT" else "TẮT",
            if (on) "Máy này là $b. Vị trí tự quy đổi khi đổi điện thoại ↔ tablet."
            else "Dùng y nguyên vị trí đã lưu, không quy đổi.", ConfigStore.activeId(this) != ConfigStore.EFOOTBALL) {
            ConfigStore.setAutoFit(this, !on); thread { Bridge.reload(this) }; recreate()
        })
        if (ConfigStore.activeId(this) != ConfigStore.EFOOTBALL) {
            app.addView(MainActivity.tile(this, R.drawable.ic_edit, "Đổi tên", "Tên hiển thị của trò này", true) { rename() })
            app.addView(MainActivity.tile(this, R.drawable.ic_trash, "Xóa trò này", "Xóa cả bộ phím và vị trí", false) { delete() })
        }
        group(body, "Game, ảnh & màn hình", "Đổi game, ảnh thẻ, tự canh theo màn", R.drawable.ic_image, app, "c:app")

        val share = Ui.card(this)
        share.addView(MainActivity.tile(this, R.drawable.ic_share, "Xuất bộ phím", "Gửi mã cho bạn bè hoặc lưu lại để đổi máy", true) {
            val code = Share.export(this)
            startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, code), "Gửi bộ phím"))
        })
        share.addView(MainActivity.tile(this, R.drawable.ic_backup, "Nhập bộ phím", "Dán mã bắt đầu bằng PADMAP1: (thay bộ phím hiện tại)", false) {
            val f = EditText(this).apply { hint = "Dán mã vào đây"; minLines = 3 }
            AlertDialog.Builder(this).setTitle("Nhập bộ phím").setView(f)
                .setPositiveButton("Nhập") { _, _ ->
                    val err = Share.import(this, f.text.toString())
                    Toast.makeText(this, err ?: "Đã nhập bộ phím", Toast.LENGTH_LONG).show()
                    if (err == null) { thread { Bridge.reload(this) }; recreate() }
                }.setNegativeButton("Hủy", null).show()
        })
        group(body, "Chia sẻ bộ phím", "Xuất / nhập mã để gửi bạn bè, đổi máy", R.drawable.ic_share, share, "c:share")

        body.addView(Ui.text(this, "Khi bấm Bắt đầu ở màn chính, PadMap dùng bộ phím của trò bạn mở gần nhất.", 12f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(context, 16f), 0, 0) })

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
        Coach.auto(this, "game", coachSteps())
        Coach.helpButton(this, "game") { coachSteps() }
    }

    private fun coachSteps() = listOf(
        Coach.Step(null, "Trang của trò chơi", "Ở trên là những việc hay dùng nhất. Phần Nâng cao gập lại, bấm vào nhóm nào thì nhóm đó mở ra."),
        Coach.Step("c:quick", "Dùng nhanh", "• ▶ Chơi ngay: bật map phím rồi mở game.\n• 📷 Tự đặt nút: vào Cài đặt nút (Button Configuration) của game, tab Attacking, bấm nút 📷 nổi → PadMap tự đặt chấm đúng chỗ, bạn xem lại rồi chọn lưu.\n• Đặt nút bằng tay: kéo từng chấm nếu muốn chỉnh kỹ."),
        Coach.Step("c:ai", "Đá AI", "• Bắt đầu tự đá: PadMap mở game, tự vào sự kiện VS AI và tự bấm qua mọi màn giữa các trận, đá tới khi xong hết sự kiện.\n• Bật thủ công: máy có nhiều bản eFootball — tự vào game rồi bấm Tiếp tục trên nút AI nổi."),
        Coach.Step("c:setup", "Tinh chỉnh nút", "Bố trí nút (gán nút, tổ hợp, layout D‑pad) và Độ nhạy chung (cần trái, flick…)."),
        Coach.Step("c:aimore", "Đá AI nâng cao", "Giấu tay cầm khỏi game, bật / tắt từng bước tự bấm, giới hạn số trận."),
        Coach.Step("c:app", "Game, ảnh & màn hình", "Đổi game mà ▶ Chơi mở, ảnh thẻ trò chơi, tự canh vị trí khi đổi điện thoại ↔ tablet."),
        Coach.Step("c:share", "Chia sẻ bộ phím", "Xuất mã để gửi bạn bè hoặc lưu khi đổi máy; nhập mã của người khác để dùng ngay."),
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

    private fun startCapture() {
        if (Bridge.svc == null) { Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước", Toast.LENGTH_LONG).show(); return }
        if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, "Cần quyền hiển thị trên ứng dụng khác", Toast.LENGTH_LONG).show(); return }
        startForegroundService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_CAPTURE))
        GameApps.pkgOf(this, ConfigStore.activeId(this))?.takeIf { GameApps.installed(this, it) }?.let { GameApps.launch(this, it) }
    }

    /** Một nhóm gập: chỉ hiện dòng tiêu đề, bấm vào mới mở nội dung bên dưới. */
    private fun group(body: LinearLayout, title: String, sub: String, icon: Int, content: LinearLayout, tagName: String) {
        val head = Ui.card(this).apply { tag = tagName }
        val prefKey = "grp_$tagName"
        val p = getSharedPreferences("padmap", MODE_PRIVATE)
        var open = p.getBoolean(prefKey, false)
        lateinit var row: android.view.View
        fun mk(): android.view.View = MainActivity.tile(this, icon, title, sub, false) {
            open = !open; p.edit().putBoolean(prefKey, open).apply()
            content.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
            (row as LinearLayout).let { r -> r.getChildAt(r.childCount - 1) }.animate().rotation(if (open) 90f else 0f).setDuration(150).start()
        }.also { (it as LinearLayout).getChildAt(it.childCount - 1).rotation = if (open) 90f else 0f }
        row = mk(); head.addView(row)
        body.addView(head, Ui.lp(top = Ui.dp(this, 8f)))
        content.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
        body.addView(content, Ui.lp(top = Ui.dp(this, 4f)))
    }

    private fun buildAi() {
        aiBox.removeAllViews()
        val efb = ConfigStore.isEfootball(this) || ConfigStore.activeGame(this).name.startsWith("eFootball")
        val last = getSharedPreferences("padmap", MODE_PRIVATE).getString("aiLast", null)
        val idle = if (efb) "Đá tới khi xong hết sự kiện rồi tự dừng. Không cần tay cầm." else "Tự chạm / vuốt khi thấy đúng hình đã khoanh."
        aiBox.addView(MainActivity.tile(this, R.drawable.ic_ball, if (autoOn) "■ Dừng" + (if (efb) " tự đá" else " tự bấm") else "▶ Bắt đầu" + if (efb) " tự đá" else " tự bấm",
            autoStatus.ifEmpty { if (last != null) "Lần trước: $last" else idle }, true) { toggleAuto() })
        if (!autoOn) aiBox.addView(MainActivity.tile(this, R.drawable.ic_touch, "Bật thủ công" + if (efb) " (nhiều acc)" else "",
            "Tự vào bản game muốn chạy, rồi bấm Tiếp tục trên nút AI", !efb) { toggleAuto(manual = true) })
        if (!efb && !autoOn) aiBox.addView(MainActivity.tile(this, R.drawable.ic_list, "Thêm / sửa các bước tự bấm",
            "Khoanh 1 hình trên màn game → chọn chạm, chạm liên tục hoặc vuốt", false) {
            startActivity(Intent(this, AutoRulesActivity::class.java))
        })
    }

    private fun toggleAuto(manual: Boolean = false) {
        val s = Bridge.svc ?: run { Toast.makeText(this, "Kích hoạt PadMap ở màn chính trước", Toast.LENGTH_LONG).show(); return }
        if (autoOn) { thread { val r = try { s.auto("stop") } catch (e: Throwable) { "Lỗi: $e" }; runOnUiThread { autoOn = false; autoStatus = r; buildAi() } }; return }
        val efb = ConfigStore.isEfootball(this) || ConfigStore.activeGame(this).name.startsWith("eFootball")
        val go = {
            AutoStart.start(this, manual, launch = true) { ok, r ->
                autoOn = ok; autoStatus = r; buildAi()
                if (!ok) Toast.makeText(this, r, Toast.LENGTH_LONG).show()
            }
        }
        if (efb) Risky.confirmAutoplay(this) { go() } else go()
    }

    override fun onResume() {
        super.onResume()
        Bridge.resumeAfterEdit(this)
        AutoMap.ensure(this)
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

    /** Chọn nút bật chuột ảo; nút đang gán cho thao tác khác thì hỏi bỏ gán. */
    private fun pickMouseKey() {
        val keys = listOf("select", "start", "l3", "r3", "")
        val labels = keys.map { if (it.isEmpty()) "Tắt chuột ảo" else ConfigStore.prettyKey(it) }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Nút bật / tắt chuột ảo").setItems(labels) { _, w ->
            val k = keys[w]
            val c = ConfigStore.load(this)
            val used = ConfigStore.actions(c).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                .filter { x -> k.isNotEmpty() && ConfigStore.combos(x).any { cb -> cb.split("+").any { it.trim() == k } } }
            val layoutKey = ConfigStore.layoutList(c).firstOrNull { it.optString("key") == k }
            if (layoutKey != null) { Toast.makeText(this, "${ConfigStore.prettyKey(k)} đang dùng để đổi layout", Toast.LENGTH_LONG).show(); return@setItems }
            val apply = {
                for (x in used) ConfigStore.setCombos(x, ConfigStore.combos(x).filter { cb -> cb.split("+").none { it.trim() == k } })
                c.put("mouseToggle", k); ConfigStore.save(this, c); thread { Bridge.reload(this) }; recreate()
            }
            if (used.isNotEmpty()) AlertDialog.Builder(this).setTitle("${ConfigStore.prettyKey(k)} đang được gán")
                .setMessage("Đang dùng cho: " + used.joinToString(", ") { it.optString("name") } + ". Dùng làm nút chuột ảo thì bỏ gán ở đó.")
                .setPositiveButton("Đồng ý") { _, _ -> apply() }.setNegativeButton("Hủy", null).show()
            else apply()
        }.show()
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
