package com.padmap

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit

/**
 * Đọc CHỮ trên màn game (ML Kit, chạy trong máy, không cần mạng) cho Đá AI:
 * thấy đúng chữ "Skip", "Next", "To Match", "OK"… ở đâu cũng được → báo phần chạy nền bấm bước đó.
 * Không phụ thuộc độ phân giải hay tỉ lệ màn (điện thoại, tablet).
 */
object OcrWatch {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private class Target(val id: String, val test: (String, Rect, Int, Int, Bitmap) -> Boolean)

    private fun norm(t: String) = t.trim().replace(Regex("[›>»<«]+"), "").trim().lowercase()

    /** Độ sáng trung bình quanh chữ (nền nút). */
    private fun bgLum(b: Bitmap, r: Rect): Int {
        val padX = maxOf(4, r.width() / 3); val padY = maxOf(4, r.height() / 2)
        val pts = listOf(r.left - padX to r.centerY(), r.right + padX to r.centerY(), r.centerX() to r.top - padY, r.centerX() to r.bottom + padY,
            r.left - padX to r.top - padY, r.right + padX to r.bottom + padY)
        var sum = 0; var n = 0
        for ((x, y) in pts) {
            if (x < 0 || y < 0 || x >= b.width || y >= b.height) continue
            val c = b.getPixel(x, y); sum += ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10; n++
        }
        return if (n == 0) 0 else sum / n
    }

    // Thứ tự ưu tiên: thấy cái nào trước làm cái đó
    private val targets = listOf(
        // Bảng lỗi mạng ("Do you want to try to re-establish connection now?" Cancel / Retry)
        Target("retry") { t, r, _, _, b -> norm(t).let { it == "retry" || it == "reconnect" || it == "try again" } && bgLum(b, r) > 150 },
        Target("skip") { t, r, w, h, _ -> norm(t) == "skip" && r.centerX() > w * 0.55 && r.centerY() < h * 0.5 },
        Target("tapclose") { t, _, _, _, _ -> norm(t).contains("tap to close") },
        Target("ok") { t, r, _, _, b -> norm(t) == "ok" && bgLum(b, r) > 170 },
        Target("contw") { t, r, _, _, b -> norm(t) == "continue" && bgLum(b, r) > 190 },
        Target("vsai") { t, _, _, _, _ -> norm(t).replace(" ", "").contains("event-vsai") },
        Target("events") { t, _, _, _, _ -> norm(t) == "events" },
        Target("next") { t, r, w, h, _ -> norm(t) == "next" && r.centerX() > w * 0.55 && r.centerY() > h * 0.75 },
        Target("tomatch") { t, r, w, h, _ -> norm(t) == "to match" && r.centerX() > w * 0.55 && r.centerY() > h * 0.75 },
        // Màn tiêu đề (mọi mùa): dòng "User ID:" / "Konami Digital Entertainment" ở góc dưới phải → chạm giữa màn
        Target("title") { t, r, w, h, _ -> norm(t).let { it.startsWith("user id") || it.contains("konami digital") } && r.centerY() > h * 0.75 },
        // Gỡ kẹt: chỉ được bấm khi phần chạy nền báo đã đứng yên quá lâu
        Target("rescue_close") { t, r, _, _, b -> norm(t).let { it == "close" || it == "tap to continue" || it == "tap to proceed" } && bgLum(b, r) > 120 },
        Target("rescue_ok") { t, r, _, _, b -> norm(t).let { it == "ok" || it == "yes" || it == "confirm" || it == "continue" } && bgLum(b, r) > 120 },
        Target("rescue_back") { t, r, w, h, _ -> norm(t) == "back" && r.centerX() < w * 0.45 && r.centerY() > h * 0.75 },
    )

    /** Tự kiểm tra: đọc thử một dòng chữ vẽ ra, ghi vào thông tin máy để biết Đá AI đứng im có phải do bộ đọc chữ không. */
    fun selfTest(): String = try {
        val b = Bitmap.createBitmap(640, 160, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        c.drawText("Continue 2027", 40f, 105f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 76f; color = android.graphics.Color.BLACK })
        val t = Tasks.await(recognizer.process(InputImage.fromBitmap(b, 0)), 10, TimeUnit.SECONDS).text
        if (t.contains("Continue", true)) "chạy tốt" else "đọc sai ($t)"
    } catch (e: Throwable) { "lỗi ${e.javaClass.simpleName}" }

    /** Một lượt: lấy ảnh màn, đọc chữ, thấy bước nào thì báo bấm. Trả về id bước đã báo (hoặc null). */
    fun cycle(): String? {
        val svc = Bridge.svc ?: return null
        val b64 = try { svc.auto("shot") } catch (_: Throwable) { null } ?: return null
        if (b64.length < 100) return null
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        try {
            val res = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 5, TimeUnit.SECONDS)
            val lines = res.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { l.text to it } }
            for (tg in targets) {
                val hit = lines.firstOrNull { (t, r) -> tg.test(t, r, bmp.width, bmp.height, bmp) } ?: continue
                val r = hit.second
                val ans = try { svc.auto("hit ${tg.id} ${r.exactCenterX()} ${r.exactCenterY()}") } catch (_: Throwable) { null }
                if (ans == "ok" || ans == "stop") return tg.id
                if (ans == "busy" || ans == "skip") return null
                // "off": bước này đang tắt → thử bước khác
            }
        } catch (_: Throwable) {
        } finally { bmp.recycle() }
        return null
    }
}
