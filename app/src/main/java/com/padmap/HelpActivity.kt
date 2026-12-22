package com.padmap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView

/** Trợ giúp: hướng dẫn, hỗ trợ, điều khoản. */
class HelpActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        Ui.applyTheme(this)
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        Ui.fitInsets(body, Ui.dp(this, 20f))
        body.addView(Ui.title(this, "Trợ giúp"))
        val c = Ui.card(this)
        c.addView(MainActivity.tile(this, R.drawable.ic_book, "Hướng dẫn sử dụng", "Từng tính năng, xem lại hướng dẫn từng bước", true) {
            startActivity(Intent(this, GuideActivity::class.java))
        })
        c.addView(MainActivity.tile(this, R.drawable.ic_play, "Hướng dẫn nhanh", "Cách dùng PadMap trong 1 phút", true) {
            startActivity(Intent(this, IntroActivity::class.java))
        })
        c.addView(MainActivity.tile(this, R.drawable.ic_chat, "Hỗ trợ & góp ý", "Báo lỗi, góp ý, yêu cầu hoàn tiền", true) {
            startActivity(Intent(this, SupportActivity::class.java))
        })
        c.addView(MainActivity.tile(this, R.drawable.ic_shield, "Điều khoản sử dụng", "Những điều cần biết trước khi dùng / mua", false) {
            Terms.show(this, needAgree = false)
        })
        body.addView(c, Ui.lp(top = Ui.dp(this, 16f)))
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(body) })
    }
}
