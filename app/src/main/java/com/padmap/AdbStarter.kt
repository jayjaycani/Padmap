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
        fun paired(ctx: Context) = ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE).getBoolean("adbPaired", false)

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
            val m = get(ctx)
            if (!m.isConnected && !m.autoConnect(ctx, 6000)) throw IllegalStateException("not connected")
            setPaired(ctx)
            try {
                val ai = ctx.applicationInfo
                val apk = ai.sourceDir
                val run = "app_process /system/bin --nice-name=padmap_server com.padmap.Server " +
                    "${SocketMapper.token(ctx)} ${ai.nativeLibraryDir}"
                val io = ">$LOG 2>&1 </dev/null"
                // Thử lần lượt vài cách tách tiến trình khỏi phiên ADB
                val ways = listOf(
                    "setsid" to "setsid nohup $run $io &",
                    "subshell" to "(trap '' HUP; nohup $run $io &) ; sleep 1",
                    "plain" to "nohup $run $io &",
                )
                val trace = StringBuilder()
                for ((name, how) in ways) {
                    val cmd = "pkill -x padmap_server; sleep 0.3; export CLASSPATH=$apk; $how echo started"
                    val st = m.openStream("shell:$cmd")
                    try {
                        val out = readFor(st, 3000, "started")
                        trace.append("[$name] ").append(out.replace("started", "").trim()).append('\n')
                        // Giữ phiên ADB mở cho tới khi server trả lời
                        repeat(20) {
                            Thread.sleep(200)
                            SocketMapper.connect(ctx)?.let { return it }
                        }
                    } finally {
                        try { st.close() } catch (_: Throwable) {}
                    }
                    // Đóng phiên rồi mà server vẫn sống thì cũng tính là được
                    Thread.sleep(300)
                    SocketMapper.connect(ctx)?.let { return it }
                }
                // Không cách nào lên: chạy thử ở chế độ kiểm tra để xem lỗi thật
                val diag = try {
                    val d = m.openStream("shell:echo '--- id:'; id; echo '--- log:'; cat $LOG 2>&1 | tail -n 15; " +
                        "echo '--- test:'; CLASSPATH=$apk app_process /system/bin com.padmap.Server check ${ai.nativeLibraryDir} 2>&1 | tail -n 15; " +
                        "echo '--- logcat:'; logcat -d -t 400 2>&1 | grep -iE 'padmap|app_process|AndroidRuntime' | tail -n 12")
                    try { readFor(d, 8000, null) } finally { try { d.close() } catch (_: Throwable) {} }
                } catch (e: Throwable) { "không đọc được log: $e" }
                throw LaunchFailed((trace.toString() + diag).trim())
            } finally {
                try { m.disconnect() } catch (_: Throwable) {}
            }
        }

        private fun readFor(st: io.github.muntashirakon.adb.AdbStream, ms: Long, until: String?): String {
            val inp = st.openInputStream()
            val buf = ByteArray(1024)
            val sb = StringBuilder()
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                val n = try { inp.read(buf) } catch (_: Throwable) { -1 }
                if (n <= 0) break
                sb.append(String(buf, 0, n))
                if (until != null && sb.contains(until)) break
            }
            return sb.toString()
        }
    }
}

class LaunchFailed(val diag: String) : Exception(diag)

/** Kích hoạt: nối vào server nếu đang chạy, không thì tự khởi động qua ADB. Gọi ngoài luồng giao diện. */
object Starter {
    const val NEED_PAIR = "need_pair"
    const val NEED_WIRELESS = "need_wireless"

    /** Trả null nếu xong, hoặc NEED_PAIR / NEED_WIRELESS / thông báo lỗi. */
    @Synchronized
    fun ensure(ctx: Context): String? {
        (Bridge.svc as? SocketMapper)?.let { if (it.alive) return null }
        if (Bridge.svc != null && Bridge.svc !is SocketMapper) return null // đang dùng Shizuku
        SocketMapper.connect(ctx)?.let { Bridge.svc = it; return null }
        if (Build.VERSION.SDK_INT < 30) return "Android 10 trở xuống không có Gỡ lỗi không dây. Dùng Shizuku ở mục Công cụ."
        return try {
            Bridge.svc = AdbStarter.launch(ctx); null
        } catch (e: LaunchFailed) {
            "PadMap chưa khởi động được. Chụp màn hình này gửi lại nhé:\n" + e.diag
        } catch (e: io.github.muntashirakon.adb.AdbPairingRequiredException) {
            NEED_PAIR
        } catch (e: Throwable) {
            if (AdbStarter.paired(ctx)) NEED_WIRELESS else NEED_PAIR
        }
    }
}
