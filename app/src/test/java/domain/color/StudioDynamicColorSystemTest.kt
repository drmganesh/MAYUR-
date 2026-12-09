package domain.color

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.ColorUtils
import com.example.equalizer.AdaptiveEqualizerSettings
import com.example.equalizer.autoeq.AutoEqCatalog
import com.example.equalizer.autoeq.AutoEqState
import com.example.model.Cinematic8DConfig
import com.example.model.Song
import com.example.model.Spatial360Config
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialTelemetry
import com.example.ui.equalizer.EqualizerConsoleScaffold
import data.cache.AlbumColorCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.audiostudio.SpatialAudioConsoleScaffold
import ui.theme.LocalStudioDynamicColors
import ui.theme.ProvideStudioDynamicColors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioDynamicColorSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val amoledBg = AndroidColor.BLACK
    private val cardBg = StudioDynamicColorPalette.BaseCharcoalCard.toArgb()
    private val whiteText = AndroidColor.WHITE

    @Before
    fun setUp() {
        StudioDynamicColorRepository.clearCache()
        AlbumColorCache.clear()
    }

    private fun createArtworkBitmap(primaryHex: Int, secondaryHex: Int): Bitmap {
        val w = 128
        val h = 128
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = if (x >= 64 && y >= 64) secondaryHex else primaryHex
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun assertAmoledReadable(palette: StudioDynamicColorPalette, label: String) {
        val accents = listOf(
            "primary" to palette.primaryAccent,
            "secondary" to palette.secondaryAccent,
            "supporting" to palette.supportingAccent,
            "highlight" to palette.highlightColor,
            "limiter" to palette.limiterAccent,
            "volume" to palette.volumeAccent
        )
        for ((role, color) in accents) {
            val argb = color.toArgb()
            val contrastOnBlack = ColorUtils.calculateContrast(argb, amoledBg)
            val contrastOnCard = ColorUtils.calculateContrast(argb, cardBg)
            assertTrue(
                "$label $role contrast on AMOLED black was $contrastOnBlack (< 5.0)",
                contrastOnBlack >= 5.0
            )
            assertTrue(
                "$label $role contrast on charcoal card was $contrastOnCard (< 4.5)",
                contrastOnCard >= 4.5
            )
        }
        // Dark surface tint must remain dark enough for crisp white text (> 10:1)
        val textOnTint = ColorUtils.calculateContrast(whiteText, palette.darkSurfaceTint.toArgb())
        assertTrue(
            "$label white text contrast on darkSurfaceTint was $textOnTint (< 10.0)",
            textOnTint >= 10.0
        )
        // On-accent contrast for switch thumbs/buttons
        val onPrimaryContrast = ColorUtils.calculateContrast(
            palette.onPrimaryAccent.toArgb(),
            palette.primaryAccent.toArgb()
        )
        assertTrue(
            "$label onPrimaryAccent contrast was $onPrimaryContrast (< 4.5)",
            onPrimaryContrast >= 4.5
        )
    }

    @Test
    fun vibrantArtworkExtractsDistinctAmoledReadablePalettes() = runBlocking {
        val redArt = createArtworkBitmap(0xFFE53935.toInt(), 0xFFFF8F00.toInt())
        val blueArt = createArtworkBitmap(0xFF1E40AF.toInt(), 0xFF06B6D4.toInt())
        val purpleArt = createArtworkBitmap(0xFF9333EA.toInt(), 0xFFEC4899.toInt())

        val redPalette = StudioDynamicColorRepository.extractFromBitmap(redArt, "art_red")
        val bluePalette = StudioDynamicColorRepository.extractFromBitmap(blueArt, "art_blue")
        val purplePalette = StudioDynamicColorRepository.extractFromBitmap(purpleArt, "art_purple")

        assertFalse(redPalette.isFallback)
        assertFalse(bluePalette.isFallback)
        assertFalse(purplePalette.isFallback)

        assertAmoledReadable(redPalette, "Red Artwork")
        assertAmoledReadable(bluePalette, "Blue Artwork")
        assertAmoledReadable(purplePalette, "Purple Artwork")

        // Distinct artwork must produce distinct studio accents
        assertNotEquals(redPalette.primaryAccent, bluePalette.primaryAccent)
        assertNotEquals(bluePalette.primaryAccent, purplePalette.primaryAccent)

        // Primary and secondary accents must stay visually distinct (hue separation)
        val pHsl = FloatArray(3)
        val sHsl = FloatArray(3)
        ColorUtils.colorToHSL(bluePalette.primaryAccent.toArgb(), pHsl)
        ColorUtils.colorToHSL(bluePalette.secondaryAccent.toArgb(), sHsl)
        val hueSep = StudioDynamicColorGenerator.circularHueDistance(pHsl[0], sHsl[0])
        assertTrue("Expected hue separation >= 25° between primary & secondary, got $hueSep", hueSep >= 25f)

        redArt.recycle()
        blueArt.recycle()
        purpleArt.recycle()
    }

    @Test
    fun monochromeWhiteBlackAndGreyArtworkStayReadableOnAmoled() = runBlocking {
        val whiteArt = createArtworkBitmap(0xFFFFFFFF.toInt(), 0xFFF2F2F2.toInt())
        val blackArt = createArtworkBitmap(0xFF050505.toInt(), 0xFF141414.toInt())
        val greyArt = createArtworkBitmap(0xFF7A7A7A.toInt(), 0xFF4F4F4F.toInt())

        val whitePalette = StudioDynamicColorRepository.extractFromBitmap(whiteArt, "art_white")
        val blackPalette = StudioDynamicColorRepository.extractFromBitmap(blackArt, "art_black")
        val greyPalette = StudioDynamicColorRepository.extractFromBitmap(greyArt, "art_grey")

        assertTrue("Expected monochrome for whiteArt, got $whitePalette", whitePalette.isMonochromeSource)
        assertTrue("Expected monochrome for blackArt, got $blackPalette", blackPalette.isMonochromeSource)
        assertTrue("Expected monochrome for greyArt, got $greyPalette", greyPalette.isMonochromeSource)

        assertAmoledReadable(whitePalette, "White Monochrome")
        assertAmoledReadable(blackPalette, "Black Monochrome")
        assertAmoledReadable(greyPalette, "Grey Monochrome")

        whiteArt.recycle()
        blackArt.recycle()
        greyArt.recycle()
    }

    @Test
    fun missingOrRecycledArtworkFallsBackToDefaultStudioPalette() = runBlocking {
        val nullResult = StudioDynamicColorRepository.extractFromBitmap(null, "missing_key")
        assertTrue(nullResult.isFallback)
        assertEquals(StudioDynamicColorPalette.default(), nullResult)

        val recycledBmp = createArtworkBitmap(0xFF00C853.toInt(), 0xFF00E5FF.toInt())
        recycledBmp.recycle()
        val recycledResult = StudioDynamicColorRepository.extractFromBitmap(recycledBmp, "recycled_key")
        assertTrue(recycledResult.isFallback)
        assertEquals(StudioDynamicColorPalette.default(), recycledResult)

        assertEquals(
            StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY,
            StudioDynamicColorRepository.buildArtworkKey(null)
        )
    }

    @Test
    fun repositoryCachesPalettesAndSharesArtworkKeysAcrossSameAlbum() = runBlocking {
        val songA = Song(
            id = 101L,
            title = "Track 1",
            artist = "Artist",
            album = "Shared Album",
            albumId = 777L,
            durationMs = 200_000L,
            uri = Uri.EMPTY,
            dataPath = "",
            mimeType = "audio/mpeg",
            sizeBytes = 4_000_000L
        )
        val songB = songA.copy(id = 102L, title = "Track 2")
        assertEquals(
            StudioDynamicColorRepository.buildArtworkKey(songA),
            StudioDynamicColorRepository.buildArtworkKey(songB)
        )

        val artKey = StudioDynamicColorRepository.buildArtworkKey(songA)
        val bmp = createArtworkBitmap(0xFFFF5722.toInt(), 0xFFFFC107.toInt())
        val first = StudioDynamicColorRepository.extractFromBitmap(bmp, artKey)
        val cached = StudioDynamicColorRepository.getCachedPalette(artKey)
        val second = StudioDynamicColorRepository.extractFromBitmap(bmp, artKey)

        assertNotNull(cached)
        assertSame("Second extraction should return exact cached instance", first, second)
        assertSame(first, cached)
        bmp.recycle()
    }

    @Test
    fun equalizerAndAudioStudioShareExactPaletteAcrossTrackChangesWithoutAffectingDsp() {
        val redBmp = createArtworkBitmap(0xFFE53935.toInt(), 0xFFFF9800.toInt())
        val cyanBmp = createArtworkBitmap(0xFF0284C7.toInt(), 0xFF14B8A6.toInt())
        val redPalette = runBlocking { StudioDynamicColorRepository.extractFromBitmap(redBmp, "track_red") }
        val cyanPalette = runBlocking { StudioDynamicColorRepository.extractFromBitmap(cyanBmp, "track_cyan") }
        val defaultPalette = StudioDynamicColorPalette.default()

        var activePalette by mutableStateOf(redPalette)
        val initialBands = floatArrayOf(3f, 2f, 1f, 0f, -1f, 0f, 1.5f, 2.5f, 3f, 1f)
        var eqSettings by mutableStateOf(
            AdaptiveEqualizerSettings(
                isEnabled = true,
                customBands = initialBands.copyOf(),
                bassDb = 4.5f,
                trebleDb = 2.0f,
                compressorEnabled = true
            )
        )
        var c8dConfig by mutableStateOf(Cinematic8DConfig(enabled = true, rotationSpeed = 0.65f))
        var s360Config by mutableStateOf(Spatial360Config(enabled = false, spatialIntensity = 0.8f))

        var eqObservedPalette: StudioDynamicColorPalette? = null
        var studioObservedPalette: StudioDynamicColorPalette? = null

        composeRule.setContent {
            ProvideStudioDynamicColors(palette = activePalette, animationDurationMs = 150) {
                Column {
                    eqObservedPalette = LocalStudioDynamicColors.current
                    EqualizerConsoleScaffold(
                        settings = eqSettings,
                        responseCurve = FloatArray(64),
                        autoEqResponseCurve = FloatArray(64),
                        autoEqState = AutoEqState(),
                        autoEqCatalog = AutoEqCatalog(
                            schemaVersion = 1,
                            repositoryUrl = "",
                            commitSha = "test1234",
                            commitDate = "2026-01-01",
                            licenseNotice = "",
                            profiles = emptyList()
                        ),
                        autoHeadroomDb = 0f,
                        dynamicOffsets = FloatArray(10),
                        compressorGrDb = 0f,
                        limiterGrDb = 0f,
                        customPresets = emptyList(),
                        playbackSpeed = 1f,
                        connectedDevice = "Headphones",
                        globalBypass = false,
                        onBack = {},
                        onMasterEnabledChange = { eqSettings = eqSettings.copy(isEnabled = it) },
                        onModeChange = {},
                        onBandChange = { idx, gain ->
                            val next = eqSettings.customBands.copyOf()
                            next[idx] = gain
                            eqSettings = eqSettings.copy(customBands = next)
                        },
                        onPreampChange = {},
                        onBassChange = { eqSettings = eqSettings.copy(bassDb = it) },
                        onTrebleChange = { eqSettings = eqSettings.copy(trebleDb = it) },
                        onDynamicPadChange = { _, _ -> },
                        onMacroProfileChange = {},
                        onSelectPreset = {},
                        onSelectCustom = {},
                        onSaveCustomPreset = {},
                        onApplyCustomPreset = {},
                        onDeleteCustomPreset = {},
                        onResetFlat = {},
                        onResetAllEffects = {},
                        onPlaybackSpeedChange = {},
                        onAutoEqEnabledChange = {},
                        onSelectAutoEqProfile = {},
                        onSelectAutoEqTarget = {},
                        onResetAutoEq = {},
                        onSearchAutoEqProfiles = { _, _ -> emptyList() },
                        onCompressorEnabledChange = {},
                        onCompressorAttackChange = {},
                        onCompressorReleaseChange = {},
                        onCompressorRatioChange = {},
                        onCompressorSidechainFreqChange = {},
                        onCompressorThresholdChange = {},
                        onCompressorGainChange = {},
                        onResetCompressor = {},
                        onBalanceChange = {},
                        onOutputVolumeChange = {},
                        onResetBalanceAndVolume = {},
                        onFilterEnabledChange = {},
                        onFilterTypeChange = {},
                        onFilterCutoffChange = {},
                        onFilterQChange = {},
                        onFilterDampingChange = {},
                        onResetFilter = {},
                        onReverbEnabledChange = {},
                        onReverbRoomSizeChange = {},
                        onReverbPreDelayMsChange = {},
                        onReverbPreDelayMixChange = {},
                        onReverbMixChange = {},
                        onReverbDampingChange = {},
                        onStereoExpansionChange = {},
                        onResetReverbSpatial = {},
                        onEffectFadeMsChange = {},
                        onLimiterEnabledChange = {},
                        onLimiterThresholdChange = {},
                        onLimiterAttackChange = {},
                        onLimiterReleaseChange = {},
                        onResetLimiter = {}
                    )

                    studioObservedPalette = LocalStudioDynamicColors.current
                    SpatialAudioConsoleScaffold(
                        globalBypass = false,
                        cinematic8dConfig = c8dConfig,
                        spatial360Config = s360Config,
                        spatialTelemetry = SpatialTelemetry(),
                        legacySpatialConfig = SpatialAudioConfig(),
                        bassBoost = 350,
                        reverbPreset = 0,
                        connectedDevice = "Headphones",
                        isTws = true,
                        dspDiagnostic = null,
                        onToggleGlobalBypass = {},
                        onUpdateCinematic8d = { c8dConfig = it },
                        onToggleCinematic8dPause = {},
                        onResetCinematic8d = {},
                        onUpdateSpatial360 = { s360Config = it },
                        onResetSpatial360 = {},
                        onUpdateLegacyBalance = {},
                        onResetDualEarbudBalance = {},
                        onSetBassBoost = {},
                        onSetReverbPreset = {},
                        onOpenEqualizer = {},
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eq_console_root").assertIsDisplayed()
        assertEquals(eqObservedPalette, studioObservedPalette)
        assertEquals("track_red", eqObservedPalette?.artworkKey)
        assertEquals(redPalette.primaryAccent, eqObservedPalette?.primaryAccent)

        // Track changes to Cyan artwork -> both screens smoothly transition to exact same palette
        activePalette = cyanPalette
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(eqObservedPalette, studioObservedPalette)
        assertEquals("track_cyan", eqObservedPalette?.artworkKey)
        assertEquals(cyanPalette.primaryAccent, eqObservedPalette?.primaryAccent)

        // Track changes to missing artwork -> both screens gracefully revert to MAYUR default palette
        activePalette = defaultPalette
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(eqObservedPalette, studioObservedPalette)
        assertTrue(eqObservedPalette?.isFallback == true)
        assertEquals(StudioDynamicColorPalette.DefaultPrimary, eqObservedPalette?.primaryAccent)

        // Verify ZERO audio/DSP parameter side effects across all palette changes
        assertTrue(eqSettings.customBands.contentEquals(initialBands))
        assertEquals(4.5f, eqSettings.bassDb, 0.001f)
        assertEquals(2.0f, eqSettings.trebleDb, 0.001f)
        assertTrue(eqSettings.compressorEnabled)
        assertTrue(c8dConfig.enabled)
        assertEquals(0.65f, c8dConfig.rotationSpeed, 0.001f)
        assertEquals(0.8f, s360Config.spatialIntensity, 0.001f)

        redBmp.recycle()
        cyanBmp.recycle()
    }
}
