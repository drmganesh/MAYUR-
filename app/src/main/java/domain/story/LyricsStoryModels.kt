package domain.story

import domain.lyrics.LyricWord
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsFontWeightOption
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import domain.lyrics.SyncedLyricLine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

enum class StoryAspectRatio(
    val displayName: String,
    val label: String,
    val ratioWidth: Int,
    val ratioHeight: Int,
    val platformHint: String
) {
    VERTICAL_9_16(
        displayName = "Vertical Story",
        label = "9:16",
        ratioWidth = 9,
        ratioHeight = 16,
        platformHint = "Stories, Reels & Shorts"
    ),
    HORIZONTAL_16_9(
        displayName = "Horizontal Video",
        label = "16:9",
        ratioWidth = 16,
        ratioHeight = 9,
        platformHint = "YouTube & Landscape"
    );

    val aspectFloat: Float
        get() = ratioWidth.toFloat() / ratioHeight.toFloat()
}

enum class StoryResolution(
    val displayName: String,
    val verticalWidth: Int,
    val verticalHeight: Int,
    val horizontalWidth: Int,
    val horizontalHeight: Int,
    val baseVideoBitrateMbps: Float
) {
    P480("480p", 480, 854, 854, 480, 2.8f),
    P720("720p", 720, 1280, 1280, 720, 6.0f),
    P1080("1080p", 1080, 1920, 1920, 1080, 11.5f);

    fun widthFor(aspectRatio: StoryAspectRatio): Int =
        if (aspectRatio == StoryAspectRatio.VERTICAL_9_16) verticalWidth else horizontalWidth

    fun heightFor(aspectRatio: StoryAspectRatio): Int =
        if (aspectRatio == StoryAspectRatio.VERTICAL_9_16) verticalHeight else horizontalHeight

    fun dimensionsLabel(aspectRatio: StoryAspectRatio): String =
        "${widthFor(aspectRatio)} × ${heightFor(aspectRatio)}"

    fun videoBitrateBps(fps: Int): Int {
        val fpsFactor = if (fps >= 55) 1.35f else 1.0f
        return (baseVideoBitrateMbps * fpsFactor * 1_000_000f).toInt()
    }
}

enum class StoryBackgroundMode(
    val displayName: String,
    val subtitle: String
) {
    ALBUM_ART("Album Artwork", "Uses the current song's cover art"),
    CUSTOM_IMAGE("Custom Image", "Pick a local photo privately"),
    TRANSPARENT("Transparent", "Requires alpha-capable WebM/VP9 muxing")
}

enum class StoryAudioAvailability(
    val canExportAudio: Boolean,
    val label: String,
    val detail: String
) {
    AVAILABLE_LOCAL(
        canExportAudio = true,
        label = "Audio ready",
        detail = "Local audio will be trimmed accurately and synced to your lyrics."
    ),
    UNAVAILABLE_STREAM_PROTECTED(
        canExportAudio = false,
        label = "Audio export unavailable",
        detail = "This streaming or protected track cannot be extracted for video export. You can still export a silent animated lyric clip."
    ),
    UNAVAILABLE_NO_SOURCE(
        canExportAudio = false,
        label = "No audio file",
        detail = "No readable local audio source was found. You can export a silent animated lyric clip."
    )
}

data class StoryBackgroundConfig(
    val mode: StoryBackgroundMode = StoryBackgroundMode.ALBUM_ART,
    val customImageUriString: String? = null,
    val blurIntensity: Float = 0.42f,
    val imageOpacity: Float = 1.0f,
    val brightness: Float = 0.0f,
    val saturation: Float = 1.08f,
    val zoom: Float = 1.08f,
    val panX: Float = 0.0f,
    val panY: Float = 0.0f,
    val darkOverlayOpacity: Float = 0.40f,
    val gradientOverlayOpacity: Float = 0.42f,
    val gradientOverlayColorArgb: Long = 0xFF0A0D16L,
    val albumArtGlowIntensity: Float = 0.48f
) {
    fun clamped(): StoryBackgroundConfig = copy(
        blurIntensity = blurIntensity.coerceIn(0f, 1f),
        imageOpacity = imageOpacity.coerceIn(0f, 1f),
        brightness = brightness.coerceIn(-0.5f, 0.5f),
        saturation = saturation.coerceIn(0f, 2f),
        zoom = zoom.coerceIn(1f, 2.5f),
        panX = panX.coerceIn(-0.5f, 0.5f),
        panY = panY.coerceIn(-0.5f, 0.5f),
        darkOverlayOpacity = darkOverlayOpacity.coerceIn(0f, 0.9f),
        gradientOverlayOpacity = gradientOverlayOpacity.coerceIn(0f, 0.9f),
        albumArtGlowIntensity = albumArtGlowIntensity.coerceIn(0f, 1f)
    )
}

