package com.padmap

import android.content.Context
import org.json.JSONArray

/** Quy tắc tự đá của trò đang chọn (lưu trong bộ phím, key "autoRules"). */
object AutoRules {
    private val presetIds = setOf("tick", "cont", "enter", "next", "tomatch", "back", "xclose", "tapclose", "ok", "replay", "skip", "contw", "title", "match", "events", "vsai", "retry")

    fun load(c: Context): JSONArray {
        val cfg = ConfigStore.load(c)
        val saved = cfg.optJSONArray("autoRules")
        if (!ConfigStore.isEfootball(c)) return saved ?: JSONArray()
        if (saved != null && cfg.optInt("autoPresetVer") >= AutoPresets.VERSION) return saved
        // Lần đầu hoặc có bộ có sẵn mới: thay các quy tắc có sẵn, giữ quy tắc người dùng tự thêm
        val out = JSONArray(AutoPresets.EFOOTBALL)
        if (saved != null) for (i in 0 until saved.length()) {
            val r = saved.getJSONObject(i)
            if (!r.optBoolean("preset") && r.optString("id") !in presetIds) out.put(r)
        }
        cfg.put("autoRules", out).put("autoPresetVer", AutoPresets.VERSION)
        ConfigStore.save(c, cfg)
        return out
    }

    fun save(c: Context, arr: JSONArray) {
        val cfg = ConfigStore.load(c); cfg.put("autoRules", arr); ConfigStore.save(c, cfg)
    }

    fun reset(c: Context) = save(c, JSONArray(AutoPresets.EFOOTBALL))
}
