package domain.backdrop

import androidx.compose.runtime.Immutable
import com.example.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Live music-reactive visual modulation snapshot fed into MAYUR's artistic backdrop renderers.
 *
 * Raw energy values (`lowEnergy`, `midEnergy`, `highEnergy`, `overallAmplitude`, `onsetStrength`,
 * `transientIntensity`) come directly from [AudioFeatureAnalyzer]. Each screen resolves its own
 * independent visual intensities via [resolveForConfig] so per-screen sensitivity, band response,
 * and Reduce Motion preferences are always respected without altering other screens.
 */
@Immutable
data class MusicReactiveModulation(
    val lowEnergy: Float = 0f,
    val midEnergy: Float = 0f,
    val highEnergy: Float = 0f,
    val overallAmplitude: Float = 0f,
    val transientIntensity: Float = 0f,
    val onsetStrength: Float = 0f,
    val isQuietSection: Boolean = true,
    val isEnergeticSection: Boolean = false,
    val hasLiveSignal: Boolean = false,
    val isPlaying: Boolean = false,
    val characterProfile: MusicCharacterProfile = MusicCharacterProfile.BALANCED,
    // Derived visual modulation channels (0..1+)
    val bloomBoost: Float = 0f,
    val fluidSpeedMultiplier: Float = 1f,
    val waveAmplitudeBoost: Float = 0f,
    val particleActivity: Float = 0f,
    val lightIntensityBoost: Float = 0f,
    val geometricScaleBoost: Float = 0f,
    val backgroundPulse: Float = 0f,
    val colorTransitionBoost: Float = 0f,
    val phaseOffset: Float = 0f
) {
    /**
     * Scales live audio features using a screen's specific [BackdropConfiguration] and motion policy.
     *
     * - Bass-heavy passages drive background pulse, bloom expansion, and geometric swell.
     * - Midrange / vocal passages drive warm fluid flow, light intensity, and color transitions.
     * - Treble / percussion passages drive particle sparkle activity and fine wave detail.
     * - Quiet passages smoothly damp visual response so backgrounds stay serene and controlled.
     */
    fun resolveForConfig(
        config: BackdropConfiguration,
        reduceMotion: Boolean
    ): MusicReactiveModulation {
        if (!config.musicSyncEnabled || reduceMotion || config.reduceMotionOverride || !isPlaying) {
            return IDLE.copy(
                characterProfile = characterProfile,
                isPlaying = isPlaying,
                lowEnergy = if (isPlaying) lowEnergy else 0f,
                midEnergy = if (isPlaying) midEnergy else 0f,
                highEnergy = if (isPlaying) highEnergy else 0f,
                overallAmplitude = if (isPlaying) overallAmplitude else 0f,
                onsetStrength = if (isPlaying) onsetStrength else 0f,
                transientIntensity = if (isPlaying) transientIntensity else 0f,
                hasLiveSignal = isPlaying && hasLiveSignal,
                isQuietSection = isQuietSection,
                isEnergeticSection = isEnergeticSection
            )
        }

        val sensitivity = config.musicSensitivity.coerceIn(0f, 1f)
        val movement = config.movementIntensity.coerceIn(0f, 1f)
        val profileEnergy = characterProfile.energyScale
        val profileSpeed = characterProfile.speedScale
        val smoothnessDamp = (1.15f - config.animationSmoothness * 0.35f).coerceIn(0.75f, 1.12f)
        val quietScale = if (isQuietSection) 0.45f else 1.0f

        val masterGain = sensitivity * (0.35f + movement * 0.85f) * profileEnergy * quietScale

        val bassTerm = (lowEnergy * config.bassResponse * masterGain).coerceIn(0f, 1.25f)
        val midTerm = (midEnergy * config.midrangeResponse * masterGain).coerceIn(0f, 1.25f)
        val trebleTerm = (highEnergy * config.trebleResponse * masterGain).coerceIn(0f, 1.25f)
        val onsetTerm = (onsetStrength * config.beatResponse * masterGain * smoothnessDamp).coerceIn(0f, 1.25f)
        val transientTerm = (transientIntensity * config.trebleResponse * masterGain * smoothnessDamp).coerceIn(0f, 1.15f)

        val bloomBoost = ((bassTerm * 0.55f + onsetTerm * 0.45f + midTerm * 0.25f) *
            (0.40f + config.colorBloomIntensity * 0.85f)).coerceIn(0f, 1.15f)

        val fluidSpeedMultiplier = (
            1.0f + (overallAmplitude * 0.55f + midTerm * 0.45f + onsetTerm * 0.35f) *
                (0.4f + movement * 0.8f) * profileSpeed
            ).coerceIn(0.65f, 2.35f)

        val waveAmplitudeBoost = (
            (bassTerm * 0.48f + midTerm * 0.32f + onsetTerm * 0.42f) *
                (0.45f + config.waveAmplitude * 0.85f)
            ).coerceIn(0f, 1.20f)

        val particleActivity = (
            (trebleTerm * 0.52f + transientTerm * 0.45f + onsetTerm * 0.32f + overallAmplitude * 0.20f) *
                (0.40f + config.particleDensity * 0.80f)
            ).coerceIn(0f, 1.25f)

        val lightIntensityBoost = (
            (midTerm * 0.50f + bassTerm * 0.30f + trebleTerm * 0.30f + onsetTerm * 0.25f)
            ).coerceIn(0f, 1.0f)

        val geometricScaleBoost = (
            (bassTerm * 0.50f + onsetTerm * 0.50f) * (0.45f + config.backgroundDepth * 0.65f)
            ).coerceIn(0f, 1.0f)

        val backgroundPulse = (
            (bassTerm * 0.62f + onsetTerm * 0.48f) * (0.40f + movement * 0.65f)
            ).coerceIn(0f, 1.0f)

        val colorTransitionBoost = (
            (midTerm * 0.55f + overallAmplitude * 0.35f + transientTerm * 0.20f)
            ).coerceIn(0f, 1.0f)

        return copy(
            bloomBoost = bloomBoost,
            fluidSpeedMultiplier = fluidSpeedMultiplier,
            waveAmplitudeBoost = waveAmplitudeBoost,
            particleActivity = particleActivity,
            lightIntensityBoost = lightIntensityBoost,
            geometricScaleBoost = geometricScaleBoost,
            backgroundPulse = backgroundPulse,
            colorTransitionBoost = colorTransitionBoost,
            phaseOffset = phaseOffset
        )
    }

    companion object {
        val IDLE = MusicReactiveModulation()
    }
}

