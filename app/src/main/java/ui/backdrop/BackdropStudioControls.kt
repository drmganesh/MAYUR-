package ui.backdrop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropBackgroundAlignment
import domain.backdrop.BackdropBlurDirection
import domain.backdrop.BackdropColorUtils
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropCropMode
import domain.backdrop.BackdropCrossfadeStyle
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropOverlayBlendMode
import domain.backdrop.BackdropOverlayType
import domain.backdrop.BackdropPreset
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropQualityTier
import domain.backdrop.BackdropScreenId
import domain.backdrop.BuiltInBackdropPresets
import domain.backdrop.DynamicBackdropSettingsState
import ui.theme.EditorialColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class BackdropStudioCategory(
    val id: String,
    val label: String,
    val icon: ImageVector
) {
    ARTISTIC("artistic", "Artistic", Icons.Rounded.AutoFixHigh),
    MUSIC_SYNC("music_sync", "Music Sync", Icons.Rounded.GraphicEq),
    CROP("crop", "Crop", Icons.Rounded.Crop),
    BLUR("blur", "Blur", Icons.Rounded.BlurOn),
    FADE("fade", "Fade", Icons.Rounded.Gradient),
    COLOR("color", "Color", Icons.Rounded.Palette),
    OVERLAY("overlay", "Overlay", Icons.Rounded.Layers),
    AMBIENT("ambient", "Ambient", Icons.Rounded.AutoAwesome),
    PRESETS("presets", "Presets", Icons.Rounded.Style),
    ADVANCED("advanced", "Advanced", Icons.Rounded.Tune)
}

