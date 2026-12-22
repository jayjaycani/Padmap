package com.padmap

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.widget.CheckBox
import android.widget.LinearLayout

/**
 * Game có hệ thống chống gian lận mạnh, dễ khóa tài khoản khi dùng app bên thứ ba.
 * Không chặn: chỉ cảnh báo một lần khi thêm, và gắn dấu "!" trên thẻ game.
 */
object Risky {
    private val pkgs = setOf(
        "com.tencent.ig", "com.vng.pubgmobile", "com.pubg.krmobile", "com.pubg.imobile", "com.rekoo.pubgm", "com.tencent.tmgp.pubgmhd",
        "com.garena.game.kgvn", "com.garena.game.kgth", "com.garena.game.kgtw", "com.ngame.allstar.eu", "com.levelinfinite.sgameGlobal",
        "com.dts.freefireth", "com.dts.freefiremax",
        "com.activision.callofduty.shooter", "com.garena.game.codm", "com.vng.codmvn",
        "com.riotgames.league.wildrift", "com.riotgames.league.wildriftvn", "com.mobile.legends",
        "com.tencent.tmgp.sgame", "com.riotgames.valorant", "com.tencent.lolm",
    )
    private val words = listOf("pubg", "free fire", "freefire", "liên quân", "lien quan", "arena of valor", "call of duty", "cod mobile",
        "tốc chiến", "wild rift", "mobile legends", "valorant", "honor of kings")

    fun isRisky(pkg: String?, name: String?): Boolean {
        if (pkg != null && pkg in pkgs) return true
        val n = name?.lowercase() ?: return false
        return words.any { n.contains(it) }
    }

    private const val MSG = "Game này có hệ thống chống gian lận và có thể khóa tài khoản khi phát hiện app bên thứ ba. " +
        "PadMap không sửa game, nhưng không thể bảo đảm an toàn cho tài khoản của bạn.\n\n" +
        "• Nên thử trên tài khoản phụ trước.\n• Tài khoản bị khóa do game không được hoàn tiền."

    /** Hỏi trước khi thêm game có rủi ro; game bình thường thì chạy luôn. */
    fun confirm(a: Activity, pkg: String?, name: String?, onOk: () -> Unit) {
        if (!isRisky(pkg, name)) { onOk(); return }
        val cb = CheckBox(a).apply { text = "Tôi hiểu và tự chịu trách nhiệm"; setTextColor(Ui.TEXT) }
        val box = LinearLayout(a).apply { val p = Ui.dp(a, 20f); setPadding(p, Ui.dp(a, 8f), p, 0); addView(cb) }
        val d = AlertDialog.Builder(a).setTitle("⚠ ${name ?: "Game này"} có chống gian lận").setMessage(MSG).setView(box)
            .setPositiveButton("Vẫn thêm game") { _, _ -> onOk() }.setNegativeButton("Không thêm", null).create()
        d.setOnShowListener {
            val b = d.getButton(AlertDialog.BUTTON_POSITIVE); b.isEnabled = false
            cb.setOnCheckedChangeListener { _, on -> b.isEnabled = on }
        }
        d.show()
    }

    fun info(a: Activity, name: String?) {
        AlertDialog.Builder(a).setTitle("⚠ ${name ?: "Game này"} có chống gian lận").setMessage(MSG).setPositiveButton("Đã hiểu", null).show()
    }

    /** Đá AI trên eFootball: cảnh báo một lần lúc bật lần đầu. */
    fun confirmAutoplay(a: Activity, onOk: () -> Unit) {
        val prefs = a.getSharedPreferences("padmap", Activity.MODE_PRIVATE)
        if (prefs.getBoolean("aiWarned", false)) { onOk(); return }
        AlertDialog.Builder(a).setTitle("Trước khi bật tự đá")
            .setMessage("Điều khoản của nhiều game cấm phần mềm tự động chơi. Tự đá có thể khiến tài khoản bị khóa. " +
                "PadMap không bảo đảm an toàn cho tài khoản, và trường hợp bị khóa không được hoàn tiền.\n\nNên thử trên tài khoản phụ trước.")
            .setPositiveButton("Tôi hiểu, bật") { _, _ -> prefs.edit().putBoolean("aiWarned", true).apply(); onOk() }
            .setNegativeButton("Thôi", null).show()
    }

    @Suppress("unused") private val warnColor = Color.rgb(245, 184, 61)
}
