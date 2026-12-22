package com.padmap

import android.content.Context
import android.content.Intent

/**
 * Tự bật map phím khi mở game (người dùng bật riêng từng trò).
 * Phần chạy nền báo app đang mở ("fg"); trùng game của trò nào thì nạp bộ phím trò đó và chạy,
 * thoát ra ngoài (màn chính, app khác) thì tự tắt map để tay cầm dùng bình thường.
 */
object AutoMap {
    private fun prefs(c: Context) = c.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    fun isOn(c: Context, id: String) = prefs(c).getBoolean("autoMap_$id", false)

    fun set(c: Context, id: String, on: Boolean) {
        prefs(c).edit().putBoolean("autoMap_$id", on).apply()
        ensure(c)
    }

    /** pkg → id trò của các trò đã bật tự map. */
    fun targets(c: Context): Map<String, String> = ConfigStore.games(c).mapNotNull { g ->
        if (!isOn(c, g.id)) null else GameApps.pkgOf(c, g.id)?.let { it to g.id }
    }.toMap()

    /** Có trò nào bật tự map thì chạy bộ theo dõi (nằm trong dịch vụ nổi). */
    fun ensure(c: Context) {
        if (targets(c).isEmpty() || Bridge.svc == null) return
        try { c.startForegroundService(Intent(c, OverlayService::class.java).setAction(OverlayService.ACTION_AUTO_MAP)) } catch (_: Throwable) {}
    }

    /** Trò đang được tự bật (null = không). */
    @Volatile var activeId: String? = null
}
