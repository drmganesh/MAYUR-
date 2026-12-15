package data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropArtworkStyle
import domain.backdrop.BackdropBackgroundAlignment
import domain.backdrop.BackdropBlurDirection
import domain.backdrop.BackdropCombinationMode
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropCropMode
import domain.backdrop.BackdropCrossfadeStyle
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropImageScaleMode
import domain.backdrop.BackdropOverlayBlendMode
import domain.backdrop.BackdropOverlayType
import domain.backdrop.BackdropPerformancePreset
import domain.backdrop.BackdropPreset
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropQualityTier
import domain.backdrop.BackdropScreenId
import domain.backdrop.BackdropStyle
import domain.backdrop.DynamicBackdropSettingsState
import domain.backdrop.MovementPresetLevel
import domain.backdrop.PerScreenBackdropSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

private const val BACKDROP_PREFS_TAG = "BackdropPreferences"

private val Context.dynamicBackdropDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_dynamic_backdrop_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { ex ->
        Log.e(BACKDROP_PREFS_TAG, "Corrupted backdrop DataStore recovered with defaults", ex)
        emptyPreferences()
    }
)

/**
 * Local-only DataStore repository persisting global Dynamic Backdrop settings,
 * independent per-screen overrides (keyed by stable [BackdropScreenId.id]),
 * all studio adjustment parameters, and user-created backdrop presets.
 *
 * Strictly device-local: requires no sign-in, sends no network requests, and never alters
 * unrelated MAYUR preferences.
 */
