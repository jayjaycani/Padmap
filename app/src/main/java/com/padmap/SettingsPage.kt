package com.padmap

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/** Trang Cài đặt (tab dưới đáy màn chính, và màn Cài đặt riêng): cài đặt + trợ giúp + thông tin. */
object SettingsPage {
    const val REQ_BACKUP = 51
    const val REQ_RESTORE = 52

    fun build(a: Activity): LinearLayout {
        val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        fun main(act: String) = a.startActivity(Intent(a, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("act", act))
        fun go(cls: Class<*>) = a.startActivity(Intent(a, cls))

        body.addView(Ui.section(a, "Kích hoạt & tay cầm"))
        val k = Ui.card(a)
        k.addView(Ui.row(a, R.drawable.ic_bolt, "Kích hoạt", "Gỡ lỗi không dây, ghép nối lần đầu") { go(SetupActivity::class.java) })
        k.addView(Ui.row(a, R.drawable.ic_pad, "Bấm thử tay cầm", "Kiểm tra từng nút, cần và thiết bị") { go(PadTestActivity::class.java) })
        k.addView(Ui.row(a, R.drawable.ic_power, "Kích hoạt bằng Shizuku", "Khi đã có Shizuku hoặc Android 10 trở xuống", divider = false) { main("shizuku") })
        body.addView(k)

        body.addView(Ui.section(a, "Ứng dụng"))
        val g = Ui.card(a)
        val modes = arrayOf("Tối", "Sáng", "Theo máy")
        g.addView(Ui.row(a, if (Ui.light) R.drawable.ic_sun else R.drawable.ic_moon, "Giao diện", value = modes[Ui.themeMode(a).coerceIn(0, 2)]) {
            android.app.AlertDialog.Builder(a).setTitle("Giao diện")
                .setSingleChoiceItems(modes, Ui.themeMode(a)) { d, w ->
                    a.getSharedPreferences("padmap", Activity.MODE_PRIVATE).edit().putInt("theme", w).apply(); d.dismiss(); a.recreate()
                }.show()
        })
        if (ConfigStore.efbHidden(a)) g.addView(Ui.row(a, R.drawable.ic_eye_off, "Hiện lại eFootball gốc", "Trò có bộ phím sẵn của PadMap") {
            ConfigStore.setEfbHidden(a, false); Toast.makeText(a, "Đã hiện lại eFootball", Toast.LENGTH_SHORT).show(); a.recreate()
        })
        g.addView(Ui.row(a, R.drawable.ic_backup, "Sao lưu / khôi phục", "Mọi trò, bộ phím, bước tự bấm trong 1 file") { backupMenu(a) })
        g.addView(Ui.row(a, R.drawable.ic_power, "Tắt hẳn PadMap", "Dừng tiến trình chạy nền", divider = false) { main("kill") })
        body.addView(g)

        body.addView(Ui.section(a, "Trợ giúp"))
        val h = Ui.card(a)
        h.addView(Ui.row(a, R.drawable.ic_play, "Hướng dẫn nhanh", "Cách dùng PadMap trong 1 phút") { go(IntroActivity::class.java) })
        h.addView(Ui.row(a, R.drawable.ic_book, "Hướng dẫn sử dụng", "Từng tính năng, xem lại hướng dẫn từng bước") { go(GuideActivity::class.java) })
        h.addView(Ui.row(a, R.drawable.ic_chat, "Hỗ trợ & góp ý", "Báo lỗi, góp ý, yêu cầu hoàn tiền") { go(SupportActivity::class.java) })
        h.addView(Ui.row(a, R.drawable.ic_shield, "Điều khoản sử dụng", divider = false) { Terms.show(a, needAgree = false) })
        body.addView(h)

        body.addView(Ui.section(a, "Thông tin"))
        val i = Ui.card(a)
        i.addView(Ui.row(a, R.drawable.ic_stat, "Phiên bản", value = BuildConfig.VERSION_NAME, chevron = false, divider = false) {
            Toast.makeText(a, "PadMap ${BuildConfig.VERSION_NAME}", Toast.LENGTH_SHORT).show()
        })
        body.addView(i)
        return body
    }

    fun backupMenu(a: Activity) {
        android.app.AlertDialog.Builder(a).setTitle("Sao lưu / khôi phục")
            .setMessage("Sao lưu: lưu toàn bộ trò chơi, bộ phím, vị trí nút, các bước Đá AI / tự bấm, ảnh thẻ ra 1 file.\n\nKhôi phục: chọn file đã lưu. Mọi cài đặt hiện tại sẽ được thay bằng bản trong file.")
            .setPositiveButton("Sao lưu") { _, _ ->
                val name = "PadMap-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".json"
                a.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), REQ_BACKUP)
            }
            .setNeutralButton("Khôi phục") { _, _ ->
                a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_RESTORE)
            }
            .setNegativeButton("Đóng", null).show()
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
            REQ_RESTORE -> android.app.AlertDialog.Builder(a).setTitle("Khôi phục từ file này?")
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
