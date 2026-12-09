package com.example.equalizer

import android.content.Context
import android.content.SharedPreferences

class EqualizerPreferences(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val PREFS_NAME = "sonora_adaptive_equalizer_prefs"
        const val SCHEMA_VERSION_10BAND = 2

        private const val KEY_SCHEMA_VERSION = "eq_schema_version"
        const val KEY_LEGACY_15BAND_MANUAL_BACKUP = "eq_legacy_15band_manual_backup"
        const val KEY_LEGACY_15BAND_CUSTOM_BACKUP = "eq_legacy_15band_custom_backup"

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
        private const val KEY_AUTOEQ_ENABLED = "eq_autoeq_enabled"
        private const val KEY_AUTOEQ_PROFILE_ID = "eq_autoeq_profile_id"
        private const val KEY_AUTOEQ_TARGET_ID = "eq_autoeq_target_id"

        private const val KEY_BASS_DB = "eq_bass_shelf_db"
        private const val KEY_TREBLE_DB = "eq_treble_shelf_db"

        private const val KEY_COMP_ENABLED = "eq_comp_enabled"
        private const val KEY_COMP_ATTACK_MS = "eq_comp_attack_ms"
        private const val KEY_COMP_RELEASE_MS = "eq_comp_release_ms"
        private const val KEY_COMP_RATIO = "eq_comp_ratio"
        private const val KEY_COMP_THRESHOLD_DB = "eq_comp_threshold_db"
        private const val KEY_COMP_MAKEUP_DB = "eq_comp_makeup_db"
        private const val KEY_COMP_SIDECHAIN_HZ = "eq_comp_sidechain_hz"

        private const val KEY_FILTER_ENABLED = "eq_filter_enabled"
        private const val KEY_FILTER_TYPE = "eq_filter_type"
        private const val KEY_FILTER_CUTOFF_HZ = "eq_filter_cutoff_hz"
        private const val KEY_FILTER_RESONANCE_Q = "eq_filter_resonance_q"
        private const val KEY_FILTER_DAMPING = "eq_filter_damping"

        private const val KEY_REVERB_ENABLED = "eq_reverb_enabled"
        private const val KEY_REVERB_ROOM_SIZE = "eq_reverb_room_size"
        private const val KEY_REVERB_PREDELAY_MS = "eq_reverb_predelay_ms"
        private const val KEY_REVERB_PREDELAY_MIX = "eq_reverb_predelay_mix"
        private const val KEY_REVERB_MIX = "eq_reverb_mix"
        private const val KEY_REVERB_DAMPING = "eq_reverb_damping"
        private const val KEY_STEREO_EXPANSION = "eq_stereo_expansion_pct"

        private const val KEY_EFFECT_FADE_MS = "eq_effect_fade_ms"
        private const val KEY_BALANCE = "eq_channel_balance"
        private const val KEY_OUTPUT_VOLUME_PCT = "eq_output_volume_pct"
        private const val KEY_LIMITER_ENABLED = "eq_limiter_enabled"
        private const val KEY_LIMITER_THRESHOLD_DB = "eq_limiter_threshold_db"
        private const val KEY_LIMITER_ATTACK_MS = "eq_limiter_attack_ms"
        private const val KEY_LIMITER_RELEASE_MS = "eq_limiter_release_ms"
    }

    private fun sanitizeFloat(value: Float, min: Float, max: Float, fallback: Float = 0f): Float {
        return if (value.isFinite()) value.coerceIn(min, max) else fallback
    }

    private fun parseRawFloatList(raw: String?): FloatArray? {
        if (raw.isNullOrBlank()) return null
        val tokens = raw.split(",").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        return FloatArray(tokens.size) { i ->
            val parsed = tokens[i].trim().toFloatOrNull() ?: 0f
            sanitizeFloat(parsed, EqualizerCalibration.MIN_GAIN_DB, EqualizerCalibration.MAX_GAIN_DB)
        }
    }

    private fun parse10BandArray(raw: String?, fallback: FloatArray? = null): FloatArray {
        val parsed = parseRawFloatList(raw)
        if (parsed == null) {
            return fallback?.copyOf() ?: FloatArray(EqualizerCalibration.BAND_COUNT) { 0f }
        }
        return EqualizerCalibration.normalizeTo10Bands(parsed)
    }

    private fun encodeBandArray(bands: FloatArray): String {
        val normalized = EqualizerCalibration.normalizeTo10Bands(bands)
        return normalized.joinToString(",") { g ->
            sanitizeFloat(g, EqualizerCalibration.MIN_GAIN_DB, EqualizerCalibration.MAX_GAIN_DB).toString()
        }
    }

    fun getLegacy15BandManualBackup(): String? = prefs.getString(KEY_LEGACY_15BAND_MANUAL_BACKUP, null)

    fun getLegacy15BandCustomBackup(): String? = prefs.getString(KEY_LEGACY_15BAND_CUSTOM_BACKUP, null)

    fun getSchemaVersion(): Int = prefs.getInt(KEY_SCHEMA_VERSION, 1)

    fun loadSettings(): AdaptiveEqualizerSettings {
        val storedVersion = prefs.getInt(KEY_SCHEMA_VERSION, 1)
        val rawManual = prefs.getString(KEY_MANUAL_GAINS, null)
        val rawCustom = prefs.getString(KEY_CUSTOM_GAINS, null)

        val parsedManualRaw = parseRawFloatList(rawManual)
        val parsedCustomRaw = parseRawFloatList(rawCustom)

        val needsLegacy15Migration = storedVersion < SCHEMA_VERSION_10BAND &&
            (parsedManualRaw?.size == EqualizerCalibration.LEGACY_BAND_COUNT ||
                parsedCustomRaw?.size == EqualizerCalibration.LEGACY_BAND_COUNT)

        val enabled = prefs.getBoolean(KEY_ENABLED, true)
        val modeStr = prefs.getString(KEY_MODE, EqualizerMode.MANUAL.name) ?: EqualizerMode.MANUAL.name
        val mode = try { EqualizerMode.valueOf(modeStr) } catch (_: Exception) { EqualizerMode.MANUAL }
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

        val manualGains = parse10BandArray(rawManual)
        val customGains = parse10BandArray(
            rawCustom,
            fallback = if (profileId == EqualizerPresets.CUSTOM_PRESET_ID) manualGains else null
        )
        val customPreampDb = sanitizeFloat(
            prefs.getFloat(KEY_CUSTOM_PREAMP_DB, if (profileId == EqualizerPresets.CUSTOM_PRESET_ID) preampDb else 0f),
            EqualizerCalibration.MIN_PREAMP_DB,
            EqualizerCalibration.MAX_PREAMP_DB
        )
        val nightModeDefault = EqualizerPresets.getAudioPresetById(profileId)?.nightModeCompression == true
        val nightModeCompression = prefs.getBoolean(KEY_NIGHT_MODE_COMPRESSION, nightModeDefault)
        val autoEqEnabled = prefs.getBoolean(KEY_AUTOEQ_ENABLED, false)
        val autoEqProfileId = prefs.getString(KEY_AUTOEQ_PROFILE_ID, null)?.takeIf { it.isNotBlank() }
        val autoEqTargetId = prefs.getString(KEY_AUTOEQ_TARGET_ID, null)?.takeIf { it.isNotBlank() }

        val bassDb = sanitizeFloat(prefs.getFloat(KEY_BASS_DB, 0f), EqualizerCalibration.MIN_TONE_DB, EqualizerCalibration.MAX_TONE_DB)
        val trebleDb = sanitizeFloat(prefs.getFloat(KEY_TREBLE_DB, 0f), EqualizerCalibration.MIN_TONE_DB, EqualizerCalibration.MAX_TONE_DB)

        val compEnabled = prefs.getBoolean(KEY_COMP_ENABLED, false)
        val compAttack = sanitizeFloat(prefs.getFloat(KEY_COMP_ATTACK_MS, 15.0f), 0.5f, 200.0f, 15.0f)
        val compRelease = sanitizeFloat(prefs.getFloat(KEY_COMP_RELEASE_MS, 150.0f), 20.0f, 1000.0f, 150.0f)
        val compRatio = sanitizeFloat(prefs.getFloat(KEY_COMP_RATIO, 4.0f), 1.0f, 20.0f, 4.0f)
        val compThreshold = sanitizeFloat(prefs.getFloat(KEY_COMP_THRESHOLD_DB, -18.0f), -48.0f, 0.0f, -18.0f)
        val compMakeup = sanitizeFloat(prefs.getFloat(KEY_COMP_MAKEUP_DB, 0.0f), 0.0f, 24.0f, 0.0f)
        val compSidechain = sanitizeFloat(prefs.getFloat(KEY_COMP_SIDECHAIN_HZ, 120.0f), 20.0f, 5000.0f, 120.0f)

        val filterEnabled = prefs.getBoolean(KEY_FILTER_ENABLED, false)
        val filterTypeStr = prefs.getString(KEY_FILTER_TYPE, EqFilterType.LOW_PASS.name) ?: EqFilterType.LOW_PASS.name
        val filterType = try { EqFilterType.valueOf(filterTypeStr) } catch (_: Exception) { EqFilterType.LOW_PASS }
        val filterCutoff = sanitizeFloat(prefs.getFloat(KEY_FILTER_CUTOFF_HZ, 12000.0f), 20.0f, 20000.0f, 12000.0f)
        val filterQ = sanitizeFloat(prefs.getFloat(KEY_FILTER_RESONANCE_Q, 0.71f), 0.5f, 8.0f, 0.71f)
        val filterDamping = sanitizeFloat(prefs.getFloat(KEY_FILTER_DAMPING, 0.25f), 0.0f, 1.0f, 0.25f)

        val reverbEnabled = prefs.getBoolean(KEY_REVERB_ENABLED, false)
        val reverbRoomSize = sanitizeFloat(prefs.getFloat(KEY_REVERB_ROOM_SIZE, 0.45f), 0.0f, 1.0f, 0.45f)
        val reverbPreDelayMs = sanitizeFloat(prefs.getFloat(KEY_REVERB_PREDELAY_MS, 18.0f), 0.0f, 120.0f, 18.0f)
        val reverbPreDelayMix = sanitizeFloat(prefs.getFloat(KEY_REVERB_PREDELAY_MIX, 25.0f), 0.0f, 100.0f, 25.0f)
        val reverbMix = sanitizeFloat(prefs.getFloat(KEY_REVERB_MIX, 22.0f), 0.0f, 100.0f, 22.0f)
        val reverbDamping = sanitizeFloat(prefs.getFloat(KEY_REVERB_DAMPING, 0.42f), 0.0f, 1.0f, 0.42f)
        val stereoExpansion = sanitizeFloat(prefs.getFloat(KEY_STEREO_EXPANSION, 0.0f), 0.0f, 100.0f, 0.0f)

        val effectFadeMs = sanitizeFloat(prefs.getFloat(KEY_EFFECT_FADE_MS, 20.0f), 10.0f, 1000.0f, 20.0f)
        val balance = sanitizeFloat(prefs.getFloat(KEY_BALANCE, 0.0f), -1.0f, 1.0f, 0.0f)
        val defaultVolPct = if (boost > 0.01f) (100f + (boost / 10f) * 50f).coerceIn(0f, 150f) else 100f
        val outputVolumePct = sanitizeFloat(
            prefs.getFloat(KEY_OUTPUT_VOLUME_PCT, defaultVolPct),
            0.0f,
            150.0f,
            100.0f
        )

        val limiterEnabled = prefs.getBoolean(KEY_LIMITER_ENABLED, true)
        val limiterThreshold = sanitizeFloat(prefs.getFloat(KEY_LIMITER_THRESHOLD_DB, -0.8f), -12.0f, -0.3f, -0.8f)
        val limiterAttack = sanitizeFloat(prefs.getFloat(KEY_LIMITER_ATTACK_MS, 0.4f), 0.1f, 10.0f, 0.4f)
        val limiterRelease = sanitizeFloat(prefs.getFloat(KEY_LIMITER_RELEASE_MS, 65.0f), 20.0f, 300.0f, 65.0f)

        val loaded = AdaptiveEqualizerSettings(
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
            nightModeCompression = nightModeCompression,
            autoEqEnabled = autoEqEnabled,
            autoEqProfileId = autoEqProfileId,
            autoEqTargetId = autoEqTargetId,
            bassDb = bassDb,
            trebleDb = trebleDb,
            compressorEnabled = compEnabled,
            compressorAttackMs = compAttack,
            compressorReleaseMs = compRelease,
            compressorRatio = compRatio,
            compressorThresholdDb = compThreshold,
            compressorMakeupGainDb = compMakeup,
            compressorSidechainFreqHz = compSidechain,
            filterEnabled = filterEnabled,
            filterType = filterType,
            filterCutoffHz = filterCutoff,
            filterResonanceQ = filterQ,
            filterDamping = filterDamping,
            reverbEnabled = reverbEnabled,
            reverbRoomSize = reverbRoomSize,
            reverbPreDelayMs = reverbPreDelayMs,
            reverbPreDelayMix = reverbPreDelayMix,
            reverbMix = reverbMix,
            reverbDamping = reverbDamping,
            stereoExpansionPercent = stereoExpansion,
            effectFadeMs = effectFadeMs,
            balance = balance,
            outputVolumePercent = outputVolumePct,
            limiterEnabled = limiterEnabled,
            limiterThresholdDb = limiterThreshold,
            limiterAttackMs = limiterAttack,
            limiterReleaseMs = limiterRelease
        )

        if (needsLegacy15Migration) {
            val editor = prefs.edit()
            if (parsedManualRaw?.size == EqualizerCalibration.LEGACY_BAND_COUNT && rawManual != null) {
                editor.putString(KEY_LEGACY_15BAND_MANUAL_BACKUP, rawManual)
            }
            if (parsedCustomRaw?.size == EqualizerCalibration.LEGACY_BAND_COUNT && rawCustom != null) {
                editor.putString(KEY_LEGACY_15BAND_CUSTOM_BACKUP, rawCustom)
            }
            editor.putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION_10BAND)
            editor.putString(KEY_MANUAL_GAINS, encodeBandArray(manualGains))
            editor.putString(KEY_CUSTOM_GAINS, encodeBandArray(customGains))
            editor.apply()
        }

        return loaded
    }

    fun saveSettings(settings: AdaptiveEqualizerSettings) {
        val safeTilt = sanitizeFloat(settings.tilt, -1f, 1f)
        val safeContour = sanitizeFloat(settings.contour, -1f, 1f)
        val safeBoost = sanitizeFloat(settings.volumeBoostDb, 0f, 10f)
        val safePreamp = sanitizeFloat(settings.preampDb, EqualizerCalibration.MIN_PREAMP_DB, EqualizerCalibration.MAX_PREAMP_DB)
        val safeCustomPreamp = sanitizeFloat(settings.customPreampDb, EqualizerCalibration.MIN_PREAMP_DB, EqualizerCalibration.MAX_PREAMP_DB)

        prefs.edit()
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION_10BAND)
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
            .putBoolean(KEY_AUTOEQ_ENABLED, settings.autoEqEnabled)
            .putFloat(KEY_BASS_DB, sanitizeFloat(settings.bassDb, EqualizerCalibration.MIN_TONE_DB, EqualizerCalibration.MAX_TONE_DB))
            .putFloat(KEY_TREBLE_DB, sanitizeFloat(settings.trebleDb, EqualizerCalibration.MIN_TONE_DB, EqualizerCalibration.MAX_TONE_DB))
            .putBoolean(KEY_COMP_ENABLED, settings.compressorEnabled)
            .putFloat(KEY_COMP_ATTACK_MS, sanitizeFloat(settings.compressorAttackMs, 0.5f, 200.0f, 15.0f))
            .putFloat(KEY_COMP_RELEASE_MS, sanitizeFloat(settings.compressorReleaseMs, 20.0f, 1000.0f, 150.0f))
            .putFloat(KEY_COMP_RATIO, sanitizeFloat(settings.compressorRatio, 1.0f, 20.0f, 4.0f))
            .putFloat(KEY_COMP_THRESHOLD_DB, sanitizeFloat(settings.compressorThresholdDb, -48.0f, 0.0f, -18.0f))
            .putFloat(KEY_COMP_MAKEUP_DB, sanitizeFloat(settings.compressorMakeupGainDb, 0.0f, 24.0f, 0.0f))
            .putFloat(KEY_COMP_SIDECHAIN_HZ, sanitizeFloat(settings.compressorSidechainFreqHz, 20.0f, 5000.0f, 120.0f))
            .putBoolean(KEY_FILTER_ENABLED, settings.filterEnabled)
            .putString(KEY_FILTER_TYPE, settings.filterType.name)
            .putFloat(KEY_FILTER_CUTOFF_HZ, sanitizeFloat(settings.filterCutoffHz, 20.0f, 20000.0f, 12000.0f))
            .putFloat(KEY_FILTER_RESONANCE_Q, sanitizeFloat(settings.filterResonanceQ, 0.5f, 8.0f, 0.71f))
            .putFloat(KEY_FILTER_DAMPING, sanitizeFloat(settings.filterDamping, 0.0f, 1.0f, 0.25f))
            .putBoolean(KEY_REVERB_ENABLED, settings.reverbEnabled)
            .putFloat(KEY_REVERB_ROOM_SIZE, sanitizeFloat(settings.reverbRoomSize, 0.0f, 1.0f, 0.45f))
            .putFloat(KEY_REVERB_PREDELAY_MS, sanitizeFloat(settings.reverbPreDelayMs, 0.0f, 120.0f, 18.0f))
            .putFloat(KEY_REVERB_PREDELAY_MIX, sanitizeFloat(settings.reverbPreDelayMix, 0.0f, 100.0f, 25.0f))
            .putFloat(KEY_REVERB_MIX, sanitizeFloat(settings.reverbMix, 0.0f, 100.0f, 22.0f))
            .putFloat(KEY_REVERB_DAMPING, sanitizeFloat(settings.reverbDamping, 0.0f, 1.0f, 0.42f))
            .putFloat(KEY_STEREO_EXPANSION, sanitizeFloat(settings.stereoExpansionPercent, 0.0f, 100.0f, 0.0f))
            .putFloat(KEY_EFFECT_FADE_MS, sanitizeFloat(settings.effectFadeMs, 10.0f, 1000.0f, 20.0f))
            .putFloat(KEY_BALANCE, sanitizeFloat(settings.balance, -1.0f, 1.0f, 0.0f))
            .putFloat(KEY_OUTPUT_VOLUME_PCT, sanitizeFloat(settings.outputVolumePercent, 0.0f, 150.0f, 100.0f))
            .putBoolean(KEY_LIMITER_ENABLED, settings.limiterEnabled)
            .putFloat(KEY_LIMITER_THRESHOLD_DB, sanitizeFloat(settings.limiterThresholdDb, -12.0f, -0.3f, -0.8f))
            .putFloat(KEY_LIMITER_ATTACK_MS, sanitizeFloat(settings.limiterAttackMs, 0.1f, 10.0f, 0.4f))
            .putFloat(KEY_LIMITER_RELEASE_MS, sanitizeFloat(settings.limiterReleaseMs, 20.0f, 300.0f, 65.0f))
            .apply {
                if (settings.autoEqProfileId.isNullOrBlank()) {
                    remove(KEY_AUTOEQ_PROFILE_ID)
                } else {
                    putString(KEY_AUTOEQ_PROFILE_ID, settings.autoEqProfileId)
                }
                if (settings.autoEqTargetId.isNullOrBlank()) {
                    remove(KEY_AUTOEQ_TARGET_ID)
                } else {
                    putString(KEY_AUTOEQ_TARGET_ID, settings.autoEqTargetId)
                }
            }
            .apply()
    }
}
