package com.mapkey.mapper

import android.content.Context

data class KeyMapping(
    val key: String,
    val xPercent: Float,
    val yPercent: Float,
    val action: String = "TAP"
)

object MappingStore {
    private const val PREFS = "mapkey_mappings"
    private const val PREFIX = "key_"

    fun all(context: Context): List<KeyMapping> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.mapNotNull { (name, value) ->
            if (!name.startsWith(PREFIX) || value !is String) return@mapNotNull null
            val parts = value.split("|")
            if (parts.size != 3) return@mapNotNull null
            val x = parts[0].toFloatOrNull() ?: return@mapNotNull null
            val y = parts[1].toFloatOrNull() ?: return@mapNotNull null
            KeyMapping(name.removePrefix(PREFIX), x.coerceIn(0f, 100f), y.coerceIn(0f, 100f), parts[2])
        }.sortedBy { it.key }
    }

    fun save(context: Context, mapping: KeyMapping) {
        val key = mapping.key.trim().uppercase()
        require(key.length == 1) { "Chỉ nhập một ký tự phím, ví dụ W hoặc SPACE không được hỗ trợ ở bản đầu." }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(PREFIX + key, "${mapping.xPercent}|${mapping.yPercent}|${mapping.action}")
            .apply()
    }

    fun remove(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(PREFIX + key.uppercase()).apply()
    }
}
