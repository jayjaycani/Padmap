package com.padmap

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Thiếu gì thì mở đúng chỗ để bật, bật xong tự quay về làm nốt việc đang dở. Không báo suông rồi bỏ người dùng ở đó.
 */
object Need {
    private val ui = Handler(Looper.getMainLooper())
    private fun label(a: Activity) = a.applicationInfo.loadLabel(a.packageManager).toString()

    /** Quyền hiển thị trên ứng dụng khác. [skip]: chỗ nào không có quyền vẫn làm được thì cho bỏ qua. */
    fun overlay(a: Activity, skip: (() -> Unit)? = null, go: () -> Unit) {
        if (Settings.canDrawOverlays(a)) { go(); return }
        val n = label(a)
        val d = Dlg(a).setTitle("Cho $n hiện trên game")
            .setMessage("Nút nổi và các chấm đặt nút nằm đè lên màn hình game nên Android cần bạn cho phép một lần.\n\n1. Bấm Mở cài đặt\n2. Tìm $n trong danh sách, gạt bật\n\nBật xong tự quay lại đây.")
            .setPositiveButton("Mở cài đặt") { _, _ -> openOverlay(a, skip, go) }
        if (skip != null) d.setNegativeButton("Để sau") { _, _ -> skip() } else d.setNegativeButton("Hủy", null)
        d.show()
    }

    private fun openOverlay(a: Activity, skip: (() -> Unit)?, go: () -> Unit) {
        val left = away(a, { Settings.canDrawOverlays(a) }, { stuck(a, skip, go) }, go)
        try { a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${a.packageName}"))) }
        catch (_: Throwable) { try { a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) } catch (_: Throwable) { details(a) } }
        // Vừa gạt bật là đóng trang cài đặt, về PadMap luôn (CLEAR_TOP: bấm quay lại không rơi về trang cài đặt nữa)
        var n = 0
        fun look() {
            if (!left() || a.isDestroyed || n++ > 400) return
            if (Settings.canDrawOverlays(a)) try { a.startActivity(Intent(a, a.javaClass).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } catch (_: Throwable) {}
            else ui.postDelayed({ look() }, 500)
        }
        ui.postDelayed({ look() }, 1000)
    }

    /** Quay về mà vẫn chưa bật: hay gặp nhất là Android khóa mờ công tắc của app cài từ tệp APK. */
    private fun stuck(a: Activity, skip: (() -> Unit)?, go: () -> Unit) {
        Dlg(a).setTitle("Vẫn chưa bật được")
            .setMessage("Công tắc bị mờ không gạt được thì bấm Gỡ khóa mờ, rồi bấm nút ba chấm góc trên bên phải › Cho phép cài đặt bị hạn chế. Quay lại đây bấm Mở cài đặt lần nữa.")
            .setPositiveButton("Mở cài đặt") { _, _ -> openOverlay(a, skip, go) }
            .setNeutralButton("Gỡ khóa mờ") { _, _ -> away(a, { Settings.canDrawOverlays(a) }, { overlay(a, skip, go) }, go); details(a) }
            .setNegativeButton(if (skip != null) "Để sau" else "Hủy") { _, _ -> skip?.invoke() }
            .show()
    }

    private fun details(a: Activity) { try { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))) } catch (_: Throwable) { a.startActivity(Intent(Settings.ACTION_SETTINGS)) } }

    /** Phần chạy nền: từng ghép nối rồi thì tự kích hoạt, chưa thì mở màn Kích hoạt. Xong là làm tiếp. */
    fun active(a: Activity, go: () -> Unit) {
        if (Bridge.svc != null) { go(); return }
        Toast.makeText(a, "Đang kích hoạt…", Toast.LENGTH_SHORT).show()
        thread {
            val r = Starter.ensure(a.applicationContext)
            ui.post {
                if (a.isDestroyed || a.isFinishing) return@post
                if (r == null) go() else { away(a, { Bridge.svc != null }, {}, go); a.startActivity(Intent(a, SetupActivity::class.java)) }
            }
        }
    }

    /** Đợi người dùng đi sang màn khác rồi quay về [a]. Trả về hàm cho biết còn đang đợi không. */
    private fun away(a: Activity, ok: () -> Boolean, no: () -> Unit, go: () -> Unit): () -> Boolean {
        var wait = true
        a.application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun end() { wait = false; a.application.unregisterActivityLifecycleCallbacks(this) }
            override fun onActivityResumed(x: Activity) {
                if (x !== a || !wait) return
                end(); ui.postDelayed({ if (!a.isDestroyed && !a.isFinishing) { if (ok()) go() else no() } }, 400) // có máy ghi nhận quyền chậm một nhịp
            }
            override fun onActivityDestroyed(x: Activity) { if (x === a) end() }
            override fun onActivityCreated(x: Activity, b: Bundle?) {}
            override fun onActivityStarted(x: Activity) {}
            override fun onActivityPaused(x: Activity) {}
            override fun onActivityStopped(x: Activity) {}
            override fun onActivitySaveInstanceState(x: Activity, b: Bundle) {}
        })
        return { wait }
    }
}
