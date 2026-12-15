package ui.backdrop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropCombinationMode
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropDeviceCapability
import domain.backdrop.BackdropPerformancePreset
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropRenderProfile
import domain.backdrop.ExtractedBackdropPalette
import domain.backdrop.MovementPresetLevel
import domain.backdrop.MusicReactiveModulation
import ui.theme.EditorialColors
import java.util.Locale
import kotlin.math.roundToInt

// ============================================================================
// ARTISTIC STYLES, COMBINATION MODES & PER-STYLE FUNCTIONAL CONTROLS
// ============================================================================
@Composable
internal fun ArtisticCategoryControls(
    config: BackdropConfiguration,
    palette: ExtractedBackdropPalette,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    val activeStyle = config.effectiveArtisticStyle
    val context = LocalContext.current
    val isLowCapabilityDevice = remember(context) {
        BackdropDeviceCapability.isLowCapabilityDevice(context)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Combination Mode (all 8 modes)
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Album Art & Artistic Combination",
                subtitle = "Combine the actual playing cover with artistic album-art color motion or use either solo",
                colors = colors
            )
            StudioChoiceChipRow(
                items = BackdropCombinationMode.entries,
                selectedItem = config.combinationMode,
                labelFor = { it.shortLabel },
                keyFor = { it.id },
                onSelect = { mode ->
                    val forcedStyle = mode.forcedArtisticStyle
                    onConfigChange(
                        config.copy(
                            combinationMode = mode,
                            artisticStyle = forcedStyle ?: config.artisticStyle,
                            useActualAlbumArtImage = mode.showsAlbumArt || config.useActualAlbumArtImage,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                tagPrefix = "studio_combination_mode"
            )

            StudioToggleRow(
                title = "Show Actual Album Art",
                subtitle = "Render the playing track's real cover behind artistic color layers",
                checked = config.combinationMode.showsAlbumArt && config.useActualAlbumArtImage,
                onCheckedChange = { showArt ->
                    val nextMode = when {
                        showArt && !config.combinationMode.showsAlbumArt -> BackdropCombinationMode.ALBUM_ART_FLUID
                        !showArt && config.combinationMode.showsAlbumArt -> BackdropCombinationMode.ARTISTIC_COLORS_ONLY
                        else -> config.combinationMode
                    }
                    onConfigChange(
                        config.copy(
                            combinationMode = nextMode,
                            useActualAlbumArtImage = showArt,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                testTag = "studio_show_album_art_switch"
            )
        }

        // 2. All 16 Artistic Backdrop Styles with lightweight cached live palette thumbnails
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Artistic Backdrop Styles (16)",
                subtitle = "Each song generates a unique, smoothly flowing pattern from its extracted album-art colors",
                colors = colors
            )
            val rows = ArtisticBackdropStyle.entries.chunked(2)
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { style ->
                        val selected = config.showsArtisticLayer && activeStyle == style
                        ArtisticStyleTile(
                            style = style,
                            palette = palette,
                            selected = selected,
                            isDarkTheme = colors.isDark,
                            onClick = {
                                val nextMode = if (config.combinationMode == BackdropCombinationMode.ALBUM_ART_ONLY) {
                                    BackdropCombinationMode.ARTISTIC_COLORS_ONLY
                                } else if (config.combinationMode.forcedArtisticStyle != null &&
                                    config.combinationMode.forcedArtisticStyle != style
                                ) {
                                    BackdropCombinationMode.ARTISTIC_COLORS_ONLY
                                } else {
                                    config.combinationMode
                                }
                                onConfigChange(
                                    config.copy(
                                        combinationMode = nextMode,
                                        artisticStyle = style,
                                        presetId = BackdropPresetIds.CUSTOM
                                    )
                                )
                            },
                            colors = colors,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. Performance Preset & Device Adaptation
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Performance Preset",
                subtitle = if (isLowCapabilityDevice) {
                    "Adaptive fallback active for this device to keep motion smooth and responsive"
                } else {
                    "Balance visual detail, particle density, and target frame rate for your device"
                },
                colors = colors
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackdropPerformancePreset.entries.forEach { preset ->
                    val selected = config.performancePreset == preset
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.accentStrong else colors.surfaceTinted,
                        border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                        onClick = {
                            onConfigChange(
                                config.applyPerformancePreset(preset).copy(presetId = BackdropPresetIds.CUSTOM)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("studio_performance_preset_${preset.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = preset.displayName,
                                fontFamily = OutfitFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (selected) colors.onAccentStrong else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. Independent Layer, Pattern Complexity, Glow & Readability Controls
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Colour, Complexity & Readability",
                subtitle = "Fine-tune colour strength, pattern intricacy, glow, darkness, and cover blend",
                colors = colors
            )
            StudioSliderControl(
                label = "Colour Intensity",
                value = config.artisticIntensity,
                defaultValue = defaults.artisticIntensity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.artisticIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(artisticIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_artistic_intensity"
            )
            StudioSliderControl(
                label = "Pattern Complexity",
                value = config.patternComplexity,
                defaultValue = defaults.patternComplexity,
                valueRange = 0.20f..1.0f,
                valueText = "${(config.patternComplexity * 100).roundToInt()}%",
                onValueChange = {
                    onConfigChange(
                        config.copy(
                            patternComplexity = it,
                            performancePreset = BackdropPerformancePreset.CUSTOM,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                sliderTag = "studio_slider_pattern_complexity"
            )
            StudioSliderControl(
                label = "Glow Intensity",
                value = config.glowIntensity,
                defaultValue = defaults.glowIntensity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.glowIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(glowIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_glow_intensity"
            )
            StudioSliderControl(
                label = "Background Darkness",
                value = config.backgroundDarkness,
                defaultValue = defaults.backgroundDarkness,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.backgroundDarkness * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(backgroundDarkness = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_background_darkness"
            )
            if (config.showsAlbumArtLayer && config.showsArtisticLayer) {
                StudioSliderControl(
                    label = "Artistic Blend Intensity",
                    value = config.artisticBlendIntensity,
                    defaultValue = defaults.artisticBlendIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.artisticBlendIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(artisticBlendIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_artistic_blend"
                )
            }
            if (config.showsAlbumArtLayer) {
                StudioSliderControl(
                    label = "Album Art Opacity",
                    value = config.imageOpacity,
                    defaultValue = defaults.imageOpacity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.imageOpacity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(imageOpacity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_artistic_album_opacity"
                )
                StudioSliderControl(
                    label = "Album Art Blur",
                    value = config.blurIntensity,
                    defaultValue = defaults.blurIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.blurIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(blurIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_artistic_blur"
                )
            }
            StudioSliderControl(
                label = "Dark Overlay",
                value = config.darkOverlayIntensity,
                defaultValue = defaults.darkOverlayIntensity,
                valueRange = 0.0f..0.92f,
                valueText = "${(config.darkOverlayIntensity * 100).roundToInt()}%",
                onValueChange = {
                    onConfigChange(
                        config.copy(
                            darkOverlayIntensity = it,
                            overlayOpacity = it,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                sliderTag = "studio_slider_artistic_dark_overlay"
            )
            StudioSliderControl(
                label = "Color Overlay",
                value = config.colorOverlayIntensity,
                defaultValue = defaults.colorOverlayIntensity,
                valueRange = 0.0f..0.85f,
                valueText = "${(config.colorOverlayIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(colorOverlayIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_artistic_color_overlay"
            )
        }

        // 5. Per-Style Functional Controls (all 16 styles)
        if (config.showsArtisticLayer) {
            StudioSectionCard(colors = colors) {
                StudioSectionTitle(
                    title = "${activeStyle.displayName} Controls",
                    subtitle = activeStyle.description,
                    colors = colors
                )
                when (activeStyle) {
                    ArtisticBackdropStyle.COSMIC_FLOW,
                    ArtisticBackdropStyle.FLUID_COLOR_WAVES,
                    ArtisticBackdropStyle.LIQUID_MARBLE -> {
                        StudioSliderControl(
                            label = "Flow Speed",
                            value = config.flowSpeed,
                            defaultValue = defaults.flowSpeed,
                            valueRange = 0.10f..1.50f,
                            valueText = String.format(Locale.US, "%.2fx", config.flowSpeed),
                            onValueChange = { onConfigChange(config.copy(flowSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_flow_speed"
                        )
                        Text(
                            text = "Flow Direction",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = colors.textPrimary
                        )
                        StudioChoiceChipRow(
                            items = BackdropAnimationDirection.entries,
                            selectedItem = config.flowDirection,
                            labelFor = { it.displayName },
                            keyFor = { it.id },
                            onSelect = { onConfigChange(config.copy(flowDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            tagPrefix = "studio_flow_direction"
                        )
                        StudioSliderControl(
                            label = "Fluid Softness",
                            value = config.fluidSoftness,
                            defaultValue = defaults.fluidSoftness,
                            valueRange = 0.10f..1.0f,
                            valueText = "${(config.fluidSoftness * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(fluidSoftness = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_fluid_softness"
                        )
                        StudioSliderControl(
                            label = "Color Blending",
                            value = config.colorBlending,
                            defaultValue = defaults.colorBlending,
                            valueRange = 0.10f..1.0f,
                            valueText = "${(config.colorBlending * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(colorBlending = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_color_blending"
                        )
                    }

                    ArtisticBackdropStyle.AURORA_FLOW -> {
                        StudioSliderControl(
                            label = "Ribbon Intensity",
                            value = config.auroraRibbonIntensity,
                            defaultValue = defaults.auroraRibbonIntensity,
                            valueRange = 0.10f..1.0f,
                            valueText = "${(config.auroraRibbonIntensity * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(auroraRibbonIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_aurora_ribbon_intensity"
                        )
                        StudioSliderControl(
                            label = "Aurora Layers",
                            value = config.auroraLayerCount.toFloat(),
                            defaultValue = defaults.auroraLayerCount.toFloat(),
                            valueRange = 2f..6f,
                            valueText = "${config.auroraLayerCount} layers",
                            onValueChange = { onConfigChange(config.copy(auroraLayerCount = it.roundToInt(), presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_aurora_layers"
                        )
                        StudioSliderControl(
                            label = "Ribbon Wave Amplitude",
                            value = config.waveAmplitude,
                            defaultValue = defaults.waveAmplitude,
                            valueRange = 0.10f..1.0f,
                            valueText = "${(config.waveAmplitude * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(waveAmplitude = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_aurora_wave_amp"
                        )
                    }

                    ArtisticBackdropStyle.INK_FLOW -> {
                        StudioSliderControl(
                            label = "Ink Diffusion Speed",
                            value = config.inkDiffusionSpeed,
                            defaultValue = defaults.inkDiffusionSpeed,
                            valueRange = 0.10f..1.50f,
                            valueText = String.format(Locale.US, "%.2fx", config.inkDiffusionSpeed),
                            onValueChange = { onConfigChange(config.copy(inkDiffusionSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_ink_diffusion_speed"
                        )
                        StudioSliderControl(
                            label = "Ink Spread Radius",
                            value = config.inkSpreadRadius,
                            defaultValue = defaults.inkSpreadRadius,
                            valueRange = 0.15f..1.0f,
                            valueText = "${(config.inkSpreadRadius * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(inkSpreadRadius = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_ink_spread_radius"
                        )
                        StudioSliderControl(
                            label = "Ink Color Density",
                            value = config.inkColorDensity,
                            defaultValue = defaults.inkColorDensity,
                            valueRange = 0.15f..1.0f,
                            valueText = "${(config.inkColorDensity * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(inkColorDensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_ink_color_density"
                        )
                    }

                    ArtisticBackdropStyle.ENERGY_SPECTRUM,
                    ArtisticBackdropStyle.MUSICAL_FLOW -> {
                        StudioSliderControl(
                            label = "Wave Count",
                            value = config.waveCount.toFloat(),
                            defaultValue = defaults.waveCount.toFloat(),
                            valueRange = 2f..8f,
                            valueText = "${config.waveCount} bands",
                            onValueChange = { onConfigChange(config.copy(waveCount = it.roundToInt(), presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_wave_count"
                        )
                        StudioSliderControl(
                            label = "Wave Frequency",
                            value = config.waveFrequency,
                            defaultValue = defaults.waveFrequency,
                            valueRange = 0.15f..1.50f,
                            valueText = String.format(Locale.US, "%.2fx", config.waveFrequency),
                            onValueChange = { onConfigChange(config.copy(waveFrequency = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_wave_frequency"
                        )
                        StudioSliderControl(
                            label = "Wave Amplitude",
                            value = config.waveAmplitude,
                            defaultValue = defaults.waveAmplitude,
                            valueRange = 0.10f..1.0f,
                            valueText = "${(config.waveAmplitude * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(waveAmplitude = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_style_wave_amplitude"
                        )
                    }

                    ArtisticBackdropStyle.CELESTIAL_RINGS,
                    ArtisticBackdropStyle.CRYSTAL_FROST -> {
                        StudioSliderControl(
                            label = "Particle Density",
                            value = config.particleDensity,
                            defaultValue = defaults.particleDensity,
                            valueRange = 0.10f..1.0f,
                            valueText = "${(config.particleDensity * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(particleDensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_style_particle_density"
                        )
                        StudioSliderControl(
                            label = "Particle Size",
                            value = config.particleSize,
                            defaultValue = defaults.particleSize,
                            valueRange = 0.15f..1.0f,
                            valueText = "${(config.particleSize * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(particleSize = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_particle_size"
                        )
                    }

                    ArtisticBackdropStyle.FIRE_AND_SMOKE,
                    ArtisticBackdropStyle.WATER_REFLECTIONS -> {
                        StudioSliderControl(
                            label = "Cinematic Darkness",
                            value = config.cinematicDarkness,
                            defaultValue = defaults.cinematicDarkness,
                            valueRange = 0.0f..1.0f,
                            valueText = "${(config.cinematicDarkness * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(cinematicDarkness = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_cinematic_darkness"
                        )
                        StudioSliderControl(
                            label = "Atmospheric Depth",
                            value = config.backgroundDepth,
                            defaultValue = defaults.backgroundDepth,
                            valueRange = 0.0f..1.0f,
                            valueText = "${(config.backgroundDepth * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(backgroundDepth = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_cinematic_depth"
                        )
                    }

                    ArtisticBackdropStyle.FRACTAL_FLOW,
                    ArtisticBackdropStyle.FLORAL_GEOMETRY -> {
                        StudioSliderControl(
                            label = "Fractal Complexity",
                            value = config.fractalComplexity,
                            defaultValue = defaults.fractalComplexity,
                            valueRange = 0.15f..1.0f,
                            valueText = "${(config.fractalComplexity * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(fractalComplexity = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_fractal_complexity"
                        )
                        StudioSliderControl(
                            label = "Color Bloom Intensity",
                            value = config.colorBloomIntensity,
                            defaultValue = defaults.colorBloomIntensity,
                            valueRange = 0.0f..1.0f,
                            valueText = "${(config.colorBloomIntensity * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(colorBloomIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_fractal_bloom"
                        )
                    }

                    ArtisticBackdropStyle.BOTANICAL_GLOW,
                    ArtisticBackdropStyle.LOTUS_BLOOM,
                    ArtisticBackdropStyle.DREAMSCAPE -> {
                        StudioSliderControl(
                            label = "Color Bloom Intensity",
                            value = config.colorBloomIntensity,
                            defaultValue = defaults.colorBloomIntensity,
                            valueRange = 0.0f..1.0f,
                            valueText = "${(config.colorBloomIntensity * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(colorBloomIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_style_bloom_intensity"
                        )
                        StudioSliderControl(
                            label = "Background Depth",
                            value = config.backgroundDepth,
                            defaultValue = defaults.backgroundDepth,
                            valueRange = 0.0f..1.0f,
                            valueText = "${(config.backgroundDepth * 100).roundToInt()}%",
                            onValueChange = { onConfigChange(config.copy(backgroundDepth = it, presetId = BackdropPresetIds.CUSTOM)) },
                            colors = colors,
                            sliderTag = "studio_slider_style_depth"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtisticStyleTile(
    style: ArtisticBackdropStyle,
    palette: ExtractedBackdropPalette,
    selected: Boolean,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.accentPill.copy(alpha = 0.35f) else colors.surfaceTinted,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.75.dp,
            color = if (selected) colors.accentStrong else colors.cardBorder
        ),
        modifier = modifier
            .heightIn(min = 66.dp)
            .testTag("studio_artistic_style_${style.id}")
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(0.75.dp, colors.cardBorder, RoundedCornerShape(10.dp))
            ) {
                val thumbnailConfig = remember(style) {
                    BackdropConfiguration(
                        enabled = true,
                        artisticStyle = style,
                        artisticIntensity = 0.92f,
                        animationEnabled = false
                    )
                }
                ArtisticBackdropLayer(
                    artisticStyle = style,
                    palette = palette,
                    config = thumbnailConfig,
                    phaseProvider = { 0.24f },
                    modulationProvider = { MusicReactiveModulation.IDLE },
                    isDarkTheme = isDarkTheme,
                    overAlbumArt = false,
                    renderProfile = BackdropRenderProfile.THUMBNAIL,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = style.shortLabel,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = if (selected) colors.accentStrong else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = style.displayName,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ============================================================================
// MUSIC-SYNCHRONIZED MOVEMENT & ALL 13 MOTION CONTROLS
// ============================================================================
@Composable
internal fun MusicSyncCategoryControls(
    config: BackdropConfiguration,
    liveModulation: MusicReactiveModulation,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Master Music Sync + Live Audio Meter + Auto Character Selection + Reduce Motion
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Music-Synchronized Visual Movement",
                subtitle = "Reacts smoothly to bass, midrange vocals, treble percussion, and musical dynamics using MAYUR's playback stream",
                colors = colors
            )
            StudioToggleRow(
                title = "Music-Synchronized Movement",
                subtitle = "OFF by default. Uses live playback spectrum & waveform without microphone permission",
                checked = config.musicSyncEnabled,
                onCheckedChange = { enabled ->
                    onConfigChange(
                        config.copy(
                            musicSyncEnabled = enabled,
                            animationEnabled = if (enabled) true else config.animationEnabled,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                testTag = "studio_music_sync_switch"
            )

            // Live Audio Reactivity Readout Strip
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceTinted,
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_live_audio_meter")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = if (config.musicSyncEnabled && liveModulation.hasLiveSignal) colors.accentStrong else colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (!config.musicSyncEnabled) {
                                    "Music Sync Paused"
                                } else if (liveModulation.hasLiveSignal) {
                                    "Live Reactivity • ${liveModulation.characterProfile.displayName}"
                                } else {
                                    "Ready • Play music to drive motion"
                                },
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = colors.textPrimary
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniEnergyBar("Bass", liveModulation.lowEnergy, colors, Modifier.weight(1f))
                        MiniEnergyBar("Mid", liveModulation.midEnergy, colors, Modifier.weight(1f))
                        MiniEnergyBar("Treble", liveModulation.highEnergy, colors, Modifier.weight(1f))
                        MiniEnergyBar("Energy", liveModulation.onsetStrength, colors, Modifier.weight(1f))
                    }
                }
            }

            StudioToggleRow(
                title = "Automatic Music-Style Selection",
                subtitle = "Adapts artistic style to detected music character (${liveModulation.characterProfile.displayName}). Turn OFF to keep your selected style fixed",
                checked = config.autoMusicStyleSelection,
                onCheckedChange = {
                    onConfigChange(config.copy(autoMusicStyleSelection = it, presetId = BackdropPresetIds.CUSTOM))
                },
                colors = colors,
                testTag = "studio_auto_music_style_switch"
            )

            StudioToggleRow(
                title = "Reduce Motion",
                subtitle = "Pause continuous visual motion while preserving album-art colors and layout",
                checked = config.reduceMotionOverride,
                onCheckedChange = {
                    onConfigChange(config.copy(reduceMotionOverride = it, presetId = BackdropPresetIds.CUSTOM))
                },
                colors = colors,
                testTag = "studio_reduce_motion_switch"
            )
        }

        // 2. Movement Presets (Low / Balanced / High / Custom)
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Movement Profile Preset",
                subtitle = "Quickly balance energy and responsiveness, or fine-tune all 13 sliders below",
                colors = colors
            )
            StudioChoiceChipRow(
                items = MovementPresetLevel.entries,
                selectedItem = config.movementPresetLevel,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { level ->
                    onConfigChange(config.applyMovementPreset(level).copy(presetId = BackdropPresetIds.CUSTOM))
                },
                colors = colors,
                tagPrefix = "studio_movement_preset"
            )
        }

        // 3. All 13 Movement Customization Controls
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Movement & Frequency Response",
                subtitle = "Customize how low, mid, high frequencies, and dynamics animate the backdrop",
                colors = colors
            )
            StudioSliderControl(
                label = "Movement Intensity",
                value = config.movementIntensity,
                defaultValue = defaults.movementIntensity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.movementIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(movementIntensity = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_movement_intensity"
            )
            StudioSliderControl(
                label = "Animation Speed",
                value = config.animationSpeed,
                defaultValue = defaults.animationSpeed,
                valueRange = 0.15f..1.50f,
                valueText = String.format(Locale.US, "%.2fx", config.animationSpeed),
                onValueChange = { onConfigChange(config.copy(animationSpeed = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_music_animation_speed"
            )
            StudioSliderControl(
                label = "Music Sensitivity",
                value = config.musicSensitivity,
                defaultValue = defaults.musicSensitivity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.musicSensitivity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(musicSensitivity = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_music_sensitivity"
            )
            StudioSliderControl(
                label = "Bass Response",
                value = config.bassResponse,
                defaultValue = defaults.bassResponse,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.bassResponse * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(bassResponse = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_bass_response"
            )
            StudioSliderControl(
                label = "Midrange Response",
                value = config.midrangeResponse,
                defaultValue = defaults.midrangeResponse,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.midrangeResponse * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(midrangeResponse = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_midrange_response"
            )
            StudioSliderControl(
                label = "Treble Response",
                value = config.trebleResponse,
                defaultValue = defaults.trebleResponse,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.trebleResponse * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(trebleResponse = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_treble_response"
            )
            StudioSliderControl(
                label = "Energy / Beat Response",
                value = config.beatResponse,
                defaultValue = defaults.beatResponse,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.beatResponse * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(beatResponse = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_beat_response"
            )
            StudioSliderControl(
                label = "Particle Density",
                value = config.particleDensity,
                defaultValue = defaults.particleDensity,
                valueRange = 0.10f..1.0f,
                valueText = "${(config.particleDensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(particleDensity = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_movement_particle_density"
            )
            StudioSliderControl(
                label = "Wave Amplitude",
                value = config.waveAmplitude,
                defaultValue = defaults.waveAmplitude,
                valueRange = 0.10f..1.0f,
                valueText = "${(config.waveAmplitude * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(waveAmplitude = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_movement_wave_amplitude"
            )
            StudioSliderControl(
                label = "Color Bloom Intensity",
                value = config.colorBloomIntensity,
                defaultValue = defaults.colorBloomIntensity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.colorBloomIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(colorBloomIntensity = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_color_bloom_intensity"
            )
            StudioSliderControl(
                label = "Background Depth",
                value = config.backgroundDepth,
                defaultValue = defaults.backgroundDepth,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.backgroundDepth * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(backgroundDepth = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_background_depth"
            )
            StudioSliderControl(
                label = "Animation Smoothness",
                value = config.animationSmoothness,
                defaultValue = defaults.animationSmoothness,
                valueRange = 0.10f..1.0f,
                valueText = "${(config.animationSmoothness * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(animationSmoothness = it, movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_animation_smoothness"
            )
            StudioSliderControl(
                label = "Transition Duration",
                value = config.transitionDurationMs.toFloat(),
                defaultValue = defaults.transitionDurationMs.toFloat(),
                valueRange = 0f..2000f,
                valueText = "${config.transitionDurationMs} ms",
                onValueChange = { onConfigChange(config.copy(transitionDurationMs = it.roundToInt(), movementPresetLevel = MovementPresetLevel.CUSTOM, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_movement_transition_ms"
            )

            OutlinedButton(
                onClick = { onConfigChange(config.applyMovementPreset(MovementPresetLevel.BALANCED)) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("studio_reset_movement_button")
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Reset Movement to Balanced", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            }
        }
    }
}

@Composable
private fun MiniEnergyBar(
    label: String,
    value: Float,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontFamily = PlusJakartaFontFamily,
            fontSize = 9.5.sp,
            color = colors.textSecondary,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(colors.cardBorder.copy(alpha = 0.45f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0.04f, 1f))
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(colors.accentStrong)
            )
        }
    }
}
