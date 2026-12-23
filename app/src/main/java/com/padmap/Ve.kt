package com.padmap

import android.util.Base64
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * "Vé": giấy phép ngắn hạn do máy chủ ký. App và phần chạy nền đều tự kiểm tra bằng khóa công khai có sẵn trong app,
 * nên mất mạng vài ngày vẫn chơi được mà không ai tự làm giả được vé.
 */
class Ve private constructor(val tag: String, val plan: String, val exp: Long) {
    companion object {
        /** Hết dùng thử giữa trận thì vẫn cho đá nốt: phần chạy nền chỉ từ chối sau chừng này giây. */
        const val SLACK = 3 * 3600L
        /** Câu phần chạy nền trả về khi không có vé dùng được. */
        const val DENIED = "HET: chưa có quyền dùng"

        fun sha(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
        /** Dấu của một máy ghi trong vé, tính từ mã máy đã băm. */
        fun tagOf(aid: String) = sha("ve:$aid").take(16)

        /** Đọc vé, null nếu trống, hỏng hoặc chữ ký sai. Không xét hạn. */
        fun read(s: String?): Ve? = try {
            val i = s!!.lastIndexOf('.'); val f = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            val body = s.substring(0, i); val sig = Base64.decode(s.substring(i + 1), f)
            val v = Signature.getInstance("SHA256withECDSA")
            v.initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(BuildConfig.KHOA_VE, Base64.DEFAULT))))
            v.update(body.toByteArray())
            if (sig.size != 64 || !v.verify(der(sig))) null
            else JSONObject(String(Base64.decode(body, f))).let { Ve(it.getString("h"), it.getString("g"), it.getLong("e")) }
        } catch (_: Throwable) { null }

        /** Chữ ký dạng r, s nối liền (WebCrypto) sang dạng DER mà Java đọc. */
        private fun der(x: ByteArray): ByteArray {
            fun num(b: ByteArray): ByteArray { val n = BigInteger(1, b).toByteArray(); return byteArrayOf(2, n.size.toByte()) + n }
            val r = num(x.copyOfRange(0, 32)) + num(x.copyOfRange(32, 64))
            return byteArrayOf(0x30, r.size.toByte()) + r
        }
    }
}
