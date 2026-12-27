package domain.lyrics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import data.lyrics.LyricsCustomFontManager
import data.preferences.LyricsPreferences
import domain.story.StoryProject
import domain.story.StoryTypographyConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.lyrics.LyricsCustomFontsSection
import ui.lyrics.LyricsWordCapitalizationSection
import ui.theme.EditorialColors
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LyricsCustomFontsAndCapitalizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun wordCapitalization_transformsCoreModesAndPreservesOriginal() {
        val sample = "I love Music every day"
        assertEquals(sample, applyWordCapitalization(sample, LyricsWordCapitalization.ORIGINAL, locale = Locale.US))
        assertEquals("I LOVE MUSIC EVERY DAY", applyWordCapitalization(sample, LyricsWordCapitalization.UPPERCASE, locale = Locale.US))
        assertEquals("I Love Music Every Day", applyWordCapitalization(sample, LyricsWordCapitalization.TITLE_CASE, locale = Locale.US))
        assertEquals("i love music every day", applyWordCapitalization(sample, LyricsWordCapitalization.LOWERCASE, locale = Locale.US))
    }

    @Test
    fun wordCapitalization_handlesContractionsPunctuationSyllablesAndUnicode() {
        assertEquals(
            "Don't Stop, It's Rock-N-Roll! (\"Yeah\") ",
            applyWordCapitalization("don't stop, it's rock-n-roll! (\"yeah\") ", LyricsWordCapitalization.TITLE_CASE, locale = Locale.US)
        )
        // Multi-syllable chunk safety: continuation syllable must NOT capitalize mid-word
        val part1 = applyWordCapitalization("beau", LyricsWordCapitalization.TITLE_CASE, capitalizeFirstLetter = true, locale = Locale.US)
        val part2 = applyWordCapitalization("tiful ", LyricsWordCapitalization.TITLE_CASE, capitalizeFirstLetter = false, locale = Locale.US)
        assertEquals("Beautiful ", part1 + part2)

        // Indic script safety (Devanagari & Odia remain intact across all modes)
        val indic = "स्वर संगीत · ସଙ୍ଗୀତ"
        assertEquals(indic, applyWordCapitalization(indic, LyricsWordCapitalization.UPPERCASE, locale = Locale.US))
        assertEquals(indic, applyWordCapitalization(indic, LyricsWordCapitalization.TITLE_CASE, locale = Locale.US))
        assertEquals(indic, applyWordCapitalization(indic, LyricsWordCapitalization.LOWERCASE, locale = Locale.US))
    }

    @Test
    fun sfntValidator_acceptsValidTtfAndExtractsTypographicFamilyName() {
        val ttfBytes = buildSyntheticSfnt(
            magic = 0x00010000,
            tables = listOf("head", "name", "cmap", "glyf", "loca"),
            familyName = "Legacy Family",
            typographicFamilyName = "Mayur Display Pro"
        )
        val result = SfntFontValidator.validate(ttfBytes, "mayur_display.ttf")
        assertTrue(result is SfntFontValidator.Result.Valid)
        val valid = result as SfntFontValidator.Result.Valid
        assertEquals("Mayur Display Pro", valid.familyName)
        assertEquals("TTF", valid.format)
        assertEquals("ttf", valid.extension)
        assertEquals(ttfBytes.size.toLong(), valid.sizeBytes)
        // Deterministic SHA-256 supports duplicate detection
        val second = SfntFontValidator.validate(ttfBytes.copyOf(), "copy.ttf") as SfntFontValidator.Result.Valid
        assertEquals(valid.sha256, second.sha256)
    }

    @Test
    fun sfntValidator_acceptsValidOtfAndRejectsInvalidOrCorruptedFiles() {
        val otfBytes = buildSyntheticSfnt(
            magic = 0x4F54544F, // OTTO
            tables = listOf("head", "name", "cmap", "CFF "),
            familyName = "Velvet Sans",
            typographicFamilyName = null
        )
        val validOtf = SfntFontValidator.validate(otfBytes, "velvet.otf")
        assertTrue(validOtf is SfntFontValidator.Result.Valid)
        assertEquals("Velvet Sans", (validOtf as SfntFontValidator.Result.Valid).familyName)
        assertEquals("OTF", validOtf.format)

        // Unsupported extension
        assertTrue(SfntFontValidator.validate(otfBytes, "notes.txt") is SfntFontValidator.Result.Invalid)
        assertTrue(SfntFontValidator.validate(otfBytes, "web.woff2") is SfntFontValidator.Result.Invalid)
        // Too small
        assertTrue(SfntFontValidator.validate(ByteArray(32), "tiny.ttf") is SfntFontValidator.Result.Invalid)
        // Wrong magic header
        val badMagic = otfBytes.copyOf().apply { this[0] = 0x00; this[1] = 0x00; this[2] = 0x00; this[3] = 0x00 }
        assertTrue(SfntFontValidator.validate(badMagic, "bad.otf") is SfntFontValidator.Result.Invalid)
        // Missing required glyph table
        val missingGlyphs = buildSyntheticSfnt(
            magic = 0x00010000,
            tables = listOf("head", "name", "cmap", "OS/2"),
            familyName = "Broken",
            typographicFamilyName = null
        )
        assertTrue(SfntFontValidator.validate(missingGlyphs, "broken.ttf") is SfntFontValidator.Result.Invalid)
    }

    @Test
    fun preferencesAndStoryConversion_persistCustomFontAndCapitalizationWithSafeFallback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = LyricsPreferences(context)
        val updated = LyricsAppearanceConfig.DEFAULT.copy(
            visualConfig = LyricsVisualConfig.DEFAULT.copy(
                customFontId = "custom-font-123",
                wordCapitalization = LyricsWordCapitalization.TITLE_CASE
            )
        )
        prefs.saveAppearance(updated)
        val loaded = prefs.appearanceFlow.first()
        assertEquals("custom-font-123", loaded.visualConfig.customFontId)
        assertEquals(LyricsWordCapitalization.TITLE_CASE, loaded.visualConfig.wordCapitalization)

        // Missing/deleted custom font safely falls back to null
        val fontManager = LyricsCustomFontManager.getInstance(context)
        assertNull(fontManager.getAndroidTypeface("nonexistent-font-id"))
        assertNull(fontManager.getComposeFontFamily("nonexistent-font-id"))

        // Story typography preserves both fields cleanly
        val story = StoryProject.fromAppearance(
            songId = 7L,
            songTitle = "Song",
            songArtist = "Artist",
            songAlbum = "Album",
            trackDurationMs = 180_000L,
            currentPositionMs = 10_000L,
            audioAvailability = domain.story.StoryAudioAvailability.UNAVAILABLE_NO_SOURCE,
            appearance = loaded,
            userOffsetMs = 0L,
            embeddedOffsetMs = 0L
        )
        assertEquals("custom-font-123", story.typography.customFontId)
        assertEquals(LyricsWordCapitalization.TITLE_CASE, story.typography.wordCapitalization)
        val storyVisual = story.toLyricsVisualConfig()
        assertEquals("custom-font-123", storyVisual.customFontId)
        assertEquals(LyricsWordCapitalization.TITLE_CASE, storyVisual.wordCapitalization)
        assertEquals(
            StoryTypographyConfig(wordCapitalization = LyricsWordCapitalization.LOWERCASE).wordCapitalization,
            LyricsWordCapitalization.LOWERCASE
        )
    }

    @Test
    fun customizationUi_updatesLiveCapitalizationPreviewAndRestoresDefaultFont() {
        var visualState by mutableStateOf(
            LyricsVisualConfig.DEFAULT.copy(customFontId = "missing-id")
        )
        composeRule.setContent {
            androidx.compose.foundation.layout.Column {
                LyricsCustomFontsSection(
                    visual = visualState,
                    accentColor = Color(0xFFFFD54F),
                    colors = EditorialColors.default(),
                    onUpdateVisual = { fn -> visualState = fn(visualState) }
                )
                LyricsWordCapitalizationSection(
                    visual = visualState,
                    accentColor = Color(0xFFFFD54F),
                    colors = EditorialColors.default(),
                    onUpdateVisual = { fn -> visualState = fn(visualState) }
                )
            }
        }

        composeRule.onNodeWithTag("lyrics_capitalization_live_preview")
            .assertTextEquals("I love music every day")

        composeRule.onNodeWithTag("lyrics_cap_uppercase").performClick()
        composeRule.onNodeWithTag("lyrics_capitalization_live_preview")
            .assertTextEquals("I LOVE MUSIC EVERY DAY")

        composeRule.onNodeWithTag("lyrics_cap_title_case").performClick()
        composeRule.onNodeWithTag("lyrics_capitalization_live_preview")
            .assertTextEquals("I Love Music Every Day")

        composeRule.onNodeWithTag("lyrics_cap_lowercase").performClick()
        composeRule.onNodeWithTag("lyrics_capitalization_live_preview")
            .assertTextEquals("i love music every day")

        composeRule.onNodeWithTag("lyrics_default_font_button").performClick()
        assertNull(visualState.customFontId)
    }

    private fun buildSyntheticSfnt(
        magic: Int,
        tables: List<String>,
        familyName: String,
        typographicFamilyName: String?
    ): ByteArray {
        val nameRecords = buildList {
            add(1 to familyName)
            if (typographicFamilyName != null) {
                add(16 to typographicFamilyName)
            }
        }
        val stringData = ByteArrayOutputStream()
        val recordBytes = ByteArrayOutputStream()
        for ((nameId, value) in nameRecords) {
            val encoded = value.toByteArray(StandardCharsets.UTF_16BE)
            val strOffset = stringData.size()
            stringData.write(encoded)
            // platformId=3 (Windows), encodingId=1 (Unicode BMP), languageId=0x0409 (en-US)
            recordBytes.writeUInt16(3)
            recordBytes.writeUInt16(1)
            recordBytes.writeUInt16(0x0409)
            recordBytes.writeUInt16(nameId)
            recordBytes.writeUInt16(encoded.size)
            recordBytes.writeUInt16(strOffset)
        }

        val nameTable = ByteArrayOutputStream().apply {
            writeUInt16(0) // format
            writeUInt16(nameRecords.size)
            writeUInt16(6 + nameRecords.size * 12) // stringOffset
            write(recordBytes.toByteArray())
            write(stringData.toByteArray())
        }.toByteArray()

        val sortedTables = tables.sorted()
        val headerSize = 12 + sortedTables.size * 16
        val body = ByteArrayOutputStream()
        val directory = ByteArrayOutputStream()

        for (tag in sortedTables) {
            val data = if (tag == "name") nameTable else ByteArray(32)
            val tableOffset = headerSize + body.size()
            body.write(data)
            val pad = (4 - (data.size % 4)) % 4
            repeat(pad) { body.write(0) }
            directory.write(tag.toByteArray(StandardCharsets.US_ASCII))
            directory.writeUInt32(0) // checksum
            directory.writeUInt32(tableOffset)
            directory.writeUInt32(data.size)
        }

        return ByteArrayOutputStream().apply {
            writeUInt32(magic)
            writeUInt16(sortedTables.size)
            writeUInt16(0) // searchRange
            writeUInt16(0) // entrySelector
            writeUInt16(0) // rangeShift
            write(directory.toByteArray())
            write(body.toByteArray())
        }.toByteArray()
    }

    private fun ByteArrayOutputStream.writeUInt16(value: Int) {
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt32(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }
}
