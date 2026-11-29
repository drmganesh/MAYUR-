package com.example.equalizer

import android.content.Context
import android.content.SharedPreferences

class EqualizerPreferences(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "sonora_adaptive_equalizer_prefs"
        private const val KEY_ENABLED = "eq_enabled"
        private const val KEY_MODE = "eq_mode"
        private const val KEY_TILT = "eq_tilt"
        private const val KEY_CONTOUR = "eq_contour"
        private const val KEY_MACRO_PROFILE = "eq_macro_profile"
        private const val KEY_PROFILE_ID = "eq_profile_id"
        private const val KEY_MANUAL_GAINS = "eq_manual_gains"
        private const val KEY_VOLUME_BOOST = "eq_volume_boost"
    }

    private fun sanitizeFloat(value: Float, min: Float, max: Float, fallback: Float = 0f): Float {
        return if (value.isFinite()) value.coerceIn(min, max) else fallback
    }

    fun loadSettings(): AdaptiveEqualizerSettings {
        val enabled = prefs.getBoolean(KEY_ENABLED, true)
        val modeStr = prefs.getString(KEY_MODE, EqualizerMode.DYNAMIC.name) ?: EqualizerMode.DYNAMIC.name
        val mode = try { EqualizerMode.valueOf(modeStr) } catch (_: Exception) { EqualizerMode.DYNAMIC }
        val tilt = sanitizeFloat(prefs.getFloat(KEY_TILT, 0f), -1f, 1f)
        val contour = sanitizeFloat(prefs.getFloat(KEY_CONTOUR, 0f), -1f, 1f)
        val macroStr = prefs.getString(KEY_MACRO_PROFILE, MacroProfile.BROAD.name) ?: MacroProfile.BROAD.name
        val macro = try { MacroProfile.valueOf(macroStr) } catch (_: Exception) { MacroProfile.BROAD }
        val profileId = prefs.getString(KEY_PROFILE_ID, "balanced")?.takeIf { it.isNotBlank() } ?: "balanced"
        val boost = sanitizeFloat(prefs.getFloat(KEY_VOLUME_BOOST, 0f), 0f, 10f)

        val manualGains = FloatArray(15) { 0f }
        val gainsStr = prefs.getString(KEY_MANUAL_GAINS, null)
        if (!gainsStr.isNullOrBlank()) {
            val tokens = gainsStr.split(",")
            for (i in 0 until minOf(15, tokens.size)) {
                val parsed = tokens[i].trim().toFloatOrNull() ?: 0f
                manualGains[i] = sanitizeFloat(parsed, -12f, 12f)
            }
        }

        return AdaptiveEqualizerSettings(
            isEnabled = enabled,
            mode = mode,
            tilt = tilt,
            contour = contour,
            macroProfile = macro,
            selectedProfileId = profileId,
            manualBands = manualGains,
            volumeBoostDb = boost
        )
    }

    fun saveSettings(settings: AdaptiveEqualizerSettings) {
        val safeTilt = sanitizeFloat(settings.tilt, -1f, 1f)
        val safeContour = sanitizeFloat(settings.contour, -1f, 1f)
        val safeBoost = sanitizeFloat(settings.volumeBoostDb, 0f, 10f)
        val gainsStr = (0 until 15).joinToString(",") { i ->
            val g = settings.manualBands.getOrElse(i) { 0f }
            sanitizeFloat(g, -12f, 12f).toString()
        }
        prefs.edit()
            .putBoolean(KEY_ENABLED, settings.isEnabled)
            .putString(KEY_MODE, settings.mode.name)
            .putFloat(KEY_TILT, safeTilt)
            .putFloat(KEY_CONTOUR, safeContour)
            .putString(KEY_MACRO_PROFILE, settings.macroProfile.name)
            .putString(KEY_PROFILE_ID, settings.selectedProfileId)
            .putString(KEY_MANUAL_GAINS, gainsStr)
            .putFloat(KEY_VOLUME_BOOST, safeBoost)
            .apply()
    }
}