/**
 * Coordinates real-time music-synchronized visual modulation from MAYUR's existing FFT and waveform
 * streams.
 *
 * Performance & Lifecycle Guarantees:
 * - Completely inactive (`isActive == false`) when Dynamic Backdrop is OFF or Music-Synchronized
 *   Movement is OFF across all screens — consuming zero CPU and emitting no frames.
 * - Frame-throttled (~30 Hz max) to keep UI smooth and battery-friendly without frame drops.
 * - Runs completely off the audio thread and never requests microphone permissions.
 */
class MusicReactiveVisualEngine {

    private val analyzer = AudioFeatureAnalyzer()

    private val _state = MutableStateFlow(MusicReactiveModulation.IDLE)
    val state: StateFlow<MusicReactiveModulation> = _state.asStateFlow()

    @Volatile
    private var active: Boolean = false
    private var lastFrameTimeMs: Long = 0L
    private var accumulatedPhaseOffset: Float = 0f

    val isActive: Boolean
        get() = active

    fun setActive(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        if (!enabled) {
            analyzer.reset()
            lastFrameTimeMs = 0L
            accumulatedPhaseOffset = 0f
            _state.value = MusicReactiveModulation.IDLE
        }
    }

    /**
     * Ingests a playback spectrum/waveform update when [active] is true.
     * Throttled to ~30fps so Compose backdrops stay silky without unnecessary state churn.
     */
    fun onAudioFrame(
        fftBands: FloatArray,
        waveform: FloatArray,
        isPlaying: Boolean,
        song: Song?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!active) return
        val previousTimeMs = lastFrameTimeMs
        if (isPlaying && previousTimeMs != 0L && nowMs - previousTimeMs < MIN_FRAME_INTERVAL_MS) return
        val dtSec = if (previousTimeMs == 0L) {
            0.033f
        } else {
            ((nowMs - previousTimeMs).coerceIn(1L, 200L)) / 1000f
        }
        lastFrameTimeMs = nowMs

        val features = analyzer.analyze(fftBands, waveform, isPlaying)
        val profile = resolveCharacterProfile(song, features)
        val fluidSpeed = (1f + features.overallAmplitude * 0.65f * profile.speedScale).coerceIn(0.7f, 2.0f)
        if (features.isPlaying && features.hasLiveSignal) {
            val extraSpeed = (fluidSpeed - 1f).coerceAtLeast(0f)
            accumulatedPhaseOffset = (accumulatedPhaseOffset + dtSec * 0.09f * extraSpeed) % 1f
        }