data class StoryTypographyConfig(
    val fontPair: LyricsFontPairId = LyricsFontPairId.STAGE_GEOMETRIC,
    val useFontPair: Boolean = true,
    val customFontId: String? = null,
    val wordCapitalization: LyricsWordCapitalization = LyricsWordCapitalization.ORIGINAL,
    val fontSizeScale: Float = 1.0f,
    val fontWeight: LyricsFontWeightOption = LyricsFontWeightOption.EXTRABOLD,
    val activeWordColorArgb: Long = 0xFFFFD54FL,
    val completedWordColorArgb: Long = 0xFFFFFFFFL,
    val upcomingWordColorArgb: Long = 0x8CFFFFFFL,
    val useCustomWordColors: Boolean = true,
    val gradientMode: LyricsGradientMode = LyricsGradientMode.SOLID,
    val gradientDirection: LyricsGradientDirection = LyricsGradientDirection.HORIZONTAL,
    val gradientStartArgb: Long = 0xFFFFD54FL,
    val gradientMiddleArgb: Long = 0xFFFF6B9DL,
    val gradientEndArgb: Long = 0xFF4DD0E1L,
    val shadowEnabled: Boolean = true,
    val shadowColorArgb: Long = 0xCC000000L,
    val shadowBlurPx: Float = 10f,
    val glowEnabled: Boolean = true,
    val glowColorArgb: Long = 0xFFFFD54FL,
    val glowIntensity: Float = 0.55f,
    val textOpacity: Float = 1.0f,
    val letterSpacingSp: Float = 0f,
    val lineSpacingMultiplier: Float = 1.32f,
    val textAlignment: LyricsTextAlignMode = LyricsTextAlignMode.CENTER,
    val marginFraction: Float = 0.08f,
    val lyricWidthFraction: Float = 0.88f,
    val posXFraction: Float = 0.0f,
    val posYFraction: Float = 0.0f,
    val showSafeAreaGuide: Boolean = true,
    val showTrackMetadata: Boolean = true
) {
    fun clamped(): StoryTypographyConfig = copy(
        fontSizeScale = fontSizeScale.coerceIn(0.65f, 1.55f),
        shadowBlurPx = shadowBlurPx.coerceIn(0f, 28f),
        glowIntensity = glowIntensity.coerceIn(0f, 1f),
        textOpacity = textOpacity.coerceIn(0.3f, 1f),
        letterSpacingSp = letterSpacingSp.coerceIn(-1.5f, 4f),
        lineSpacingMultiplier = lineSpacingMultiplier.coerceIn(1.05f, 1.85f),
        marginFraction = marginFraction.coerceIn(0.04f, 0.22f),
        lyricWidthFraction = lyricWidthFraction.coerceIn(0.55f, 0.96f),
        posXFraction = posXFraction.coerceIn(-0.30f, 0.30f),
        posYFraction = posYFraction.coerceIn(-0.30f, 0.30f)
    )
}

/**
 * Trimmed clip segment enforcing the strict 60-second maximum duration and safe bounds.
 */
