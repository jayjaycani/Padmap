package com.padmap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView

/** Màn Cài đặt riêng (mở từ chỗ khác); màn chính dùng cùng nội dung ở tab Cài đặt. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 16f))
        body.addView(Ui.title(this, "Cài đặt"))
        body.addView(SettingsPage.build(this))
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        SettingsPage.onResult(this, requestCode, resultCode, data)
    }
}
