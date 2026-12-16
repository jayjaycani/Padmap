package com.padmap

import kotlin.math.max
import kotlin.math.min

/**
 * Quy đổi vị trí điểm chạm giữa các màn hình khác tỉ lệ (điện thoại dài ↔ tablet).
 * Game thường giữ nút bám vào cạnh trái/phải và co giãn theo chiều cao, nên:
 *  - điểm ở nửa trái: giữ khoảng cách tới mép trái (tính theo chiều cao màn hình)
 *  - điểm ở nửa phải: giữ khoảng cách tới mép phải
 *  - điểm ở giữa: giữ khoảng cách tới tâm
 *  - chiều dọc: giữ nguyên tỉ lệ.
 */
object Fit {
    fun ratio(w: Double, h: Double) = max(w, h) / min(w, h)

    fun bucket(w: Double, h: Double): String {
        val r = ratio(w, h)
        return when { r >= 1.9 -> "tall"; r >= 1.7 -> "wide"; else -> "tab" }
    }

    fun bucketName(b: String) = when (b) { "tall" -> "điện thoại"; "wide" -> "màn rộng"; else -> "tablet" }

    fun mapX(x: Double, rw: Double, rh: Double, nw: Double, nh: Double): Double {
        val k = (rw / rh) / (nw / nh)
        val v = when {
            x < 0.4 -> x * k
            x > 0.6 -> 1 - (1 - x) * k
            else -> 0.5 + (x - 0.5) * k
        }
        return Math.round(v.coerceIn(0.0, 1.0) * 1000) / 1000.0
    }
}
