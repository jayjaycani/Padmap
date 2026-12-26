package com.padmap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Bản mới. Khách nhận bản chủ app đã duyệt, PadMap Test nhận mọi bản vừa dựng (máy chủ quyết định theo kênh).
 * Bản dựng không có máy chủ thì tự xem ở GitHub: PadMap Test xem bản thử, PadMap xem bản chính thức mới nhất.
 */
object Updater {
    class New(val build: Int, val name: String, val notes: String, val url: String, val sha: String, val size: Long, val must: Boolean)
    private val SOURCE = "https://api.github.com/repos/jayjaycani/Padmap/releases/" + if (BuildConfig.KENH == "test") "tags/test" else "latest"

    /** Bản mới đã biết, null nếu đang là bản mới nhất. */
    fun known(c: Context): New? {
        val u = if (Cloud.on) Cloud.state(c)?.update else c.getSharedPreferences("padmap", Context.MODE_PRIVATE).getString("updJson", null)?.let { try { JSONObject(it) } catch (_: Exception) { null } }
        val n = u?.let { New(it.optInt("build"), it.optString("name"), it.optString("notes"), it.optString("url"), it.optString("sha"), it.optLong("size"), it.optBoolean("must")) }
        return n?.takeIf { it.build > BuildConfig.VERSION_CODE && it.url.isNotEmpty() }
    }

    /** Không có máy chủ: hỏi GitHub, tối đa 2 giờ một lần. Có máy chủ thì tin bản mới đi kèm mỗi lần hỏi tình trạng. */
    fun check(a: Activity, onNew: () -> Unit) {
        val p = a.getSharedPreferences("padmap", Activity.MODE_PRIVATE); val now = System.currentTimeMillis()
        if (Cloud.on || now - p.getLong("updAt", 0) < 2 * 3600_000L) return
        thread {
            try {
                val n = try { api() } catch (e: Throwable) { if (BuildConfig.KENH == "test") throw e; web() } ?: return@thread
                p.edit().putLong("updAt", now).putString("updJson", n.toString()).apply()
                a.runOnUiThread { if (!a.isFinishing && !a.isDestroyed) onNew() }
            } catch (_: Throwable) {}
        }
    }

    private fun api(): JSONObject? {
        val c = URL(SOURCE).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("Accept", "application/vnd.github+json")
        val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val f = j.getJSONArray("assets").let { l -> (0 until l.length()).map { l.getJSONObject(it) } }.first { it.getString("name").endsWith(".apk") }
        // Bản thử đặt tên "PadMap Test 0.80 (180)"; bản chính thức gắn nhãn "build-80"
        val so = (Regex("0\\.(\\d+) \\(\\d+\\)").find(j.optString("name")) ?: Regex("build-(\\d+)").find(j.optString("tag_name")) ?: return null).groupValues[1].toInt()
        return JSONObject().put("build", so + 100).put("name", "0.$so").put("notes", j.optString("body").take(400))
            .put("url", f.getString("browser_download_url")).put("size", f.optLong("size")).put("sha", f.optString("digest").removePrefix("sha256:"))
    }

    /** GitHub giới hạn số lần hỏi theo địa chỉ mạng, mà nhiều người dùng 4G chung một địa chỉ. Bị từ chối thì xem trang bản mới nhất chuyển tới đâu. */
    private fun web(): JSONObject? {
        val c = URL("https://github.com/jayjaycani/Padmap/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.instanceFollowRedirects = false
        val so = Regex("/tag/build-(\\d+)$").find(c.getHeaderField("Location").orEmpty())?.groupValues?.get(1)?.toInt() ?: return null
        return JSONObject().put("build", so + 100).put("name", "0.$so").put("url", "https://github.com/jayjaycani/Padmap/releases/download/build-$so/PadMap.apk")
    }

    @Volatile var working = false; private set

    /** Tải về, kiểm tra rồi cài. [step] = phần trăm đã tải (100 = đang cài). [done] = lỗi, null nếu đã chuyển sang bước cài. Chạy ngoài luồng giao diện. */
    fun run(c: Context, n: New, step: (Int) -> Unit, done: (String?) -> Unit) {
        if (working) return; working = true
        thread {
            val err = try { get(c, n, step) } catch (e: Throwable) { android.util.Log.w("padmap", "cập nhật: $e"); "Tải chưa xong. Kiểm tra mạng rồi thử lại." } finally { working = false }
            done(err)
        }
    }

    private fun get(c: Context, n: New, step: (Int) -> Unit): String? {
        // Nằm trong thư mục riêng của app trên bộ nhớ chung, để phần chạy nền đọc được mà cài
        val f = File(c.getExternalFilesDir(null) ?: c.cacheDir, "capnhat.apk"); f.delete()
        val h = URL(if (Cloud.on) Cloud.link(c, n.url) else n.url).openConnection() as HttpURLConnection
        h.connectTimeout = 10_000; h.readTimeout = 20_000
        if (h.responseCode != 200) return "Chưa tải được bản mới. Thử lại sau ít phút."
        val total = h.contentLengthLong.takeIf { it > 0 } ?: n.size; val md = MessageDigest.getInstance("SHA-256")
        h.inputStream.use { i -> f.outputStream().use { o ->
            val b = ByteArray(64 * 1024); var sum = 0L; var last = -1
            while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); md.update(b, 0, k); sum += k; val pc = if (total > 0) (sum * 99 / total).toInt().coerceAtMost(99) else 0; if (pc != last) { last = pc; step(pc) } }
        } }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        if (n.sha.isNotEmpty() && !n.sha.equals(sha, true)) { f.delete(); return "Tệp tải về bị hỏng. Bấm cập nhật lần nữa." }
        step(100)
        // Đang kích hoạt thì tự cài đè, khỏi bấm gì thêm: cài xong PadMap tự mở lại
        val s = Bridge.svc as? SocketMapper
        if (s != null) {
            c.getSharedPreferences("padmap", Context.MODE_PRIVATE).edit().putInt("updFrom", BuildConfig.VERSION_CODE).commit()
            val r = try { s.autoWait("cai ${f.path}", 120_000) } catch (e: Throwable) { "$e" }
            android.util.Log.w("padmap", "tự cài không được: $r") // cài được thì app đã bị thay, không chạy tới đây
        }
        val share = File(File(c.cacheDir, "share").apply { mkdirs() }, "PadMap.apk"); f.copyTo(share, overwrite = true); f.delete()
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(ShareProvider.uri(c, share.name), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return null
    }

    /** Mở trang tải bằng trình duyệt, khi cập nhật trong app không được. */
    fun browser(a: Activity, n: New) = try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (Cloud.on) Cloud.link(a, "/") else n.url))) } catch (_: Throwable) {}
}