data class StoryTrimRange(
    val startMs: Long,
    val endMs: Long,
    val trackDurationMs: Long
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)

    val isWithinMaxDuration: Boolean
        get() = durationMs in MIN_DURATION_MS..MAX_DURATION_MS

    fun normalized(): StoryTrimRange {
        val maxTrack = trackDurationMs.coerceAtLeast(MIN_DURATION_MS)
        val safeStart = startMs.coerceIn(0L, (maxTrack - MIN_DURATION_MS).coerceAtLeast(0L))
        val maxAllowedEnd = (safeStart + MAX_DURATION_MS).coerceAtMost(maxTrack)
        val minAllowedEnd = (safeStart + MIN_DURATION_MS).coerceAtMost(maxTrack)
        val safeEnd = endMs.coerceIn(minAllowedEnd, maxAllowedEnd.coerceAtLeast(minAllowedEnd))
        return StoryTrimRange(safeStart, safeEnd, maxTrack)
    }

    /**
     * Shifts original track lyric lines and word timestamps so [startMs] becomes clip time 0 ms.
     * Preserves authentic word-level timestamps strictly without fabricating missing words.
     */
    fun shiftLinesToClip(
        originalLines: List<SyncedLyricLine>,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L
    ): List<SyncedLyricLine> {
        if (originalLines.isEmpty()) return emptyList()
        val totalOffset = userOffsetMs + embeddedOffsetMs
        // Keep lines overlapping the clip window (include slight lead-in so first line can appear smoothly)
        val windowStart = startMs - 400L
        val windowEnd = endMs + 250L
        val clipped = mutableListOf<SyncedLyricLine>()

        for (line in originalLines) {
            if (!line.isTimed) continue
            val adjStart = line.startTimeMs - totalOffset
            val adjEnd = (if (line.endTimeMs > line.startTimeMs) line.endTimeMs else line.startTimeMs + 3_500L) - totalOffset
            if (adjEnd < windowStart || adjStart > windowEnd) continue

            val relLineStart = (adjStart - startMs).coerceAtLeast(0L)
            val relLineEnd = (adjEnd - startMs).coerceAtLeast(relLineStart + 50L)

            val shiftedWords = if (line.hasWordTiming) {
                line.words.mapNotNull { word ->
                    val wAdjStart = word.startTimeMs - totalOffset
                    val wAdjEnd = word.endTimeMs - totalOffset
                    if (wAdjEnd < windowStart || wAdjStart > windowEnd) return@mapNotNull null
                    val relWStart = (wAdjStart - startMs).coerceAtLeast(0L)
                    val relWEnd = (wAdjEnd - startMs).coerceAtLeast(relWStart + 10L)
                    LyricWord(
                        startTimeMs = relWStart,
                        endTimeMs = relWEnd,
                        text = word.text,
                        lineIndex = clipped.size,
                        confidence = word.confidence,
                        isBackgroundVocal = word.isBackgroundVocal,
                        trailingWhitespace = word.trailingWhitespace
                    )
                }
            } else {
                emptyList()
            }

            clipped.add(
                line.copy(
                    index = clipped.size,
                    startTimeMs = relLineStart,
                    endTimeMs = relLineEnd,
                    words = shiftedWords
                )
            )
        }
        return clipped
    }

    companion object {
        const val MIN_DURATION_MS = 1_000L
        const val MAX_DURATION_MS = 60_000L
        const val DEFAULT_DURATION_MS = 20_000L

        fun defaultForTrack(trackDurationMs: Long, currentPositionMs: Long): StoryTrimRange {
            val safeTrack = trackDurationMs.coerceAtLeast(MIN_DURATION_MS)
            val preferredLen = DEFAULT_DURATION_MS.coerceAtMost(safeTrack)
            val maxStart = (safeTrack - preferredLen).coerceAtLeast(0L)
            val start = currentPositionMs.coerceIn(0L, maxStart)
            return StoryTrimRange(start, (start + preferredLen).coerceAtMost(safeTrack), safeTrack).normalized()
        }
    }
}

