package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.Song
import data.preferences.BackdropPreferences
import domain.backdrop.AlbumArtPaletteExtractor
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.AudioFeatureAnalyzer
import domain.backdrop.AudioFeatureSnapshot
import domain.backdrop.BackdropCombinationMode
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropScreenId
import domain.backdrop.BuiltInBackdropPresets
import domain.backdrop.DynamicBackdropManager
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.DynamicBackdropSettingsState
import domain.backdrop.ExtractedBackdropPalette
import domain.backdrop.MovementPresetLevel
import domain.backdrop.MusicCharacterProfile
import domain.backdrop.MusicReactiveModulation
import domain.backdrop.MusicReactiveVisualEngine
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropCompositionSeed
import domain.backdrop.BackdropDeviceCapability
import domain.backdrop.BackdropPerformancePreset
import domain.backdrop.PerScreenBackdropSettings
import org.junit.Assert.assertNotEquals
import ui.backdrop.BackdropSharedClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.backdrop.BackdropAdjustmentStudioContent
import ui.backdrop.DynamicBackdropLayer
import ui.backdrop.LocalBackdropMusicReactiveState
import ui.backdrop.ProvideDynamicBackdropState

/**
 * Comprehensive Robolectric verification suite for MAYUR's Artistic Dynamic Album Art Backdrops
 * and Music-Synchronized Visual Effects:
 * 1. Fresh install defaults (Dynamic Backdrop OFF, Music Sync OFF, Auto Music-Style OFF)
 * 2. Master OFF zero-work gating (no rendering, no artwork extraction, no audio analysis) + override preservation
 * 3. All 12 Artistic Album-Art Color Backdrop Styles & 8 Combination Modes
 * 4. AudioFeatureAnalyzer & MusicReactiveVisualEngine (bass/mid/treble/quiet/paused/Reduce Motion/character profiles)
 * 5. All 12 Built-In Artistic Presets & DataStore persistence round-trip of all artistic/movement/per-style fields
 * 6. Live Preview Studio UI (extracted palette strip, artistic styles, split Compare Styles, Music Sync tab)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ArtisticDynamicBackdropTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AlbumArtPaletteExtractor.clearCache()
    }

    private fun testSong(title: String, artist: String = "MAYUR Artist", album: String = "MAYUR Album"): Song = Song(
        id = title.hashCode().toLong(),
        title = title,
        artist = artist,
        album = album,
        albumId = 1L,
        durationMs = 210_000L,
        uri = Uri.parse("content://media/external/audio/media/1"),
        dataPath = "/storage/emulated/0/Music/test.mp3",
        mimeType = "audio/mpeg",
        sizeBytes = 4_000_000L,
        isOnline = false
    )

    @Test
    fun freshInstallDefaults_dynamicBackdropAndMusicSyncAreDisabledByDefault() = runBlocking {
        val defaultCfg = BackdropConfiguration.defaultGlobal()
        assertFalse("Dynamic Backdrop MUST be OFF by default", defaultCfg.enabled)
        assertFalse("Music-Synchronized Movement MUST be OFF by default", defaultCfg.musicSyncEnabled)
        assertFalse("Auto Music-Style Selection MUST be OFF by default", defaultCfg.autoMusicStyleSelection)

        val defaultState = DynamicBackdropSettingsState()
        assertFalse(defaultState.isMasterEnabled)
        assertFalse(defaultState.isAnyMusicSyncEnabled)
        assertFalse(defaultState.resolveForScreen(BackdropScreenId.HOME).enabled)
        assertFalse(defaultState.resolveForScreen(BackdropScreenId.MUSIC_PLAYER).enabled)
        assertFalse(defaultState.resolveForScreen(BackdropScreenId.MUSIC_PLAYER).musicSyncEnabled)

        val prefs = BackdropPreferences(context)
        prefs.resetAllSuspend(clearCustomPresets = true)
        val stored = BackdropPreferences(context).settingsStateFlow.first()
        assertFalse("Fresh persisted state must have Dynamic Backdrop OFF", stored.isMasterEnabled)
        assertFalse("Fresh persisted state must have Music Sync OFF", stored.isAnyMusicSyncEnabled)
    }

    @Test
    fun masterOffGating_rendersNothingSkipsProcessingAndPreservesSavedPerScreenSettings() {
        val savedPlayerConfig = BackdropConfiguration(
            enabled = true,
            combinationMode = BackdropCombinationMode.ALBUM_ART_AURORA,
            artisticStyle = ArtisticBackdropStyle.AURORA_FLOW,
            musicSyncEnabled = true,
            artisticIntensity = 0.84f
        )
        val masterOffState = DynamicBackdropSettingsState(
            globalConfig = BackdropConfiguration.defaultGlobal().copy(enabled = false),
            screenOverrides = mapOf(
                BackdropScreenId.MUSIC_PLAYER.id to PerScreenBackdropSettings(
                    screenId = BackdropScreenId.MUSIC_PLAYER.id,
                    useGlobalSettings = false,
                    config = savedPlayerConfig
                )
            )
        )

        // Master OFF forces resolved effective config to OFF even when a saved screen override exists
        assertFalse(masterOffState.isMasterEnabled)
        assertFalse(masterOffState.isAnyMusicSyncEnabled)
        assertFalse(masterOffState.resolveForScreen(BackdropScreenId.MUSIC_PLAYER).enabled)
        assertFalse(masterOffState.resolveForScreen(BackdropScreenId.MUSIC_PLAYER).musicSyncEnabled)

        // Saved customization is still preserved intact for re-enabling
        val preserved = masterOffState.resolveSavedConfigForScreen(BackdropScreenId.MUSIC_PLAYER)
        assertEquals(BackdropCombinationMode.ALBUM_ART_AURORA, preserved.combinationMode)
        assertEquals(ArtisticBackdropStyle.AURORA_FLOW, preserved.artisticStyle)
        assertTrue(preserved.musicSyncEnabled)

        // Re-enabling master restores saved per-screen settings immediately
        val masterOnState = masterOffState.copy(
            globalConfig = masterOffState.globalConfig.copy(enabled = true)
        )
        assertTrue(masterOnState.isMasterEnabled)
        assertTrue(masterOnState.isAnyMusicSyncEnabled)
        val restored = masterOnState.resolveForScreen(BackdropScreenId.MUSIC_PLAYER)
        assertTrue(restored.enabled)
        assertTrue(restored.musicSyncEnabled)
        assertEquals(ArtisticBackdropStyle.AURORA_FLOW, restored.artisticStyle)

        // DynamicBackdropLayer renders ZERO backdrop nodes when master is OFF
        val offRuntime = DynamicBackdropRuntimeState(
            settings = masterOffState,
            albumArtPalette = ExtractedBackdropPalette.default("off_test")
        )
        composeRule.setContent {
            ProvideDynamicBackdropState(state = offRuntime) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DynamicBackdropLayer(screenId = BackdropScreenId.HOME, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(screenId = BackdropScreenId.MUSIC_PLAYER, modifier = Modifier.fillMaxSize())
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_backdrop_home").assertDoesNotExist()
        composeRule.onNodeWithTag("dynamic_backdrop_music_player").assertDoesNotExist()

        // DynamicBackdropManager stays completely idle when disabled
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val manager = DynamicBackdropManager(context, managerScope)
        assertFalse("Manager must start with processing disabled by default", manager.isBackdropProcessingEnabled)
        manager.onCurrentSongChanged(testSong("Silent Track"))
        assertFalse(manager.isLoadingArtwork.value)
        assertEquals("default", manager.activeArtworkKey.value)
        manager.release()
        managerScope.cancel()

        // MusicReactiveVisualEngine ignores all frames while inactive
        val engine = MusicReactiveVisualEngine()
        assertFalse(engine.isActive)
        engine.onAudioFrame(
            fftBands = FloatArray(32) { 0.9f },
            waveform = FloatArray(64) { 0.8f },
            isPlaying = true,
            song = testSong("Club Anthem"),
            nowMs = 1_000L
        )
        assertEquals(MusicReactiveModulation.IDLE, engine.state.value)
        engine.release()
    }

    @Test
    fun audioFeatureAnalyzerAndEngine_reactToBassMidTreblePauseReduceMotionAndProfiles() {
        val analyzer = AudioFeatureAnalyzer()

        // Bass-heavy frame (first 7 bands hot)
        val bassFft = FloatArray(32) { idx -> if (idx < 7) 0.92f else 0.10f }
        val bassWave = FloatArray(64) { idx -> if (idx % 2 == 0) 0.7f else -0.7f }
        var bassSnap = AudioFeatureSnapshot.SILENT
        repeat(4) {
            bassSnap = analyzer.analyze(bassFft, bassWave, isPlaying = true)
        }
        assertTrue("Bass-heavy frame should produce strong lowEnergy", bassSnap.lowEnergy > 0.55f)
        assertTrue("Bass-heavy frame should dominate highEnergy", bassSnap.lowEnergy > bassSnap.highEnergy * 2f)
        assertTrue(bassSnap.hasLiveSignal)

        // Treble-heavy frame (top 12 bands hot)
        analyzer.reset()
        val trebleFft = FloatArray(32) { idx -> if (idx >= 20) 0.90f else 0.08f }
        val trebleWave = FloatArray(64) { idx -> if (idx % 3 == 0) 0.35f else -0.35f }
        var trebleSnap = AudioFeatureSnapshot.SILENT
        repeat(4) {
            trebleSnap = analyzer.analyze(trebleFft, trebleWave, isPlaying = true)
        }
        assertTrue("Treble-heavy frame should produce strong highEnergy", trebleSnap.highEnergy > 0.55f)
        assertTrue("Treble-heavy frame should exceed lowEnergy", trebleSnap.highEnergy > trebleSnap.lowEnergy * 2f)

        // Pause decays smoothly back to SILENT
        var pausedSnap = trebleSnap
        repeat(24) {
            pausedSnap = analyzer.analyze(FloatArray(32), FloatArray(64), isPlaying = false)
        }
        assertEquals(AudioFeatureSnapshot.SILENT, pausedSnap)

        // Engine active reaction + Reduce Motion & Music Sync OFF clamping
        val engine = MusicReactiveVisualEngine()
        engine.setActive(true)
        engine.onAudioFrame(bassFft, bassWave, isPlaying = true, song = testSong("EDM Bass Drop"), nowMs = 1_000L)
        engine.onAudioFrame(bassFft, bassWave, isPlaying = true, song = testSong("EDM Bass Drop"), nowMs = 1_100L)
        val live = engine.state.value
        assertTrue(live.hasLiveSignal)
        assertEquals(MusicCharacterProfile.ELECTRONIC, live.characterProfile)

        val syncOnConfig = BackdropConfiguration(
            enabled = true,
            musicSyncEnabled = true,
            musicSensitivity = 0.85f,
            movementIntensity = 0.80f,
            bassResponse = 0.90f
        )
        val activeMod = live.resolveForConfig(syncOnConfig, reduceMotion = false)
        assertTrue("Active music sync should produce non-zero bloom boost", activeMod.bloomBoost > 0.1f)
        assertTrue("Active music sync should produce non-zero background pulse", activeMod.backgroundPulse > 0.1f)

        // Reduce motion disables reactive spikes cleanly
        val reducedMod = live.resolveForConfig(syncOnConfig, reduceMotion = true)
        assertEquals(0f, reducedMod.bloomBoost, 0.0001f)
        assertEquals(0f, reducedMod.backgroundPulse, 0.0001f)
        assertEquals(1f, reducedMod.fluidSpeedMultiplier, 0.0001f)

        // Per-screen Reduce Motion override also clamps cleanly
        val overrideReduced = live.resolveForConfig(syncOnConfig.copy(reduceMotionOverride = true), reduceMotion = false)
        assertEquals(0f, overrideReduced.bloomBoost, 0.0001f)
        assertEquals(0f, overrideReduced.waveAmplitudeBoost, 0.0001f)

        // Music Sync OFF clamps cleanly
        val syncOffMod = live.resolveForConfig(syncOnConfig.copy(musicSyncEnabled = false), reduceMotion = false)
        assertEquals(0f, syncOffMod.bloomBoost, 0.0001f)
        assertEquals(0f, syncOffMod.particleActivity, 0.0001f)

        // Character profiles match diverse genres accurately
        assertEquals(MusicCharacterProfile.DEVOTIONAL, MusicReactiveVisualEngine.resolveCharacterProfile(testSong("Morning Bhajan"), bassSnap))
        assertEquals(MusicCharacterProfile.CLASSICAL, MusicReactiveVisualEngine.resolveCharacterProfile(testSong("Moonlight Piano Solo"), bassSnap))
        assertEquals(MusicCharacterProfile.AMBIENT, MusicReactiveVisualEngine.resolveCharacterProfile(testSong("Rain Meditation Soundscape"), bassSnap))
        assertEquals(MusicCharacterProfile.CALM_ACOUSTIC, MusicReactiveVisualEngine.resolveCharacterProfile(testSong("Acoustic Folk Ballad"), bassSnap))
        assertEquals(MusicCharacterProfile.ROMANTIC, MusicReactiveVisualEngine.resolveCharacterProfile(testSong("Ishq Romantic"), bassSnap))
        assertEquals(MusicCharacterProfile.ROCK, MusicReactiveVisualEngine.resolveCharacterProfile(testSong("Stadium Rock Anthem"), bassSnap))

        engine.release()
    }

    @Test
    fun builtInArtisticPresetsAndPersistence_coverAllSixteenStylesAndRoundTripEveryField() = runBlocking {
        assertEquals(16, ArtisticBackdropStyle.entries.size)
        assertEquals(8, BackdropCombinationMode.entries.size)
        assertEquals(16, BuiltInBackdropPresets.artisticPresets.size)
        assertEquals(25, BuiltInBackdropPresets.all.size)

        val artisticNames = BuiltInBackdropPresets.artisticPresets.map { it.name }
        listOf(
            "Cosmic Nebula",
            "Aurora Dream",
            "Fluid Motion",
            "Canvas Motion",
            "Ink Universe",
            "Minimal Ambient",
            "Botanical Glow",
            "Music Energy",
            "Golden Atmosphere",
            "Deep Ocean",
            "Cinematic Depth",
            "Chromatic Pulse",
            "Dreamscape",
            "Neon Flow",
            "Crystal Frost",
            "Musical Flow"
        ).forEach { expected ->
            assertTrue("Missing built-in artistic preset: $expected", expected in artisticNames)
        }

        // Legacy style IDs migrate cleanly without breaking existing saved user configs
        assertEquals(ArtisticBackdropStyle.AURORA_FLOW, ArtisticBackdropStyle.fromId("aurora_art"))
        assertEquals(ArtisticBackdropStyle.FLUID_COLOR_WAVES, ArtisticBackdropStyle.fromId("fluid_color_art"))
        assertEquals(ArtisticBackdropStyle.FLUID_COLOR_WAVES, ArtisticBackdropStyle.fromId("chromatic_waves"))
        assertEquals(ArtisticBackdropStyle.LOTUS_BLOOM, ArtisticBackdropStyle.fromId("liquid_color_bloom"))
        assertEquals(ArtisticBackdropStyle.ENERGY_SPECTRUM, ArtisticBackdropStyle.fromId("spectrum_flow"))
        assertEquals(ArtisticBackdropStyle.CELESTIAL_RINGS, ArtisticBackdropStyle.fromId("particle_art"))
        assertEquals(ArtisticBackdropStyle.FLORAL_GEOMETRY, ArtisticBackdropStyle.fromId("geometric_art"))
        assertEquals(ArtisticBackdropStyle.FIRE_AND_SMOKE, ArtisticBackdropStyle.fromId("cinematic_atmosphere"))
        assertEquals(ArtisticBackdropStyle.LIQUID_MARBLE, ArtisticBackdropStyle.fromId("canvas_art"))

        // Deterministic per-(song, style) procedural composition seeds
        val seedSongA1 = BackdropCompositionSeed.forTrackAndStyle("song_cover_alpha", ArtisticBackdropStyle.COSMIC_FLOW)
        val seedSongA2 = BackdropCompositionSeed.forTrackAndStyle("song_cover_alpha", ArtisticBackdropStyle.COSMIC_FLOW)
        val seedSongB = BackdropCompositionSeed.forTrackAndStyle("song_cover_beta", ArtisticBackdropStyle.COSMIC_FLOW)
        val seedSongADifferentStyle = BackdropCompositionSeed.forTrackAndStyle("song_cover_alpha", ArtisticBackdropStyle.LIQUID_MARBLE)
        assertEquals("Same song + style must stay deterministic", seedSongA1.seedHash, seedSongA2.seedHash)
        assertEquals(seedSongA1.focalX, seedSongA2.focalX, 0.0001f)
        assertNotEquals("Different songs must produce unique compositions", seedSongA1.seedHash, seedSongB.seedHash)
        assertNotEquals("Different styles must produce unique compositions", seedSongA1.seedHash, seedSongADifferentStyle.seedHash)

        // Performance presets & automatic low-capability / power-save device fallback
        val lowPerfCfg = BackdropConfiguration().applyPerformancePreset(BackdropPerformancePreset.LOW)
        val highPerfCfg = BackdropConfiguration().applyPerformancePreset(BackdropPerformancePreset.HIGH)
        assertTrue(highPerfCfg.patternComplexity > lowPerfCfg.patternComplexity)
        assertTrue(highPerfCfg.particleDensity > lowPerfCfg.particleDensity)

        val highProfile = BackdropDeviceCapability.resolveRenderProfile(
            preset = BackdropPerformancePreset.HIGH,
            isLowCapabilityDevice = false,
            isPowerSaveMode = false,
            customComplexity = 0.90f
        )
        val fallbackProfile = BackdropDeviceCapability.resolveRenderProfile(
            preset = BackdropPerformancePreset.HIGH,
            isLowCapabilityDevice = true,
            isPowerSaveMode = false,
            customComplexity = 0.90f
        )
        val powerSaveProfile = BackdropDeviceCapability.resolveRenderProfile(
            preset = BackdropPerformancePreset.HIGH,
            isLowCapabilityDevice = false,
            isPowerSaveMode = true,
            customComplexity = 0.90f
        )
        assertEquals(60, highProfile.targetFps)
        assertTrue(highProfile.allowAdditiveGlow)
        assertEquals(36, fallbackProfile.targetFps)
        assertTrue(fallbackProfile.isLowCapabilityFallback)
        assertTrue(fallbackProfile.detailScale < highProfile.detailScale)
        assertEquals(30, powerSaveProfile.targetFps)
        assertTrue(powerSaveProfile.isLowCapabilityFallback)

        // Shared clock throttles frame intervals and caps resume deltas cleanly
        val clock = BackdropSharedClock(initialPhase = 0.20f)
        clock.advanceFrame(frameNanos = 1_000_000_000L, speedMultiplier = 1f, minIntervalNanos = 33_000_000L)
        assertEquals(0.20f, clock.phase, 0.0001f)
        clock.advanceFrame(frameNanos = 1_010_000_000L, speedMultiplier = 1f, minIntervalNanos = 33_000_000L)
        assertEquals("Sub-interval tick should be throttled", 0.20f, clock.phase, 0.0001f)
        clock.advanceFrame(frameNanos = 1_040_000_000L, speedMultiplier = 1f, minIntervalNanos = 33_000_000L)
        assertTrue("Valid frame interval must advance phase smoothly", clock.phase > 0.20f)
        val phaseBeforeLongPause = clock.phase
        clock.advanceFrame(frameNanos = 15_000_000_000L, speedMultiplier = 1f, minIntervalNanos = 33_000_000L)
        assertTrue("Resuming after pause must cap delta without jumping", (clock.phase - phaseBeforeLongPause) < 0.02f)

        // Test movement presets apply distinct sensitivities
        val lowPreset = BackdropConfiguration().applyMovementPreset(MovementPresetLevel.LOW)
        val highPreset = BackdropConfiguration().applyMovementPreset(MovementPresetLevel.HIGH)
        assertTrue(highPreset.movementIntensity > lowPreset.movementIntensity)
        assertTrue(highPreset.musicSensitivity > lowPreset.musicSensitivity)

        // Round-trip every artistic, combination, movement, performance, and per-style field via DataStore
        val prefs = BackdropPreferences(context)
        prefs.resetAllSuspend(clearCustomPresets = true)

        val richArtistic = BackdropConfiguration(
            enabled = true,
            combinationMode = BackdropCombinationMode.ALBUM_ART_CHROMATIC_WAVES,
            artisticStyle = ArtisticBackdropStyle.FLUID_COLOR_WAVES,
            artisticIntensity = 0.82f,
            artisticBlendIntensity = 0.74f,
            performancePreset = BackdropPerformancePreset.HIGH,
            patternComplexity = 0.88f,
            glowIntensity = 0.79f,
            backgroundDarkness = 0.56f,
            musicSyncEnabled = true,
            autoMusicStyleSelection = true,
            movementPresetLevel = MovementPresetLevel.HIGH,
            reduceMotionOverride = true,
            movementIntensity = 0.88f,
            animationSpeed = 0.86f,
            musicSensitivity = 0.81f,
            bassResponse = 0.92f,
            midrangeResponse = 0.67f,
            trebleResponse = 0.73f,
            beatResponse = 0.85f,
            colorBloomIntensity = 0.79f,
            waveAmplitude = 0.84f,
            particleDensity = 0.69f,
            backgroundDepth = 0.91f,
            slowColorTransitionSpeed = 0.72f,
            animationSmoothness = 0.64f,
            flowSpeed = 0.74f,
            flowDirection = BackdropAnimationDirection.CLOCKWISE,
            fluidSoftness = 0.68f,
            colorBlending = 0.71f,
            auroraRibbonIntensity = 0.76f,
            auroraLayerCount = 6,
            inkDiffusionSpeed = 0.61f,
            inkSpreadRadius = 0.77f,
            inkColorDensity = 0.69f,
            waveCount = 5,
            waveFrequency = 0.66f,
            particleSize = 0.72f,
            cinematicDarkness = 0.63f,
            fractalComplexity = 0.75f,
            presetId = BackdropPresetIds.ART_CHROMATIC_PULSE
        )

        prefs.updateGlobalConfigSuspend { richArtistic }
        prefs.setScreenOverrideSuspend(BackdropScreenId.AUDIO_STUDIO, richArtistic.copy(artisticStyle = ArtisticBackdropStyle.AURORA_FLOW))

        val reloaded = BackdropPreferences(context).settingsStateFlow.first()
        val g = reloaded.globalConfig
        assertTrue(g.enabled)
        assertEquals(BackdropCombinationMode.ALBUM_ART_CHROMATIC_WAVES, g.combinationMode)
        assertEquals(ArtisticBackdropStyle.FLUID_COLOR_WAVES, g.artisticStyle)
        assertEquals(0.82f, g.artisticIntensity, 0.005f)
        assertEquals(0.74f, g.artisticBlendIntensity, 0.005f)
        assertEquals(BackdropPerformancePreset.HIGH, g.performancePreset)
        assertEquals(0.88f, g.patternComplexity, 0.005f)
        assertEquals(0.79f, g.glowIntensity, 0.005f)
        assertEquals(0.56f, g.backgroundDarkness, 0.005f)
        assertTrue(g.musicSyncEnabled)
        assertTrue(g.autoMusicStyleSelection)
        assertEquals(MovementPresetLevel.HIGH, g.movementPresetLevel)
        assertTrue(g.reduceMotionOverride)
        assertEquals(0.88f, g.movementIntensity, 0.005f)
        assertEquals(0.86f, g.animationSpeed, 0.005f)
        assertEquals(0.81f, g.musicSensitivity, 0.005f)
        assertEquals(0.92f, g.bassResponse, 0.005f)
        assertEquals(0.67f, g.midrangeResponse, 0.005f)
        assertEquals(0.73f, g.trebleResponse, 0.005f)
        assertEquals(0.85f, g.beatResponse, 0.005f)
        assertEquals(0.79f, g.colorBloomIntensity, 0.005f)
        assertEquals(0.84f, g.waveAmplitude, 0.005f)
        assertEquals(0.69f, g.particleDensity, 0.005f)
        assertEquals(0.91f, g.backgroundDepth, 0.005f)
        assertEquals(0.72f, g.slowColorTransitionSpeed, 0.005f)
        assertEquals(0.64f, g.animationSmoothness, 0.005f)
        assertEquals(0.74f, g.flowSpeed, 0.005f)
        assertEquals(BackdropAnimationDirection.CLOCKWISE, g.flowDirection)
        assertEquals(0.68f, g.fluidSoftness, 0.005f)
        assertEquals(0.71f, g.colorBlending, 0.005f)
        assertEquals(0.76f, g.auroraRibbonIntensity, 0.005f)
        assertEquals(6, g.auroraLayerCount)
        assertEquals(0.61f, g.inkDiffusionSpeed, 0.005f)
        assertEquals(0.77f, g.inkSpreadRadius, 0.005f)
        assertEquals(0.69f, g.inkColorDensity, 0.005f)
        assertEquals(5, g.waveCount)
        assertEquals(0.66f, g.waveFrequency, 0.005f)
        assertEquals(0.72f, g.particleSize, 0.005f)
        assertEquals(0.63f, g.cinematicDarkness, 0.005f)
        assertEquals(0.75f, g.fractalComplexity, 0.005f)
        assertEquals(ArtisticBackdropStyle.AURORA_FLOW, reloaded.resolveForScreen(BackdropScreenId.AUDIO_STUDIO).artisticStyle)

        prefs.resetAllSuspend(clearCustomPresets = true)
    }

    @Test
    fun allSixteenArtisticStylesAndEightCombinationModes_renderCleanlyInCompose() = runBlocking {
        val src = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 180f, 180f, Paint().apply { color = 0xFF3E6BA8.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "artistic_render_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "artistic_render_cover")
        assertNotNull(display)

        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                    animationEnabled = false,
                    musicSyncEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "artistic_render_cover"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ArtisticBackdropStyle.entries.forEach { style ->
                        DynamicBackdropLayer(
                            screenId = BackdropScreenId.HOME,
                            overrideConfig = BackdropConfiguration(
                                enabled = true,
                                combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                                artisticStyle = style,
                                animationEnabled = false,
                                musicSyncEnabled = false
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    BackdropCombinationMode.entries.forEach { mode ->
                        DynamicBackdropLayer(
                            screenId = BackdropScreenId.MUSIC_PLAYER,
                            overrideConfig = BackdropConfiguration(
                                enabled = true,
                                combinationMode = mode,
                                artisticStyle = ArtisticBackdropStyle.FLUID_COLOR_WAVES,
                                animationEnabled = false,
                                musicSyncEnabled = false
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        ArtisticBackdropStyle.entries.forEach { style ->
            composeRule.onNodeWithTag("dynamic_backdrop_artistic_home_${style.id}").assertIsDisplayed()
        }
        src.recycle()
    }

    @Test
    fun studioUi_artisticStylePaletteStripCompareStylesAndMusicSyncApplyCleanly() = runBlocking {
        val src = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 180f, 180f, Paint().apply { color = 0xFFB04478.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "studio_artistic_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "studio_artistic_cover")
        assertNotNull(display)

        var appliedGlobal: BackdropConfiguration? = null
        val liveFlow = MutableStateFlow(
            MusicReactiveModulation(
                lowEnergy = 0.65f,
                midEnergy = 0.50f,
                highEnergy = 0.42f,
                overallAmplitude = 0.58f,
                hasLiveSignal = true,
                isPlaying = true,
                characterProfile = MusicCharacterProfile.ROMANTIC
            )
        )

        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    combinationMode = BackdropCombinationMode.ALBUM_ART_ONLY,
                    animationEnabled = false,
                    musicSyncEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "studio_artistic_cover",
            activeTrackTitle = "Aurora Horizon",
            activeTrackArtist = "MAYUR"
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalBackdropMusicReactiveState provides liveFlow) {
                ProvideDynamicBackdropState(state = runtime) {
                    BackdropAdjustmentStudioContent(
                        runtimeState = runtime,
                        initialScreenId = null,
                        onApplyGlobal = { appliedGlobal = it },
                        onApplyScreen = { _, _ -> },
                        onResetScreenToGlobal = {},
                        onSaveCustomPreset = { _, _ -> },
                        onDuplicatePreset = {},
                        onRenamePreset = { _, _ -> },
                        onDeletePreset = {},
                        onApplyPresetGlobally = {},
                        onClose = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Palette strip and live preview stage render
        composeRule.onNodeWithTag("studio_live_preview_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_palette_swatch_strip").assertIsDisplayed()

        // Toggle split Compare Styles view on and verify right compare pane renders
        composeRule.onNodeWithTag("studio_compare_styles_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_compare_right_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_compare_styles_button").performClick()
        composeRule.waitForIdle()

        // Select Aurora Flow tile, Album Art + Aurora combination mode, then scroll to High performance preset
        composeRule.onNodeWithTag("studio_artistic_style_aurora_flow").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_combination_mode_${BackdropCombinationMode.ALBUM_ART_AURORA.id}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_performance_preset_${BackdropPerformancePreset.HIGH.id}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Switch to Music Sync category, verify live meter, and enable Music Sync
        composeRule.onNodeWithTag("studio_category_music_sync").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_live_audio_meter").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_music_sync_switch").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Apply changes
        composeRule.onNodeWithTag("studio_apply_button").performClick()
        composeRule.waitForIdle()

        assertNotNull(appliedGlobal)
        assertEquals(ArtisticBackdropStyle.AURORA_FLOW, appliedGlobal!!.artisticStyle)
        assertEquals(BackdropPerformancePreset.HIGH, appliedGlobal!!.performancePreset)
        assertEquals(BackdropCombinationMode.ALBUM_ART_AURORA, appliedGlobal!!.combinationMode)
        assertTrue(appliedGlobal!!.musicSyncEnabled)
        src.recycle()
    }
}
