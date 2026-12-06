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
        private const val KEY_PREAMP_DB = "eq_preamp_db"
        private const val KEY_CUSTOM_GAINS = "eq_custom_gains"
        private const val KEY_CUSTOM_PREAMP_DB = "eq_custom_preamp_db"
        private const val KEY_NIGHT_MODE_COMPRESSION = "eq_night_mode_compression"
    }

    private fun sanitizeFloat(value: Float, min: Float, max: Float, fallback: Float = 0f): Float {
        return if (value.isFinite()) value.coerceIn(min, max) else fallback
    }

    private fun parseBandArray(raw: String?, fallback: FloatArray? = null): FloatArray {
        val result = fallback?.copyOf() ?: FloatArray(EqualizerCalibration.BAND_COUNT) { 0f }
        if (raw.isNullOrBlank()) return result
        val tokens = raw.split(",")
        for (i in 0 until minOf(EqualizerCalibration.BAND_COUNT, tokens.size)) {
            val parsed = tokens[i].trim().toFloatOrNull() ?: 0f
            result[i] = sanitizeFloat(
                parsed,
                EqualizerCalibration.MIN_GAIN_DB,
                EqualizerCalibration.MAX_GAIN_DB
            )
        }
        return result
    }

    private fun encodeBandArray(bands: FloatArray): String {
        return (0 until EqualizerCalibration.BAND_COUNT).joinToString(",") { i ->
            val g = bands.getOrElse(i) { 0f }
            sanitizeFloat(
                g,
                EqualizerCalibration.MIN_GAIN_DB,
                EqualizerCalibration.MAX_GAIN_DB
            ).toString()
        }
    }

    fun loadSettings(): AdaptiveEqualizerSettings {
        val enabled = prefs.getBoolean(KEY_ENABLED, true)
        val modeStr = prefs.getString(KEY_MODE, EqualizerMode.DYNAMIC.name) ?: EqualizerMode.DYNAMIC.name
        val mode = try { EqualizerMode.valueOf(modeStr) } catch (_: Exception) { EqualizerMode.DYNAMIC }
        val tilt = sanitizeFloat(prefs.getFloat(KEY_TILT, 0f), -1f, 1f)
        val contour = sanitizeFloat(prefs.getFloat(KEY_CONTOUR, 0f), -1f, 1f)
        val macroStr = prefs.getString(KEY_MACRO_PROFILE, MacroProfile.BROAD.name) ?: MacroProfile.BROAD.name
        val macro = try { MacroProfile.valueOf(macroStr) } catch (_: Exception) { MacroProfile.BROAD }
        val profileId = prefs.getString(KEY_PROFILE_ID, EqualizerPresets.FLAT_PRESET_ID)
            ?.takeIf { it.isNotBlank() } ?: EqualizerPresets.FLAT_PRESET_ID
        val boost = sanitizeFloat(prefs.getFloat(KEY_VOLUME_BOOST, 0f), 0f, 10f)
        val preampDb = sanitizeFloat(
            prefs.getFloat(KEY_PREAMP_DB, 0f),
            EqualizerCalibration.MIN_PREAMP_DB,
            EqualizerCalibration.MAX_PREAMP_DB
        )

        val manualGains = parseBandArray(prefs.getString(KEY_MANUAL_GAINS, null))
        val customGains = parseBandArray(
            prefs.getString(KEY_CUSTOM_GAINS, null),
            fallback = if (profileId == EqualizerPresets.CUSTOM_PRESET_ID) manualGains else null
        )
        val customPreampDb = sanitizeFloat(
            prefs.getFloat(KEY_CUSTOM_PREAMP_DB, if (profileId == EqualizerPresets.CUSTOM_PRESET_ID) preampDb else 0f),
            EqualizerCalibration.MIN_PREAMP_DB,
            EqualizerCalibration.MAX_PREAMP_DB
        )
        val nightModeDefault = EqualizerPresets.getAudioPresetById(profileId)?.nightModeCompression == true
        val nightModeCompression = prefs.getBoolean(KEY_NIGHT_MODE_COMPRESSION, nightModeDefault)

        return AdaptiveEqualizerSettings(
            isEnabled = enabled,
            mode = mode,
            tilt = tilt,
            contour = contour,
            macroProfile = macro,
            selectedProfileId = profileId,
            manualBands = manualGains,
            volumeBoostDb = boost,
            preampDb = preampDb,
            customBands = customGains,
            customPreampDb = customPreampDb,
            nightModeCompression = nightModeCompression
        )
    }

    fun saveSettings(settings: AdaptiveEqualizerSettings) {
        val safeTilt = sanitizeFloat(settings.tilt, -1f, 1f)
        val safeContour = sanitizeFloat(settings.contour, -1f, 1f)
        val safeBoost = sanitizeFloat(settings.volumeBoostDb, 0f, 10f)
        val safePreamp = sanitizeFloat(
            settings.preampDb,
            EqualizerCalibration.MIN_PREAMP_DB,
            EqualizerCalibration.MAX_PREAMP_DB
        )
        val safeCustomPreamp = sanitizeFloat(
            settings.customPreampDb,
            EqualizerCalibration.MIN_PREAMP_DB,
            EqualizerCalibration.MAX_PREAMP_DB
        )
        prefs.edit()
            .putBoolean(KEY_ENABLED, settings.isEnabled)
            .putString(KEY_MODE, settings.mode.name)
            .putFloat(KEY_TILT, safeTilt)
            .putFloat(KEY_CONTOUR, safeContour)
            .putString(KEY_MACRO_PROFILE, settings.macroProfile.name)
            .putString(KEY_PROFILE_ID, settings.selectedProfileId)
            .putString(KEY_MANUAL_GAINS, encodeBandArray(settings.manualBands))
            .putFloat(KEY_VOLUME_BOOST, safeBoost)
            .putFloat(KEY_PREAMP_DB, safePreamp)
            .putString(KEY_CUSTOM_GAINS, encodeBandArray(settings.customBands))
            .putFloat(KEY_CUSTOM_PREAMP_DB, safeCustomPreamp)
            .putBoolean(KEY_NIGHT_MODE_COMPRESSION, settings.nightModeCompression)
            .apply()
    }
}
