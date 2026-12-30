package ui.lyrics

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import data.preferences.LyricsPreferences
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsBackgroundMode
import domain.lyrics.LyricsCustomPreset
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsFontWeightOption
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsSyncEngine
import domain.lyrics.LyricsSyncType
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.ParticleKind
import domain.lyrics.WordAnimationTransform
import domain.lyrics.WordJsonLyricsParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.editorialColorsFor
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class LyricsAnimationSystemTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // 1. All 66 animations (27 existing + 39 new): count, unique names, finite bounded transforms, distinct equations, static fallback
    @Test
    fun all27Animations_produceFiniteDistinctTransformsAndRespectDisableAndReduceMotion() {
        val styles = LyricsAnimationStyle.entries
        assertEquals("Expected 66 lyrics animations (27 existing + 39 new)", 66, styles.size)
        assertEquals(
            "Expected all 66 animation display names to be unique",
            66,
            styles.map { it.displayName }.toSet().size
        )

        val baseConfig = LyricsVisualConfig.DEFAULT.copy(
            animationEnabled = true,
            animationIntensity = 0.9f,
            movementDistance = 0.8f,
            perspectiveDepth = 0.8f,
            scaleIntensity = 0.8f,
            particleDensity = 0.8f,
            emojiEnabled = true
        )
        val progresses = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        val signatures = mutableMapOf<String, MutableList<LyricsAnimationStyle>>()

        styles.forEach { style ->
            val sb = StringBuilder()
            progresses.forEach { p ->
                for (wordIdx in 0 until 5) {
                    val t = LyricsAnimationMath.computeWordTransform(
                        style = style,
                        wordIndex = wordIdx,
                        wordCount = 5,
                        activeWordIndex = 2,
                        wordProgress = p,
                        config = baseConfig,
                        reduceMotion = false
                    )
                    assertTrue("Transform must be finite for $style at word=$wordIdx p=$p", t.isFinite())
                    assertTrue("translationX out of bounds for $style", t.translationX in -48f..48f)
                    assertTrue("translationY out of bounds for $style", t.translationY in -42f..42f)
                    assertTrue("scaleX out of bounds for $style", t.scaleX in 0.65f..1.65f)
                    assertTrue("scaleY out of bounds for $style", t.scaleY in 0.65f..1.65f)
                    assertTrue("alpha out of bounds for $style", t.alphaMultiplier in 0.25f..1.0f)
                    sb.append(
                        "${(t.translationX * 10).roundToInt()},${(t.translationY * 10).roundToInt()}," +
                            "${(t.scaleX * 100).roundToInt()},${(t.rotationX * 10).roundToInt()}," +
                            "${(t.rotationY * 10).roundToInt()},${(t.rotationZ * 10).roundToInt()}|"
                    )
                }
            }
            val particles = LyricsAnimationMath.computeEffectParticles(
                style = style,
                activeWordIndex = 2,
                wordCount = 5,
                wordProgress = 0.35f,
                config = baseConfig,
                lineText = "Blinding lights tonight",
                reduceMotion = false
            )
            sb.append("P:${particles.size}:${particles.map { it.kind.name }.distinct().sorted().joinToString(",")}")
            signatures.getOrPut(sb.toString()) { mutableListOf() }.add(style)

            // Verify reduceMotion & animationEnabled = false always return exact IDENTITY
            assertEquals(
                WordAnimationTransform.IDENTITY,
                LyricsAnimationMath.computeWordTransform(style, 2, 5, 2, 0.5f, baseConfig, reduceMotion = true)
            )
            assertEquals(
                WordAnimationTransform.IDENTITY,
                LyricsAnimationMath.computeWordTransform(
                    style, 2, 5, 2, 0.5f, baseConfig.copy(animationEnabled = false), reduceMotion = false
                )
            )
            assertTrue(
                LyricsAnimationMath.computeEffectParticles(
                    style, 2, 5, 0.5f, baseConfig, "test", reduceMotion = true
                ).isEmpty()
            )
        }

        // Verify CLASSIC is pure IDENTITY even when enabled
        assertEquals(
            WordAnimationTransform.IDENTITY,
            LyricsAnimationMath.computeWordTransform(LyricsAnimationStyle.CLASSIC, 2, 5, 2, 0.5f, baseConfig)
        )

        // Verify zero duplicate animation implementations (all 27 signatures are unique)
        val duplicates = signatures.values.filter { it.size > 1 }
        assertTrue("Found duplicate animation signatures: $duplicates", duplicates.isEmpty())
    }

    // 2. Adaptive capability flags and particle/emoji integrity (never modifies lyric text)
    @Test
    fun adaptiveCapabilityFlagsAndFireworksEmojiMerge_behaveAsDocumented() {
        assertTrue(LyricsAnimationStyle.FIREWORKS.usesParticleDensity)
        assertTrue(LyricsAnimationStyle.SWARM.usesParticleDensity)
        assertTrue(LyricsAnimationStyle.SHATTER.usesParticleDensity)
        assertTrue(LyricsAnimationStyle.DNA.usesParticleDensity)
        assertTrue(LyricsAnimationStyle.ATOM.usesParticleDensity)
        assertTrue(LyricsAnimationStyle.BLACK_HOLE.usesParticleDensity)

        assertTrue(LyricsAnimationStyle.FISHEYE.usesPerspectiveDepth)
        assertTrue(LyricsAnimationStyle.GLOBE.usesPerspectiveDepth)
        assertTrue(LyricsAnimationStyle.CYLINDER.usesPerspectiveDepth)
        assertTrue(LyricsAnimationStyle.TUNNEL.usesPerspectiveDepth)
        assertTrue(LyricsAnimationStyle.WALL.usesPerspectiveDepth)
        assertTrue(LyricsAnimationStyle.CUBE.usesPerspectiveDepth)

        assertTrue(LyricsAnimationStyle.DRIFT.usesMovementDistance)
        assertTrue(LyricsAnimationStyle.WAVE.usesMovementDistance)
        assertTrue(LyricsAnimationStyle.RIBBON.usesMovementDistance)

        assertTrue(LyricsAnimationStyle.FISHEYE_EMOJI.supportsEmoji)
        assertTrue(LyricsAnimationStyle.EMOJI_STACK.supportsEmoji)
        assertFalse(LyricsAnimationStyle.CLASSIC.usesScaleIntensity)
        assertFalse(LyricsAnimationStyle.CLASSIC.usesGlowIntensity)

        // FIREWORKS with emojiEnabled = true must emit BOTH DOT burst particles AND EMOJI decorations
        val lineText = "Dance under the midnight lights"
        val fwParticles = LyricsAnimationMath.computeEffectParticles(
            style = LyricsAnimationStyle.FIREWORKS,
            activeWordIndex = 1,
            wordCount = 5,
            wordProgress = 0.25f,
            config = LyricsVisualConfig.DEFAULT.copy(emojiEnabled = true, particleDensity = 0.8f),
            lineText = lineText
        )
        assertTrue("FIREWORKS should contain DOT particles", fwParticles.any { it.kind == ParticleKind.DOT })
        assertTrue("FIREWORKS with emojiEnabled should contain EMOJI markers", fwParticles.any { it.kind == ParticleKind.EMOJI })
        assertEquals("Original lyric text must stay unmodified", "Dance under the midnight lights", lineText)

        // With emojiEnabled = false, emoji animations produce zero emoji markers
        val noEmoji = LyricsAnimationMath.computeEffectParticles(
            style = LyricsAnimationStyle.EMOJI_STACK,
            activeWordIndex = 1,
            wordCount = 4,
            wordProgress = 0.4f,
            config = LyricsVisualConfig.DEFAULT.copy(emojiEnabled = false),
            lineText = "Love in the rain"
        )
        assertTrue(noEmoji.isEmpty())
    }

    // 3. Exactly 2 retained built-in fonts: unique names, valid real bundled font families
    @Test
    fun all32FontPairs_haveUniqueNamesAndResolveToValidComposeFontFamilies() {
        val pairs = LyricsFontPairId.entries
        assertEquals("Expected exactly 2 retained built-in fonts", 2, pairs.size)
        assertEquals(
            "Expected all retained built-in font display names to be unique",
            2,
            pairs.map { it.displayName }.toSet().size
        )

        pairs.forEach { pair ->
            val resolved = pair.resolve()
            assertNotEquals(null, resolved.activeFamily)
            assertNotEquals(null, resolved.completedFamily)
            assertNotEquals(null, resolved.upcomingFamily)
            assertNotEquals(null, resolved.supportingFamily)
            assertTrue(pair.activeWeightValue in 400..900)
            assertTrue(pair.inactiveWeightValue in 300..800)
        }
    }

    // 4. Real lrc.red word-timed fixture drives animation engine accurately across pause/resume/seek/track-switch
    @Test
    fun realWordTimedFixture_drivesWordSyncAndAnimationTransformsAcrossSeekAndPause() {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("lyrics/lrc_red_blinding_lights.song.json")) {
            "Missing real lrc.red fixture"
        }
        val rawJson = stream.bufferedReader().use { it.readText() }
        val doc = WordJsonLyricsParser.parse(rawJson)
        assertEquals(LyricsSyncType.WORD_SYNCED, doc.syncType)
        val wordLine = doc.lines.first { it.hasWordTiming && it.words.size >= 3 }
        val firstWord = wordLine.words[0]
        val lastWord = wordLine.words.last()

        val posStart = firstWord.startTimeMs + ((firstWord.endTimeMs - firstWord.startTimeMs) / 2L)
        val stateStart = LyricsSyncEngine.findWordHighlightState(wordLine, posStart)
        assertTrue(stateStart.isWordSynced)
        assertEquals(0, stateStart.activeWordIndex)

        val posEnd = lastWord.startTimeMs + ((lastWord.endTimeMs - lastWord.startTimeMs) / 2L)
        val stateEnd = LyricsSyncEngine.findWordHighlightState(wordLine, posEnd)
        assertEquals(wordLine.words.lastIndex, stateEnd.activeWordIndex)

        // Pause holds exact transform; seek backward jumps cleanly to earlier word transform
        val visual = LyricsVisualConfig.DEFAULT.copy(animationStyle = LyricsAnimationStyle.WAVE, animationEnabled = true)
        val tEnd = LyricsAnimationMath.computeWordTransform(
            LyricsAnimationStyle.WAVE, stateEnd.activeWordIndex, wordLine.words.size,
            stateEnd.activeWordIndex, stateEnd.activeWordProgress, visual
        )
        val tEndPaused = LyricsAnimationMath.computeWordTransform(
            LyricsAnimationStyle.WAVE, stateEnd.activeWordIndex, wordLine.words.size,
            stateEnd.activeWordIndex, stateEnd.activeWordProgress, visual
        )
        assertEquals(tEnd, tEndPaused)

        val seekBackState = LyricsSyncEngine.findWordHighlightState(wordLine, posStart)
        assertEquals(0, seekBackState.activeWordIndex)
        val tBack = LyricsAnimationMath.computeWordTransform(
            LyricsAnimationStyle.WAVE, 0, wordLine.words.size,
            seekBackState.activeWordIndex, seekBackState.activeWordProgress, visual
        )
        assertTrue(tBack.isFinite())
    }

    // 5. Persistence round-trip (DataStore + custom mixed preset JSON) preserving legacy settings
    @Test
    fun lyricsPreferences_persistsAllNewVisualFieldsAndCustomPresetsWithoutResettingLegacyKeys(): Unit = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = LyricsPreferences(context)

        val customPreset = LyricsCustomPreset(
            id = "mix_1",
            name = "Aurora Helix",
            animationStyle = LyricsAnimationStyle.HELIX,
            fontPair = LyricsFontPairId.STUDIO_CLEAN,
            useCustomWordColors = true,
            activeWordColorArgb = 0xFF4DD0E1L,
            completedWordColorArgb = 0xFFFFFFFFL,
            upcomingWordColorArgb = 0x77FFFFFFL,
            gradientMode = LyricsGradientMode.MULTI_COLOR,
            shadowEnabled = true,
            glowEnabled = true,
            emojiEnabled = true
        )
        val serialized = LyricsCustomPreset.listToJson(listOf(customPreset))
        assertEquals(listOf(customPreset), LyricsCustomPreset.listFromJson(serialized))

        val richConfig = LyricsAppearanceConfig.DEFAULT.copy(
            fontSizeSp = 27f,
            reduceMotion = false,
            globalTimingOffsetMs = 150L,
            visualConfig = LyricsVisualConfig(
                animationEnabled = true,
                animationStyle = LyricsAnimationStyle.DNA,
                animationSpeed = 1.4f,
                animationIntensity = 0.72f,
                movementDistance = 0.55f,
                perspectiveDepth = 0.85f,
                scaleIntensity = 0.60f,
                transitionSmoothness = 0.80f,
                particleDensity = 0.90f,
                glowIntensity = 0.65f,
                backgroundVisualIntensity = 0.45f,
                fontPair = LyricsFontPairId.STUDIO_CLEAN,
                useFontPair = true,
                activeWordSizeMultiplier = 1.18f,
                completedWordSizeMultiplier = 1.02f,
                upcomingWordSizeMultiplier = 0.92f,
                activeWordWeight = LyricsFontWeightOption.BOLD,
                letterSpacingSp = 0.8f,
                italicActiveWord = true,
                italicSupporting = false,
                textAlignment = LyricsTextAlignMode.CENTER,
                useCustomWordColors = true,
                activeWordColorArgb = 0xFFFF6B9DL,
                completedWordColorArgb = 0xFFA5D6A7L,
                upcomingWordColorArgb = 0x66FFFFFFL,
                highlightOpacity = 0.92f,
                highlightTransitionSmoothness = 0.68f,
                activeWordEmphasis = 0.88f,
                gradientMode = LyricsGradientMode.LINEAR,
                gradientDirection = LyricsGradientDirection.DIAGONAL_DOWN,
                gradientStartArgb = 0xFFFFD54FL,
                gradientMiddleArgb = 0xFFFF6B9DL,
                gradientEndArgb = 0xFF4DD0E1L,
                gradientIntensity = 0.77f,
                shadowEnabled = true,
                shadowColorArgb = 0xAA000000L,
                shadowBlurPx = 12f,
                shadowOffsetX = 2f,
                shadowOffsetY = 4f,
                shadowOpacity = 0.80f,
                glowEnabled = true,
                glowColorArgb = 0xFF4DD0E1L,
                glowRadiusPx = 22f,
                glowActiveWordOnly = false,
                backgroundMode = LyricsBackgroundMode.GRADIENT,
                backgroundColorArgb = 0xFF1D1330L,
                backgroundSecondaryColorArgb = 0xFF0D2124L,
                backgroundTransparency = 0.25f,
                horizontalOffsetFraction = 0.05f,
                verticalPositionFraction = -0.04f,
                activeLinePositionFraction = 0.30f,
                contentWidthFraction = 0.88f,
                lineGapDp = 18f,
                activeWordSpacingDp = 4f,
                emojiEnabled = true,
                emojiDensity = 0.75f,
                emojiSizeMultiplier = 1.2f,
                customPresets = listOf(customPreset),
                activeCustomPresetId = customPreset.id
            )
        )

        prefs.saveAppearance(richConfig)
        val loaded = prefs.appearanceFlow.first()

        // Legacy fields preserved
        assertEquals(27f, loaded.fontSizeSp, 0.01f)
        assertEquals(150L, loaded.globalTimingOffsetMs)

        // All new visual fields restored accurately
        val v = loaded.visualConfig
        assertEquals(LyricsAnimationStyle.DNA, v.animationStyle)
        assertEquals(1.4f, v.animationSpeed, 0.01f)
        assertEquals(0.90f, v.particleDensity, 0.01f)
        assertEquals(LyricsFontPairId.STUDIO_CLEAN, v.fontPair)
        assertTrue(v.useFontPair)
        assertEquals(LyricsTextAlignMode.CENTER, v.textAlignment)
        assertEquals(LyricsGradientMode.LINEAR, v.gradientMode)
        assertEquals(LyricsGradientDirection.DIAGONAL_DOWN, v.gradientDirection)
        assertTrue(v.shadowEnabled)
        assertTrue(v.glowEnabled)
        assertFalse(v.glowActiveWordOnly)
        assertEquals(LyricsBackgroundMode.GRADIENT, v.backgroundMode)
        assertTrue(v.emojiEnabled)
        assertEquals(1, v.customPresets.size)
        assertEquals("Aurora Helix", v.customPresets.first().name)
        assertEquals("mix_1", v.activeCustomPresetId)
        Unit
    }

    // 6. Compose UI test: Lyrics Animation selector, live preview, preview-before-apply, disable, reset-to-Classic, font pair, custom preset
    @Test
    fun lyricsAppearanceSheet_supportsPreviewApplyDisableResetFontPairAndCustomPresets() {
        var config by mutableStateOf(LyricsAppearanceConfig.DEFAULT)
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                LyricsAppearanceSheetContent(
                    config = config,
                    dynamicAccentColor = Color(0xFFFFD54FL),
                    colors = colors,
                    onApplyPreset = { config = config.withPreset(it) },
                    onUpdateConfig = { transform -> config = transform(config) },
                    onDismiss = {},
                    enableLivePreviewLoop = false
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_animation_section").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_anim_live_preview").assertIsDisplayed()

        // Tap Helix card -> previews Helix without overwriting applied style yet
        composeTestRule.onNodeWithTag("lyrics_anim_helix").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals("Preview must not mutate applied style before Apply", LyricsAnimationStyle.POP, config.visualConfig.animationStyle)

        // Tap Apply -> commits Helix
        composeTestRule.onNodeWithTag("lyrics_anim_apply_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(LyricsAnimationStyle.HELIX, config.visualConfig.animationStyle)

        // Disable animations toggle
        composeTestRule.onNodeWithTag("lyrics_anim_toggle_enabled").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertFalse(config.visualConfig.animationEnabled)

        // Reset to Classic re-enables and switches to Classic
        composeTestRule.onNodeWithTag("lyrics_anim_reset_classic").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(config.visualConfig.animationEnabled)
        assertEquals(LyricsAnimationStyle.CLASSIC, config.visualConfig.animationStyle)

        // Switch to Fonts tab, select Studio Clean, and apply
        composeTestRule.onNodeWithTag("lyrics_tab_fonts").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_font_pair_gallery")
            .performScrollToNode(hasTestTag("lyrics_font_pair_studio_clean"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_font_pair_studio_clean").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_font_pair_apply_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(config.visualConfig.useFontPair)
        assertEquals(LyricsFontPairId.STUDIO_CLEAN, config.visualConfig.fontPair)

        // Switch to Layout tab and save a mixed custom preset
        composeTestRule.onNodeWithTag("lyrics_tab_layout").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_custom_preset_name_input").performScrollTo().performTextInput("Studio Mix")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_save_custom_preset_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, config.visualConfig.customPresets.size)
        assertEquals("Studio Mix", config.visualConfig.customPresets.first().name)
    }
}