class BackdropPreferences(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        val KEY_GLOBAL_CONFIG_JSON = stringPreferencesKey("backdrop_global_config_json")
        val KEY_SCREEN_OVERRIDES_JSON = stringPreferencesKey("backdrop_screen_overrides_json")
        val KEY_CUSTOM_PRESETS_JSON = stringPreferencesKey("backdrop_custom_presets_json")

        internal fun encodeConfig(config: BackdropConfiguration): JSONObject {
            val safe = config.sanitized()
            return JSONObject().apply {
                put("enabled", safe.enabled)
                put("useActualAlbumArtImage", safe.useActualAlbumArtImage)
                put("artworkStyle", safe.artworkStyle.id)
                put("imageScaleMode", safe.imageScaleMode.id)
                put("useAlbumArtColors", safe.useAlbumArtColors)
                put("style", safe.style.id)
                put("primaryColorArgb", safe.primaryColorArgb)
                put("secondaryColorArgb", safe.secondaryColorArgb)
                put("tertiaryColorArgb", safe.tertiaryColorArgb)
                put("gradientDirection", safe.gradientDirection.id)
                put("gradientIntensity", safe.gradientIntensity.toDouble())

                // Artistic Backdrop & Combination Mode
                put("combinationMode", safe.combinationMode.id)
                put("artisticStyle", safe.artisticStyle.id)
                put("artisticIntensity", safe.artisticIntensity.toDouble())
                put("artisticBlendIntensity", safe.artisticBlendIntensity.toDouble())
                put("autoMusicStyleSelection", safe.autoMusicStyleSelection)
                put("performancePreset", safe.performancePreset.id)
                put("patternComplexity", safe.patternComplexity.toDouble())
                put("glowIntensity", safe.glowIntensity.toDouble())
                put("backgroundDarkness", safe.backgroundDarkness.toDouble())

                // Music-Synchronized Movement & Motion Controls
                put("musicSyncEnabled", safe.musicSyncEnabled)
                put("reduceMotionOverride", safe.reduceMotionOverride)
                put("movementPresetLevel", safe.movementPresetLevel.id)
                put("movementIntensity", safe.movementIntensity.toDouble())
                put("musicSensitivity", safe.musicSensitivity.toDouble())
                put("bassResponse", safe.bassResponse.toDouble())
                put("midrangeResponse", safe.midrangeResponse.toDouble())
                put("trebleResponse", safe.trebleResponse.toDouble())
                put("beatResponse", safe.beatResponse.toDouble())
                put("particleDensity", safe.particleDensity.toDouble())
                put("waveAmplitude", safe.waveAmplitude.toDouble())
                put("colorBloomIntensity", safe.colorBloomIntensity.toDouble())
                put("backgroundDepth", safe.backgroundDepth.toDouble())
                put("animationSmoothness", safe.animationSmoothness.toDouble())

                // Per-Style Functional Artistic Controls
                put("flowSpeed", safe.flowSpeed.toDouble())
                put("flowDirection", safe.flowDirection.id)
                put("fluidSoftness", safe.fluidSoftness.toDouble())
                put("colorBlending", safe.colorBlending.toDouble())
                put("auroraRibbonIntensity", safe.auroraRibbonIntensity.toDouble())
                put("auroraLayerCount", safe.auroraLayerCount)
                put("inkDiffusionSpeed", safe.inkDiffusionSpeed.toDouble())
                put("inkSpreadRadius", safe.inkSpreadRadius.toDouble())
                put("inkColorDensity", safe.inkColorDensity.toDouble())
                put("waveCount", safe.waveCount)
                put("waveFrequency", safe.waveFrequency.toDouble())
                put("particleSize", safe.particleSize.toDouble())
                put("cinematicDarkness", safe.cinematicDarkness.toDouble())
                put("fractalComplexity", safe.fractalComplexity.toDouble())

                // Crop & Position
                put("cropMode", safe.cropMode.id)
                put("horizontalPosition", safe.horizontalPosition.toDouble())
                put("verticalPosition", safe.verticalPosition.toDouble())
                put("imageScale", safe.imageScale.toDouble())
                put("cropWidthFraction", safe.cropWidthFraction.toDouble())
                put("cropHeightFraction", safe.cropHeightFraction.toDouble())
                put("offsetXFraction", safe.offsetXFraction.toDouble())
                put("offsetYFraction", safe.offsetYFraction.toDouble())
                put("showCropGrid", safe.showCropGrid)
                put("backgroundAlignment", safe.backgroundAlignment.id)

                // Blur
                put("blurIntensity", safe.blurIntensity.toDouble())
                put("blurRadiusDp", safe.blurRadiusDp.toDouble())
                put("backgroundSoftness", safe.backgroundSoftness.toDouble())
                put("blurDirection", safe.blurDirection.id)

                // Fade & Transparency
                put("imageOpacity", safe.imageOpacity.toDouble())
                put("backgroundOpacity", safe.backgroundOpacity.toDouble())
                put("backgroundFade", safe.backgroundFade.toDouble())
                put("topFade", safe.topFade.toDouble())
                put("bottomFade", safe.bottomFade.toDouble())
                put("leftFade", safe.leftFade.toDouble())
                put("rightFade", safe.rightFade.toDouble())
                put("centerFade", safe.centerFade.toDouble())
                put("edgeFade", safe.edgeFade.toDouble())
                put("darkFadeOverlay", safe.darkFadeOverlay.toDouble())
                put("lightFadeOverlay", safe.lightFadeOverlay.toDouble())
                put("fadeDirection", safe.fadeDirection.id)

                // Color & Image Adjustments (all 13)
                put("backgroundBrightness", safe.backgroundBrightness.toDouble())
                put("contrast", safe.contrast.toDouble())
                put("backgroundSaturation", safe.backgroundSaturation.toDouble())
                put("temperature", safe.temperature.toDouble())
                put("tint", safe.tint.toDouble())
                put("exposure", safe.exposure.toDouble())
                put("highlights", safe.highlights.toDouble())
                put("shadows", safe.shadows.toDouble())
                put("gamma", safe.gamma.toDouble())
                put("vibrance", safe.vibrance.toDouble())
                put("grayscale", safe.grayscale.toDouble())
                put("vignette", safe.vignette.toDouble())
                put("sharpness", safe.sharpness.toDouble())

                // Overlay Customization
                put("overlayType", safe.overlayType.id)
                put("overlayOpacity", safe.overlayOpacity.toDouble())
                put("overlayColorArgb", safe.overlayColorArgb)
                put("overlaySecondaryColorArgb", safe.overlaySecondaryColorArgb)
                put("overlayGradientDirection", safe.overlayGradientDirection.id)
                put("overlayGradientIntensity", safe.overlayGradientIntensity.toDouble())
                put("overlayBlendMode", safe.overlayBlendMode.id)
                put("darkOverlayIntensity", safe.darkOverlayIntensity.toDouble())
                put("colorOverlayIntensity", safe.colorOverlayIntensity.toDouble())

                // Ambient Effects
                put("animationEnabled", safe.animationEnabled)
                put("animationSpeed", safe.animationSpeed.toDouble())
                put("ambientColorGlowEnabled", safe.ambientColorGlowEnabled)
                put("ambientGlowIntensity", safe.ambientGlowIntensity.toDouble())
                put("ambientGlowSpeed", safe.ambientGlowSpeed.toDouble())
                put("edgeLightingEnabled", safe.edgeLightingEnabled)
                put("edgeLightingIntensity", safe.edgeLightingIntensity.toDouble())
                put("edgeLightingSpeed", safe.edgeLightingSpeed.toDouble())
                put("edgeLightingDirection", safe.edgeLightingDirection.id)
                put("ambientColorMovementEnabled", safe.ambientColorMovementEnabled)
                put("ambientColorMovementIntensity", safe.ambientColorMovementIntensity.toDouble())
                put("ambientColorMovementSpeed", safe.ambientColorMovementSpeed.toDouble())
                put("ambientColorMovementDirection", safe.ambientColorMovementDirection.id)
                put("lightSweepEnabled", safe.lightSweepEnabled)
                put("lightSweepIntensity", safe.lightSweepIntensity.toDouble())
                put("lightSweepSpeed", safe.lightSweepSpeed.toDouble())
                put("lightSweepDirection", safe.lightSweepDirection.id)
                put("slowColorTransitionsEnabled", safe.slowColorTransitionsEnabled)
                put("slowColorTransitionSpeed", safe.slowColorTransitionSpeed.toDouble())
                put("gentleBackgroundAnimationEnabled", safe.gentleBackgroundAnimationEnabled)
                put("gentleBackgroundAnimationIntensity", safe.gentleBackgroundAnimationIntensity.toDouble())
                put("gentleBackgroundAnimationSpeed", safe.gentleBackgroundAnimationSpeed.toDouble())

                // Advanced
                put("maxBlurQuality", safe.maxBlurQuality.id)
                put("imageRenderingQuality", safe.imageRenderingQuality.id)
                put("gradientSmoothness", safe.gradientSmoothness.toDouble())
                put("edgeFeathering", safe.edgeFeathering.toDouble())
                put("noiseReduction", safe.noiseReduction.toDouble())
                put("transitionDurationMs", safe.transitionDurationMs)
                put("crossfadeStyle", safe.crossfadeStyle.id)

                put("presetId", safe.presetId)
            }
        }

        internal fun decodeConfig(json: JSONObject?): BackdropConfiguration {
            if (json == null) return BackdropConfiguration.defaultGlobal()
            val defaults = BackdropConfiguration.defaultGlobal()
            val legacyScaleMode = BackdropImageScaleMode.fromId(
                json.optString("imageScaleMode", defaults.imageScaleMode.id)
            )
            val cropMode = if (json.has("cropMode")) {
                BackdropCropMode.fromId(json.optString("cropMode", defaults.cropMode.id))
            } else {
                BackdropCropMode.fromLegacyScaleMode(legacyScaleMode)
            }
            val darkOverlayLegacy = json.optDouble("darkOverlayIntensity", defaults.darkOverlayIntensity.toDouble()).toFloat()
            val overlayOpacity = if (json.has("overlayOpacity")) {
                json.optDouble("overlayOpacity", defaults.overlayOpacity.toDouble()).toFloat()
            } else {
                darkOverlayLegacy
            }
            val useActualArt = json.optBoolean("useActualAlbumArtImage", defaults.useActualAlbumArtImage)
            val combinationMode = if (json.has("combinationMode")) {
                BackdropCombinationMode.fromId(json.optString("combinationMode", defaults.combinationMode.id))
            } else {
                BackdropCombinationMode.ALBUM_ART_ONLY
            }
            return BackdropConfiguration(
                enabled = json.optBoolean("enabled", defaults.enabled),
                useActualAlbumArtImage = useActualArt,
                artworkStyle = BackdropArtworkStyle.fromId(
                    json.optString("artworkStyle", defaults.artworkStyle.id)
                ),
                imageScaleMode = legacyScaleMode,
                useAlbumArtColors = json.optBoolean("useAlbumArtColors", defaults.useAlbumArtColors),
                style = BackdropStyle.fromId(json.optString("style", defaults.style.id)),
                primaryColorArgb = json.optInt("primaryColorArgb", defaults.primaryColorArgb),
                secondaryColorArgb = json.optInt("secondaryColorArgb", defaults.secondaryColorArgb),
                tertiaryColorArgb = json.optInt("tertiaryColorArgb", defaults.tertiaryColorArgb),
                gradientDirection = BackdropGradientDirection.fromId(
                    json.optString("gradientDirection", defaults.gradientDirection.id)
                ),
                gradientIntensity = json.optDouble("gradientIntensity", defaults.gradientIntensity.toDouble()).toFloat(),

                // Artistic Backdrop & Combination Mode
                combinationMode = combinationMode,
                artisticStyle = ArtisticBackdropStyle.fromId(
                    json.optString("artisticStyle", defaults.artisticStyle.id)
                ),
                artisticIntensity = json.optDouble("artisticIntensity", defaults.artisticIntensity.toDouble()).toFloat(),
                artisticBlendIntensity = json.optDouble("artisticBlendIntensity", defaults.artisticBlendIntensity.toDouble()).toFloat(),
                autoMusicStyleSelection = json.optBoolean("autoMusicStyleSelection", defaults.autoMusicStyleSelection),
                performancePreset = BackdropPerformancePreset.fromId(
                    json.optString("performancePreset", defaults.performancePreset.id)
                ),
                patternComplexity = json.optDouble("patternComplexity", defaults.patternComplexity.toDouble()).toFloat(),
                glowIntensity = json.optDouble("glowIntensity", defaults.glowIntensity.toDouble()).toFloat(),
                backgroundDarkness = json.optDouble("backgroundDarkness", defaults.backgroundDarkness.toDouble()).toFloat(),

                // Music-Synchronized Movement & Motion Controls
                musicSyncEnabled = json.optBoolean("musicSyncEnabled", defaults.musicSyncEnabled),
                reduceMotionOverride = json.optBoolean("reduceMotionOverride", defaults.reduceMotionOverride),
                movementPresetLevel = MovementPresetLevel.fromId(
                    json.optString("movementPresetLevel", defaults.movementPresetLevel.id)
                ),
                movementIntensity = json.optDouble("movementIntensity", defaults.movementIntensity.toDouble()).toFloat(),
                musicSensitivity = json.optDouble("musicSensitivity", defaults.musicSensitivity.toDouble()).toFloat(),
                bassResponse = json.optDouble("bassResponse", defaults.bassResponse.toDouble()).toFloat(),
                midrangeResponse = json.optDouble("midrangeResponse", defaults.midrangeResponse.toDouble()).toFloat(),
                trebleResponse = json.optDouble("trebleResponse", defaults.trebleResponse.toDouble()).toFloat(),
                beatResponse = json.optDouble("beatResponse", defaults.beatResponse.toDouble()).toFloat(),
                particleDensity = json.optDouble("particleDensity", defaults.particleDensity.toDouble()).toFloat(),
                waveAmplitude = json.optDouble("waveAmplitude", defaults.waveAmplitude.toDouble()).toFloat(),
                colorBloomIntensity = json.optDouble("colorBloomIntensity", defaults.colorBloomIntensity.toDouble()).toFloat(),
                backgroundDepth = json.optDouble("backgroundDepth", defaults.backgroundDepth.toDouble()).toFloat(),
                animationSmoothness = json.optDouble("animationSmoothness", defaults.animationSmoothness.toDouble()).toFloat(),

                // Per-Style Functional Artistic Controls
                flowSpeed = json.optDouble("flowSpeed", defaults.flowSpeed.toDouble()).toFloat(),
                flowDirection = BackdropAnimationDirection.fromId(
                    json.optString("flowDirection", defaults.flowDirection.id)
                ),
                fluidSoftness = json.optDouble("fluidSoftness", defaults.fluidSoftness.toDouble()).toFloat(),
                colorBlending = json.optDouble("colorBlending", defaults.colorBlending.toDouble()).toFloat(),
                auroraRibbonIntensity = json.optDouble("auroraRibbonIntensity", defaults.auroraRibbonIntensity.toDouble()).toFloat(),
                auroraLayerCount = json.optInt("auroraLayerCount", defaults.auroraLayerCount),
                inkDiffusionSpeed = json.optDouble("inkDiffusionSpeed", defaults.inkDiffusionSpeed.toDouble()).toFloat(),
                inkSpreadRadius = json.optDouble("inkSpreadRadius", defaults.inkSpreadRadius.toDouble()).toFloat(),
                inkColorDensity = json.optDouble("inkColorDensity", defaults.inkColorDensity.toDouble()).toFloat(),
                waveCount = json.optInt("waveCount", defaults.waveCount),
                waveFrequency = json.optDouble("waveFrequency", defaults.waveFrequency.toDouble()).toFloat(),
                particleSize = json.optDouble("particleSize", defaults.particleSize.toDouble()).toFloat(),
                cinematicDarkness = json.optDouble("cinematicDarkness", defaults.cinematicDarkness.toDouble()).toFloat(),
                fractalComplexity = json.optDouble("fractalComplexity", defaults.fractalComplexity.toDouble()).toFloat(),

                // Crop & Position
                cropMode = cropMode,
                horizontalPosition = json.optDouble("horizontalPosition", defaults.horizontalPosition.toDouble()).toFloat(),
                verticalPosition = json.optDouble("verticalPosition", defaults.verticalPosition.toDouble()).toFloat(),
                imageScale = json.optDouble("imageScale", defaults.imageScale.toDouble()).toFloat(),
                cropWidthFraction = json.optDouble("cropWidthFraction", defaults.cropWidthFraction.toDouble()).toFloat(),
                cropHeightFraction = json.optDouble("cropHeightFraction", defaults.cropHeightFraction.toDouble()).toFloat(),
                offsetXFraction = json.optDouble("offsetXFraction", defaults.offsetXFraction.toDouble()).toFloat(),
                offsetYFraction = json.optDouble("offsetYFraction", defaults.offsetYFraction.toDouble()).toFloat(),
                showCropGrid = json.optBoolean("showCropGrid", defaults.showCropGrid),
                backgroundAlignment = BackdropBackgroundAlignment.fromId(
                    json.optString("backgroundAlignment", defaults.backgroundAlignment.id)
                ),

                // Blur
                blurIntensity = json.optDouble("blurIntensity", defaults.blurIntensity.toDouble()).toFloat(),
                blurRadiusDp = json.optDouble("blurRadiusDp", defaults.blurRadiusDp.toDouble()).toFloat(),
                backgroundSoftness = json.optDouble("backgroundSoftness", defaults.backgroundSoftness.toDouble()).toFloat(),
                blurDirection = BackdropBlurDirection.fromId(
                    json.optString("blurDirection", defaults.blurDirection.id)
                ),

                // Fade & Transparency
                imageOpacity = json.optDouble("imageOpacity", defaults.imageOpacity.toDouble()).toFloat(),
                backgroundOpacity = json.optDouble("backgroundOpacity", defaults.backgroundOpacity.toDouble()).toFloat(),
                backgroundFade = json.optDouble("backgroundFade", defaults.backgroundFade.toDouble()).toFloat(),
                topFade = json.optDouble("topFade", defaults.topFade.toDouble()).toFloat(),
                bottomFade = json.optDouble("bottomFade", defaults.bottomFade.toDouble()).toFloat(),
                leftFade = json.optDouble("leftFade", defaults.leftFade.toDouble()).toFloat(),
                rightFade = json.optDouble("rightFade", defaults.rightFade.toDouble()).toFloat(),
                centerFade = json.optDouble("centerFade", defaults.centerFade.toDouble()).toFloat(),
                edgeFade = json.optDouble("edgeFade", defaults.edgeFade.toDouble()).toFloat(),
                darkFadeOverlay = json.optDouble("darkFadeOverlay", defaults.darkFadeOverlay.toDouble()).toFloat(),
                lightFadeOverlay = json.optDouble("lightFadeOverlay", defaults.lightFadeOverlay.toDouble()).toFloat(),
                fadeDirection = BackdropGradientDirection.fromId(
                    json.optString("fadeDirection", defaults.fadeDirection.id)
                ),

                // Color & Image Adjustments
                backgroundBrightness = json.optDouble("backgroundBrightness", defaults.backgroundBrightness.toDouble()).toFloat(),
                contrast = json.optDouble("contrast", defaults.contrast.toDouble()).toFloat(),
                backgroundSaturation = json.optDouble("backgroundSaturation", defaults.backgroundSaturation.toDouble()).toFloat(),
                temperature = json.optDouble("temperature", defaults.temperature.toDouble()).toFloat(),
                tint = json.optDouble("tint", defaults.tint.toDouble()).toFloat(),
                exposure = json.optDouble("exposure", defaults.exposure.toDouble()).toFloat(),
                highlights = json.optDouble("highlights", defaults.highlights.toDouble()).toFloat(),
                shadows = json.optDouble("shadows", defaults.shadows.toDouble()).toFloat(),
                gamma = json.optDouble("gamma", defaults.gamma.toDouble()).toFloat(),
                vibrance = json.optDouble("vibrance", defaults.vibrance.toDouble()).toFloat(),
                grayscale = json.optDouble("grayscale", defaults.grayscale.toDouble()).toFloat(),
                vignette = json.optDouble("vignette", defaults.vignette.toDouble()).toFloat(),
                sharpness = json.optDouble("sharpness", defaults.sharpness.toDouble()).toFloat(),

                // Overlay Customization
                overlayType = BackdropOverlayType.fromId(
                    json.optString("overlayType", defaults.overlayType.id)
                ),
                overlayOpacity = overlayOpacity,
                overlayColorArgb = json.optInt("overlayColorArgb", defaults.overlayColorArgb),
                overlaySecondaryColorArgb = json.optInt("overlaySecondaryColorArgb", defaults.overlaySecondaryColorArgb),
                overlayGradientDirection = BackdropGradientDirection.fromId(
                    json.optString("overlayGradientDirection", defaults.overlayGradientDirection.id)
                ),
                overlayGradientIntensity = json.optDouble("overlayGradientIntensity", defaults.overlayGradientIntensity.toDouble()).toFloat(),
                overlayBlendMode = BackdropOverlayBlendMode.fromId(
                    json.optString("overlayBlendMode", defaults.overlayBlendMode.id)
                ),
                darkOverlayIntensity = darkOverlayLegacy,
                colorOverlayIntensity = json.optDouble("colorOverlayIntensity", defaults.colorOverlayIntensity.toDouble()).toFloat(),

                // Ambient Effects
                animationEnabled = json.optBoolean("animationEnabled", defaults.animationEnabled),
                animationSpeed = json.optDouble("animationSpeed", defaults.animationSpeed.toDouble()).toFloat(),
                ambientColorGlowEnabled = json.optBoolean("ambientColorGlowEnabled", defaults.ambientColorGlowEnabled),
                ambientGlowIntensity = json.optDouble("ambientGlowIntensity", defaults.ambientGlowIntensity.toDouble()).toFloat(),
                ambientGlowSpeed = json.optDouble("ambientGlowSpeed", defaults.ambientGlowSpeed.toDouble()).toFloat(),
                edgeLightingEnabled = json.optBoolean("edgeLightingEnabled", defaults.edgeLightingEnabled),
                edgeLightingIntensity = json.optDouble("edgeLightingIntensity", defaults.edgeLightingIntensity.toDouble()).toFloat(),
                edgeLightingSpeed = json.optDouble("edgeLightingSpeed", defaults.edgeLightingSpeed.toDouble()).toFloat(),
                edgeLightingDirection = BackdropAnimationDirection.fromId(
                    json.optString("edgeLightingDirection", defaults.edgeLightingDirection.id)
                ),
                ambientColorMovementEnabled = json.optBoolean("ambientColorMovementEnabled", defaults.ambientColorMovementEnabled),
                ambientColorMovementIntensity = json.optDouble("ambientColorMovementIntensity", defaults.ambientColorMovementIntensity.toDouble()).toFloat(),
                ambientColorMovementSpeed = json.optDouble("ambientColorMovementSpeed", defaults.ambientColorMovementSpeed.toDouble()).toFloat(),
                ambientColorMovementDirection = BackdropAnimationDirection.fromId(
                    json.optString("ambientColorMovementDirection", defaults.ambientColorMovementDirection.id)
                ),
                lightSweepEnabled = json.optBoolean("lightSweepEnabled", defaults.lightSweepEnabled),
                lightSweepIntensity = json.optDouble("lightSweepIntensity", defaults.lightSweepIntensity.toDouble()).toFloat(),
                lightSweepSpeed = json.optDouble("lightSweepSpeed", defaults.lightSweepSpeed.toDouble()).toFloat(),
                lightSweepDirection = BackdropAnimationDirection.fromId(
                    json.optString("lightSweepDirection", defaults.lightSweepDirection.id)
                ),
                slowColorTransitionsEnabled = json.optBoolean("slowColorTransitionsEnabled", defaults.slowColorTransitionsEnabled),
                slowColorTransitionSpeed = json.optDouble("slowColorTransitionSpeed", defaults.slowColorTransitionSpeed.toDouble()).toFloat(),
                gentleBackgroundAnimationEnabled = json.optBoolean("gentleBackgroundAnimationEnabled", defaults.gentleBackgroundAnimationEnabled),
                gentleBackgroundAnimationIntensity = json.optDouble("gentleBackgroundAnimationIntensity", defaults.gentleBackgroundAnimationIntensity.toDouble()).toFloat(),
                gentleBackgroundAnimationSpeed = json.optDouble("gentleBackgroundAnimationSpeed", defaults.gentleBackgroundAnimationSpeed.toDouble()).toFloat(),

                // Advanced
                maxBlurQuality = BackdropQualityTier.fromId(
                    json.optString("maxBlurQuality", defaults.maxBlurQuality.id)
                ),
                imageRenderingQuality = BackdropQualityTier.fromId(
                    json.optString("imageRenderingQuality", defaults.imageRenderingQuality.id)
                ),
                gradientSmoothness = json.optDouble("gradientSmoothness", defaults.gradientSmoothness.toDouble()).toFloat(),
                edgeFeathering = json.optDouble("edgeFeathering", defaults.edgeFeathering.toDouble()).toFloat(),
                noiseReduction = json.optDouble("noiseReduction", defaults.noiseReduction.toDouble()).toFloat(),
                transitionDurationMs = json.optInt("transitionDurationMs", defaults.transitionDurationMs),
                crossfadeStyle = BackdropCrossfadeStyle.fromId(
                    json.optString("crossfadeStyle", defaults.crossfadeStyle.id)
                ),

                presetId = json.optString("presetId", defaults.presetId).ifBlank { BackdropPresetIds.DYNAMIC_ALBUM_ART }
            ).sanitized()
        }

        internal fun encodeOverrides(map: Map<String, PerScreenBackdropSettings>): String {
            val root = JSONObject()
            map.forEach { (screenId, settings) ->
                if (BackdropScreenId.fromId(screenId) != null && !settings.useGlobalSettings) {
                    val entry = JSONObject().apply {
                        put("screenId", screenId)
                        put("useGlobalSettings", false)
                        put("config", encodeConfig(settings.config))
                    }
                    root.put(screenId, entry)
                }
            }
            return root.toString()
        }

        internal fun decodeOverrides(raw: String?): Map<String, PerScreenBackdropSettings> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(raw)
                val result = LinkedHashMap<String, PerScreenBackdropSettings>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (BackdropScreenId.fromId(key) == null) continue
                    val obj = root.optJSONObject(key) ?: continue
                    val useGlobal = obj.optBoolean("useGlobalSettings", true)
                    if (!useGlobal) {
                        val cfg = decodeConfig(obj.optJSONObject("config"))
                        result[key] = PerScreenBackdropSettings(
                            screenId = key,
                            useGlobalSettings = false,
                            config = cfg
                        )
                    }
                }
                result
            }.getOrDefault(emptyMap())
        }

        internal fun encodeCustomPresets(presets: List<BackdropPreset>): String {
            val arr = JSONArray()
            presets.filter { !it.isBuiltIn }.forEach { preset ->
                arr.put(
                    JSONObject().apply {
                        put("id", preset.id)
                        put("name", preset.name)
                        put("config", encodeConfig(preset.config))
                    }
                )
            }
            return arr.toString()
        }

        internal fun decodeCustomPresets(raw: String?): List<BackdropPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        val name = obj.optString("name", "").trim()
                        if (id.isEmpty() || name.isEmpty()) continue
                        add(
                            BackdropPreset(
                                id = id,
                                name = name,
                                isBuiltIn = false,
                                config = decodeConfig(obj.optJSONObject("config")).copy(presetId = id)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }

    private val safeData: Flow<Preferences> = context.dynamicBackdropDataStore.data.catch { exception ->
        if (exception is IOException) {
            Log.e(BACKDROP_PREFS_TAG, "IO error reading backdrop preferences, using defaults", exception)
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val settingsStateFlow: Flow<DynamicBackdropSettingsState> = safeData.map { prefs ->
        val global = runCatching {
            val raw = prefs[KEY_GLOBAL_CONFIG_JSON]
            if (raw.isNullOrBlank()) BackdropConfiguration.defaultGlobal()
            else decodeConfig(JSONObject(raw))
        }.getOrDefault(BackdropConfiguration.defaultGlobal())

        val overrides = decodeOverrides(prefs[KEY_SCREEN_OVERRIDES_JSON])
        val customPresets = decodeCustomPresets(prefs[KEY_CUSTOM_PRESETS_JSON])

        DynamicBackdropSettingsState(
            globalConfig = global,
            screenOverrides = overrides,
            customPresets = customPresets
        )
    }

    val settingsState: StateFlow<DynamicBackdropSettingsState> = settingsStateFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = DynamicBackdropSettingsState()
    )

    /**
     * Updates global backdrop defaults ONLY. Never overwrites individually customized screens.
     */
    suspend fun updateGlobalConfigSuspend(transform: (BackdropConfiguration) -> BackdropConfiguration) {
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val current = runCatching {
                    prefs[KEY_GLOBAL_CONFIG_JSON]?.takeIf { it.isNotBlank() }?.let { decodeConfig(JSONObject(it)) }
                }.getOrNull() ?: BackdropConfiguration.defaultGlobal()
                val updated = transform(current).sanitized()
                prefs[KEY_GLOBAL_CONFIG_JSON] = encodeConfig(updated).toString()
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed updating global backdrop config", e)
        }
    }

    fun updateGlobalConfig(transform: (BackdropConfiguration) -> BackdropConfiguration) {
        scope.launch { updateGlobalConfigSuspend(transform) }
    }

    /**
     * Saves an independent per-screen configuration for [screenId] without touching any other screen
     * or global settings.
     */
    suspend fun setScreenOverrideSuspend(screenId: BackdropScreenId, config: BackdropConfiguration) {
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val currentMap = decodeOverrides(prefs[KEY_SCREEN_OVERRIDES_JSON]).toMutableMap()
                currentMap[screenId.id] = PerScreenBackdropSettings(
                    screenId = screenId.id,
                    useGlobalSettings = false,
                    config = config.sanitized()
                )
                prefs[KEY_SCREEN_OVERRIDES_JSON] = encodeOverrides(currentMap)
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed saving per-screen override for ${screenId.id}", e)
        }
    }

    fun setScreenOverride(screenId: BackdropScreenId, config: BackdropConfiguration) {
        scope.launch { setScreenOverrideSuspend(screenId, config) }
    }

    /**
     * Copies the effective backdrop configuration from [sourceScreenId] (or Global when null)
     * into [targetScreenId] as an independent override without modifying [sourceScreenId].
     */
    suspend fun copyScreenSettingsSuspend(
        sourceScreenId: BackdropScreenId?,
        targetScreenId: BackdropScreenId
    ) {
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val global = runCatching {
                    prefs[KEY_GLOBAL_CONFIG_JSON]?.takeIf { it.isNotBlank() }?.let { decodeConfig(JSONObject(it)) }
                }.getOrNull() ?: BackdropConfiguration.defaultGlobal()
                val currentMap = decodeOverrides(prefs[KEY_SCREEN_OVERRIDES_JSON]).toMutableMap()
                val snapshotState = DynamicBackdropSettingsState(
                    globalConfig = global,
                    screenOverrides = currentMap
                )
                val sourceConfig = if (sourceScreenId == null) {
                    global.sanitized()
                } else {
                    snapshotState.resolveSavedConfigForScreen(sourceScreenId)
                }
                currentMap[targetScreenId.id] = PerScreenBackdropSettings(
                    screenId = targetScreenId.id,
                    useGlobalSettings = false,
                    config = sourceConfig.sanitized()
                )
                prefs[KEY_SCREEN_OVERRIDES_JSON] = encodeOverrides(currentMap)
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed copying backdrop settings to ${targetScreenId.id}", e)
        }
    }

    fun copyScreenSettings(sourceScreenId: BackdropScreenId?, targetScreenId: BackdropScreenId) {
        scope.launch { copyScreenSettingsSuspend(sourceScreenId, targetScreenId) }
    }

    /**
     * Returns ONLY [screenId] to Global inheritance without affecting any other customized screen.
     */
    suspend fun resetScreenToGlobalSuspend(screenId: BackdropScreenId) {
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val currentMap = decodeOverrides(prefs[KEY_SCREEN_OVERRIDES_JSON]).toMutableMap()
                currentMap.remove(screenId.id)
                prefs[KEY_SCREEN_OVERRIDES_JSON] = encodeOverrides(currentMap)
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed resetting screen ${screenId.id} to global", e)
        }
    }

    fun resetScreenToGlobal(screenId: BackdropScreenId) {
        scope.launch { resetScreenToGlobalSuspend(screenId) }
    }

    /**
     * Applies [preset] to one or more screens independently (creating/updating overrides for each
     * target screen while leaving all other screens untouched).
     */
    suspend fun applyPresetToScreensSuspend(preset: BackdropPreset, screenIds: Set<BackdropScreenId>) {
        if (screenIds.isEmpty()) return
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val currentMap = decodeOverrides(prefs[KEY_SCREEN_OVERRIDES_JSON]).toMutableMap()
                val presetConfig = preset.config.sanitized().copy(presetId = preset.id)
                screenIds.forEach { screenId ->
                    currentMap[screenId.id] = PerScreenBackdropSettings(
                        screenId = screenId.id,
                        useGlobalSettings = false,
                        config = presetConfig
                    )
                }
                prefs[KEY_SCREEN_OVERRIDES_JSON] = encodeOverrides(currentMap)
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed applying preset ${preset.id} to screens", e)
        }
    }

    fun applyPresetToScreens(preset: BackdropPreset, screenIds: Set<BackdropScreenId>) {
        scope.launch { applyPresetToScreensSuspend(preset, screenIds) }
    }

    suspend fun saveCustomPresetSuspend(name: String, config: BackdropConfiguration): BackdropPreset? {
        val cleanName = name.trim().take(36)
        if (cleanName.isEmpty()) return null
        val id = "user_${UUID.randomUUID().toString().take(12)}"
        val newPreset = BackdropPreset(
            id = id,
            name = cleanName,
            isBuiltIn = false,
            config = config.sanitized().copy(presetId = id)
        )
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val existing = decodeCustomPresets(prefs[KEY_CUSTOM_PRESETS_JSON]).toMutableList()
                existing.add(0, newPreset)
                prefs[KEY_CUSTOM_PRESETS_JSON] = encodeCustomPresets(existing)
            }
            return newPreset
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed saving custom preset", e)
            return null
        }
    }

    fun saveCustomPreset(name: String, config: BackdropConfiguration, onSaved: ((BackdropPreset?) -> Unit)? = null) {
        scope.launch {
            val saved = saveCustomPresetSuspend(name, config)
            onSaved?.invoke(saved)
        }
    }

    /**
     * Duplicates any preset (built-in or custom) into a new editable custom preset preserving
     * every adjustment field.
     */
    suspend fun duplicatePresetSuspend(source: BackdropPreset, customName: String? = null): BackdropPreset? {
        val targetName = (customName?.trim()?.takeIf { it.isNotEmpty() } ?: "${source.name} Copy").take(36)
        return saveCustomPresetSuspend(targetName, source.config)
    }

    fun duplicatePreset(source: BackdropPreset, customName: String? = null, onSaved: ((BackdropPreset?) -> Unit)? = null) {
        scope.launch {
            val duplicated = duplicatePresetSuspend(source, customName)
            onSaved?.invoke(duplicated)
        }
    }

    suspend fun renameCustomPresetSuspend(presetId: String, newName: String) {
        val cleanName = newName.trim().take(36)
        if (cleanName.isEmpty()) return
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val updated = decodeCustomPresets(prefs[KEY_CUSTOM_PRESETS_JSON]).map { preset ->
                    if (preset.id == presetId) preset.copy(name = cleanName) else preset
                }
                prefs[KEY_CUSTOM_PRESETS_JSON] = encodeCustomPresets(updated)
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed renaming preset $presetId", e)
        }
    }

    fun renameCustomPreset(presetId: String, newName: String) {
        scope.launch { renameCustomPresetSuspend(presetId, newName) }
    }

    suspend fun deleteCustomPresetSuspend(presetId: String) {
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                val updated = decodeCustomPresets(prefs[KEY_CUSTOM_PRESETS_JSON])
                    .filterNot { it.id == presetId }
                prefs[KEY_CUSTOM_PRESETS_JSON] = encodeCustomPresets(updated)
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed deleting preset $presetId", e)
        }
    }

    fun deleteCustomPreset(presetId: String) {
        scope.launch { deleteCustomPresetSuspend(presetId) }
    }

    /**
     * Restores the original default Dynamic Backdrop configuration and clears all per-screen overrides.
     */
    suspend fun resetAllSuspend(clearCustomPresets: Boolean = false) {
        try {
            context.dynamicBackdropDataStore.edit { prefs ->
                prefs[KEY_GLOBAL_CONFIG_JSON] = encodeConfig(BackdropConfiguration.defaultGlobal()).toString()
                prefs.remove(KEY_SCREEN_OVERRIDES_JSON)
                if (clearCustomPresets) {
                    prefs.remove(KEY_CUSTOM_PRESETS_JSON)
                }
            }
        } catch (e: Exception) {
            Log.e(BACKDROP_PREFS_TAG, "Failed resetting all backdrop preferences", e)
        }
    }

    fun resetAll(clearCustomPresets: Boolean = false) {
        scope.launch { resetAllSuspend(clearCustomPresets) }
    }
}
