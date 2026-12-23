package com.padmap

import android.content.Context

/**
 * Game PadMap có bộ phím dựng sẵn: máy cài game nào thì trò đó tự hiện trong danh sách, khỏi phải tạo tay.
 * eFootball luôn có sẵn nên không nằm ở đây.
 */
object Ready {
    class Preset(val template: String, val name: String, val pkgs: List<Pair<String, String>>)

    /** Gói cài đặt -> tên hiện trên thẻ. Ở Việt Nam FC Mobile do Garena phát hành, bản quốc tế là gói khác. */
    val LIST = listOf(
        Preset("fcmobile", "FC Mobile", listOf("com.garena.game.fcmobilevn" to "FC Mobile", "com.ea.gp.fifamobile" to "FC Mobile quốc tế")),
    )

    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    /** Thêm những trò máy vừa cài. Mỗi gói chỉ tự thêm một lần: người dùng xóa thì thôi. Trả tên các trò vừa thêm. */
    fun sync(c: Context, list: List<Preset> = LIST): List<String> {
        val out = ArrayList<String>()
        for (p in list) for ((pkg, name) in p.pkgs) {
            if (prefs(c).getBoolean("ready_$pkg", false) || !GameApps.installed(c, pkg)) continue
            // Người dùng đã tự tạo trò cho game này rồi thì để yên; thêm sẵn từ lúc chưa cài game thì gắn game vào
            if (ConfigStore.games(c).none { GameApps.pkgOf(c, it.id) == pkg }) {
                val wait = ConfigStore.games(c).firstOrNull { ConfigStore.templateId(c, it.id) == p.template && GameApps.pkgOf(c, it.id) == null }
                if (wait != null) GameApps.setPkg(c, wait.id, pkg) else { add(c, p, pkg, name); out += name }
            }
            prefs(c).edit().putBoolean("ready_$pkg", true).apply()
        }
        return out
    }

    /** Bộ phím dựng sẵn chưa có trong danh sách, để mời ở hộp Thêm game. */
    fun missing(c: Context): List<Preset> = LIST.filter { p -> ConfigStore.games(c).none { ConfigStore.templateId(c, it.id) == p.template } }

    /** [pkg] null = máy chưa cài game; [asked] = người dùng đã được cảnh báo rủi ro khóa nick rồi. */
    fun add(c: Context, p: Preset, pkg: String?, name: String = p.name, asked: Boolean = false): ConfigStore.Game {
        val before = ConfigStore.games(c).map { it.id }
        val g = ConfigStore.addGame(c, name, Templates.build(p.template) ?: Config.blank())
        GameApps.setPkg(c, g.id, pkg)
        // Chưa ai được hỏi về rủi ro khóa nick nên lần đầu bấm Chơi sẽ hỏi
        if (!asked) prefs(c).edit().putBoolean("auto_${g.id}", true).apply()
        // Đứng ngay sau eFootball
        val at = before.indexOf(ConfigStore.EFOOTBALL) + 1
        ConfigStore.setOrder(c, before.toMutableList().apply { add(at.coerceIn(0, size), g.id) })
        return g
    }

    /** Game tự nhận tay cầm: cắm là chơi, không cần map. */
    private val NATIVE = mapOf("com.firsttouchgames.dls7" to "Dream League Soccer")
    private val NATIVE_WORDS = listOf("dream league", "dls 2", "dls2")
    fun plugAndPlay(pkg: String?, name: String?): Boolean = pkg in NATIVE || name?.lowercase()?.let { n -> NATIVE_WORDS.any { it in n } } == true

    /** Nói thẳng là game này không cần PadMap, vẫn cho thêm nếu muốn đổi nút. */
    fun confirm(a: android.app.Activity, pkg: String?, name: String?, onOk: () -> Unit) {
        if (!plugAndPlay(pkg, name)) { onOk(); return }
        Dlg(a).setTitle("${name ?: "Game này"} tự nhận tay cầm")
            .setMessage("Cắm tay cầm rồi mở game là chơi được ngay, không cần PadMap. Chỉ thêm vào đây nếu bạn muốn đổi nút theo ý mình.")
            .setPositiveButton("Để tôi chơi thẳng", null).setNegativeButton("Vẫn thêm") { _, _ -> onOk() }.show()
    }
}
