package com.padmap

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/** Trang Cài đặt (tab ở màn chính, và màn Cài đặt riêng): cài đặt + trợ giúp + thông tin. */
object SettingsPage {
    const val REQ_BACKUP = 51
    const val REQ_RESTORE = 52

    fun build(a: Activity): LinearLayout {
        val pad = Ui.dp(a, 20f)
        val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, 0, pad, Ui.dp(a, 28f)) }
        fun main(act: String) = a.startActivity(Intent(a, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("act", act))
        fun go(cls: Class<*>) = a.startActivity(Intent(a, cls))

        // Có thư trả lời chưa đọc: để ngay đầu trang, khỏi phải kéo xuống tìm
        val fresh = Inbox.all(a).firstOrNull { it.unread }
        if (fresh != null) body.addView(Ui.card(a).apply {
            addView(Ui.row(a, R.drawable.ic_chat, "PadMap trả lời bạn", fresh.msgs.last { !it.mine }.text.replace('\n', ' ').let { if (it.length > 90) it.take(88).trimEnd() + "…" else it }, value = "Xem", divider = false, chevron = true) {
                a.startActivity(Intent(a, ThreadActivity::class.java).putExtra("id", fresh.id)) })
        }, Ui.lp(top = Ui.dp(a, 10f)))
        val cs = Cloud.state(a)
        val acc = account(a, cs)
        if (acc != null) { body.addView(Ui.header(a, "Tài khoản").apply { if (fresh == null) setPadding(paddingLeft, Ui.dp(a, 10f), 0, paddingBottom) }); body.addView(acc) }
        body.addView(Ui.header(a, "Kích hoạt và tay cầm").apply { if (fresh == null && acc == null) setPadding(paddingLeft, Ui.dp(a, 10f), 0, paddingBottom) })
        val k = Ui.card(a)
        k.addView(Ui.row(a, R.drawable.ic_bolt, "Kích hoạt", "Gỡ lỗi không dây, ghép nối lần đầu", value = if (Bridge.svc != null) "Đã bật" else "Chưa bật") { go(SetupActivity::class.java) })
        k.addView(Ui.row(a, R.drawable.ic_pad, "Bấm thử tay cầm", "Kiểm tra từng nút, cần và thiết bị") { go(PadTestActivity::class.java) })
        k.addView(Ui.row(a, R.drawable.ic_tool, "Kích hoạt bằng Shizuku", "Cho Android 10 trở xuống", divider = false) { main("shizuku") })
        body.addView(k)

        body.addView(Ui.header(a, "Ứng dụng"))
        val g = Ui.card(a)
        val modes = arrayOf("Tối", "Sáng", "Theo máy")
        g.addView(Ui.row(a, if (Ui.light) R.drawable.ic_sun else R.drawable.ic_moon, "Giao diện", value = modes[Ui.themeMode(a).coerceIn(0, 2)]) {
            Dlg(a).setTitle("Giao diện").setSingleChoiceItems(modes, Ui.themeMode(a)) { _, w ->
                a.getSharedPreferences("padmap", Activity.MODE_PRIVATE).edit().putInt("theme", w).apply(); a.recreate()
            }.show()
        })
        if (ConfigStore.efbHidden(a)) g.addView(Ui.row(a, R.drawable.ic_games, "Hiện lại eFootball gốc", "Trò có bộ phím sẵn của PadMap") {
            ConfigStore.setEfbHidden(a, false); Toast.makeText(a, "Đã hiện lại eFootball", Toast.LENGTH_SHORT).show(); a.recreate()
        })
        g.addView(Ui.row(a, R.drawable.ic_tile, "Ô bật nhanh", "Bật tắt map từ thanh cài đặt nhanh") { PadTile.invite(a) })
        g.addView(Ui.row(a, R.drawable.ic_backup, "Sao lưu và khôi phục", "Mọi trò, bộ phím, bước tự bấm trong 1 file") { backupMenu(a) })
        g.addView(Ui.row(a, R.drawable.ic_power, "Tắt hẳn PadMap", "Dừng phần chạy nền", divider = false) { main("kill") })
        body.addView(g)

        body.addView(Ui.header(a, "Trợ giúp"))
        val h = Ui.card(a)
        h.addView(Ui.row(a, R.drawable.ic_gift, "Có gì mới") { News.show(a) })
        h.addView(Ui.row(a, R.drawable.ic_intro, "Xem nhanh trong 1 phút") { go(IntroActivity::class.java) })
        h.addView(Ui.row(a, R.drawable.ic_book, "Hướng dẫn sử dụng") { go(GuideActivity::class.java) })
        val mail = if (Cloud.on) cs?.unread ?: 0 else Inbox.unread(a)
        if (Cloud.on) h.addView(Ui.row(a, R.drawable.ic_chat, "Nhắn cho PadMap", if (mail > 0) cs?.reply?.optString("text")?.replace('\n', ' ')?.take(80) ?: "Có tin mới" else "Báo lỗi, góp ý, gửi ảnh ngay trong app", value = if (mail > 0) "$mail tin mới" else null, chevron = mail == 0) { Chat.open(a) })
        else h.addView(Ui.row(a, R.drawable.ic_chat, "Hỗ trợ và góp ý", if (mail > 0) "PadMap đã trả lời thư của bạn" else "Báo lỗi, góp ý, yêu cầu hoàn tiền", value = if (mail > 0) "$mail thư mới" else null, chevron = mail == 0) { go(SupportActivity::class.java) })
        h.addView(Ui.row(a, R.drawable.ic_shield, "Điều khoản sử dụng", divider = false) { Terms.show(a, needAgree = false) })
        body.addView(h)

        body.addView(Ui.text(a, (if (BuildConfig.KENH == "test") "PadMap Test " else "PadMap ") + BuildConfig.VERSION_NAME, 13f, Ui.MUTED).apply {
            gravity = android.view.Gravity.CENTER; setPadding(0, Ui.dp(a, 22f), 0, 0)
        })
        return body
    }

    /** Nhóm Tài khoản: đang dùng thử hay đã mua, đăng nhập. null = chưa bán và chưa cần đăng nhập thì không hiện. */
    private fun account(a: Activity, s: Cloud.State?): LinearLayout? {
        if (s == null || !s.selling && s.account == null) return null
        fun go(cls: Class<*>) = a.startActivity(Intent(a, cls))
        val k = Ui.card(a); val life = s.account?.optString("plan") == "life"
        if (s.account != null) k.addView(Ui.row(a, R.drawable.ic_user, s.email ?: "Dùng bằng mã", AccountActivity.planText(a, s), divider = s.selling && !life) { go(AccountActivity::class.java) })
        else k.addView(Ui.row(a, R.drawable.ic_user, "Đăng nhập", "Đã mua rồi, hoặc muốn giữ bản quyền khi đổi máy") { go(AccountActivity::class.java) })
        if (s.selling && !life) k.addView(Ui.row(a, R.drawable.ic_ticket, "Nhập mã", "Mã shop tặng hoặc mã được tặng") { AccountActivity.giftDialog(a) {} })
        if (s.selling && !life) k.addView(Ui.row(a, R.drawable.ic_unlock, "Mua PadMap", if (s.account == null) AccountActivity.planText(a, s) else "Trả một lần, dùng mãi",
            value = s.price?.optInt("life")?.takeIf { it > 0 }?.let { Money.vnd(it) }, divider = false) { go(BuyActivity::class.java) })
        return k
    }

    fun backupMenu(a: Activity) {
        Dlg(a).setTitle("Sao lưu và khôi phục")
            .setMessage("Một file chứa toàn bộ trò chơi, bộ phím, vị trí nút, các bước tự bấm và ảnh thẻ. Khôi phục sẽ thay mọi cài đặt hiện tại bằng bản trong file.")
            .setPositiveButton("Sao lưu") { _, _ ->
                val name = "PadMap-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".json"
                a.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), REQ_BACKUP)
            }
            .setNegativeButton("Khôi phục") { _, _ ->
                a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_RESTORE)
            }.show()
    }

    /** Gọi từ onActivityResult của màn chứa trang. true = đã xử lý. */
    fun onResult(a: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != REQ_BACKUP && requestCode != REQ_RESTORE) return false
        val uri = data?.data ?: return true
        if (resultCode != Activity.RESULT_OK) return true
        when (requestCode) {
            REQ_BACKUP -> thread {
                val err = Backup.write(a, uri)
                a.runOnUiThread { Toast.makeText(a, err ?: "Đã sao lưu", Toast.LENGTH_LONG).show() }
            }
            REQ_RESTORE -> Dlg(a).setTitle("Khôi phục từ file này?")
                .setMessage("Toàn bộ trò chơi và bộ phím hiện tại sẽ bị thay.")
                .setPositiveButton("Khôi phục") { _, _ ->
                    thread {
                        val err = Backup.read(a, uri)
                        if (err == null) Bridge.reload(a)
                        a.runOnUiThread { Toast.makeText(a, err ?: "Đã khôi phục", Toast.LENGTH_LONG).show(); if (err == null) a.recreate() }
                    }
                }.setNegativeButton("Hủy", null).show()
        }
        return true
    }
}
