package com.padmap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/**
 * Chụp bố cục: đọc màn Button Configuration của eFootball (tab Attacking hoặc Defending),
 * tìm tâm + cỡ từng nút (theo chữ trên nút) và vòng joystick, rồi đặt chấm của PadMap vào đúng chỗ.
 */
object LayoutCapture {
    class Found(val key: String, val label: String, val x: Float, val y: Float, val r: Float)

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private fun norm(t: String) = t.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun lum(c: Int) = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10

    /** Bán kính nút: từ tâm đi ra 8 hướng tới khi gặp nền tối. */
    private fun radius(b: Bitmap, cx: Int, cy: Int): Float {
        val maxR = b.height / 4
        val rs = ArrayList<Int>()
        for (k in 0 until 8) {
            val a = Math.PI * k / 4; val dx = Math.cos(a); val dy = Math.sin(a)
            var dark = 0; var r = 8
            while (r < maxR) {
                val x = (cx + dx * r).toInt(); val y = (cy + dy * r).toInt()
                if (x < 0 || y < 0 || x >= b.width || y >= b.height) break
                if (lum(b.getPixel(x, y)) < 28) { dark++; if (dark >= 3) { r -= 2; break } } else dark = 0
                r++
            }
            rs.add(r)
        }
        rs.sort()
        return rs[rs.size / 2].toFloat()
    }

    /** Vòng joystick: mảng xám sáng lớn nhất ở góc dưới bên trái. */
    private fun joystick(b: Bitmap): Found? {
        val step = maxOf(2, b.height / 270)
        val w = b.width / step; val h = b.height / step
        val m = BooleanArray(w * h)
        for (y in h * 45 / 100 until h) for (x in 0 until w * 40 / 100) {
            val c = b.getPixel(x * step, y * step)
            val r = c shr 16 and 255; val g = c shr 8 and 255; val bl = c and 255
            m[y * w + x] = r > 150 && g > 150 && bl > 150 && maxOf(r, g, bl) - minOf(r, g, bl) < 28
        }
        val seen = BooleanArray(w * h)
        var best = 0; var bx = 0.0; var by = 0.0
        val q = IntArray(w * h)
        for (i in m.indices) {
            if (!m[i] || seen[i]) continue
            var head = 0; var tail = 0; q[tail++] = i; seen[i] = true
            var sx = 0.0; var sy = 0.0; var n = 0
            while (head < tail) {
                val p = q[head++]; val px = p % w; val py = p / w
                sx += px; sy += py; n++
                for (d in intArrayOf(-1, 1, -w, w)) {
                    val nb = p + d
                    if (nb < 0 || nb >= m.size || seen[nb] || !m[nb]) continue
                    if ((d == -1 && px == 0) || (d == 1 && px == w - 1)) continue
                    seen[nb] = true; q[tail++] = nb
                }
            }
            if (n > best) { best = n; bx = sx / n; by = sy / n }
        }
        if (best < 150) return null // quá nhỏ: không phải vòng joystick
        val r = Math.sqrt(best / Math.PI).toFloat() * step
        return Found("joystick", "Joystick", (bx * step).toFloat(), (by * step).toFloat(), r)
    }

    /** Trả về các nút tìm được, hoặc lỗi dễ hiểu. */
    fun analyze(b: Bitmap): Pair<List<Found>, String?> {
        val res = try { Tasks.await(recognizer.process(InputImage.fromBitmap(b, 0)), 6, TimeUnit.SECONDS) }
        catch (e: Throwable) { return emptyList<Found>() to "Không đọc được chữ trên màn: $e" }
        val lines = res.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { norm(l.text) to it } }
        // chữ trên nút → khóa điểm của PadMap (tab Attacking hoặc Defending đều được, cùng vị trí)
        val names = mapOf(
            "pass" to listOf("pass", "switch"),
            "through" to listOf("through", "match-up", "match up", "matchup"),
            "shoot" to listOf("shoot", "shoot (clear)", "tackle"),
            "dash" to listOf("dash", "dash & pressure", "dash &", "dash & pressure"),
        )
        val out = ArrayList<Found>()
        for ((key, words) in names) {
            val hit = lines.firstOrNull { (t, r) -> t in words && r.centerX() > b.width * 0.5 } ?: continue
            var rect = Rect(hit.second)
            // "Shoot" / "(Clear)" hai dòng: gộp dòng bên dưới
            if (key == "shoot" || key == "dash") lines.firstOrNull { (t, r) ->
                (t == "(clear)" || t == "pressure") && kotlin.math.abs(r.centerX() - rect.centerX()) < rect.width() &&
                    r.top > rect.top && r.top - rect.bottom < rect.height() * 1.5
            }?.let { rect.union(it.second) }
            val cx = rect.centerX(); val cy = rect.centerY()
            out.add(Found(key, hit.first, cx.toFloat(), cy.toFloat(), radius(b, cx, cy)))
        }
        joystick(b)?.let { out.add(it) }
        val need = listOf("pass", "shoot", "dash")
        val miss = need.filter { k -> out.none { it.key == k } }
        if (miss.isNotEmpty() || out.none { it.key == "joystick" }) {
            return out to "Chưa nhận đủ nút (thiếu: " + (miss + if (out.none { it.key == "joystick" }) listOf("joystick") else emptyList())
                .joinToString(", ") + "). Hãy mở đúng màn Button Configuration của eFootball, tab Attacking, không ở chế độ kéo nút, rồi chụp lại."
        }
        return out to null
    }

    /** Ghi vị trí vào bộ phím đang chọn (cả các layout D‑pad). newGame: tạo trò mới "eFootball 2"… trước. */
    fun apply(c: Context, found: List<Found>, w: Int, h: Int, newGame: Boolean): String {
        var j = ConfigStore.load(c)
        if (newGame) {
            val n = ConfigStore.games(c).count { it.name.startsWith("eFootball") } + 1
            val g = ConfigStore.addGame(c, "eFootball $n")
            GameApps.pkgOf(c, ConfigStore.activeId(c))?.let { GameApps.setPkg(c, g.id, it) }
            ConfigStore.setActive(c, g.id)
            j = JSONObject(j.toString()) // bản sao của bộ đang dùng
        }
        val pos = JSONObject((j.optJSONObject("pos") ?: JSONObject()).toString())
        for (f in found) {
            val v = JSONArray(listOf(Math.round(f.x / w * 1000) / 1000.0, Math.round(f.y / h * 1000) / 1000.0))
            pos.put(f.key, v)
            for (k in pos.keys().asSequence().toList()) if (k.startsWith(f.key + "@")) pos.put(k, v)
        }
        // độ dài vuốt theo cỡ nút thật (nút to → vuốt dài hơn)
        val rs = found.filter { it.key != "joystick" }.map { it.r / h }.filter { it in 0.04..0.25 }
        if (rs.isNotEmpty()) j.put("swipeDist", Math.round(rs.average() * 1.2 * 1000) / 1000.0)
        ConfigStore.storePos(c, j, pos)
        ConfigStore.save(c, j)
        return if (newGame) "Đã tạo \"${ConfigStore.activeGame(c).name}\" theo bố cục vừa chụp" else "Đã đặt nút theo bố cục vừa chụp"
    }

    fun dist(a: Found, b: Found) = hypot(a.x - b.x, a.y - b.y)
}
