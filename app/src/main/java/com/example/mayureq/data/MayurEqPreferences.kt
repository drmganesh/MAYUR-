package com.example.mayureq.data

import android.content.Context
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurEqPresetSource
import org.json.JSONArray
import org.json.JSONObject

/**
 * Isolated persistence for the new MAYUR Equalizer engine using `"mayur_eq_prefs_v1"`.
 * Never reads or imports settings from any old Equalizer or removed Tunex storage keys.
 * Starts cleanly with [MayurEqConfig.neutral] on first launch.
 */
class MayurEqPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): MayurEqConfig {
        val raw = prefs.getString(KEY_ACTIVE_CONFIG, null) ?: return MayurEqConfig.neutral()
        return runCatching { MayurPresetCodec.decodeMayurConfig(JSONObject(raw)) }
            .getOrDefault(MayurEqConfig.neutral())
            .normalized()
    }

    fun saveConfig(config: MayurEqConfig) {
        val safe = config.normalized()
        prefs.edit().putString(KEY_ACTIVE_CONFIG, MayurPresetCodec.encodeMayurConfig(safe).toString()).apply()
    }

    fun loadCustomPresets(): List<MayurEqPreset> {
        val raw = prefs.getString(KEY_CUSTOM_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val cfgObj = obj.optJSONObject("config") ?: continue
                    val source = runCatching {
                        MayurEqPresetSource.valueOf(obj.optString("source", MayurEqPresetSource.CREATED_IN_MAYUR.name))
                    }.getOrDefault(MayurEqPresetSource.CREATED_IN_MAYUR)
                    val warningsArr = obj.optJSONArray("warnings")
                    val warnings = if (warningsArr != null) {
                        List(warningsArr.length()) { w -> warningsArr.optString(w) }.filter { it.isNotBlank() }
                    } else {
                        emptyList()
                    }
                    add(
                        MayurEqPreset(
                            id = id,
                            name = name,
                            isBuiltIn = false,
                            config = MayurPresetCodec.decodeMayurConfig(cfgObj).normalized(),
                            source = source,
                            createdAtMs = obj.optLong("createdAtMs", 0L),
                            updatedAtMs = obj.optLong("updatedAtMs", 0L),
                            warnings = warnings
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPresets(presets: List<MayurEqPreset>) {
        val arr = JSONArray()
        presets.filter { !it.isBuiltIn }.forEach { preset ->
            arr.put(
                JSONObject().apply {
                    put("id", preset.id)
                    put("name", preset.name)
                    put("source", preset.source.name)
                    put("createdAtMs", preset.createdAtMs)
                    put("updatedAtMs", preset.updatedAtMs)
                    val warningsArr = JSONArray()
                    preset.warnings.forEach { warningsArr.put(it) }
                    put("warnings", warningsArr)
                    put("config", MayurPresetCodec.encodeMayurConfig(preset.config.normalized()))
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_PRESETS, arr.toString()).apply()
    }

    companion object {
        const val PREFS_NAME = "mayur_eq_prefs_v1"
        private const val KEY_ACTIVE_CONFIG = "active_config_json"
        private const val KEY_CUSTOM_PRESETS = "custom_presets_json"
    }
}