data class StoryVisualPreset(
    val id: String,
    val name: String,
    val aspectRatio: StoryAspectRatio,
    val backgroundMode: StoryBackgroundMode,
    val animationStyle: LyricsAnimationStyle,
    val fontPair: LyricsFontPairId,
    val activeWordColorArgb: Long,
    val completedWordColorArgb: Long,
    val upcomingWordColorArgb: Long,
    val gradientMode: LyricsGradientMode,
    val shadowEnabled: Boolean,
    val glowEnabled: Boolean,
    val textAlignment: LyricsTextAlignMode,
    val blurIntensity: Float,
    val darkOverlayOpacity: Float
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("aspectRatio", aspectRatio.name)
        put("backgroundMode", backgroundMode.name)
        put("animationStyle", animationStyle.name)
        put("fontPair", fontPair.name)
        put("activeWordColorArgb", activeWordColorArgb)
        put("completedWordColorArgb", completedWordColorArgb)
        put("upcomingWordColorArgb", upcomingWordColorArgb)
        put("gradientMode", gradientMode.name)
        put("shadowEnabled", shadowEnabled)
        put("glowEnabled", glowEnabled)
        put("textAlignment", textAlignment.name)
        put("blurIntensity", blurIntensity.toDouble())
        put("darkOverlayOpacity", darkOverlayOpacity.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): StoryVisualPreset? {
            val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: return null
            val name = obj.optString("name", "").takeIf { it.isNotBlank() } ?: return null
            return StoryVisualPreset(
                id = id,
                name = name.take(32),
                aspectRatio = enumOrDefault(obj.optString("aspectRatio"), StoryAspectRatio.VERTICAL_9_16),
                backgroundMode = enumOrDefault(obj.optString("backgroundMode"), StoryBackgroundMode.ALBUM_ART),
                animationStyle = enumOrDefault(obj.optString("animationStyle"), LyricsAnimationStyle.POP),
                fontPair = enumOrDefault(obj.optString("fontPair"), LyricsFontPairId.STAGE_GEOMETRIC),
                activeWordColorArgb = obj.optLong("activeWordColorArgb", 0xFFFFD54FL),
                completedWordColorArgb = obj.optLong("completedWordColorArgb", 0xFFFFFFFFL),
                upcomingWordColorArgb = obj.optLong("upcomingWordColorArgb", 0x8CFFFFFFL),
                gradientMode = enumOrDefault(obj.optString("gradientMode"), LyricsGradientMode.SOLID),
                shadowEnabled = obj.optBoolean("shadowEnabled", true),
                glowEnabled = obj.optBoolean("glowEnabled", true),
                textAlignment = enumOrDefault(obj.optString("textAlignment"), LyricsTextAlignMode.CENTER),
                blurIntensity = obj.optDouble("blurIntensity", 0.42).toFloat().coerceIn(0f, 1f),
                darkOverlayOpacity = obj.optDouble("darkOverlayOpacity", 0.40).toFloat().coerceIn(0f, 0.9f)
            )
        }

        fun listToJson(presets: List<StoryVisualPreset>): String {
            val arr = JSONArray()
            presets.take(20).forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<StoryVisualPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length().coerceAtMost(20)) {
                        arr.optJSONObject(i)?.let { fromJson(it) }?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(raw: String, fallback: T): T =
            raw.takeIf { it.isNotBlank() }?.let {
                runCatching { enumValueOf<T>(it) }.getOrNull()
            } ?: fallback
    }
}

data class StoryEncoderCapabilities(
    val supportsHardwareAvc: Boolean = false,
    val avcCodecName: String = "",
    val supportsAvc60FpsAt1080p: Boolean = false,
    val supportsAvc60FpsAt720p: Boolean = false,
    val supportsAvc60FpsAt480p: Boolean = false,
    val supportsVp9AlphaMuxing: Boolean = false,
    val vp9AlphaLimitationReason: String = DEFAULT_ALPHA_LIMITATION,
    val isLowMemoryDevice: Boolean = false,
    val recommendedResolution: StoryResolution = StoryResolution.P1080
) {
    fun supports60Fps(resolution: StoryResolution): Boolean = when (resolution) {
        StoryResolution.P1080 -> supportsAvc60FpsAt1080p
        StoryResolution.P720 -> supportsAvc60FpsAt720p
        StoryResolution.P480 -> supportsAvc60FpsAt480p
    }

    fun resolveOutputFps(resolution: StoryResolution, prefer60Fps: Boolean = true): Int =
        if (prefer60Fps && supports60Fps(resolution)) 60 else 30

    companion object {
        const val DEFAULT_ALPHA_LIMITATION =
            "Transparent video (WebM/VP9 with alpha side-data) cannot be muxed reliably by Android's built-in MediaMuxer on this device. Choose Album Artwork or Custom Image instead."
    }
}

