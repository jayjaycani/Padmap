package com.padmap

import org.json.JSONObject

/** Thao tác trên layout (dùng chung cho màn Bố trí nút): tạo, đổi tên, đổi hướng D-pad, sao chép, xóa. */
object LayoutOps {
    val dpadKeys = listOf("dup", "dleft", "dright", "ddown")
    fun arrow(k: String) = when (k) { "dup" -> "↑"; "ddown" -> "↓"; "dleft" -> "←"; "dright" -> "→"; else -> "" }
    fun dirName(k: String) = when (k) { "dup" -> "Lên"; "ddown" -> "Xuống"; "dleft" -> "Trái"; "dright" -> "Phải"; else -> "Không" }

    private fun acts(cfg: JSONObject) = ConfigStore.actions(cfg).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    fun byKey(cfg: JSONObject, key: String): JSONObject? = ConfigStore.layoutList(cfg).firstOrNull { it.optString("key") == key }

    /** Thao tác đang dùng nút [key] trong tổ hợp (không cho đặt làm nút chuyển layout). */
    fun keyUsedBy(cfg: JSONObject, key: String): JSONObject? =
        acts(cfg).firstOrNull { a -> ConfigStore.combos(a).any { c -> key in c.split("+") } }

    /** Tạo layout ở nút [key]. from: id layout để sao chép, "*" = dùng các nút đang có (chung), null = trống. */
    fun create(cfg: JSONObject, key: String, from: String?, name: String? = null): JSONObject {
        val lays = ConfigStore.layoutList(cfg)
        val id = "l" + System.currentTimeMillis().toString(36)
        val l = JSONObject().put("id", id).put("name", name ?: "Layout ${lays.size + 1}").put("key", key)
        ConfigStore.layouts(cfg).put(l)
        when {
            from == "*" -> for (a in acts(cfg)) if (a.optString("mode", "all") == "all" && a.optString("id") != "dash") a.put("mode", id)
            from != null -> ConfigStore.copyLayout(cfg, from, id)
        }
        ConfigStore.syncModes(cfg)
        return l
    }

    /** Đổi nút D-pad của layout. Nút đó đang thuộc layout khác thì hai layout đổi chỗ. Trả lỗi (nếu có). */
    fun setKey(cfg: JSONObject, l: JSONObject, key: String): String? {
        if (key.isNotEmpty()) keyUsedBy(cfg, key)?.let { return "${ConfigStore.prettyKey(key)} đang gán cho \"${it.optString("name")}\". Bỏ gán ở đó trước." }
        val old = l.optString("key")
        val other = if (key.isEmpty()) null else byKey(cfg, key)
        if (other != null && other !== l) other.put("key", old)
        l.put("key", key)
        ConfigStore.syncModes(cfg)
        return null
    }

    fun delete(cfg: JSONObject, id: String) {
        val ls = ConfigStore.layouts(cfg)
        for (i in ls.length() - 1 downTo 0) if (ls.getJSONObject(i).getString("id") == id) ls.remove(i)
        val all = ConfigStore.actions(cfg)
        for (i in all.length() - 1 downTo 0) if (all.getJSONObject(i).optString("mode") == id) all.remove(i)
        ConfigStore.syncModes(cfg)
    }
}
