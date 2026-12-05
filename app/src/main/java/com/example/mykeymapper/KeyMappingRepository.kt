package com.example.mykeymapper

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class MacroStep(
    val x: Int,
    val y: Int,
    val delayMs: Long = 0L
)

data class KeyMapItem(
    val keyCode: Int,
    val label: String,
    var x: Int = 300,
    var y: Int = 500,
    var sizeDp: Int = 48,
    var opacity: Float = 0.85f,
    var backgroundColor: Int = Color.RED,
    var textColor: Int = Color.WHITE,
    var activeColor: Int = Color.GREEN,
    var macroSteps: MutableList<MacroStep> = mutableListOf()
)

object KeyMappingRepository {
    private const val PREF_NAME = "key_mapper_prefs"
    private const val KEY_LIST = "mapped_keys"
    private const val KEY_LOCKED = "is_locked"
    private const val KEY_HIDDEN = "is_hidden"

    fun isLocked(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_LOCKED, false)

    fun setLocked(context: Context, locked: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_LOCKED, locked).apply()
    }

    fun isHidden(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_HIDDEN, false)

    fun setHidden(context: Context, hidden: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_HIDDEN, hidden).apply()
    }

    fun getMappings(context: Context): MutableList<KeyMapItem> {
        val jsonStr = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_LIST, "[]") ?: "[]"
        return try {
            val array = JSONArray(jsonStr)
            MutableList(array.length()) { index ->
                val obj = array.getJSONObject(index)
                val stepsJson = obj.optJSONArray("macroSteps") ?: JSONArray()
                val steps = MutableList(stepsJson.length()) { stepIndex ->
                    val step = stepsJson.getJSONObject(stepIndex)
                    MacroStep(step.optInt("x", 300), step.optInt("y", 500), step.optLong("delayMs", 0L).coerceAtLeast(0L))
                }
                KeyMapItem(
                    keyCode = obj.getInt("keyCode"),
                    label = obj.getString("label"),
                    x = obj.optInt("x", 300),
                    y = obj.optInt("y", 500),
                    sizeDp = obj.optInt("sizeDp", 48).coerceIn(1, 70),
                    opacity = obj.optDouble("opacity", 0.85).toFloat().coerceIn(0.1f, 1f),
                    backgroundColor = obj.optInt("backgroundColor", Color.RED),
                    textColor = obj.optInt("textColor", Color.WHITE),
                    activeColor = obj.optInt("activeColor", Color.GREEN),
                    macroSteps = steps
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
                put("keyCode", item.keyCode); put("label", item.label)
                put("x", item.x); put("y", item.y); put("sizeDp", item.sizeDp)
                put("opacity", item.opacity.toDouble())
                put("backgroundColor", item.backgroundColor); put("textColor", item.textColor)
                put("activeColor", item.activeColor)
                put("macroSteps", JSONArray().apply {
                    item.macroSteps.forEach { step ->
                        put(JSONObject().apply {
                            put("x", step.x); put("y", step.y); put("delayMs", step.delayMs)
                        })
                    }
                })
            })
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putString(KEY_LIST, array.toString()).apply()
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

    fun updateMacro(context: Context, keyCode: Int, steps: List<MacroStep>) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let {
            it.macroSteps = steps.take(20).map {
                MacroStep(it.x.coerceAtLeast(0), it.y.coerceAtLeast(0), it.delayMs.coerceIn(0L, 60000L))
            }.toMutableList()
            saveMappings(context, list)
        }
    }

    fun updateMacroStepPosition(context: Context, keyCode: Int, stepIndex: Int, x: Int, y: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let { item ->
            if (stepIndex in item.macroSteps.indices) {
                val old = item.macroSteps[stepIndex]
                item.macroSteps[stepIndex] = old.copy(x = x.coerceAtLeast(0), y = y.coerceAtLeast(0))
                saveMappings(context, list)
            }
        }
    }

    fun updateAppearance(context: Context, keyCode: Int, sizeDp: Int, opacity: Float, backgroundColor: Int, textColor: Int, activeColor: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let {
            it.sizeDp = sizeDp.coerceIn(1, 70); it.opacity = opacity.coerceIn(0.1f, 1f)
            it.backgroundColor = backgroundColor; it.textColor = textColor; it.activeColor = activeColor
            saveMappings(context, list)
        }
    }

    fun updatePosition(context: Context, keyCode: Int, x: Int, y: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let { it.x = x; it.y = y; saveMappings(context, list) }
    }
}
