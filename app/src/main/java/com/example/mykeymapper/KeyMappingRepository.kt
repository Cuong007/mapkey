package com.example.mykeymapper

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class KeyMapItem(
    val keyCode: Int,
    val label: String,
    var x: Int = 300,
    var y: Int = 500,
    var sizeDp: Int = 72,
    var opacity: Float = 0.85f
)

object KeyMappingRepository {
    private const val PREF_NAME = "key_mapper_prefs"
    private const val KEY_LIST = "mapped_keys"
    private const val KEY_LOCKED = "is_locked"
    private const val KEY_HIDDEN = "is_hidden"

    fun isLocked(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_LOCKED, false)

    fun setLocked(context: Context, locked: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_LOCKED, locked).apply()
    }

    fun isHidden(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_HIDDEN, false)

    fun setHidden(context: Context, hidden: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HIDDEN, hidden).apply()
    }

    fun getMappings(context: Context): MutableList<KeyMapItem> {
        val jsonStr = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIST, "[]") ?: "[]"
        return try {
            val array = JSONArray(jsonStr)
            MutableList(array.length()) { index ->
                val obj = array.getJSONObject(index)
                KeyMapItem(
                    keyCode = obj.getInt("keyCode"),
                    label = obj.getString("label"),
                    x = obj.optInt("x", 300),
                    y = obj.optInt("y", 500),
                    sizeDp = obj.optInt("sizeDp", 72).coerceIn(40, 120),
                    opacity = obj.optDouble("opacity", 0.85).toFloat().coerceIn(0.1f, 1f)
                )
            }
        } catch (_: JSONException) {
            mutableListOf()
        }
    }

    fun saveMappings(context: Context, list: List<KeyMapItem>) {
        val array = JSONArray()
        list.forEach { item ->
            array.put(JSONObject().apply {
                put("keyCode", item.keyCode)
                put("label", item.label)
                put("x", item.x)
                put("y", item.y)
                put("sizeDp", item.sizeDp)
                put("opacity", item.opacity.toDouble())
            })
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LIST, array.toString()).apply()
    }

    fun addOrUpdateKey(context: Context, newItem: KeyMapItem) {
        val list = getMappings(context)
        val index = list.indexOfFirst { it.keyCode == newItem.keyCode }
        if (index >= 0) list[index] = newItem else list.add(newItem)
        saveMappings(context, list)
    }

    fun removeKey(context: Context, keyCode: Int) {
        val list = getMappings(context)
        list.removeAll { it.keyCode == keyCode }
        saveMappings(context, list)
    }

    fun updateAppearance(context: Context, keyCode: Int, sizeDp: Int, opacity: Float) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let {
            it.sizeDp = sizeDp.coerceIn(40, 120)
            it.opacity = opacity.coerceIn(0.1f, 1f)
            saveMappings(context, list)
        }
    }

    fun updatePosition(context: Context, keyCode: Int, x: Int, y: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let {
            it.x = x
            it.y = y
            saveMappings(context, list)
        }
    }
}
