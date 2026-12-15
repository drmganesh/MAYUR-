package ui.player

import com.example.model.PlayerStyle
import com.example.model.SeekbarStyle

/**
 * Pure classification of which [PlayerStyle] / [SeekbarStyle] combinations actually consume
 * high-frequency 20-30Hz FFT frequency bins or live PCM waveform arrays.
 *
 * Keeps all visualizers and waveform seekbars 100% live while preventing 20-30Hz full-screen
 * recompositions on the remaining 24+ player styles and non-waveform seekbars.
 */
object PlayerAudioStreamRequirement {
    private val frequencyReactiveStyles = setOf(
        PlayerStyle.SPECTRUM,
        PlayerStyle.AUDIO_VISUALIZER,
        PlayerStyle.LIQUID_MUSIC,
        PlayerStyle.PARTICLE_FLOW,
        PlayerStyle.SPATIAL_3D
    )

    fun requiresLiveFrequencies(style: PlayerStyle): Boolean = style in frequencyReactiveStyles

    fun requiresLiveWaveform(style: PlayerStyle, seekbarStyle: SeekbarStyle): Boolean =
        style == PlayerStyle.WAVEFORM || seekbarStyle == SeekbarStyle.WAVEFORM
}

enum class PlayerEdgeVerticalAction {
    NONE,
    MINIMIZE_PLAYER,
    OPEN_QUEUE
}

/**
 * Pure, testable vertical edge-swipe threshold resolver for the full-screen music player.
 * Requires both intentional velocity AND minimum directional travel (35% of distance threshold)
 * for velocity-based triggers so brief micro-twitches on finger lift never accidentally close
 * the player or open the queue.
 */
object PlayerEdgeGestureMath {
    const val MIN_FLING_DISPLACEMENT_RATIO: Float = 0.35f

    fun resolveVerticalEdgeAction(
        dragYPx: Float,
        velocityYPxPerSec: Float,
        thresholdPx: Float,
        velocityThresholdPxPerSec: Float,
        allowMinimizeDown: Boolean,
        allowOpenQueueUp: Boolean
    ): PlayerEdgeVerticalAction {
        val safeThreshold = thresholdPx.coerceAtLeast(1f)
        val minFlingDist = safeThreshold * MIN_FLING_DISPLACEMENT_RATIO
        if (allowMinimizeDown &&
            (dragYPx > safeThreshold || (velocityYPxPerSec > velocityThresholdPxPerSec && dragYPx > minFlingDist))
        ) {
            return PlayerEdgeVerticalAction.MINIMIZE_PLAYER
        }
        if (allowOpenQueueUp &&
            (dragYPx < -safeThreshold || (velocityYPxPerSec < -velocityThresholdPxPerSec && dragYPx < -minFlingDist))
        ) {
            return PlayerEdgeVerticalAction.OPEN_QUEUE
        }
        return PlayerEdgeVerticalAction.NONE
    }
}
