package com.example.mayureq

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.mayureq.data.DuplicateImportPolicy
import com.example.mayureq.data.MayurEqPreferences
import com.example.mayureq.data.MayurPresetCodec
import com.example.mayureq.data.MayurPresetIoHelper
import com.example.mayureq.data.PresetExportFormat
import com.example.mayureq.dsp.FilterCoefficientCalculator
import com.example.mayureq.dsp.MayurAudioEngine
import com.example.mayureq.model.CompressorConfig
import com.example.mayureq.model.GraphicEqConfig
import com.example.mayureq.model.LimiterConfig
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurEqPresetSource
import com.example.mayureq.model.MayurFilterType
import com.example.mayureq.model.ParametricBand
import com.example.mayureq.model.PreampConfig
import com.example.mayureq.model.StereoBalanceConfig
import com.example.mayureq.model.ToneControlConfig
import com.example.mayureq.ui.MayurEqualizerScreen
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * End-to-end tests for Poweramp/APO/MAYUR preset import, export, ZIP safety,
 * duplicate resolution, DSP frequency-response fidelity, persistence, sharing, and UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MayurPresetImportExportTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun appContext(): Context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun powerampParametricJsonParsesAccuratelyAndProducesMatchingDspResponse() {
        val powerampJson = """
            [
              {
                "name": "Harman Studio Ref",
                "preamp": -4.5,
                "parametric": true,
                "dvc": true,
                "bands": [
                  { "type": 4, "channels": 0, "frequency": 105.0, "q": 0.71, "gain": 4.0, "color": 12345 },
                  { "type": 3, "channels": 1, "frequency": 1000.0, "q": 1.4, "gain": 6.0, "color": 0 },
                  { "type": 5, "channels": 0, "frequency": 10000.0, "q": 0.71, "gain": -3.0, "color": 0 }
                ]
              }
            ]
        """.trimIndent()

        val result = MayurPresetCodec.parseFileBytes("harman.json", powerampJson.toByteArray(StandardCharsets.UTF_8))
        assertTrue("Expected zero parse failures, got ${result.failures}", result.failures.isEmpty())
        assertEquals(1, result.presets.size)

        val preset = result.presets[0]
        assertEquals("Harman Studio Ref", preset.name)
        assertEquals(MayurEqPresetSource.IMPORTED_POWERAMP, preset.source)
        assertEquals(MayurEqMode.PARAMETRIC, preset.config.mode)
        assertEquals(-4.5f, preset.config.preamp.gainDb, 0.01f)
        assertEquals(3, preset.config.parametricBands.size)
        assertEquals(MayurFilterType.LOW_SHELF, preset.config.parametricBands[0].filterType)
        assertEquals(MayurFilterType.PEAKING, preset.config.parametricBands[1].filterType)
        assertEquals(MayurFilterType.HIGH_SHELF, preset.config.parametricBands[2].filterType)
        assertTrue("Should warn about unsupported dvc field", preset.warnings.any { it.contains("dvc", ignoreCase = true) })
        assertTrue("Should warn about split channel", preset.warnings.any { it.contains("stereo-linked", ignoreCase = true) })

        // Verify actual DSP sine-wave response matches imported preset curve at 1 kHz
        val fs = 48_000
        val engine = MayurAudioEngine(preset.config.copy(limiter = LimiterConfig(enabled = false)), fs)
        val probeHz = 1_000.0
        val theoryDb = FilterCoefficientCalculator.computeCompositeResponseDb(
            config = preset.config,
            sampleRateHz = fs,
            frequenciesHz = doubleArrayOf(probeHz),
            includePreamp = true
        )[0].toDouble()

        val buf = FloatArray(48_000 * 2)
        val omega = 2.0 * PI * probeHz / fs
        for (i in 0 until 48_000) {
            val s = (sin(omega * i) * 0.25).toFloat()
            buf[i * 2] = s
            buf[i * 2 + 1] = s
        }
        val inDb = rmsDb(buf, 24_000, 48_000)
        engine.pipeline.processStereoFloatInPlace(buf, 48_000, fs)
        val outDb = rmsDb(buf, 24_000, 48_000)
        assertEquals("Imported Poweramp preset DSP output must match theoretical curve", theoryDb, outDb - inDb, 0.45)
    }

    @Test
    fun powerampNestedPeqAndGraphicJsonAndApoTextFormatsAllParse() {
        val nestedPeq = """
            {
              "name": "Nested PEQ",
              "peq": {
                "preamp": -3.0,
                "bands": [
                  { "on": true, "type": "LS", "freq": 80, "gain": 3.5, "q": 0.7 },
                  { "on": false, "type": "PK", "freq": 2000, "gain": -4.0, "q": 2.0 }
                ]
              }
            }
        """.trimIndent()
        val r1 = MayurPresetCodec.parseFileBytes("nested.json", nestedPeq.toByteArray())
        assertEquals(1, r1.presets.size)
        assertFalse(r1.presets[0].config.parametricBands[1].enabled)

        val graphicPa = """
            {
              "name": "V-Shape Graphic",
              "preamp": -2.0,
              "parametric": false,
              "bands": [
                { "frequency": 31, "gain": 5.0 },
                { "frequency": 125, "gain": 2.0 },
                { "frequency": 500, "gain": -1.5 },
                { "frequency": 2000, "gain": 1.0 },
                { "frequency": 16000, "gain": 4.5 }
              ]
            }
        """.trimIndent()
        val r2 = MayurPresetCodec.parseFileBytes("vshape.json", graphicPa.toByteArray())
        assertEquals(1, r2.presets.size)
        assertEquals(MayurEqMode.GRAPHIC, r2.presets[0].config.mode)
        assertEquals(5, r2.presets[0].config.graphic.bandCount)

        val apoText = """
            Preamp: -6.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
            Filter 2: ON PK Fc 1800 Hz Gain -2.4 dB Q 1.90
            Filter 3: OFF HSC Fc 10000 Hz Gain 3.0 dB Q 0.70
        """.trimIndent()
        val r3 = MayurPresetCodec.parseFileBytes("My_IEM.txt", apoText.toByteArray())
        assertEquals(1, r3.presets.size)
        assertEquals(MayurEqPresetSource.IMPORTED_APO, r3.presets[0].source)
        assertEquals(-6.2f, r3.presets[0].config.preamp.gainDb, 0.01f)
        assertEquals(3, r3.presets[0].config.parametricBands.size)

        // High-res GraphicEq auto-interpolation warning
        val points = (0 until 60).joinToString("; ") { i ->
            val f = 20.0 * Math.pow(1000.0, i / 59.0)
            String.format(java.util.Locale.US, "%.1f %.1f", f, if (i < 15) 3.0 else 0.0)
        }
        val r4 = MayurPresetCodec.parseFileBytes("dense.txt", "GraphicEq: $points".toByteArray())
        assertEquals(1, r4.presets.size)
        assertEquals(31, r4.presets[0].config.graphic.bandCount)
        assertTrue(r4.presets[0].warnings.any { it.contains("interpolated", ignoreCase = true) })
    }

    @Test
    fun rejectsMalformedUnsafeOversizedFilesAndZipSlipEntriesWithoutLosingValidImports() {
        assertTrue(MayurPresetCodec.parseFileBytes("bad.json", "{not valid".toByteArray()).failures.isNotEmpty())
        assertTrue(MayurPresetCodec.parseFileBytes("app.apk", "fake".toByteArray()).failures.isNotEmpty())
        assertTrue(MayurPresetCodec.parseFileBytes("old.poweramp-settings", "bin".toByteArray()).failures.isNotEmpty())
        assertTrue(MayurPresetCodec.parseFileBytes("huge.json", ByteArray(MayurPresetCodec.MAX_SINGLE_FILE_BYTES + 10)).failures.isNotEmpty())
        assertTrue(MayurPresetCodec.parseFileBytes("broken.zip", byteArrayOf(1, 2, 3, 4, 5)).failures.isNotEmpty())
        assertFalse(MayurPresetCodec.isSafeZipEntryName("../evil.json"))
        assertFalse(MayurPresetCodec.isSafeZipEntryName("/etc/passwd.json"))
        assertFalse(MayurPresetCodec.isSafeZipEntryName("sub\\..\\evil.json"))

        // ZIP with 1 traversal attack + 1 bad file + 1 valid preset -> valid preset MUST still import!
        val zipBytes = ByteArrayOutputStream().also { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("../../evil.json"))
                zos.write("{}".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("corrupt.json"))
                zos.write("{bad".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("good.json"))
                zos.write(
                    """{"name":"Clean Valid","preamp":-2.0,"parametric":true,"bands":[{"type":3,"frequency":1000,"gain":3.0,"q":1.0}]}"""
                        .toByteArray()
                )
                zos.closeEntry()
            }
        }.toByteArray()

        val zipRes = MayurPresetCodec.parseFileBytes("mixed.zip", zipBytes)
        assertEquals("Valid preset must survive alongside bad entries", 1, zipRes.presets.size)
        assertEquals("Clean Valid", zipRes.presets[0].name)
        assertEquals("Both evil & corrupt entries must be reported as failures", 2, zipRes.failures.size)
    }

    @Test
    fun largeCollectionZipRoundTripAndPowerampExportWarnings() {
        val collection = (1..40).map { i ->
            MayurEqPreset(
                id = "p_$i",
                name = "Preset $i",
                isBuiltIn = false,
                config = MayurEqConfig(
                    enabled = true,
                    mode = if (i % 2 == 0) MayurEqMode.PARAMETRIC else MayurEqMode.GRAPHIC,
                    graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { (i % 5).toFloat() }),
                    parametricBands = listOf(ParametricBand(1, 500f, 3f, 1.4f, MayurFilterType.PEAKING)),
                    tone = ToneControlConfig(enabled = (i == 1), bassGainDb = 4f),
                    compressor = CompressorConfig(enabled = (i == 1)),
                    limiter = LimiterConfig(enabled = (i == 1)),
                    balance = StereoBalanceConfig(balance = if (i == 1) 0.2f else 0f),
                    preamp = PreampConfig(-2f, autoHeadroomCompensation = false)
                )
            )
        }

        // MAYUR ZIP export -> re-import lossless
        val zipOut = ByteArrayOutputStream()
        val exportMeta = MayurPresetCodec.writeZipArchive(collection, asPowerampFormat = false, zipOut)
        assertEquals(40, exportMeta.exportedCount)
        val reimported = MayurPresetCodec.parseFileBytes("backup.zip", zipOut.toByteArray())
        assertTrue(reimported.failures.isEmpty())
        assertEquals(40, reimported.presets.size)

        // Poweramp JSON export reports MAYUR-only fields transparently
        val paExport = MayurPresetCodec.encodePowerampJson(listOf(collection[0]))
        assertTrue(paExport.warnings.any { it.contains("Bass/Treble Tone") })
        assertTrue(paExport.warnings.any { it.contains("Compressor") })
        assertTrue(paExport.warnings.any { it.contains("Stereo Balance") })
        assertEquals(1, JSONArray(paExport.content).length())

        // Verify ZIP contains manifest.json
        val entries = mutableSetOf<String>()
        ZipInputStream(zipOut.toByteArray().inputStream()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entries.add(e.name)
                zis.closeEntry()
            }
        }
        assertTrue("ZIP export must include manifest.json", "manifest.json" in entries)
    }

    @Test
    fun controllerCrudDuplicatePoliciesPersistenceAndShareIntentWork() {
        val ctx = appContext()
        ctx.getSharedPreferences(MayurEqPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val controller = MayurEqController(ctx)

        val saved = controller.saveCustomPreset("Bass Ref")!!
        val dup = controller.duplicatePreset(saved)
        assertEquals("Bass Ref Copy", dup.name)
        val renamed = controller.renamePreset(dup.id, "Warm Night")
        assertNotNull(renamed)
        assertEquals("Warm Night", renamed!!.name)

        // Duplicate policy tests
        val incomingDup = MayurPresetCodec.parseFileBytes(
            "dup.json",
            """{"name":"Bass Ref","preamp":-1.5,"parametric":true,"bands":[{"type":3,"frequency":80,"gain":4.0,"q":1.2}]}""".toByteArray()
        )
        val skipSummary = controller.importParsedPresets(incomingDup, 1, DuplicateImportPolicy.SKIP)
        assertEquals(1, skipSummary.skippedDuplicatesCount)
        assertEquals(2, controller.engine.customPresets.value.size)

        val renameSummary = controller.importParsedPresets(incomingDup, 1, DuplicateImportPolicy.RENAME_COPY)
        assertEquals(1, renameSummary.renamedCount)
        assertEquals(3, controller.engine.customPresets.value.size)

        val origId = saved.id
        val replaceSummary = controller.importParsedPresets(incomingDup, 1, DuplicateImportPolicy.REPLACE)
        assertEquals(1, replaceSummary.replacedCount)
        assertTrue("Replacing must preserve existing preset ID", controller.engine.customPresets.value.any { it.id == origId })

        // Deleting one must not affect others
        controller.deleteCustomPreset(renamed.id)
        assertEquals(2, controller.engine.customPresets.value.size)

        // Survives reload
        val reloaded = MayurEqController(ctx)
        assertEquals(2, reloaded.engine.customPresets.value.size)
        assertTrue(reloaded.engine.customPresets.value.any { it.id == origId })

        // FileProvider Share Intent works safely
        val shareRes = runBlocking {
            MayurPresetIoHelper.createShareIntent(ctx, reloaded.engine.customPresets.value, PresetExportFormat.ZIP_MAYUR)
        }
        assertTrue("Share intent creation must succeed: ${shareRes.exceptionOrNull()}", shareRes.isSuccess)
        val (intent, meta) = shareRes.getOrThrow()
        assertEquals(2, meta.exportedCount)
        assertEquals(Intent.ACTION_CHOOSER, intent.action)
    }

    @Test
    fun presetManagerUiOpensSearchesAndDisplaysImportExportActions() {
        val ctx = appContext()
        ctx.getSharedPreferences(MayurEqPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val controller = MayurEqController(ctx)
        controller.saveCustomPreset("Studio Vocals")
        controller.saveCustomPreset("Deep Sub Bass")

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                MayurEqualizerScreen(controller = controller, onBack = {})
            }
        }

        composeRule.onNodeWithTag("mayur_eq_presets_btn").performClick()
        composeRule.onNodeWithTag("mayur_preset_manager_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_preset_import_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_preset_import_folder_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_preset_export_btn").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("mayur_preset_search_input").performTextInput("Vocals")
        composeRule.onNodeWithTag("mayur_preset_list").performScrollToNode(hasText("Studio Vocals"))
        composeRule.onNodeWithText("Studio Vocals").assertIsDisplayed()
    }

    private fun rmsDb(interleavedStereo: FloatArray, startFrame: Int, endFrame: Int): Double {
        var sumSq = 0.0
        var count = 0
        for (f in startFrame until endFrame) {
            val v = interleavedStereo[f * 2].toDouble()
            sumSq += v * v
            count++
        }
        val rms = sqrt((sumSq / count.coerceAtLeast(1)).coerceAtLeast(1e-18))
        return 20.0 * (ln(rms) / ln(10.0))
    }
}
