package com.padmap

import org.json.JSONArray
import org.json.JSONObject

/**
 * Bản miễn phí (hết dùng thử mà chưa mua, chỉ khi đang bán hàng).
 * Giữ: chạm, cần trái, giữ chạy (Dash), xoay camera, chuột ảo, độ nhạy, một bộ nút.
 * Bỏ: vuốt mọi hướng, vuốt A tới B, vẽ đường vuốt, tổ hợp nút (RB + A…), turbo / giữ khóa / nhiều lần / lần lượt,
 * macro, ngắm chiêu, flick và kéo bằng cần phải, các bộ nút khác (phạt góc, penalty…).
 * Phần chạy nền tự lọc khi không có vé, nên app có bị sửa cũng không mở thêm được.
 */
object Free {
    /** Số trận Đá AI miễn phí mỗi tuần khi máy chủ chưa báo. */
    const val AI_WEEK = 2

    /** Những kiểu thao tác bản miễn phí còn giữ. */
    private val KEEP_DIR = setOf("tap", "look")

    fun strip(src: JSONObject): JSONObject {
        val j = JSONObject(src.toString())
        val lays = j.optJSONArray("layouts")
        val start = when {
            lays == null || lays.length() == 0 -> "normal"
            (0 until lays.length()).any { lays.getJSONObject(it).optString("id") == "normal" } -> "normal"
            else -> lays.getJSONObject(0).optString("id")
        }
        if (lays != null && lays.length() > 0) {
            val one = (0 until lays.length()).map { lays.getJSONObject(it) }.first { it.optString("id") == start }
            j.put("layouts", JSONArray().put(JSONObject(one.toString()).put("key", "")))
        }
        j.put("modes", JSONObject())
        val acts = j.optJSONArray("actions")
        if (acts != null) {
            val out = JSONArray()
            for (i in 0 until acts.length()) {
                val a = JSONObject(acts.getJSONObject(i).toString())
                val dash = a.optString("id") == "dash"
                if (!dash && a.optString("dir", "tap") !in KEEP_DIR) continue
                val m = a.optString("mode", "all")
                if (m != "all" && m != start) continue
                val combos = a.optJSONArray("combos")
                if (combos != null) {
                    val one = JSONArray()
                    for (k in 0 until combos.length()) combos.getString(k).let { if (!it.contains('+')) one.put(it) }
                    if (one.length() == 0 && !dash) continue
                    a.put("combos", one)
                }
                a.remove("press"); a.remove("seq"); a.remove("steps"); a.remove("switch")
                out.put(a)
            }
            j.put("actions", out)
        }
        // Cần phải: không flick, không kéo giữ. Cần chạy tới 1.0 nên ngưỡng 9 là không bao giờ tới
        j.put("flickThreshold", 9.0).put("rDrag", false)
        j.put("free", true)
        return j
    }

    // ---------- Đá AI: đếm trận theo tuần (thứ Hai 0 giờ giờ Việt Nam) ----------
    // Ghi ở chỗ gỡ app ra cũng không mất. Chỉ phần chạy nền (quyền shell) đọc ghi được.
    private val file = java.io.File("/data/local/tmp/.padmap_ai")

    private fun week(t: Long = System.currentTimeMillis() / 1000) = ((t + 7 * 3600) / 86_400 + 3) / 7

    fun aiUsed(): Int = try {
        val (w, n) = file.readText().trim().split(' ').map { it.toLong() }
        if (w == week()) n.toInt() else 0
    } catch (_: Throwable) { 0 }

    fun aiAdd() { try { file.writeText("${week()} ${aiUsed() + 1}") } catch (_: Throwable) {} }
}