@Composable
internal fun StudioSectionCard(
    colors: EditorialColors,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface.copy(alpha = 0.90f),
        border = BorderStroke(0.75.dp, colors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun StudioSectionTitle(
    title: String,
    subtitle: String? = null,
    colors: EditorialColors
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = colors.textPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
internal fun StudioToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: EditorialColors,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = colors.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccentStrong,
                checkedTrackColor = colors.accentStrong
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
internal fun StudioSliderControl(
    label: String,
    value: Float,
    defaultValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    colors: EditorialColors,
    sliderTag: String,
    resetTolerance: Float = 0.005f,
    helperNote: String? = null
) {
    val isModified = abs(value - defaultValue) > resetTolerance
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = colors.textPrimary
                )
                if (!helperNote.isNullOrBlank()) {
                    Text(
                        text = helperNote,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 10.5.sp,
                        color = colors.textSecondary
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isModified) colors.accentPill.copy(alpha = 0.45f) else colors.surfaceTinted
                ) {
                    Text(
                        text = valueText,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = if (isModified) colors.accentStrong else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (isModified) {
                    IconButton(
                        onClick = { onValueChange(defaultValue) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("${sliderTag}_reset")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset $label",
                            tint = colors.accentStrong,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.accentStrong,
                activeTrackColor = colors.accentStrong,
                inactiveTrackColor = colors.cardBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(sliderTag)
        )
    }
}

@Composable
internal fun <T> StudioChoiceChipRow(
    items: List<T>,
    selectedItem: T,
    labelFor: (T) -> String,
    keyFor: (T) -> String,
    onSelect: (T) -> Unit,
    colors: EditorialColors,
    tagPrefix: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            val selected = item == selectedItem
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) colors.accentStrong else colors.surfaceTinted,
                border = BorderStroke(0.75.dp, if (selected) colors.accentStrong else colors.cardBorder),
                onClick = { onSelect(item) },
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("${tagPrefix}_${keyFor(item)}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = labelFor(item),
                        fontFamily = OutfitFontFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = if (selected) colors.onAccentStrong else colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ============================================================================
// 1. CROP & POSITION CONTROLS
// ============================================================================
@Composable
internal fun CropCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Crop Mode",
                subtitle = "Pinch to zoom, drag to reposition, or double-tap preview to reset",
                colors = colors
            )
            StudioChoiceChipRow(
                items = BackdropCropMode.entries,
                selectedItem = config.cropMode,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { mode ->
                    onConfigChange(config.copy(cropMode = mode, presetId = BackdropPresetIds.CUSTOM))
                },
                colors = colors,
                tagPrefix = "studio_crop_mode"
            )
            StudioToggleRow(
                title = "Show Crop Grid",
                subtitle = "Display rule-of-thirds guides while adjusting framing",
                checked = config.showCropGrid,
                onCheckedChange = { onConfigChange(config.copy(showCropGrid = it)) },
                colors = colors,
                testTag = "studio_crop_grid_switch"
            )
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Zoom, Position & Offsets",
                subtitle = "Aspect ratio is always preserved without stretching",
                colors = colors
            )
            StudioSliderControl(
                label = "Image Scale / Zoom",
                value = config.imageScale,
                defaultValue = defaults.imageScale,
                valueRange = 0.50f..3.50f,
                valueText = String.format(Locale.US, "%.2fx", config.imageScale),
                onValueChange = { onConfigChange(config.copy(imageScale = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_image_scale"
            )
            StudioSliderControl(
                label = "Horizontal Position",
                value = config.horizontalPosition,
                defaultValue = defaults.horizontalPosition,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.horizontalPosition * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(horizontalPosition = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_horizontal_position"
            )
            StudioSliderControl(
                label = "Vertical Position",
                value = config.verticalPosition,
                defaultValue = defaults.verticalPosition,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.verticalPosition * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(verticalPosition = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_vertical_position"
            )
            StudioSliderControl(
                label = "X-Axis Offset",
                value = config.offsetXFraction,
                defaultValue = defaults.offsetXFraction,
                valueRange = -0.50f..0.50f,
                valueText = formatSignedPercent(config.offsetXFraction),
                onValueChange = { onConfigChange(config.copy(offsetXFraction = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_offset_x"
            )
            StudioSliderControl(
                label = "Y-Axis Offset",
                value = config.offsetYFraction,
                defaultValue = defaults.offsetYFraction,
                valueRange = -0.50f..0.50f,
                valueText = formatSignedPercent(config.offsetYFraction),
                onValueChange = { onConfigChange(config.copy(offsetYFraction = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_offset_y"
            )
            StudioSliderControl(
                label = "Crop Width",
                value = config.cropWidthFraction,
                defaultValue = defaults.cropWidthFraction,
                valueRange = 0.25f..1.0f,
                valueText = "${(config.cropWidthFraction * 100).roundToInt()}%",
                onValueChange = {
                    onConfigChange(
                        config.copy(
                            cropMode = BackdropCropMode.CUSTOM_CROP,
                            cropWidthFraction = it,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                sliderTag = "studio_slider_crop_width",
                helperNote = "Adjusting crop width or height activates Custom Crop framing"
            )
            StudioSliderControl(
                label = "Crop Height",
                value = config.cropHeightFraction,
                defaultValue = defaults.cropHeightFraction,
                valueRange = 0.25f..1.0f,
                valueText = "${(config.cropHeightFraction * 100).roundToInt()}%",
                onValueChange = {
                    onConfigChange(
                        config.copy(
                            cropMode = BackdropCropMode.CUSTOM_CROP,
                            cropHeightFraction = it,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                sliderTag = "studio_slider_crop_height"
            )

            OutlinedButton(
                onClick = {
                    onConfigChange(
                        config.copy(
                            cropMode = defaults.cropMode,
                            horizontalPosition = defaults.horizontalPosition,
                            verticalPosition = defaults.verticalPosition,
                            imageScale = defaults.imageScale,
                            cropWidthFraction = defaults.cropWidthFraction,
                            cropHeightFraction = defaults.cropHeightFraction,
                            offsetXFraction = defaults.offsetXFraction,
                            offsetYFraction = defaults.offsetYFraction
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("studio_reset_crop_button")
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Reset Crop & Position", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            }
        }
    }
}

// ============================================================================
// 2. BLUR CONTROLS
// ============================================================================
@Composable
internal fun BlurCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Blur & Softness",
                subtitle = "Cached off-main-thread blur for smooth scrolling across all Android versions",
                colors = colors
            )
            StudioSliderControl(
                label = "Blur Intensity",
                value = config.blurIntensity,
                defaultValue = defaults.blurIntensity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.blurIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(blurIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_blur_intensity"
            )
            StudioSliderControl(
                label = "Blur Radius",
                value = config.blurRadiusDp,
                defaultValue = defaults.blurRadiusDp,
                valueRange = 0.0f..48.0f,
                valueText = "${config.blurRadiusDp.roundToInt()} dp",
                onValueChange = { onConfigChange(config.copy(blurRadiusDp = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_blur_radius"
            )
            StudioSliderControl(
                label = "Background Softness",
                value = config.backgroundSoftness,
                defaultValue = defaults.backgroundSoftness,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.backgroundSoftness * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(backgroundSoftness = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_background_softness"
            )
            Text(
                text = "Blur Direction",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropBlurDirection.entries,
                selectedItem = config.blurDirection,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(blurDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_blur_direction"
            )
        }
    }
}

// ============================================================================
// 3. FADE & TRANSPARENCY CONTROLS
// ============================================================================
@Composable
internal fun FadeCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Image Opacity & Base Fade",
                subtitle = "Image Opacity is independent from Overlay Opacity",
                colors = colors
            )
            StudioSliderControl(
                label = "Overall Image Opacity",
                value = config.imageOpacity,
                defaultValue = defaults.imageOpacity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.imageOpacity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(imageOpacity = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_image_opacity"
            )
            StudioSliderControl(
                label = "Background Fade",
                value = config.backgroundFade,
                defaultValue = defaults.backgroundFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.backgroundFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(backgroundFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_background_fade"
            )
            Text(
                text = "Fade Direction",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropGradientDirection.entries,
                selectedItem = config.fadeDirection,
                labelFor = { it.shortLabel },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(fadeDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_fade_direction"
            )
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Directional & Zone Fades",
                subtitle = "Shape smooth transitions around headers, cards, and edges",
                colors = colors
            )
            StudioSliderControl(
                label = "Top Fade",
                value = config.topFade,
                defaultValue = defaults.topFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.topFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(topFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_top_fade"
            )
            StudioSliderControl(
                label = "Bottom Fade",
                value = config.bottomFade,
                defaultValue = defaults.bottomFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.bottomFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(bottomFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_bottom_fade"
            )
            StudioSliderControl(
                label = "Left Fade",
                value = config.leftFade,
                defaultValue = defaults.leftFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.leftFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(leftFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_left_fade"
            )
            StudioSliderControl(
                label = "Right Fade",
                value = config.rightFade,
                defaultValue = defaults.rightFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.rightFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(rightFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_right_fade"
            )
            StudioSliderControl(
                label = "Center Fade",
                value = config.centerFade,
                defaultValue = defaults.centerFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.centerFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(centerFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_center_fade"
            )
            StudioSliderControl(
                label = "Edge Fade",
                value = config.edgeFade,
                defaultValue = defaults.edgeFade,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.edgeFade * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(edgeFade = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_edge_fade"
            )
            StudioSliderControl(
                label = "Dark Fade Overlay",
                value = config.darkFadeOverlay,
                defaultValue = defaults.darkFadeOverlay,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.darkFadeOverlay * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(darkFadeOverlay = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_dark_fade_overlay"
            )
            StudioSliderControl(
                label = "Light Fade Overlay",
                value = config.lightFadeOverlay,
                defaultValue = defaults.lightFadeOverlay,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.lightFadeOverlay * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(lightFadeOverlay = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_light_fade_overlay"
            )
        }
    }
}

// ============================================================================
// 4. COLOR & IMAGE ADJUSTMENTS (ALL 13 REAL CONTROLS)
// ============================================================================
@Composable
internal fun ColorCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Light & Tone",
                subtitle = "Real-time GPU + cached tone processing with zero clipping",
                colors = colors
            )
            StudioSliderControl(
                label = "Brightness",
                value = config.backgroundBrightness,
                defaultValue = defaults.backgroundBrightness,
                valueRange = 0.30f..1.70f,
                valueText = "${(config.backgroundBrightness * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(backgroundBrightness = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_brightness"
            )
            StudioSliderControl(
                label = "Contrast",
                value = config.contrast,
                defaultValue = defaults.contrast,
                valueRange = 0.40f..1.80f,
                valueText = "${(config.contrast * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(contrast = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_contrast"
            )
            StudioSliderControl(
                label = "Exposure",
                value = config.exposure,
                defaultValue = defaults.exposure,
                valueRange = -1.5f..1.5f,
                valueText = String.format(Locale.US, "%+.2f EV", config.exposure),
                onValueChange = { onConfigChange(config.copy(exposure = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_exposure"
            )
            StudioSliderControl(
                label = "Highlights",
                value = config.highlights,
                defaultValue = defaults.highlights,
                valueRange = -1.0f..1.0f,
                valueText = formatSignedPercent(config.highlights),
                onValueChange = { onConfigChange(config.copy(highlights = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_highlights"
            )
            StudioSliderControl(
                label = "Shadows",
                value = config.shadows,
                defaultValue = defaults.shadows,
                valueRange = -1.0f..1.0f,
                valueText = formatSignedPercent(config.shadows),
                onValueChange = { onConfigChange(config.copy(shadows = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_shadows"
            )
            StudioSliderControl(
                label = "Gamma",
                value = config.gamma,
                defaultValue = defaults.gamma,
                valueRange = 0.50f..2.0f,
                valueText = String.format(Locale.US, "%.2f", config.gamma),
                onValueChange = { onConfigChange(config.copy(gamma = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_gamma"
            )
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Color Balance & Detail",
                colors = colors
            )
            StudioSliderControl(
                label = "Saturation",
                value = config.backgroundSaturation,
                defaultValue = defaults.backgroundSaturation,
                valueRange = 0.0f..2.0f,
                valueText = "${(config.backgroundSaturation * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(backgroundSaturation = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_saturation"
            )
            StudioSliderControl(
                label = "Vibrance",
                value = config.vibrance,
                defaultValue = defaults.vibrance,
                valueRange = -1.0f..1.0f,
                valueText = formatSignedPercent(config.vibrance),
                onValueChange = { onConfigChange(config.copy(vibrance = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_vibrance"
            )
            StudioSliderControl(
                label = "Temperature",
                value = config.temperature,
                defaultValue = defaults.temperature,
                valueRange = -1.0f..1.0f,
                valueText = formatSignedPercent(config.temperature),
                onValueChange = { onConfigChange(config.copy(temperature = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_temperature"
            )
            StudioSliderControl(
                label = "Tint",
                value = config.tint,
                defaultValue = defaults.tint,
                valueRange = -1.0f..1.0f,
                valueText = formatSignedPercent(config.tint),
                onValueChange = { onConfigChange(config.copy(tint = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_tint"
            )
            StudioSliderControl(
                label = "Grayscale",
                value = config.grayscale,
                defaultValue = defaults.grayscale,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.grayscale * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(grayscale = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_grayscale"
            )
            StudioSliderControl(
                label = "Vignette",
                value = config.vignette,
                defaultValue = defaults.vignette,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.vignette * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(vignette = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_vignette"
            )
            StudioSliderControl(
                label = "Sharpness",
                value = config.sharpness,
                defaultValue = defaults.sharpness,
                valueRange = -1.0f..1.0f,
                valueText = formatSignedPercent(config.sharpness),
                onValueChange = { onConfigChange(config.copy(sharpness = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_sharpness"
            )

            OutlinedButton(
                onClick = {
                    onConfigChange(
                        config.copy(
                            backgroundBrightness = defaults.backgroundBrightness,
                            contrast = defaults.contrast,
                            backgroundSaturation = defaults.backgroundSaturation,
                            temperature = defaults.temperature,
                            tint = defaults.tint,
                            exposure = defaults.exposure,
                            highlights = defaults.highlights,
                            shadows = defaults.shadows,
                            gamma = defaults.gamma,
                            vibrance = defaults.vibrance,
                            grayscale = defaults.grayscale,
                            vignette = defaults.vignette,
                            sharpness = defaults.sharpness
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("studio_reset_color_button")
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Reset Color Adjustments", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            }
        }
    }
}

// ============================================================================
// 5. OVERLAY CUSTOMIZATION CONTROLS
// ============================================================================
@Composable
internal fun OverlayCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    onPickPrimaryOverlayColor: () -> Unit,
    onPickSecondaryOverlayColor: () -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Overlay Type",
                subtitle = "Separate from image brightness and opacity for clean text contrast",
                colors = colors
            )
            StudioChoiceChipRow(
                items = BackdropOverlayType.entries,
                selectedItem = config.overlayType,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(overlayType = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_overlay_type"
            )
            StudioSliderControl(
                label = "Overlay Opacity",
                value = config.overlayOpacity,
                defaultValue = defaults.overlayOpacity,
                valueRange = 0.0f..0.95f,
                valueText = "${(config.overlayOpacity * 100).roundToInt()}%",
                onValueChange = {
                    onConfigChange(
                        config.copy(
                            overlayOpacity = it,
                            darkOverlayIntensity = it,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                sliderTag = "studio_slider_overlay_opacity"
            )

            Text(
                text = "Overlay Blend Mode",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropOverlayBlendMode.entries,
                selectedItem = config.overlayBlendMode,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(overlayBlendMode = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_overlay_blend"
            )
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Overlay Colors & Gradient",
                colors = colors
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OverlayColorButton(
                    label = "Primary Color",
                    argb = config.overlayColorArgb,
                    onClick = onPickPrimaryOverlayColor,
                    colors = colors,
                    testTag = "studio_overlay_primary_color_button",
                    modifier = Modifier.weight(1f)
                )
                OverlayColorButton(
                    label = "Secondary Color",
                    argb = config.overlaySecondaryColorArgb,
                    onClick = onPickSecondaryOverlayColor,
                    colors = colors,
                    testTag = "studio_overlay_secondary_color_button",
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = "Overlay Gradient Direction",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropGradientDirection.entries,
                selectedItem = config.overlayGradientDirection,
                labelFor = { it.shortLabel },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(overlayGradientDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_overlay_direction"
            )
            StudioSliderControl(
                label = "Gradient Intensity",
                value = config.overlayGradientIntensity,
                defaultValue = defaults.overlayGradientIntensity,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.overlayGradientIntensity * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(overlayGradientIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_overlay_gradient_intensity"
            )
        }
    }
}

@Composable
private fun OverlayColorButton(
    label: String,
    argb: Int,
    onClick: () -> Unit,
    colors: EditorialColors,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceTinted,
        border = BorderStroke(0.75.dp, colors.cardBorder),
        modifier = modifier
            .heightIn(min = 52.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = BackdropColorUtils.formatHexRgb(argb),
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.5.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

// ============================================================================
// 6. AMBIENT EFFECTS CONTROLS (ALL 6 INDIVIDUALLY TOGGLEABLE)
// ============================================================================
@Composable
internal fun AmbientCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Ambient Motion Engine",
                subtitle = "Master switch (automatically pauses in background & reduced motion)",
                checked = config.animationEnabled,
                onCheckedChange = { onConfigChange(config.copy(animationEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_ambient_master_switch"
            )
        }

        // 1. Soft Album-Art Color Glow
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Soft Album-Art Color Glow",
                subtitle = "Radiant accent halos derived from playing artwork",
                checked = config.ambientColorGlowEnabled,
                onCheckedChange = { onConfigChange(config.copy(ambientColorGlowEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_ambient_glow_switch"
            )
            if (config.ambientColorGlowEnabled) {
                StudioSliderControl(
                    label = "Glow Intensity",
                    value = config.ambientGlowIntensity,
                    defaultValue = defaults.ambientGlowIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.ambientGlowIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(ambientGlowIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_ambient_glow_intensity"
                )
                StudioSliderControl(
                    label = "Glow Speed",
                    value = config.ambientGlowSpeed,
                    defaultValue = defaults.ambientGlowSpeed,
                    valueRange = 0.15f..1.50f,
                    valueText = String.format(Locale.US, "%.2fx", config.ambientGlowSpeed),
                    onValueChange = { onConfigChange(config.copy(ambientGlowSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_ambient_glow_speed"
                )
            }
        }

        // 2. Edge Lighting
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Edge Lighting",
                subtitle = "Luminous travelling perimeter sheen around screen borders",
                checked = config.edgeLightingEnabled,
                onCheckedChange = { onConfigChange(config.copy(edgeLightingEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_edge_lighting_switch"
            )
            if (config.edgeLightingEnabled) {
                StudioSliderControl(
                    label = "Edge Intensity",
                    value = config.edgeLightingIntensity,
                    defaultValue = defaults.edgeLightingIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.edgeLightingIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(edgeLightingIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_edge_lighting_intensity"
                )
                StudioSliderControl(
                    label = "Edge Speed",
                    value = config.edgeLightingSpeed,
                    defaultValue = defaults.edgeLightingSpeed,
                    valueRange = 0.15f..1.50f,
                    valueText = String.format(Locale.US, "%.2fx", config.edgeLightingSpeed),
                    onValueChange = { onConfigChange(config.copy(edgeLightingSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_edge_lighting_speed"
                )
                StudioChoiceChipRow(
                    items = listOf(BackdropAnimationDirection.CLOCKWISE, BackdropAnimationDirection.COUNTER_CLOCKWISE),
                    selectedItem = config.edgeLightingDirection,
                    labelFor = { it.displayName },
                    keyFor = { it.id },
                    onSelect = { onConfigChange(config.copy(edgeLightingDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    tagPrefix = "studio_edge_lighting_dir"
                )
            }
        }

        // 3. Ambient Color Movement
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Ambient Color Movement",
                subtitle = "Drifting album-art color bands gliding gently behind UI",
                checked = config.ambientColorMovementEnabled,
                onCheckedChange = { onConfigChange(config.copy(ambientColorMovementEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_color_movement_switch"
            )
            if (config.ambientColorMovementEnabled) {
                StudioSliderControl(
                    label = "Movement Intensity",
                    value = config.ambientColorMovementIntensity,
                    defaultValue = defaults.ambientColorMovementIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.ambientColorMovementIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(ambientColorMovementIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_color_movement_intensity"
                )
                StudioSliderControl(
                    label = "Movement Speed",
                    value = config.ambientColorMovementSpeed,
                    defaultValue = defaults.ambientColorMovementSpeed,
                    valueRange = 0.15f..1.50f,
                    valueText = String.format(Locale.US, "%.2fx", config.ambientColorMovementSpeed),
                    onValueChange = { onConfigChange(config.copy(ambientColorMovementSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_color_movement_speed"
                )
                StudioChoiceChipRow(
                    items = listOf(
                        BackdropAnimationDirection.LEFT_TO_RIGHT,
                        BackdropAnimationDirection.RIGHT_TO_LEFT,
                        BackdropAnimationDirection.TOP_TO_BOTTOM,
                        BackdropAnimationDirection.BOTTOM_TO_TOP
                    ),
                    selectedItem = config.ambientColorMovementDirection,
                    labelFor = { it.displayName },
                    keyFor = { it.id },
                    onSelect = { onConfigChange(config.copy(ambientColorMovementDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    tagPrefix = "studio_color_movement_dir"
                )
            }
        }

        // 4. Subtle Light Sweep
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Subtle Light Sweep",
                subtitle = "Soft diagonal specular beam passing calmly over the artwork",
                checked = config.lightSweepEnabled,
                onCheckedChange = { onConfigChange(config.copy(lightSweepEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_light_sweep_switch"
            )
            if (config.lightSweepEnabled) {
                StudioSliderControl(
                    label = "Sweep Intensity",
                    value = config.lightSweepIntensity,
                    defaultValue = defaults.lightSweepIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.lightSweepIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(lightSweepIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_light_sweep_intensity"
                )
                StudioSliderControl(
                    label = "Sweep Speed",
                    value = config.lightSweepSpeed,
                    defaultValue = defaults.lightSweepSpeed,
                    valueRange = 0.15f..1.50f,
                    valueText = String.format(Locale.US, "%.2fx", config.lightSweepSpeed),
                    onValueChange = { onConfigChange(config.copy(lightSweepSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_light_sweep_speed"
                )
                StudioChoiceChipRow(
                    items = listOf(
                        BackdropAnimationDirection.LEFT_TO_RIGHT,
                        BackdropAnimationDirection.RIGHT_TO_LEFT,
                        BackdropAnimationDirection.TOP_TO_BOTTOM,
                        BackdropAnimationDirection.BOTTOM_TO_TOP
                    ),
                    selectedItem = config.lightSweepDirection,
                    labelFor = { it.displayName },
                    keyFor = { it.id },
                    onSelect = { onConfigChange(config.copy(lightSweepDirection = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    tagPrefix = "studio_light_sweep_dir"
                )
            }
        }

        // 5. Slow Color Transitions
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Slow Color Transitions",
                subtitle = "Gradually morph extracted album colors on song changes",
                checked = config.slowColorTransitionsEnabled,
                onCheckedChange = { onConfigChange(config.copy(slowColorTransitionsEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_slow_transitions_switch"
            )
            if (config.slowColorTransitionsEnabled) {
                StudioSliderControl(
                    label = "Transition Speed",
                    value = config.slowColorTransitionSpeed,
                    defaultValue = defaults.slowColorTransitionSpeed,
                    valueRange = 0.15f..1.50f,
                    valueText = String.format(Locale.US, "%.2fx", config.slowColorTransitionSpeed),
                    onValueChange = { onConfigChange(config.copy(slowColorTransitionSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_slow_transition_speed"
                )
            }
        }

        // 6. Gentle Background Animation
        StudioSectionCard(colors = colors) {
            StudioToggleRow(
                title = "Gentle Background Animation",
                subtitle = "Subtle breathing Ken Burns drift on the album artwork",
                checked = config.gentleBackgroundAnimationEnabled,
                onCheckedChange = { onConfigChange(config.copy(gentleBackgroundAnimationEnabled = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                testTag = "studio_gentle_motion_switch"
            )
            if (config.gentleBackgroundAnimationEnabled) {
                StudioSliderControl(
                    label = "Drift Intensity",
                    value = config.gentleBackgroundAnimationIntensity,
                    defaultValue = defaults.gentleBackgroundAnimationIntensity,
                    valueRange = 0.0f..1.0f,
                    valueText = "${(config.gentleBackgroundAnimationIntensity * 100).roundToInt()}%",
                    onValueChange = { onConfigChange(config.copy(gentleBackgroundAnimationIntensity = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_gentle_motion_intensity"
                )
                StudioSliderControl(
                    label = "Drift Speed",
                    value = config.gentleBackgroundAnimationSpeed,
                    defaultValue = defaults.gentleBackgroundAnimationSpeed,
                    valueRange = 0.15f..1.50f,
                    valueText = String.format(Locale.US, "%.2fx", config.gentleBackgroundAnimationSpeed),
                    onValueChange = { onConfigChange(config.copy(gentleBackgroundAnimationSpeed = it, presetId = BackdropPresetIds.CUSTOM)) },
                    colors = colors,
                    sliderTag = "studio_slider_gentle_motion_speed"
                )
            }
        }
    }
}

// ============================================================================
// 7. PRESETS CONTROLS (9 BUILT-IN + CUSTOM CREATE/RENAME/DUPLICATE/DELETE)
// ============================================================================
@Composable
internal fun PresetsCategoryControls(
    currentConfig: BackdropConfiguration,
    customPresets: List<BackdropPreset>,
    onApplyPresetToDraft: (BackdropPreset) -> Unit,
    onApplyPresetGlobally: (BackdropPreset) -> Unit,
    onSaveAsCustomPreset: () -> Unit,
    onDuplicatePreset: (BackdropPreset) -> Unit,
    onRenamePreset: (BackdropPreset) -> Unit,
    onDeletePreset: (BackdropPreset) -> Unit,
    onRestoreDefault: () -> Unit,
    colors: EditorialColors
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSaveAsCustomPreset,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentStrong,
                        contentColor = colors.onAccentStrong
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("studio_presets_save_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Preset", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onRestoreDefault,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("studio_presets_restore_default_button")
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore Default", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1)
                }
            }
        }

        if (customPresets.isNotEmpty()) {
            StudioSectionCard(colors = colors) {
                StudioSectionTitle(
                    title = "Your Custom Presets (${customPresets.size})",
                    subtitle = "Preserves every crop, blur, fade, color, overlay & ambient setting",
                    colors = colors
                )
                customPresets.forEach { preset ->
                    StudioPresetCardItem(
                        preset = preset,
                        isSelected = currentConfig.presetId == preset.id,
                        onSelect = { onApplyPresetToDraft(preset) },
                        onApplyGlobal = { onApplyPresetGlobally(preset) },
                        onDuplicate = { onDuplicatePreset(preset) },
                        onRename = { onRenamePreset(preset) },
                        onDelete = { onDeletePreset(preset) },
                        colors = colors
                    )
                }
            }
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Built-In Artistic Presets (${BuiltInBackdropPresets.artisticPresets.size})",
                subtitle = "Album-art palette art & music-synchronized motion presets",
                colors = colors
            )
            BuiltInBackdropPresets.artisticPresets.forEach { preset ->
                StudioPresetCardItem(
                    preset = preset,
                    isSelected = currentConfig.presetId == preset.id,
                    onSelect = { onApplyPresetToDraft(preset) },
                    onApplyGlobal = { onApplyPresetGlobally(preset) },
                    onDuplicate = { onDuplicatePreset(preset) },
                    onRename = null,
                    onDelete = null,
                    colors = colors
                )
            }
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Built-In Album-Art Presets (${BuiltInBackdropPresets.albumArtPresets.size})",
                subtitle = "Tap to load into live preview, or apply globally across MAYUR",
                colors = colors
            )
            BuiltInBackdropPresets.albumArtPresets.forEach { preset ->
                StudioPresetCardItem(
                    preset = preset,
                    isSelected = currentConfig.presetId == preset.id,
                    onSelect = { onApplyPresetToDraft(preset) },
                    onApplyGlobal = { onApplyPresetGlobally(preset) },
                    onDuplicate = { onDuplicatePreset(preset) },
                    onRename = null,
                    onDelete = null,
                    colors = colors
                )
            }
        }
    }
}

@Composable
private fun StudioPresetCardItem(
    preset: BackdropPreset,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onApplyGlobal: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    colors: EditorialColors
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) colors.accentPill.copy(alpha = 0.35f) else colors.surfaceTinted,
        border = BorderStroke(
            width = if (isSelected) 1.4.dp else 0.75.dp,
            color = if (isSelected) colors.accentStrong else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_preset_item_${preset.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.75.dp, colors.cardBorder, RoundedCornerShape(10.dp))
                ) {
                    DynamicBackdropLayer(
                        screenId = BackdropScreenId.HOME,
                        overrideConfig = preset.config.copy(enabled = true, animationEnabled = false),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preset.name,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(preset.config.activeStyleDisplayName)
                            if (preset.config.musicSyncEnabled) append(" • Music Sync")
                            else append(" • ${preset.config.cropMode.shortLabel}")
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("studio_preset_duplicate_${preset.id}")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate ${preset.name}", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                if (onRename != null) {
                    IconButton(
                        onClick = onRename,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("studio_preset_rename_${preset.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename ${preset.name}", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("studio_preset_delete_${preset.id}")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${preset.name}", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSelect,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.75.dp, colors.accentStrong),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                ) {
                    Text("Preview Here", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = colors.accentStrong)
                }
                OutlinedButton(
                    onClick = onApplyGlobal,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.75.dp, colors.cardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                ) {
                    Text("Apply Globally", fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = colors.textPrimary)
                }
            }
        }
    }
}

// ============================================================================
// 8. ADVANCED ADJUSTMENT CONTROLS
// ============================================================================
@Composable
internal fun AdvancedCategoryControls(
    config: BackdropConfiguration,
    onConfigChange: (BackdropConfiguration) -> Unit,
    colors: EditorialColors
) {
    val defaults = BackdropConfiguration.defaultGlobal()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Alignment & Quality",
                subtitle = "Controls real rendering resolution, blur caps, and alignment anchor",
                colors = colors
            )
            Text(
                text = "Background Scaling Alignment",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropBackgroundAlignment.entries,
                selectedItem = config.backgroundAlignment,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(backgroundAlignment = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_alignment"
            )
            Text(
                text = "Maximum Blur Quality",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropQualityTier.entries,
                selectedItem = config.maxBlurQuality,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(maxBlurQuality = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_blur_quality"
            )
            Text(
                text = "Image Rendering Quality",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropQualityTier.entries,
                selectedItem = config.imageRenderingQuality,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(imageRenderingQuality = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_render_quality"
            )
        }

        StudioSectionCard(colors = colors) {
            StudioSectionTitle(
                title = "Refinement & Track Transitions",
                colors = colors
            )
            StudioSliderControl(
                label = "Gradient Smoothness",
                value = config.gradientSmoothness,
                defaultValue = defaults.gradientSmoothness,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.gradientSmoothness * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(gradientSmoothness = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_gradient_smoothness"
            )
            StudioSliderControl(
                label = "Edge Feathering",
                value = config.edgeFeathering,
                defaultValue = defaults.edgeFeathering,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.edgeFeathering * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(edgeFeathering = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_edge_feathering"
            )
            StudioSliderControl(
                label = "Noise Reduction",
                value = config.noiseReduction,
                defaultValue = defaults.noiseReduction,
                valueRange = 0.0f..1.0f,
                valueText = "${(config.noiseReduction * 100).roundToInt()}%",
                onValueChange = { onConfigChange(config.copy(noiseReduction = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                sliderTag = "studio_slider_noise_reduction"
            )
            StudioSliderControl(
                label = "Track Transition Duration",
                value = config.transitionDurationMs.toFloat(),
                defaultValue = defaults.transitionDurationMs.toFloat(),
                valueRange = 0f..2000f,
                valueText = "${config.transitionDurationMs} ms",
                onValueChange = {
                    onConfigChange(
                        config.copy(
                            transitionDurationMs = (it / 20f).roundToInt() * 20,
                            presetId = BackdropPresetIds.CUSTOM
                        )
                    )
                },
                colors = colors,
                sliderTag = "studio_slider_transition_duration",
                resetTolerance = 5f
            )
            Text(
                text = "Crossfade Behavior",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            StudioChoiceChipRow(
                items = BackdropCrossfadeStyle.entries,
                selectedItem = config.crossfadeStyle,
                labelFor = { it.displayName },
                keyFor = { it.id },
                onSelect = { onConfigChange(config.copy(crossfadeStyle = it, presetId = BackdropPresetIds.CUSTOM)) },
                colors = colors,
                tagPrefix = "studio_crossfade_style"
            )
        }
    }
}

// ============================================================================
// DIALOGS: OVERLAY COLOR PICKER & COPY SETTINGS FROM ANOTHER SCREEN
// ============================================================================
@Composable
internal fun OverlayColorPickerDialog(
    title: String,
    initialArgb: Int,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initHsv = remember(initialArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(initHsv[0]) }
    var sat by remember { mutableFloatStateOf(initHsv[1]) }
    var value by remember { mutableFloatStateOf(initHsv[2]) }
    var currentArgb by remember { mutableStateOf(initialArgb) }
    var hexInput by remember { mutableStateOf(BackdropColorUtils.formatHexRgb(initialArgb)) }

    fun updateHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0.02f, 1f)
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
        currentArgb = argb
        hexInput = BackdropColorUtils.formatHexRgb(argb)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text(title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, color = colors.textPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(currentArgb))
                            .border(1.dp, colors.cardBorder, RoundedCornerShape(12.dp))
                    )
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            val clean = raw.uppercase().take(9)
                            hexInput = clean
                            BackdropColorUtils.parseHexColor(clean)?.let { parsed ->
                                currentArgb = parsed
                                val hsv = FloatArray(3)
                                android.graphics.Color.colorToHSV(parsed, hsv)
                                hue = hsv[0]
                                sat = hsv[1]
                                value = hsv[2]
                            }
                        },
                        label = { Text("HEX (#RRGGBB)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accentStrong,
                            unfocusedBorderColor = colors.cardBorder,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("studio_overlay_hex_input")
                    )
                }
                LabeledCompactSlider(
                    label = "Hue",
                    valueText = "${hue.roundToInt()}°",
                    value = hue,
                    valueRange = 0f..360f,
                    onValueChange = { updateHsv(it, sat, value) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Saturation",
                    valueText = "${(sat * 100).roundToInt()}%",
                    value = sat,
                    valueRange = 0f..1f,
                    onValueChange = { updateHsv(hue, it, value) },
                    colors = colors
                )
                LabeledCompactSlider(
                    label = "Brightness",
                    valueText = "${(value * 100).roundToInt()}%",
                    value = value,
                    valueRange = 0.02f..1f,
                    onValueChange = { updateHsv(hue, sat, it) },
                    colors = colors
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BackdropColorUtils.quickSwatches.forEach { (name, argb) ->
                        val selected = (currentArgb and 0x00FFFFFF) == (argb and 0x00FFFFFF)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) Color.White else colors.cardBorder,
                                    shape = CircleShape
                                )
                                .clickable {
                                    currentArgb = argb
                                    hexInput = BackdropColorUtils.formatHexRgb(argb)
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(argb, hsv)
                                    hue = hsv[0]
                                    sat = hsv[1]
                                    value = hsv[2]
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = name, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(currentArgb) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentStrong,
                    contentColor = colors.onAccentStrong
                ),
                modifier = Modifier.testTag("studio_overlay_color_confirm")
            ) {
                Text("Use Color", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
internal fun CopyScreenSettingsDialog(
    targetScreen: BackdropScreenId,
    settings: DynamicBackdropSettingsState,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    onCopyFrom: (BackdropScreenId) -> Unit
) {
    val candidates = remember(targetScreen) {
        BackdropScreenId.entries.filter { it != targetScreen }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Column {
                Text(
                    text = "Copy Settings To ${targetScreen.displayName}",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Choose a screen to copy its complete backdrop adjustment profile",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(candidates, key = { it.id }) { source ->
                    val isCustom = settings.isScreenCustomized(source)
                    val resolved = settings.resolveForScreen(source)
                    Surface(
                        onClick = {
                            onCopyFrom(source)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceTinted,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("copy_source_screen_${source.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = source.displayName,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = if (isCustom) "Custom • ${resolved.cropMode.shortLabel} • ${resolved.overlayType.displayName}"
                                    else "Inherits Global • ${resolved.cropMode.shortLabel}",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = if (isCustom) colors.accentStrong else colors.textSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy from ${source.displayName}",
                                tint = colors.accentStrong,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

private fun formatSignedPercent(value: Float): String {
    val pct = (value * 100f).roundToInt()
    return if (pct > 0) "+$pct%" else "$pct%"
}