        _state.value = MusicReactiveModulation(
            lowEnergy = features.lowEnergy,
            midEnergy = features.midEnergy,
            highEnergy = features.highEnergy,
            overallAmplitude = features.overallAmplitude,
            transientIntensity = features.transientIntensity,
            onsetStrength = features.onsetStrength,
            isQuietSection = features.isQuietSection,
            isEnergeticSection = features.isEnergeticSection,
            hasLiveSignal = features.hasLiveSignal,
            isPlaying = features.isPlaying,
            characterProfile = profile,
            // Default balanced preview channels (per-screen config refines via resolveForConfig)
            bloomBoost = (features.lowEnergy * 0.55f + features.onsetStrength * 0.45f).coerceIn(0f, 1f),
            fluidSpeedMultiplier = fluidSpeed,
            waveAmplitudeBoost = (features.lowEnergy * 0.5f + features.midEnergy * 0.35f).coerceIn(0f, 1f),
            particleActivity = (features.highEnergy * 0.6f + features.transientIntensity * 0.4f).coerceIn(0f, 1f),
            lightIntensityBoost = (features.midEnergy * 0.55f + features.overallAmplitude * 0.35f).coerceIn(0f, 1f),
            geometricScaleBoost = (features.lowEnergy * 0.5f + features.onsetStrength * 0.5f).coerceIn(0f, 1f),
            backgroundPulse = (features.lowEnergy * 0.6f + features.onsetStrength * 0.4f).coerceIn(0f, 1f),
            colorTransitionBoost = (features.midEnergy * 0.5f + features.overallAmplitude * 0.4f).coerceIn(0f, 1f),
            phaseOffset = accumulatedPhaseOffset
        )
    }

    fun release() {
        setActive(false)
    }

    companion object {
        private const val MIN_FRAME_INTERVAL_MS = 33L

        /**
         * Determines a track's [MusicCharacterProfile] using both available metadata hints and
         * live audio frequency/energy characteristics.
         */
        fun resolveCharacterProfile(
            song: Song?,
            features: AudioFeatureSnapshot
        ): MusicCharacterProfile {
            val metadataText = buildString {
                if (song != null) {
                    append(song.title).append(' ')
                    append(song.artist).append(' ')
                    append(song.album)
                }
            }.lowercase(Locale.ROOT)

            if (metadataText.isNotBlank()) {
                when {
                    containsAny(metadataText, "bhajan", "aarti", "mantra", "devotional", "kirtan", "chalisa", "sufi", "qawwali", "gospel", "prayer") ->
                        return MusicCharacterProfile.DEVOTIONAL
                    containsAny(metadataText, "symphony", "concerto", "sonata", "orchestra", "classical", "piano solo", "violin", "raga", "sitar") ->
                        return MusicCharacterProfile.CLASSICAL
                    containsAny(metadataText, "ambient", "meditation", "sleep", "rain", "lo-fi", "lofi", "drone", "chillout", "soundscape") ->
                        return MusicCharacterProfile.AMBIENT
                    containsAny(metadataText, "acoustic", "unplugged", "folk", "guitar", "ballad") ->
                        return MusicCharacterProfile.CALM_ACOUSTIC
                    containsAny(metadataText, "romantic", "love", "ishq", "pyaar", "dil", "heart", "slow") ->
                        return MusicCharacterProfile.ROMANTIC
                    containsAny(metadataText, "edm", "remix", "club", "techno", "house", "trance", "dubstep", "electro", "synth", "bass boosted", "phonk") ->
                        return MusicCharacterProfile.ELECTRONIC
                    containsAny(metadataText, "rock", "metal", "punk", "grunge", "alt", "anthem", "live") ->
                        return MusicCharacterProfile.ROCK
                }
            }

            // Fallback & refinement from actual live audio characteristics
            if (!features.hasLiveSignal) return MusicCharacterProfile.BALANCED

            val bassDominance = features.lowEnergy - features.midEnergy
            val trebleBright = features.highEnergy

            return when {
                features.isQuietSection && features.midEnergy >= features.lowEnergy ->
                    MusicCharacterProfile.AMBIENT
                features.overallAmplitude < 0.28f && features.midEnergy > features.lowEnergy * 1.15f ->
                    MusicCharacterProfile.CALM_ACOUSTIC
                features.lowEnergy > 0.58f && (features.onsetStrength > 0.34f || bassDominance > 0.14f) ->
                    MusicCharacterProfile.ELECTRONIC
                features.overallAmplitude > 0.54f && trebleBright > 0.38f && features.midEnergy > 0.42f ->
                    MusicCharacterProfile.ROCK
                features.midEnergy > 0.38f && features.lowEnergy in 0.22f..0.52f && features.transientIntensity < 0.28f ->
                    MusicCharacterProfile.ROMANTIC
                features.midEnergy > 0.34f && trebleBright > 0.28f && features.lowEnergy < 0.32f ->
                    MusicCharacterProfile.CLASSICAL
                else -> MusicCharacterProfile.BALANCED
            }
        }

        private fun containsAny(haystack: String, vararg needles: String): Boolean {
            return needles.any { haystack.contains(it) }
        }
    }
}
