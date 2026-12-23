package com.padmap

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
 * Kết nối ADB của chính máy (Gỡ lỗi không dây) để tự khởi động [Server] với quyền shell.
 * Đây là việc Shizuku vẫn làm; giờ PadMap tự làm nên không cần cài thêm app.
 */
class AdbStarter private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
        api = Build.VERSION.SDK_INT
        val kf = File(ctx.filesDir, "adb.key")
        val cf = File(ctx.filesDir, "adb.crt")
        if (kf.exists() && cf.exists()) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(kf.readBytes()))
            cert = cf.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        } else {
            val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
            val kp = kpg.generateKeyPair()
            val name = X500Name("CN=PadMap")
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 86_400_000L),
                Date(now + 3650L * 86_400_000L), name, kp.public)
                .build(JcaContentSignerBuilder("SHA256withRSA").build(kp.private))
            key = kp.private
            cert = JcaX509CertificateConverter().getCertificate(holder)
            kf.writeBytes(key.encoded); cf.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "PadMap"

    companion object {
        @Volatile private var inst: AdbStarter? = null
        fun get(ctx: Context): AdbStarter = inst ?: synchronized(this) {
            inst ?: AdbStarter(ctx.applicationContext).also { inst = it }
        }

        /** Đã từng ghép nối thành công trên máy này chưa. */
        fun paired(ctx: Context) = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE).getBoolean("adbPaired", false) &&
            File(ctx.filesDir, "adb.key").exists() // cài đặt khôi phục từ máy cũ thì chưa có khóa của máy này

        fun setPaired(ctx: Context) =
            ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE).edit().putBoolean("adbPaired", true).apply()

        /** Ghép nối bằng mã 6 số hiện trong mục Gỡ lỗi không dây. */
        fun pair(ctx: Context, host: String, port: Int, code: String): Boolean {
            val ok = try { get(ctx).pair(host, port, code.trim()) }
                catch (e: Throwable) { if (host == "127.0.0.1") throw e else get(ctx).pair("127.0.0.1", port, code.trim()) }
            if (ok) setPaired(ctx)
            return ok
        }

        private const val LOG = "/data/local/tmp/padmap.log"

        /**
         * Kết nối ADB rồi chạy server. Trả về SocketMapper nếu chạy được, hoặc ném lỗi kèm thông tin chẩn đoán.
         * Ném lỗi khác nếu chưa bật Gỡ lỗi không dây / chưa ghép nối.
         */
        fun launch(ctx: Context): SocketMapper {
            val t0 = android.os.SystemClock.uptimeMillis()
            fun mark(s: String) = android.util.Log.i("padmap", "kích hoạt +${android.os.SystemClock.uptimeMillis() - t0} ms: $s")
            var m = get(ctx); mark("có khóa")
            var ok = false
            if (!m.isConnected && !m.autoConnect(ctx, 6000)) throw IllegalStateException("not connected")
            mark("đã nối adb")
            setPaired(ctx)
            try {
                val ai = ctx.applicationInfo
                val apk = ai.sourceDir
                val run = "app_process /system/bin --nice-name=padmap_server com.padmap.Server " +
                    "${SocketMapper.token(ctx)} ${ai.nativeLibraryDir}"
                val io = ">$LOG 2>&1 </dev/null"
                // Thử lần lượt vài cách tách tiến trình khỏi phiên ADB
                val ways = listOf(
                    "setsid" to "setsid nohup $run $io & ",
                    "subshell" to "(trap '' HUP; nohup $run $io &) ; ",
                    "plain" to "nohup $run $io & ",
                )
                val pkg = ctx.packageName
                // Cấp sẵn quyền để lần sau tự bật Gỡ lỗi không dây, và miễn tối ưu pin
                val grants = "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1; " +
                    "dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1; " +
                    "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; "
                // Tắt phần chạy nền cũ (cài lại app hoặc xóa dữ liệu thì nó giữ mã cũ và chiếm cổng), chờ nó tắt hẳn rồi mới chạy cái mới.
                // Tên tiến trình trong máy là "main" nên phải tìm theo dòng lệnh; ^ để không tự giết phiên shell này.
                // Không dùng "pkill -9 -f": toybox hiểu -9 là chữ cần tìm và giết luôn phiên shell đang chạy lệnh
                val old = "pgrep -f '^padmap_server'"
                val kill = "pkill -x padmap_server; pkill -f '^padmap_server'; " +
                    "for i in 1 2 3 4 5 6 7 8 9 10; do [ -z \"\$($old)\" ] && break; sleep 0.1; done; " +
                    "for p in \$($old); do kill -9 \$p; done; "
                val trace = StringBuilder()
                for ((name, how) in ways) {
                    val sh = Shell(m, "$grants${kill}export CLASSPATH=$apk; ${how}echo started; sleep 6; tail -n 5 $LOG")
                    // Giữ phiên ADB mở cho tới khi phần nền trả lời. Máy chậm có khi mất vài giây
                    val end = now() + 9000
                    while (now() < end) {
                        Thread.sleep(200)
                        SocketMapper.connect(ctx)?.let { mark("[$name] nối được phần nền"); sh.close(); ok = true; return it }
                        if (sh.done && !sh.out.contains("started")) break // phiên đã đóng mà lệnh chưa chạy tới nơi: khỏi chờ
                    }
                    mark("[$name] chờ mãi chưa nối được: ${sh.out}")
                    trace.append("[$name] ").append(sh.out.toString().replace("started", "").trim()).append('\n')
                    sh.close()
                    // Đóng phiên rồi mà server vẫn sống thì cũng tính là được
                    Thread.sleep(300)
                    SocketMapper.connect(ctx)?.let { ok = true; return it }
                    // Lệnh còn chưa kịp chạy: phiên ADB này bị kẹt, bỏ nó và nối phiên mới
                    if (!sh.out.contains("started")) {
                        val stuck = m; kotlin.concurrent.thread(isDaemon = true) { try { stuck.disconnect() } catch (_: Throwable) {} }
                        inst = null; m = get(ctx)
                        if (!m.autoConnect(ctx, 6000)) throw IllegalStateException("not connected")
                        mark("đã nối lại adb")
                    }
                }
                // Không cách nào lên: chạy thử ở chế độ kiểm tra để xem lỗi thật
                val d = Shell(m, "echo '--- id:'; id; echo '--- log:'; cat $LOG 2>&1 | tail -n 15; " +
                    "echo '--- test:'; CLASSPATH=$apk app_process /system/bin com.padmap.Server check ${ai.nativeLibraryDir} 2>&1 | tail -n 15; " +
                    "echo '--- logcat:'; logcat -d -t 400 2>&1 | grep -iE 'padmap|app_process|AndroidRuntime' | tail -n 12")
                val diag = d.waitFor(9000); d.close()
                throw LaunchFailed((trace.toString() + diag).trim())
            } finally {
                val last = m
                // Đóng phiên ở luồng riêng (có khi nó cũng đứng im), chờ chút cho lần kích hoạt sau khỏi vướng
                kotlin.concurrent.thread(isDaemon = true) { try { last.disconnect() } catch (_: Throwable) {} }.join(1500)
                if (!ok) inst = null // hỏng thì lần sau làm lại từ đầu, không dùng lại phiên kẹt
            }
        }

        private fun now() = android.os.SystemClock.uptimeMillis()

        /**
         * Chạy một lệnh shell qua ADB ở luồng riêng. Thư viện ADB có lúc đứng im mãi khi mở, đọc hoặc đóng phiên,
         * nên không bao giờ được để nó giữ chân việc kích hoạt.
         */
        private class Shell(m: AdbStarter, cmd: String) {
            val out = StringBuffer()
            @Volatile var done = false; private set
            @Volatile private var st: io.github.muntashirakon.adb.AdbStream? = null

            init {
                kotlin.concurrent.thread(isDaemon = true, name = "padmap-adb") {
                    try {
                        val s = m.openStream("shell:$cmd"); st = s
                        val inp = s.openInputStream(); val buf = ByteArray(1024)
                        while (true) { val n = inp.read(buf); if (n <= 0) break; out.append(String(buf, 0, n)) }
                    } catch (e: Throwable) { out.append("\n[").append(e.message ?: e.toString()).append(']') }
                    done = true
                }
            }

            fun waitFor(ms: Long): String { val end = now() + ms; while (!done && now() < end) Thread.sleep(50); return out.toString() }
            fun close() { kotlin.concurrent.thread(isDaemon = true) { try { st?.close() } catch (_: Throwable) {} } }
        }
    }
}

