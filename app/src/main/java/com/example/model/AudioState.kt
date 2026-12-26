package com.example.model

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

enum class ShuffleMode {
    OFF,
    ON
}

enum class VisualizerStyle {
    SPECTRUM_BARS,
    WAVEFORM,
    CIRCULAR_SPECTRUM,
    AUDIO_RADAR,
    NEBULA_PARTICLES
}

enum class ThemeMode {
    AMOLED_BLACK,
    DARK,
    LIGHT,
    DYNAMIC_YOU
}

enum class OnlinePlaybackStage(val defaultMessage: String) {
    IDLE(""),
    RESOLVING_STREAM("Finding audio stream..."),
    PREPARING_PLAYER("Preparing next track..."),
    BUFFERING_AUDIO("Buffering audio..."),
    PLAYING("Now playing"),
    FAILED("Unable to play. Retry.")
}

@androidx.compose.runtime.Immutable
data class PlaybackInfo(
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val sleepTimerMinutesRemaining: Int? = null,
    val sleepTimerLabel: String? = null,
    val sleepTimerCompletionMessage: String? = null,
    val isBuffering: Boolean = false,
    val bufferedPositionMs: Long = 0L,
    val playbackStage: OnlinePlaybackStage = OnlinePlaybackStage.IDLE,
    val statusMessage: String = "",
    val playbackError: String? = null,
    val playbackErrorKind: domain.online.OnlineErrorKind? = null,
    val isSeekable: Boolean = true,
    val isLiveStream: Boolean = false
) {
    val canUserSeek: Boolean
        get() = isSeekable && !isLiveStream && durationMs > 0L

    fun toStatusSummary(): PlaybackStatusSummary = PlaybackStatusSummary(
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        playbackStage = playbackStage,
        statusMessage = statusMessage,
        playbackError = playbackError,
        playbackErrorKind = playbackErrorKind
    )
}

/**
 * Low-frequency immutable playback status projection excluding `currentPositionMs` and
 * `bufferedPositionMs`. Collecting this in browsing screens completely prevents 4-10Hz recompositions.
 */
@androidx.compose.runtime.Immutable
data class PlaybackStatusSummary(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackStage: OnlinePlaybackStage = OnlinePlaybackStage.IDLE,
    val statusMessage: String = "",
    val playbackError: String? = null,
    val playbackErrorKind: domain.online.OnlineErrorKind? = null
)
