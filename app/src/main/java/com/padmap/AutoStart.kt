package com.padmap

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import kotlin.concurrent.thread

/** Bật Đá AI / tự bấm cho trò đang chọn. Dùng ở trang trò chơi và menu nút nổi trong game. */
object AutoStart {
    fun start(ctx: Context, manual: Boolean, launch: Boolean, done: (Boolean, String) -> Unit) {
        val s = Bridge.svc ?: run { done(false, "Kích hoạt PadMap ở màn chính trước"); return }
        val arr = AutoRules.load(ctx)
        if ((0 until arr.length()).none { arr.getJSONObject(it).optBoolean("on", true) }) {
            done(false, "Chưa có bước tự bấm nào đang bật (xem Tùy chỉnh nâng cao)"); return
        }
        if (!Settings.canDrawOverlays(ctx)) { done(false, "Cần quyền hiển thị trên ứng dụng khác"); return }
        val pkg = if (manual) null else GameApps.pkgOf(ctx, ConfigStore.activeId(ctx))?.takeIf { GameApps.installed(ctx, it) }
        val limit = ConfigStore.load(ctx).optInt("autoLimit", 0)
        val json = org.json.JSONObject().put("matches", limit).put("rules", arr).put("pkg", pkg ?: "").put("manual", manual).put("freeAi", Cloud.state(ctx)?.freeAi ?: Free.AI_WEEK)
            .put("dim", ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE).getBoolean("aiDim", false))
            .put("net", ConfigStore.isEfootball(ctx) && ctx.getSharedPreferences("padmap", Context.MODE_PRIVATE).getBoolean("aiNet", true))
        if (manual) Toast.makeText(ctx, "Vào bản game muốn đá, rồi bấm nút AI → Tiếp tục", Toast.LENGTH_LONG).show()
        else if (pkg == null) Toast.makeText(ctx, "Chưa chọn app game: PadMap sẽ không tự tạm dừng khi bạn rời game", Toast.LENGTH_LONG).show()
        val ui = Handler(Looper.getMainLooper())
        thread {
            val no = Gate.quiet(ctx)
            val r = no ?: try { s.auto("start " + Cloud.stamp(ctx, json)) } catch (e: Throwable) { "Lỗi: $e" }
            ui.post {
                val ok = r.startsWith("Đang")
                if (ok) {
                    ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_AUTO_BUBBLE))
                    if (launch) pkg?.let { GameApps.launch(ctx, it) }
                }
                done(ok, r)
            }
        }
    }
}
