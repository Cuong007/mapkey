package com.example.mykeymapper

import android.content.Context
import android.graphics.Color
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class MacroStep(val x: Int, val y: Int, val delayMs: Long = 0L, val actionType: String = "CLICK", val keyCode: Int = 0, val modifierMask: Int = 0, val keyLabel: String = "")
data class KeyMapItem(
    val keyCode: Int, val label: String, var x: Int = 300, var y: Int = 500,
    var sizeDp: Int = 48, var opacity: Float = 0.85f,
    var backgroundColor: Int = Color.RED, var textColor: Int = Color.WHITE,
    var activeColor: Int = Color.GREEN, var macroSteps: MutableList<MacroStep> = mutableListOf(),
    val triggerKeyCode: Int = keyCode, val modifierMask: Int = 0
)
data class ProfileInfo(val name: String, val keyCount: Int, val isActive: Boolean)

object KeyMappingRepository {
    private const val PREF_NAME = "key_mapper_prefs"
    private const val KEY_LIST = "mapped_keys"
    private const val KEY_LOCKED = "is_locked"
    private const val KEY_HIDDEN = "is_hidden"
    private const val KEY_PROFILES = "profiles_v1"
    private const val KEY_ACTIVE_PROFILE = "active_profile"
    private const val DEFAULT_PROFILE = "Mặc định"

