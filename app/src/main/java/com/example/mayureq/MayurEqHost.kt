package com.example.mayureq

import android.content.Context
import com.example.mayureq.data.DuplicateImportPolicy
import com.example.mayureq.data.MayurEqPreferences
import com.example.mayureq.data.MayurPresetCodec
import com.example.mayureq.data.PresetImportSummary
import com.example.mayureq.data.PresetParseBatchResult
import com.example.mayureq.dsp.MayurAudioEngine
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurEqPresetSource
import java.util.UUID

/**
 * Process-wide single-instance owner of [MayurAudioEngine] and [MayurEqPreferences].
 * Guarantees there is never a duplicate DSP engine between [com.example.service.SonoraMusicService],
 * [com.example.audio.SonoraAudioEngine], and [com.example.viewmodel.SonoraViewModel].
 */
object MayurEqHost {
    @Volatile
    private var instance: MayurEqController? = null

    fun getInstance(context: Context): MayurEqController {
        return instance ?: synchronized(this) {
            instance ?: MayurEqController(context.applicationContext).also { instance = it }
        }
    }
}

class MayurEqController(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = MayurEqPreferences(appContext)

    val engine: MayurAudioEngine = MayurAudioEngine(
        initialConfig = preferences.loadConfig(),
        initialSampleRateHz = 48_000
    ).also {
        it.setCustomPresets(preferences.loadCustomPresets())
    }

    fun updateConfig(config: MayurEqConfig, persist: Boolean = true) {
        engine.updateConfig(config)
        if (persist) {
            preferences.saveConfig(engine.config.value)
        }
    }

    fun updateConfig(persist: Boolean = true, transform: (MayurEqConfig) -> MayurEqConfig) {
        engine.updateConfig(transform)
        if (persist) {
            preferences.saveConfig(engine.config.value)
        }
    }

    fun persistCurrentConfig() {
        preferences.saveConfig(engine.config.value)
    }

    fun resetToNeutral() {
        engine.resetToNeutral()
        preferences.saveConfig(engine.config.value)
    }

    fun applyPreset(preset: MayurEqPreset) {
        val next = preset.config.copy(
            activePresetName = preset.name
        ).normalized()
        updateConfig(next, persist = true)
    }

    fun saveCustomPreset(name: String): MayurEqPreset? {
        val cleanName = MayurPresetCodec.sanitizePresetName(name, "")
        if (cleanName.isBlank()) return null
        val now = System.currentTimeMillis()
        val existing = engine.customPresets.value.toMutableList()
        val matchIdx = existing.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        val cfg = engine.config.value.copy(activePresetName = cleanName).normalized()
        val saved = if (matchIdx >= 0) {
            existing[matchIdx].copy(
                name = cleanName,
                config = cfg,
                updatedAtMs = now
            ).also { existing[matchIdx] = it }
        } else {
            MayurEqPreset(
                id = "custom_${UUID.randomUUID()}",
                name = cleanName,
                isBuiltIn = false,
                config = cfg,
                source = MayurEqPresetSource.CREATED_IN_MAYUR,
                createdAtMs = now,
                updatedAtMs = now
            ).also { existing.add(it) }
        }
        engine.setCustomPresets(existing)
        preferences.saveCustomPresets(existing)
        updateConfig(cfg, persist = true)
        return saved
    }

    fun renamePreset(presetId: String, newName: String): MayurEqPreset? {
        val cleanName = MayurPresetCodec.sanitizePresetName(newName, "")
        if (cleanName.isBlank()) return null
        val now = System.currentTimeMillis()
        var renamed: MayurEqPreset? = null
        val updated = engine.customPresets.value.map { preset ->
            if (preset.id == presetId && !preset.isBuiltIn) {
                preset.copy(
                    name = cleanName,
                    config = preset.config.copy(activePresetName = cleanName),
                    updatedAtMs = now
                ).also { renamed = it }
            } else preset
        }
        if (renamed != null) {
            engine.setCustomPresets(updated)
            preferences.saveCustomPresets(updated)
        }
        return renamed
    }

    fun duplicatePreset(preset: MayurEqPreset): MayurEqPreset {
        val now = System.currentTimeMillis()
        val existing = engine.customPresets.value.toMutableList()
        val uniqueName = makeUniqueName("${preset.name} Copy", existing.map { it.name })
        val copy = MayurEqPreset(
            id = "custom_${UUID.randomUUID()}",
            name = uniqueName,
            isBuiltIn = false,
            config = preset.config.copy(activePresetName = uniqueName).normalized(),
            source = MayurEqPresetSource.CREATED_IN_MAYUR,
            createdAtMs = now,
            updatedAtMs = now,
            warnings = preset.warnings
        )
        existing.add(copy)
        engine.setCustomPresets(existing)
        preferences.saveCustomPresets(existing)
        return copy
    }

    fun deleteCustomPreset(presetId: String) {
        deletePresets(setOf(presetId))
    }

    fun deletePresets(presetIds: Set<String>) {
        if (presetIds.isEmpty()) return
        val updated = engine.customPresets.value.filterNot { it.id in presetIds }
        engine.setCustomPresets(updated)
        preferences.saveCustomPresets(updated)
    }

    fun importParsedPresets(
        batch: PresetParseBatchResult,
        totalFilesScanned: Int,
        duplicatePolicy: DuplicateImportPolicy
    ): PresetImportSummary {
        val existing = engine.customPresets.value.toMutableList()
        val warnings = mutableListOf<String>()
        var imported = 0
        var renamed = 0
        var replaced = 0
        var skippedDuplicates = 0
        val now = System.currentTimeMillis()

        batch.presets.forEach { incoming ->
            val matchIdx = existing.indexOfFirst { it.name.equals(incoming.name, ignoreCase = true) }
            if (matchIdx >= 0) {
                when (duplicatePolicy) {
                    DuplicateImportPolicy.SKIP -> {
                        skippedDuplicates++
                        return@forEach
                    }
                    DuplicateImportPolicy.REPLACE -> {
                        val keptId = existing[matchIdx].id
                        val updatedItem = incoming.copy(
                            id = keptId,
                            config = incoming.config.copy(activePresetName = incoming.name).normalized(),
                            updatedAtMs = now
                        )
                        existing[matchIdx] = updatedItem
                        replaced++
                        imported++
                    }
                    DuplicateImportPolicy.RENAME_COPY -> {
                        val uniqueName = makeUniqueName(incoming.name, existing.map { it.name })
                        existing.add(
                            incoming.copy(
                                name = uniqueName,
                                config = incoming.config.copy(activePresetName = uniqueName).normalized(),
                                createdAtMs = incoming.createdAtMs.takeIf { it > 0L } ?: now,
                                updatedAtMs = now
                            )
                        )
                        renamed++
                        imported++
                    }
                }
            } else {
                existing.add(
                    incoming.copy(
                        createdAtMs = incoming.createdAtMs.takeIf { it > 0L } ?: now,
                        updatedAtMs = now
                    )
                )
                imported++
            }
            incoming.warnings.forEach { w ->
                val tag = "${incoming.name}: $w"
                if (warnings.size < 25 && tag !in warnings) warnings.add(tag)
            }
        }

        if (imported > 0) {
            engine.setCustomPresets(existing)
            preferences.saveCustomPresets(existing)
        }

        return PresetImportSummary(
            totalFilesScanned = totalFilesScanned,
            importedCount = imported,
            renamedCount = renamed,
            replacedCount = replaced,
            skippedDuplicatesCount = skippedDuplicates,
            failedCount = batch.failures.size,
            warnings = warnings,
            failures = batch.failures
        )
    }

    private fun makeUniqueName(base: String, existingNames: List<String>): String {
        val taken = existingNames.map { it.lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        var idx = 2
        while (idx < 999) {
            val suffix = " ($idx)"
            val candidate = (base.take(MayurPresetCodec.MAX_PRESET_NAME_LENGTH - suffix.length) + suffix).trim()
            if (candidate.lowercase() !in taken) return candidate
            idx++
        }
        return "${base.take(36)}_${System.currentTimeMillis() % 1000}"
    }
}
