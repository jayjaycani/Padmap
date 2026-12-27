package com.padmap

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Nói chuyện với máy chủ PadMap: máy này được dùng tới khi nào, tài khoản, mua, tin nhắn, bản mới.
 * Bản dựng không có địa chỉ máy chủ thì [on] = false: app chạy đủ tính năng, không hỏi gì cả.
 * Mọi hàm gọi mạng phải chạy ngoài luồng giao diện.
 */
object Cloud {
    private val BASES = BuildConfig.MAY_CHU.split(',').map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }
    val on = BASES.isNotEmpty()
    private const val NO_NET = "Chưa nối được máy chủ PadMap. Kiểm tra mạng rồi thử lại."

    /** Máy chủ từ chối hoặc không tới được ([net]). [info] = chi tiết kèm theo. */
    class Fail(val code: String, message: String, val info: JSONObject = JSONObject()) : Exception(message) { val net get() = code == "mang" }

    class Device(val id: String, val name: String, val me: Boolean, val active: Boolean, val seen: Long)

    /** Tình trạng của máy này, máy chủ gửi về. */
    class State(val j: JSONObject) {
        /** free: chưa bán, dùng hết · new: chưa bắt đầu thử · trial · over: hết thử · full: đã mua · blocked */
        val plan: String = j.optString("plan")
        val end = j.optLong("end")
        /** Đã mua nhưng đang chơi ở máy khác thì false. */
        val seat = j.optBoolean("seat", true)
        val unread = j.optInt("unread")
        val reply: JSONObject? = j.optJSONObject("reply")
        val selling = j.optBoolean("selling")
        val canLogin = j.optBoolean("login")
        val trialDays = j.optJSONObject("trial")?.optInt("days", 5) ?: 5
        /** Số trận Đá AI miễn phí mỗi tuần cho người chưa mua. */
        val freeAi = j.optInt("free_ai", Free.AI_WEEK)
        val account: JSONObject? = j.optJSONObject("account")
        val email: String? = account?.optString("email")?.takeIf { it.isNotEmpty() }
        /** Dùng bằng mã, chưa thêm email: quyền dùng gắn với riêng máy này. */
        val anon = account?.optBoolean("anon") == true
        val price: JSONObject? = j.optJSONObject("price")
        val notice: JSONObject? = j.optJSONObject("notice")
        val update: JSONObject? = j.optJSONObject("update")
        val moves = account?.optInt("moves") ?: 0
        val movesLeft = account?.optInt("left") ?: 0
        val devices: List<Device> = account?.optJSONArray("devices")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            ?.map { Device(it.optString("id"), it.optString("name").ifEmpty { "Máy khác" }, it.optBoolean("me"), it.optBoolean("active"), it.optLong("seen")) } ?: emptyList()
    }

    private fun sp(c: Context) = c.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    @Volatile private var cur: State? = null
    /** Lần hỏi gần nhất, null = chưa bao giờ nói chuyện được với máy chủ. */
    fun state(c: Context): State? = if (!on) null else cur ?: try { sp(c).getString("state", null)?.let { State(JSONObject(it)) }.also { cur = it } } catch (_: Exception) { null }

    /** Màn hình đang mở muốn biết khi tình trạng đổi. Gọi lại trên luồng giao diện. */
    val watchers = CopyOnWriteArraySet<() -> Unit>()
    private val ui = Handler(Looper.getMainLooper())
    private fun fire() = ui.post { for (w in watchers) try { w() } catch (_: Throwable) {} }

    // ---------- Giờ và vé ----------

    private fun boot(c: Context) = try { Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0) } catch (_: Throwable) { 0 }
    /** Giờ của máy chủ, tính bằng giây. Chỉnh đồng hồ trên máy không làm nó lùi lại. */
    fun now(c: Context): Long {
        val p = sp(c); val wall = System.currentTimeMillis() / 1000; val srv = p.getLong("srv", 0L)
        if (srv == 0L) return wall
        return if (p.getInt("boot", -1) == boot(c)) srv + (SystemClock.elapsedRealtime() - p.getLong("ela", 0L)) / 1000 else maxOf(srv, wall + p.getLong("off", 0L))
    }
    /** Đã bao lâu chưa hỏi máy chủ (giây). */
    fun age(c: Context): Long = sp(c).getLong("srv", 0L).let { if (it == 0L) Long.MAX_VALUE else now(c) - it }

    fun ticket(c: Context): String = sp(c).getString("ve", "") ?: ""
    fun tag(c: Context) = Ve.tagOf(aid(c))
    /** Vé đang giữ còn hạn: chơi được ngay, khỏi đợi mạng. */
    fun allowed(c: Context): Boolean = !on || state(c)?.plan !in STOPPED && Ve.read(ticket(c))?.let { it.tag == tag(c) && now(c) < it.exp } == true
    private val STOPPED = setOf("over", "new", "blocked")
    /** Hết dùng thử mà chưa mua: vẫn chơi được bản miễn phí (xem [Free]). */
    fun free(c: Context): Boolean = on && state(c)?.plan == "over"
    /** Chưa một lần nói chuyện được với máy chủ (mạng chặn, mới cài mà mất mạng): phần chạy nền cho dùng tạm một ngày. */
    fun never(c: Context) = on && state(c) == null

    /** Gắn vé vào cấu hình gửi cho phần chạy nền. */
    fun stamp(c: Context, j: JSONObject): JSONObject {
        if (on) j.put("ve", ticket(c)).put("may", tag(c)).put("lech", now(c) - System.currentTimeMillis() / 1000).put("tam", never(c))
        return j
    }

    // ---------- Máy này là ai ----------

    @SuppressLint("HardwareIds")
    private fun aid(c: Context): String = sp(c).getString("aid", null) ?: run {
        // Mã Android không đổi khi gỡ ra cài lại. Chỉ gửi bản đã băm, không gửi mã thật
        val raw = try { Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID) } catch (_: Throwable) { null }
        Ve.sha("padmap:" + (raw?.takeIf { it.length > 6 && it != "9774d56d682e549c" } ?: java.util.UUID.randomUUID().toString())).also { sp(c).edit().putString("aid", it).commit() }
    }

    /** Tên máy dễ nhận: "Galaxy S25 Ultra", "Redmi Note 13"; không có thì hãng và mã máy. */
    @SuppressLint("PrivateApi")
    fun deviceName(c: Context): String {
        fun prop(k: String) = try { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, k) as? String } catch (_: Throwable) { null }
        val nice = sequenceOf({ Settings.Global.getString(c.contentResolver, "default_device_name") }, { prop("ro.product.marketname") }, { prop("ro.vivo.market.name") },
            { prop("ro.vendor.oplus.market.name") }, { prop("ro.oppo.market.name") }, { prop("ro.config.marketing_name") }).mapNotNull { try { it() } catch (_: Throwable) { null } }.firstOrNull { it.length > 2 }
        return (nice ?: Build.MODEL.let { m -> if (m.startsWith(Build.MANUFACTURER, true)) m else Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + m }).take(60)
    }

    @Suppress("DEPRECATION")
    private fun cert(c: Context): String = try {
        val pm = c.packageManager
        val s = if (Build.VERSION.SDK_INT >= 28) pm.getPackageInfo(c.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!.apkContentsSigners[0]
            else pm.getPackageInfo(c.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures!![0]
        java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    } catch (_: Throwable) { "" }

    private val reg = Any()
    private fun auth(c: Context): String = synchronized(reg) {
        val p = sp(c)
        p.getString("id", null)?.let { id -> p.getString("key", null)?.let { return "Bearer $id.$it" } }
        val j = send(c, "may", null, JSONObject().put("aid", aid(c)).put("model", deviceName(c)).put("android", Build.VERSION.RELEASE).put("build", BuildConfig.VERSION_CODE)
            .put("channel", BuildConfig.KENH).put("cert", cert(c)).toString().toByteArray())
        p.edit().putString("id", j.getString("id")).putString("key", j.getString("key")).commit()
        "Bearer ${j.getString("id")}.${j.getString("key")}"
    }

    // ---------- Gọi máy chủ ----------

    private fun http(url: String, auth: String?, body: ByteArray?, type: String, wait: Int): Pair<Int, ByteArray> {
        val h = URL(url).openConnection() as HttpURLConnection
        h.connectTimeout = 7000; h.readTimeout = wait; h.useCaches = false; h.instanceFollowRedirects = false
        if (auth != null) h.setRequestProperty("Authorization", auth)
        if (body != null) {
            h.requestMethod = "POST"; h.doOutput = true; h.setRequestProperty("Content-Type", type)
            h.setFixedLengthStreamingMode(body.size); h.outputStream.use { it.write(body) }
        }
        val code = h.responseCode
        return code to ((if (code < 400) h.inputStream else h.errorStream)?.use { it.readBytes() } ?: ByteArray(0))
    }

    /** Thử lần lượt các địa chỉ máy chủ, nhớ địa chỉ vừa chạy được. */
    private fun reach(c: Context, path: String, auth: String?, body: ByteArray?, type: String, wait: Int): Pair<Int, ByteArray> {
        val first = sp(c).getInt("base", 0).coerceIn(0, BASES.size - 1)
        for (k in BASES.indices) {
            val i = (first + k) % BASES.size
            try {
                val r = http(BASES[i] + path, auth, body, type, wait)
                // Trang chặn của nhà mạng hay trang đăng nhập Wi‑Fi cũng trả lời, nhưng không phải máy chủ của mình
                if (r.first in 300..399 || r.first >= 502 && r.second.firstOrNull() != '{'.code.toByte()) throw IOException("lạ ${r.first}")
                if (i != first) sp(c).edit().putInt("base", i).apply()
                return r
            } catch (e: IOException) { android.util.Log.w("padmap", "máy chủ ${i + 1}: $path: ${e.javaClass.simpleName} ${e.message}") }
        }
        throw Fail("mang", NO_NET)
    }

    private fun send(c: Context, path: String, auth: String?, body: ByteArray, type: String = "application/json", wait: Int = 15000): JSONObject {
        val (code, b) = reach(c, "/api/$path", auth, body, type, wait)
        val j = try { JSONObject(String(b)) } catch (_: Exception) { throw Fail("mang", NO_NET) }
        if (code in 200..299) return j
        throw Fail(j.optString("error", "loi"), j.optString("message", "Có lỗi, thử lại nhé."), j)
    }

    private fun call(c: Context, path: String, body: JSONObject = JSONObject(), raw: ByteArray? = null, wait: Int = 15000): JSONObject {
        fun once() = send(c, path, auth(c), raw ?: body.put("build", BuildConfig.VERSION_CODE).toString().toByteArray(), if (raw != null) "image/jpeg" else "application/json", wait)
        return try { once() } catch (e: Fail) {
            if (e.code != "may_la") throw e
            // Máy chủ quên máy này (đổi máy chủ, xóa dữ liệu): giới thiệu lại rồi hỏi tiếp
            sp(c).edit().remove("id").remove("key").commit(); once()
        }
    }

    /** Ghi lại tình trạng vừa nhận. */
    @Synchronized private fun take(c: Context, j: JSONObject): State {
        val s = State(j); val t = if (j.isNull("ticket")) null else j.optString("ticket")
        val wall = System.currentTimeMillis() / 1000; val now = j.optLong("now", wall)
        sp(c).edit().apply {
            if (t != null) putString("ve", t)
            // Hết hạn tự nhiên: giữ vé cũ cho trận đang đá (phần chạy nền còn nhận thêm vài giờ). Lượt chơi sau vẫn phải mở khóa. Bị thu hồi thì bỏ ngay
            else if (!(s.plan == "over" && Ve.read(ticket(c))?.let { it.plan == "trial" || it.exp <= now } == true)) remove("ve")
            putString("state", j.toString()); putLong("srv", now); putLong("off", now - wall); putLong("ela", SystemClock.elapsedRealtime()); putInt("boot", boot(c))
        }.commit()
        cur = s; fire(); return s
    }

    /** Vừa đọc tin: tắt chấm báo ngay, khỏi đợi lần hỏi sau. */
    @Synchronized fun seen(c: Context) {
        val s = state(c) ?: return; if (s.unread == 0) return
        s.j.put("unread", 0); s.j.remove("reply"); cur = State(s.j); sp(c).edit().putString("state", s.j.toString()).apply(); fire()
    }

    /** Báo đang mở app / đang chơi, nhận lại tình trạng, tin mới, bản mới. */
    fun ping(c: Context, playing: Boolean = false): State = take(c, call(c, "ping", JSONObject().put("playing", playing)))
    /** Bắt đầu chơi: tính dùng thử từ lần đầu, giành chỗ nếu đã mua. [take] = chuyển từ máy khác sang máy này. */
    fun start(c: Context, take: Boolean = false): State {
        // Số máy đã băm: để xóa trắng máy rồi cài lại cũng không thử được lần nữa
        val sn = sp(c).getString("sn", null) ?: try { Bridge.svc?.auto("sn")?.takeIf { it.length == 64 }?.also { sp(c).edit().putString("sn", it).apply() } } catch (_: Throwable) { null }
        return take(c, call(c, "start", JSONObject().put("take", take).apply { if (sn != null) put("sn", sn) }))
    }
    fun sendCode(c: Context, email: String) { call(c, "login/code", JSONObject().put("email", email), wait = 25000) }
    fun login(c: Context, email: String, code: String) = take(c, call(c, "login", JSONObject().put("email", email).put("code", code)))
    fun logout(c: Context) = take(c, call(c, "logout"))
    fun logoutOther(c: Context, id: String) = take(c, call(c, "logout/other", JSONObject().put("id", id)))
    fun redeem(c: Context, code: String) = take(c, call(c, "redeem", JSONObject().put("code", code)))
    fun buy(c: Context, plan: String) = call(c, "buy", JSONObject().put("plan", plan))
    fun order(c: Context, id: String, told: Boolean = false) = call(c, "order", JSONObject().put("id", id).put("told", told))
    fun messages(c: Context, after: Int, read: Boolean) = call(c, "messages", JSONObject().put("after", after).put("read", read))
    fun say(c: Context, text: String, info: String?) = call(c, "send", JSONObject().put("text", text).apply { if (info != null) put("info", info) })
    fun photo(c: Context, jpg: ByteArray) = call(c, "tin/anh", raw = jpg, wait = 45000)
    /** Ảnh trong cuộc trò chuyện, null nếu không còn. */
    fun image(c: Context, id: String): ByteArray? = reach(c, "/api/tin/anh/$id", auth(c), null, "", 30000).let { (code, b) -> if (code == 200) b else null }

    /** Quên hết như vừa cài lại app (chỉ dùng khi chạy thử). */
    internal fun forget(c: Context) { sp(c).edit().clear().commit(); cur = null }

    /** Đường dẫn đầy đủ của tệp trên máy chủ. */
    fun link(c: Context, path: String) = if (path.startsWith("http")) path else BASES[sp(c).getInt("base", 0).coerceIn(0, BASES.size - 1)] + path
}