    private fun prefs(context: Context) = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun isLocked(context: Context): Boolean = prefs(context).getBoolean(KEY_LOCKED, false)
    fun setLocked(context: Context, locked: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOCKED, locked).apply()
        syncActiveProfile(context)
    }
    fun isHidden(context: Context): Boolean = prefs(context).getBoolean(KEY_HIDDEN, false)
    fun setHidden(context: Context, hidden: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDDEN, hidden).apply()
        syncActiveProfile(context)
    }

    private fun mappingsToJson(list: List<KeyMapItem>): JSONArray = JSONArray().apply {
        list.forEach { item ->
            put(JSONObject().apply {
                put("keyCode", item.keyCode); put("label", item.label); put("triggerKeyCode", item.triggerKeyCode); put("modifierMask", item.modifierMask)
                put("x", item.x); put("y", item.y); put("sizeDp", item.sizeDp)
                put("opacity", item.opacity.toDouble())
                put("backgroundColor", item.backgroundColor); put("textColor", item.textColor)
                put("activeColor", item.activeColor)
                put("macroSteps", JSONArray().apply {
                    item.macroSteps.forEach { step ->
                        put(JSONObject().apply { put("x", step.x); put("y", step.y); put("delayMs", step.delayMs); put("actionType", step.actionType); put("keyCode", step.keyCode); put("modifierMask", step.modifierMask); put("keyLabel", step.keyLabel) })
                    }
                })
            })
        }
    }

    private fun jsonToMappings(array: JSONArray): MutableList<KeyMapItem> {
        require(array.length() <= 200) { "Profile có quá nhiều phím." }
        val result = mutableListOf<KeyMapItem>()
        val codes = mutableSetOf<Int>()
        for (index in 0 until array.length()) {
            val obj = array.getJSONObject(index)
            val code = obj.getInt("keyCode")
            require(codes.add(code)) { "Profile có phím bị trùng." }
            val stepsJson = obj.optJSONArray("macroSteps") ?: JSONArray()
            require(stepsJson.length() <= 20) { "Một phím vượt quá 20 bước." }
            val steps = MutableList(stepsJson.length()) { i ->
                val step = stepsJson.getJSONObject(i)
                MacroStep(step.optInt("x", 300).coerceAtLeast(0), step.optInt("y", 500).coerceAtLeast(0),
                    step.optLong("delayMs", 0L).coerceIn(0L, 60000L), step.optString("actionType", "CLICK").let { if (it in setOf("CLICK", "KEY", "COMBO")) it else "CLICK" }, step.optInt("keyCode", 0), step.optInt("modifierMask", 0), step.optString("keyLabel", ""))
            }
            result.add(KeyMapItem(
                keyCode = if (code < 0 && obj.optInt("triggerKeyCode", 0) > 0) obj.optInt("triggerKeyCode") else code, label = if (code < 0 && obj.optInt("triggerKeyCode", 0) > 0) KeyEvent.keyCodeToString(obj.optInt("triggerKeyCode")).removePrefix("KEYCODE_") else obj.getString("label"), triggerKeyCode = if (code < 0 && obj.optInt("triggerKeyCode", 0) > 0) obj.optInt("triggerKeyCode") else code, modifierMask = 0,
                x = obj.optInt("x", 300).coerceAtLeast(0), y = obj.optInt("y", 500).coerceAtLeast(0),
                sizeDp = obj.optInt("sizeDp", 48).coerceIn(1, 70),
                opacity = obj.optDouble("opacity", 0.85).toFloat().coerceIn(0.1f, 1f),
                backgroundColor = obj.optInt("backgroundColor", Color.RED),
                textColor = obj.optInt("textColor", Color.WHITE),
                activeColor = obj.optInt("activeColor", Color.GREEN), macroSteps = steps
            ))
        }
        return result
    }

    fun getMappings(context: Context): MutableList<KeyMapItem> {
        val jsonStr = prefs(context).getString(KEY_LIST, "[]") ?: "[]"
        return try { jsonToMappings(JSONArray(jsonStr)) } catch (_: Exception) { mutableListOf() }
    }

    fun saveMappings(context: Context, list: List<KeyMapItem>) {
        prefs(context).edit().putString(KEY_LIST, mappingsToJson(list).toString()).apply()
        syncActiveProfile(context)
    }

    private fun ensureProfiles(context: Context): JSONArray {
        val p = prefs(context)
        val stored = p.getString(KEY_PROFILES, null)
        if (stored != null) return try { JSONArray(stored) } catch (_: Exception) { JSONArray() }
        val initial = JSONArray().put(snapshot(context, DEFAULT_PROFILE))
        p.edit().putString(KEY_PROFILES, initial.toString()).putString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE).apply()
        return initial
    }

    private fun snapshot(context: Context, name: String) = JSONObject().apply {
        put("name", name); put("mappings", mappingsToJson(getMappings(context)))
        put("locked", prefs(context).getBoolean(KEY_LOCKED, false))
        put("hidden", prefs(context).getBoolean(KEY_HIDDEN, false))
    }

    private fun syncActiveProfile(context: Context) {
        val p = prefs(context)
        val active = p.getString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE) ?: DEFAULT_PROFILE
        val profiles = ensureProfiles(context)
        for (i in 0 until profiles.length()) {
            val profile = profiles.optJSONObject(i) ?: continue
            if (profile.optString("name") == active) {
                profiles.put(i, snapshot(context, active))
                p.edit().putString(KEY_PROFILES, profiles.toString()).apply()
                return
            }
        }
        profiles.put(snapshot(context, active))
        p.edit().putString(KEY_PROFILES, profiles.toString()).apply()
    }

    fun getActiveProfileName(context: Context): String {
        ensureProfiles(context)
        return prefs(context).getString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE) ?: DEFAULT_PROFILE
    }

    fun getProfiles(context: Context): List<ProfileInfo> {
        val active = getActiveProfileName(context)
        val array = ensureProfiles(context)
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            ProfileInfo(obj.optString("name"), obj.optJSONArray("mappings")?.length() ?: 0, obj.optString("name") == active)
        }
    }

    fun createProfile(context: Context, name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank() || clean.length > 40 || getProfiles(context).any { it.name.equals(clean, true) }) return false
        val profiles = ensureProfiles(context)
        profiles.put(JSONObject().apply {
            put("name", clean); put("mappings", JSONArray()); put("locked", false); put("hidden", false)
        })
        prefs(context).edit().putString(KEY_PROFILES, profiles.toString()).apply()
        return switchProfile(context, clean)
    }

    private fun loadProfileDirect(context: Context, name: String): Boolean {
        val profiles = ensureProfiles(context)
        val target = (0 until profiles.length()).mapNotNull { profiles.optJSONObject(it) }
            .firstOrNull { it.optString("name") == name } ?: return false
        val mappings = jsonToMappings(target.optJSONArray("mappings") ?: JSONArray())
        prefs(context).edit()
            .putString(KEY_LIST, mappingsToJson(mappings).toString())
            .putBoolean(KEY_LOCKED, target.optBoolean("locked", false))
            .putBoolean(KEY_HIDDEN, target.optBoolean("hidden", false))
            .putString(KEY_ACTIVE_PROFILE, name).apply()
        return true
    }

    fun switchProfile(context: Context, name: String): Boolean {
        syncActiveProfile(context)
        return loadProfileDirect(context, name)
    }

    fun renameProfile(context: Context, oldName: String, newName: String): Boolean {
        val clean = newName.trim()
        if (clean.isBlank() || clean.length > 40 || getProfiles(context).any { it.name.equals(clean, true) && it.name != oldName }) return false
        val profiles = ensureProfiles(context)
        for (i in 0 until profiles.length()) {
            val obj = profiles.optJSONObject(i) ?: continue
            if (obj.optString("name") == oldName) {
                obj.put("name", clean); profiles.put(i, obj)
                val p = prefs(context).edit().putString(KEY_PROFILES, profiles.toString())
                if (getActiveProfileName(context) == oldName) p.putString(KEY_ACTIVE_PROFILE, clean)
                p.apply(); return true
            }
        }
        return false
    }

    fun deleteProfile(context: Context, name: String): Boolean {
        val profiles = ensureProfiles(context)
        if (profiles.length() <= 1) return false
        val index = (0 until profiles.length()).firstOrNull { profiles.optJSONObject(it)?.optString("name") == name } ?: return false
        val wasActive = getActiveProfileName(context) == name
        profiles.remove(index)
        prefs(context).edit().putString(KEY_PROFILES, profiles.toString()).apply()
        if (wasActive) {
            val next = profiles.optJSONObject(0)?.optString("name") ?: DEFAULT_PROFILE
            return loadProfileDirect(context, next)
        }
        return true
    }

    fun exportProfile(context: Context, name: String): String {
        syncActiveProfile(context)
        val profiles = ensureProfiles(context)
        val obj = (0 until profiles.length()).mapNotNull { profiles.optJSONObject(it) }
            .firstOrNull { it.optString("name") == name } ?: error("Không tìm thấy Profile.")
        return JSONObject().put("format", "MyKeyMapperProfile").put("version", 1)
            .put("profile", JSONObject(obj.toString())).toString(2)
    }

    fun exportAllProfiles(context: Context): String {
        syncActiveProfile(context)
        return JSONObject().put("format", "MyKeyMapperProfiles").put("version", 1)
            .put("profiles", ensureProfiles(context)).put("activeProfile", getActiveProfileName(context)).toString(2)
    }

    fun importBackup(context: Context, json: String): String {
        val root = JSONObject(json)
        require(root.optInt("version") == 1) { "Phiên bản file sao lưu không được hỗ trợ." }
        val profiles = if (root.optString("format") == "MyKeyMapperProfile") {
            JSONArray().put(root.getJSONObject("profile"))
        } else {
            require(root.optString("format") == "MyKeyMapperProfiles") { "File không đúng định dạng MyKeyMapper." }
            root.getJSONArray("profiles")
        }
        require(profiles.length() in 1..100) { "Số lượng Profile không hợp lệ." }
        val validated = JSONArray()
        val names = mutableSetOf<String>()
        for (i in 0 until profiles.length()) {
            val obj = JSONObject(profiles.getJSONObject(i).toString())
            val name = obj.getString("name").trim()
            require(name.isNotBlank() && name.length <= 40 && names.add(name.lowercase())) { "Tên Profile không hợp lệ hoặc bị trùng." }
            val mappings = jsonToMappings(obj.optJSONArray("mappings") ?: JSONArray())
            obj.put("name", name).put("mappings", mappingsToJson(mappings))
                .put("locked", obj.optBoolean("locked", false)).put("hidden", obj.optBoolean("hidden", false))
            validated.put(obj)
        }
        val p = prefs(context)
        val active = root.optString("activeProfile", validated.optJSONObject(0)?.optString("name") ?: DEFAULT_PROFILE)
        p.edit().putString(KEY_PROFILES, validated.toString()).apply()
        val chosen = (0 until validated.length()).mapNotNull { validated.optJSONObject(it) }
            .firstOrNull { it.optString("name") == active }?.optString("name")
            ?: validated.optJSONObject(0)!!.optString("name")
        check(loadProfileDirect(context, chosen)) { "Không thể nạp Profile." }
        return chosen
    }

    fun addOrUpdateKey(context: Context, newItem: KeyMapItem) {
        val list = getMappings(context); val index = list.indexOfFirst { it.keyCode == newItem.keyCode }
        if (index >= 0) list[index] = newItem else list.add(newItem)
        saveMappings(context, list)
    }
    fun removeKey(context: Context, keyCode: Int) {
        val list = getMappings(context); list.removeAll { it.keyCode == keyCode }; saveMappings(context, list)
    }
    fun updateMacro(context: Context, keyCode: Int, steps: List<MacroStep>) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let {
            it.macroSteps = steps.take(20).map { s ->
                MacroStep(s.x.coerceAtLeast(0), s.y.coerceAtLeast(0), s.delayMs.coerceIn(0L, 60000L), s.actionType, s.keyCode, s.modifierMask, s.keyLabel)
            }.toMutableList(); saveMappings(context, list)
        }
    }
    fun updateMacroStepPosition(context: Context, keyCode: Int, stepIndex: Int, x: Int, y: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let { item ->
            if (stepIndex in item.macroSteps.indices) {
                item.macroSteps[stepIndex] = item.macroSteps[stepIndex].copy(x = x.coerceAtLeast(0), y = y.coerceAtLeast(0))
                saveMappings(context, list)
            }
        }
    }
    fun updateAppearance(context: Context, keyCode: Int, sizeDp: Int, opacity: Float, backgroundColor: Int, textColor: Int, activeColor: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let {
            it.sizeDp = sizeDp.coerceIn(1, 70); it.opacity = opacity.coerceIn(0.1f, 1f)
            it.backgroundColor = backgroundColor; it.textColor = textColor; it.activeColor = activeColor; saveMappings(context, list)
        }
    }
    fun updatePosition(context: Context, keyCode: Int, x: Int, y: Int) {
        val list = getMappings(context)
        list.find { it.keyCode == keyCode }?.let { it.x = x; it.y = y; saveMappings(context, list) }
    }
}