class LaunchFailed(val diag: String) : Exception(diag)

/** Kích hoạt: nối vào server nếu đang chạy, không thì tự khởi động qua ADB. Gọi ngoài luồng giao diện. */
object Starter {
    const val NEED_PAIR = "need_pair"
    const val NEED_WIRELESS = "need_wireless"
    const val FAILED = "failed"

    /** Chi tiết kỹ thuật của lỗi gần nhất (ẩn sau nút "Chi tiết lỗi"). */
    @Volatile var lastDiag: String? = null

    private const val ADB_WIFI = "adb_wifi_enabled"

    /** Đã có quyền tự bật/tắt Gỡ lỗi không dây (cấp ở lần kích hoạt đầu). */
    fun canToggleWireless(ctx: Context) =
        ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun wirelessOn(ctx: Context) = android.provider.Settings.Global.getInt(ctx.contentResolver, ADB_WIFI, 0) == 1

    private fun setWireless(ctx: Context, on: Boolean) = try {
        android.provider.Settings.Global.putInt(ctx.contentResolver, ADB_WIFI, if (on) 1 else 0)
    } catch (_: Throwable) { false }

    fun onWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE)

    /** Trả null nếu xong, hoặc NEED_PAIR / NEED_WIRELESS / FAILED (xem lastDiag) / thông báo. */
    @Synchronized
    fun ensure(ctx: Context): String? = ensure0(ctx).also { android.util.Log.i("padmap", "ensure: ${it ?: "ok"}, svc=${Bridge.svc?.javaClass?.simpleName}") }

    private fun ensure0(ctx: Context): String? {
        (Bridge.svc as? SocketMapper)?.let { if (it.alive) return null }
        if (Bridge.svc != null && Bridge.svc !is SocketMapper) return null // đang dùng Shizuku
        SocketMapper.connect(ctx)?.let { Bridge.attach(it); return null }
        if (Build.VERSION.SDK_INT < 30) return "Android 10 trở xuống không có Gỡ lỗi không dây. Dùng Shizuku ở mục Công cụ."
        lastDiag = null
        val log = StringBuilder()
        val can = canToggleWireless(ctx)
        // Có quyền mà Gỡ lỗi không dây đang tắt: bật luôn, khỏi mất 6 giây thử vô ích
        val first = if (can && !wirelessOn(ctx) && AdbStarter.paired(ctx)) NEED_WIRELESS.also { log.append("adb_wifi=0\n") }
            else tryLaunch(ctx).also { log.append("thử 1: ${it ?: "ok"}\n") }
        if (first != NEED_WIRELESS || !can) return first.also { if (it != null && lastDiag == null) lastDiag = log.toString() }
        if (!onWifi(ctx)) { lastDiag = log.append("không có Wi‑Fi").toString(); return "Cần bắt Wi‑Fi (bất kỳ, không cần có mạng) để kích hoạt PadMap." }
        // Sau khởi động lại, công tắc có thể vẫn "bật" mà thật ra không chạy: tắt rồi bật lại
        if (wirelessOn(ctx)) {
            log.append("adb_wifi=1 nhưng không nối được -> tắt/bật lại\n")
            setWireless(ctx, false); Thread.sleep(1200)
        }
        val okSet = setWireless(ctx, true)
        Thread.sleep(300)
        log.append("bật: ${if (okSet) "ok" else "lỗi"}, đọc lại adb_wifi=${if (wirelessOn(ctx)) 1 else 0}\n")
        var r: String? = NEED_WIRELESS
        for (i in 0 until 8) {
            Thread.sleep(1200)
            r = tryLaunch(ctx)
            log.append("thử ${i + 2}: ${r ?: "ok"}\n")
            if (r != NEED_WIRELESS) break
            // Hệ thống tự tắt lại (mạng chưa được phép): bật lại lần nữa
            if (!wirelessOn(ctx)) { setWireless(ctx, true); log.append("bị tắt lại -> bật lại\n") }
        }
        if (r == null && !prefs(ctx).getBoolean("keepWireless", false)) {
            setWireless(ctx, false)
            Thread.sleep(1500)
            // Có máy tắt Gỡ lỗi không dây là tắt luôn PadMap: khi đó bật lại và nhớ để lần sau không tắt nữa
            val alive = SocketMapper.connect(ctx)
            if (alive == null) {
                prefs(ctx).edit().putBoolean("keepWireless", true).apply()
                setWireless(ctx, true)
                for (i in 0 until 6) { Thread.sleep(1500); r = tryLaunch(ctx); if (r != NEED_WIRELESS) break }
            } else { Bridge.svc = alive }
        }
        if (r != null && lastDiag == null) lastDiag = log.toString()
        return r
    }

    private fun tryLaunch(ctx: Context): String? = try {
        Bridge.svc = AdbStarter.launch(ctx); lastDiag = null; null
    } catch (e: LaunchFailed) {
        lastDiag = e.diag; FAILED
    } catch (e: io.github.muntashirakon.adb.AdbPairingRequiredException) {
        NEED_PAIR
    } catch (e: Throwable) {
        if (AdbStarter.paired(ctx)) NEED_WIRELESS else NEED_PAIR
    }
}
