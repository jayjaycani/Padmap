package com.padmap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import kotlin.concurrent.thread

/** Cài đặt: các việc ít dùng, gom khỏi màn chính. */
class SettingsActivity : Activity() {
    companion object { private const val REQ_BACKUP = 51; private const val REQ_RESTORE = 52 }

    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Cài đặt"))
        fun main(act: String) = startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("act", act))

        body.addView(Ui.header(this, "Kích hoạt & tay cầm"))
        val a = Ui.card(this)
        a.addView(MainActivity.tile(this, R.drawable.ic_bolt, "Kích hoạt", "Gỡ lỗi không dây · ghép nối lần đầu", true) {
            startActivity(Intent(this, SetupActivity::class.java))
        })
        a.addView(MainActivity.tile(this, R.drawable.ic_pad, "Bấm thử tay cầm", "Kiểm tra từng nút, cần, danh sách thiết bị", true) {
            startActivity(Intent(this, PadTestActivity::class.java))
        })
        a.addView(MainActivity.tile(this, R.drawable.ic_power, "Kích hoạt bằng Shizuku", "Nếu đã có Shizuku hoặc máy Android 10 trở xuống", false) { main("shizuku") })
        body.addView(a)

        body.addView(Ui.header(this, "Ứng dụng"))
        val b = Ui.card(this)
        val modes = arrayOf("Tối", "Sáng", "Theo máy")
        b.addView(MainActivity.tile(this, if (Ui.light) R.drawable.ic_sun else R.drawable.ic_moon, "Giao diện: " + modes[Ui.themeMode(this).coerceIn(0, 2)], "Nền tối, sáng hoặc theo máy", true) {
            android.app.AlertDialog.Builder(this).setTitle("Giao diện")
                .setSingleChoiceItems(modes, Ui.themeMode(this)) { d, w ->
                    getSharedPreferences("padmap", MODE_PRIVATE).edit().putInt("theme", w).apply(); d.dismiss(); recreate()
                }.show()
        })
        if (ConfigStore.efbHidden(this)) b.addView(MainActivity.tile(this, R.drawable.ic_pad, "Hiện lại eFootball gốc", "Trò eFootball có bộ phím sẵn của PadMap", true) {
            ConfigStore.setEfbHidden(this, false); Toast.makeText(this, "Đã hiện lại eFootball", Toast.LENGTH_SHORT).show(); recreate()
        })
        b.addView(MainActivity.tile(this, R.drawable.ic_backup, "Sao lưu / khôi phục", "Lưu mọi trò, bộ phím, bước tự bấm ra 1 file", true) { backupMenu() })
        b.addView(MainActivity.tile(this, R.drawable.ic_power, "Tắt hẳn PadMap", "Dừng tiến trình nền", false) { main("kill"); finish() })
        body.addView(b)

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
    }

    private fun backupMenu() {
        android.app.AlertDialog.Builder(this).setTitle("Sao lưu / khôi phục")
            .setMessage("Sao lưu: lưu toàn bộ trò chơi, bộ phím, vị trí nút, các bước Đá AI / tự bấm, ảnh thẻ ra 1 file.\n\nKhôi phục: chọn file đã lưu. Mọi cài đặt hiện tại sẽ được thay bằng bản trong file.")
            .setPositiveButton("Sao lưu") { _, _ ->
                val name = "PadMap-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".json"
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), REQ_BACKUP)
            }
            .setNeutralButton("Khôi phục") { _, _ ->
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_RESTORE)
            }
            .setNegativeButton("Đóng", null).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_BACKUP -> thread {
                val err = Backup.write(this, uri)
                runOnUiThread { Toast.makeText(this, err ?: "Đã sao lưu", Toast.LENGTH_LONG).show() }
            }
            REQ_RESTORE -> android.app.AlertDialog.Builder(this).setTitle("Khôi phục từ file này?")
                .setMessage("Toàn bộ trò chơi và bộ phím hiện tại sẽ bị thay.")
                .setPositiveButton("Khôi phục") { _, _ ->
                    thread {
                        val err = Backup.read(this, uri)
                        if (err == null) Bridge.reload(this)
                        runOnUiThread { Toast.makeText(this, err ?: "Đã khôi phục", Toast.LENGTH_LONG).show(); if (err == null) recreate() }
                    }
                }.setNegativeButton("Hủy", null).show()
        }
    }

}