data class StoryProject(
    val songId: Long,
    val songTitle: String,
    val songArtist: String,
    val songAlbum: String,
    val trackDurationMs: Long,
    val aspectRatio: StoryAspectRatio = StoryAspectRatio.VERTICAL_9_16,
    val resolution: StoryResolution = StoryResolution.P1080,
    val prefer60Fps: Boolean = true,
    val includeAudio: Boolean = true,
    val audioAvailability: StoryAudioAvailability = StoryAudioAvailability.UNAVAILABLE_NO_SOURCE,
    val trimRange: StoryTrimRange = StoryTrimRange.defaultForTrack(trackDurationMs, 0L),
    val background: StoryBackgroundConfig = StoryBackgroundConfig(),
    val typography: StoryTypographyConfig = StoryTypographyConfig(),
    val animationStyle: LyricsAnimationStyle = LyricsAnimationStyle.POP,
    val animationSpeed: Float = 1.0f,
    val animationIntensity: Float = 0.85f,
    val focusedWordMode: Boolean = false,
    val emojiEnabled: Boolean = false,
    val emojiDensity: Float = 0.50f,
    val userOffsetMs: Long = 0L,
    val embeddedOffsetMs: Long = 0L
) {
    val outputWidth: Int
        get() = resolution.widthFor(aspectRatio)

    val outputHeight: Int
        get() = resolution.heightFor(aspectRatio)

    val effectiveIncludeAudio: Boolean
        get() = includeAudio && audioAvailability.canExportAudio

    fun estimatedFileSizeBytes(actualFps: Int): Long {
        val durationSec = (trimRange.durationMs.coerceAtLeast(1_000L) / 1000.0)
        val videoBps = resolution.videoBitrateBps(actualFps).toDouble()
        val audioBps = if (effectiveIncludeAudio) 192_000.0 else 0.0
        val overheadFactor = 1.04
        return (((videoBps + audioBps) / 8.0) * durationSec * overheadFactor).roundToLong()
    }

    /**
     * Converts this Story project's animation & typography choices back into a [LyricsVisualConfig]
     * so both Compose preview and Canvas export reuse the exact same existing engine.
     */
    fun toLyricsVisualConfig(base: LyricsVisualConfig = LyricsVisualConfig.DEFAULT): LyricsVisualConfig =
        base.copy(
            focusedWordAnimationEnabled = focusedWordMode,
            animationEnabled = animationStyle != LyricsAnimationStyle.CLASSIC,
            animationStyle = animationStyle,
            animationSpeed = animationSpeed.coerceIn(LyricsVisualConfig.MIN_ANIM_SPEED, LyricsVisualConfig.MAX_ANIM_SPEED),
            animationIntensity = animationIntensity.coerceIn(0f, 1f),
            fontPair = typography.fontPair,
            useFontPair = typography.useFontPair,
            customFontId = typography.customFontId?.trim()?.takeIf { it.isNotEmpty() },
            wordCapitalization = typography.wordCapitalization,
            activeWordWeight = typography.fontWeight,
            letterSpacingSp = typography.letterSpacingSp,
            textAlignment = typography.textAlignment,
            useCustomWordColors = typography.useCustomWordColors,
            activeWordColorArgb = typography.activeWordColorArgb,
            completedWordColorArgb = typography.completedWordColorArgb,
            upcomingWordColorArgb = typography.upcomingWordColorArgb,
            highlightOpacity = typography.textOpacity,
            gradientMode = typography.gradientMode,
            gradientDirection = typography.gradientDirection,
            gradientStartArgb = typography.gradientStartArgb,
            gradientMiddleArgb = typography.gradientMiddleArgb,
            gradientEndArgb = typography.gradientEndArgb,
            shadowEnabled = typography.shadowEnabled,
            shadowColorArgb = typography.shadowColorArgb,
            shadowBlurPx = typography.shadowBlurPx,
            glowEnabled = typography.glowEnabled,
            glowColorArgb = typography.glowColorArgb,
            glowIntensity = typography.glowIntensity,
            emojiEnabled = emojiEnabled,
            emojiDensity = emojiDensity.coerceIn(0.1f, 1f),
            horizontalOffsetFraction = typography.posXFraction.coerceIn(-0.20f, 0.20f),
            verticalPositionFraction = typography.posYFraction.coerceIn(-0.15f, 0.15f),
            contentWidthFraction = typography.lyricWidthFraction.coerceIn(0.65f, 1f)
        ).clamped()

    companion object {
        fun fromAppearance(
            songId: Long,
            songTitle: String,
            songArtist: String,
            songAlbum: String,
            trackDurationMs: Long,
            currentPositionMs: Long,
            audioAvailability: StoryAudioAvailability,
            appearance: LyricsAppearanceConfig,
            userOffsetMs: Long,
            embeddedOffsetMs: Long
        ): StoryProject {
            val v = appearance.visualConfig
            return StoryProject(
                songId = songId,
                songTitle = songTitle,
                songArtist = songArtist,
                songAlbum = songAlbum,
                trackDurationMs = trackDurationMs.coerceAtLeast(StoryTrimRange.MIN_DURATION_MS),
                includeAudio = audioAvailability.canExportAudio,
                audioAvailability = audioAvailability,
                trimRange = StoryTrimRange.defaultForTrack(trackDurationMs, currentPositionMs),
                background = StoryBackgroundConfig(mode = StoryBackgroundMode.ALBUM_ART),
                typography = StoryTypographyConfig(
                    fontPair = v.fontPair,
                    useFontPair = true,
                    customFontId = v.customFontId,
                    wordCapitalization = v.wordCapitalization,
                    fontWeight = v.activeWordWeight,
                    activeWordColorArgb = if (v.useCustomWordColors) v.activeWordColorArgb else appearance.customHighlightColorArgb,
                    completedWordColorArgb = v.completedWordColorArgb,
                    upcomingWordColorArgb = v.upcomingWordColorArgb,
                    gradientMode = v.gradientMode,
                    gradientDirection = v.gradientDirection,
                    gradientStartArgb = v.gradientStartArgb,
                    gradientMiddleArgb = v.gradientMiddleArgb,
                    gradientEndArgb = v.gradientEndArgb,
                    shadowEnabled = v.shadowEnabled,
                    shadowColorArgb = v.shadowColorArgb,
                    shadowBlurPx = v.shadowBlurPx,
                    glowEnabled = v.glowEnabled,
                    glowColorArgb = v.glowColorArgb,
                    glowIntensity = v.glowIntensity,
                    textOpacity = v.highlightOpacity,
                    letterSpacingSp = v.letterSpacingSp,
                    lineSpacingMultiplier = appearance.lineSpacingMultiplier.coerceIn(1.05f, 1.85f),
                    textAlignment = LyricsTextAlignMode.CENTER
                ).clamped(),
                animationStyle = v.animationStyle,
                animationSpeed = v.animationSpeed,
                animationIntensity = v.animationIntensity,
                focusedWordMode = v.focusedWordAnimationEnabled,
                emojiEnabled = v.emojiEnabled,
                emojiDensity = v.emojiDensity,
                userOffsetMs = userOffsetMs,
                embeddedOffsetMs = embeddedOffsetMs
            )
        }
    }
}

data class ExportedVideoReport(
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val actualFps: Int,
    val hasAudio: Boolean,
    val mimeType: String,
    val fileSizeBytes: Long,
    val isValid: Boolean,
    val validationNote: String = ""
)

sealed class StoryExportState {
    data object Idle : StoryExportState()
    data object Preparing : StoryExportState()
    data class Rendering(
        val progress: Float,
        val frameIndex: Int,
        val totalFrames: Int,
        val actualFps: Int,
        val stageLabel: String
    ) : StoryExportState()
    data object Finalizing : StoryExportState()
    data class Success(
        val outputUriString: String,
        val displayName: String,
        val mimeType: String,
        val report: ExportedVideoReport,
        val isTransparent: Boolean
    ) : StoryExportState()
    data object Cancelled : StoryExportState()
    data class Error(val message: String) : StoryExportState()
}

fun formatStoryClock(ms: Long): String {
    val safeSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = safeSec / 60L
    val sec = safeSec % 60L
    return String.format(java.util.Locale.US, "%d:%02d", min, sec)
}

fun formatStoryFileSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L * 1024L -> String.format(java.util.Locale.US, "%.0f KB", safe / 1024.0)
        else -> String.format(java.util.Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
    }
}
