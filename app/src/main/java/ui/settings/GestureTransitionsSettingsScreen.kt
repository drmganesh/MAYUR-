package ui.settings

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.motion.GestureTransitionCategory
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionStyle
import domain.motion.ThermalThrottleTier
import ui.motion.GestureTransitionPreviewStage
import ui.motion.rememberEffectiveMotionState
import ui.motion.rememberMotionAwareHaptic
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors
import kotlin.math.roundToInt

@Composable
fun GestureTransitionsSettingsScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val motionConfig by viewModel.motionConfig.collectAsState()
    val transitionConfig by viewModel.gestureTransitionConfig.collectAsState()
    val motionState = rememberEffectiveMotionState(motionConfig)

    GestureTransitionsSettingsContent(
        config = transitionConfig,
        motionState = motionState,
        onUpdateConfig = { transform -> viewModel.updateGestureTransitionConfig(transform) },
        onSetCategoryStyle = { cat, style -> viewModel.setGestureTransitionCategoryStyle(cat, style) },
        onResetDefaults = { viewModel.resetGestureTransitionConfig() },
        onBack = onBack,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GestureTransitionsSettingsContent(
    config: GestureTransitionConfig,
    motionState: domain.motion.EffectiveMotionState,
    onUpdateConfig: ((GestureTransitionConfig) -> GestureTransitionConfig) -> Unit,
    onSetCategoryStyle: (GestureTransitionCategory, GestureTransitionStyle) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val triggerHaptic = rememberMotionAwareHaptic()
    var previewPrimary by remember(config.globalStyle) { mutableStateOf(config.globalStyle) }
    var previewCompare by remember { mutableStateOf(GestureTransitionStyle.DEPTH) }
    var compareMode by remember { mutableStateOf(false) }

    val showFallbackBanner = motionState.systemAnimatorScale <= 0.01f ||
        motionState.isPowerSaveMode ||
        motionState.isLowRamDevice ||
        motionState.thermalTier != ThermalThrottleTier.NOMINAL ||
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("gesture_transitions_settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ui.layout.LocalResponsiveWindowMetrics.current.contentMaxWidthDp.dp)
                .padding(
                    start = ui.layout.LocalResponsiveWindowMetrics.current.cutoutStartDp.dp,
                    end = ui.layout.LocalResponsiveWindowMetrics.current.cutoutEndDp.dp
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onBack() }
                        .testTag("gesture_transitions_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gesture Transitions",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "FingerFlow • ${GestureTransitionStyle.entries.size} live styles • ${motionState.displayRefreshRateHz.roundToInt()} Hz ready",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("gesture_transitions_lazy_column"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 56.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (showFallbackBanner) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = colors.accentPill.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gesture_transitions_notice_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "Transition compatibility notice",
                                    tint = colors.accentStrong
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = when {
                                        motionState.systemAnimatorScale <= 0.01f ->
                                            "System Reduce Motion is active. MAYUR automatically simplifies transitions to instant fades."
                                        motionState.isPowerSaveMode || motionState.thermalTier != ThermalThrottleTier.NOMINAL ->
                                            "Battery Saver or thermal protection is active. Heavy 3D & blur effects gracefully switch to lightweight fades."
                                        motionState.isLowRamDevice ->
                                            "Low-memory device detected. Heavy GPU transitions automatically fall back to smooth lightweight styles."
                                        else ->
                                            "Real-time Blur & Glass Morph require Android 12+ (API 31). Older devices automatically fall back while keeping full finger tracking."
                                    },
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = colors.textPrimary
                                )
                            }
                        }
                    }
                }

                // Global enable/disable
                item {
                    TransitionSectionCard(
                        title = "MASTER CONTROL",
                        subtitle = if (config.enabled) "Interactive gesture transitions are active" else "Simplified crossfades are active globally",
                        colors = colors
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesomeMotion,
                                    contentDescription = null,
                                    tint = colors.accentStrong,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Enable Gesture Transitions",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Smoothly track drags, reversals & settling",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = config.enabled,
                                onCheckedChange = { enabled ->
                                    triggerHaptic(HapticFeedbackType.TextHandleMove)
                                    onUpdateConfig { it.copy(enabled = enabled) }
                                },
                                modifier = Modifier.testTag("gesture_transitions_master_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.onAccentStrong,
                                    checkedTrackColor = colors.accentStrong
                                )
                            )
                        }
                    }
                }

                // Live Interactive Preview & Side-by-Side Compare
                item {
                    TransitionSectionCard(
                        title = "INTERACTIVE PREVIEW",
                        subtitle = if (compareMode) "Drag or press Preview to compare two styles live" else "Drag the card or tap Preview to feel ${previewPrimary.label}",
                        colors = colors
                    ) {
                        GestureTransitionPreviewStage(
                            primaryStyle = previewPrimary,
                            compareStyle = previewCompare,
                            config = config,
                            motionState = motionState,
                            colors = colors,
                            compareMode = compareMode,
                            onToggleCompare = { compareMode = !compareMode },
                            onApplyPrimary = {
                                triggerHaptic(HapticFeedbackType.TextHandleMove)
                                onUpdateConfig { it.copy(globalStyle = previewPrimary, enabled = true) }
                            }
                        )
                        if (compareMode) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Compare Style B",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GestureTransitionStyle.entries.forEach { candidate ->
                                    val selected = candidate == previewCompare
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) colors.accentPill else colors.surfaceTinted,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) colors.accentStrong else colors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { previewCompare = candidate }
                                            .testTag("gesture_compare_b_${candidate.name.lowercase()}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 10.dp)
                                        ) {
                                            Text(
                                                text = candidate.shortLabel,
                                                fontFamily = PlusJakartaFontFamily,
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) colors.accentStrong else colors.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // All 15 Transition Styles Selector
                item {
                    TransitionSectionCard(
                        title = "GLOBAL TRANSITION STYLE (${GestureTransitionStyle.entries.size})",
                        subtitle = previewPrimary.description,
                        colors = colors
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GestureTransitionStyle.entries.forEach { style ->
                                val isSelected = style == config.globalStyle
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) colors.accentStrong else colors.surfaceTinted,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 0.75.dp,
                                        color = if (isSelected) colors.accentStrong else colors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                                            previewPrimary = style
                                            onUpdateConfig { it.copy(globalStyle = style) }
                                        }
                                        .testTag("gesture_style_chip_${style.name.lowercase()}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    ) {
                                        Text(
                                            text = style.shortLabel,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = if (isSelected) colors.onAccentStrong else colors.textPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Per-category independent styles (9 categories)
                item {
                    TransitionSectionCard(
                        title = "PER-CATEGORY TRANSITIONS",
                        subtitle = "Assign a unique transition style to each gesture area",
                        colors = colors
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Use custom style per category",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = colors.textPrimary
                            )
                            Switch(
                                checked = config.usePerCategoryStyles,
                                onCheckedChange = { enabled ->
                                    triggerHaptic(HapticFeedbackType.TextHandleMove)
                                    onUpdateConfig { it.copy(usePerCategoryStyles = enabled) }
                                },
                                modifier = Modifier.testTag("gesture_per_category_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.onAccentStrong,
                                    checkedTrackColor = colors.accentStrong
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        GestureTransitionCategory.entries.forEach { category ->
                            val activeStyle = config.categoryStyles[category] ?: category.defaultStyle
                            CategoryStyleRow(
                                category = category,
                                selectedStyle = activeStyle,
                                enabled = config.usePerCategoryStyles,
                                colors = colors,
                                onSelectStyle = { style ->
                                    triggerHaptic(HapticFeedbackType.TextHandleMove)
                                    previewPrimary = style
                                    onSetCategoryStyle(category, style)
                                }
                            )
                        }
                    }
                }

                // 6 Fine-tuning sliders
                item {
                    TransitionSectionCard(
                        title = "PHYSICS & TUNING",
                        subtitle = "Adjust feel across live drags and previews",
                        colors = colors
                    ) {
                        TuningSliderRow(
                            label = "Animation Speed",
                            valueText = String.format("%.2fx", config.animationSpeed),
                            value = config.animationSpeed,
                            range = 0.5f..2.0f,
                            testTag = "gesture_slider_speed",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(animationSpeed = v) } }
                        )
                        TuningSliderRow(
                            label = "Transition Intensity",
                            valueText = "${(config.transitionIntensity * 100).roundToInt()}%",
                            value = config.transitionIntensity,
                            range = 0.2f..1.5f,
                            testTag = "gesture_slider_intensity",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(transitionIntensity = v) } }
                        )
                        TuningSliderRow(
                            label = "Depth Intensity",
                            valueText = "${(config.depthIntensity * 100).roundToInt()}%",
                            value = config.depthIntensity,
                            range = 0f..1.5f,
                            testTag = "gesture_slider_depth",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(depthIntensity = v) } }
                        )
                        TuningSliderRow(
                            label = "Perspective Intensity",
                            valueText = "${(config.perspectiveIntensity * 100).roundToInt()}%",
                            value = config.perspectiveIntensity,
                            range = 0.2f..1.6f,
                            testTag = "gesture_slider_perspective",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(perspectiveIntensity = v) } }
                        )
                        TuningSliderRow(
                            label = "Parallax Depth",
                            valueText = "${(config.parallaxIntensity * 100).roundToInt()}%",
                            value = config.parallaxIntensity,
                            range = 0f..1.5f,
                            testTag = "gesture_slider_parallax",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(parallaxIntensity = v) } }
                        )
                        TuningSliderRow(
                            label = "Elasticity",
                            valueText = "${(config.elasticity * 100).roundToInt()}%",
                            value = config.elasticity,
                            range = 0f..1.5f,
                            testTag = "gesture_slider_elasticity",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(elasticity = v) } }
                        )
                        TuningSliderRow(
                            label = "Spring Responsiveness",
                            valueText = String.format("%.2fx", config.springResponsiveness),
                            value = config.springResponsiveness,
                            range = 0.5f..1.8f,
                            testTag = "gesture_slider_spring",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(springResponsiveness = v) } }
                        )
                        TuningSliderRow(
                            label = "Blur Intensity",
                            valueText = "${(config.blurIntensity * 100).roundToInt()}%",
                            value = config.blurIntensity,
                            range = 0f..1.0f,
                            testTag = "gesture_slider_blur",
                            colors = colors,
                            onValueChange = { v -> onUpdateConfig { it.copy(blurIntensity = v) } }
                        )
                    }
                }

                // Reset
                item {
                    OutlinedButton(
                        onClick = {
                            triggerHaptic(HapticFeedbackType.TextHandleMove)
                            onResetDefaults()
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("gesture_transitions_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset Gesture Transitions",
                            tint = colors.accentStrong,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Reset Gesture Transitions to Defaults",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colors.accentStrong
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryStyleRow(
    category: GestureTransitionCategory,
    selectedStyle: GestureTransitionStyle,
    enabled: Boolean,
    colors: EditorialColors,
    onSelectStyle: (GestureTransitionStyle) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = category.label,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = if (enabled) colors.textPrimary else colors.textSecondary
            )
            Text(
                text = category.description,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (enabled) colors.accentPill.copy(alpha = 0.7f) else colors.surfaceTinted,
                border = BorderStroke(1.dp, if (enabled) colors.accentStrong.copy(alpha = 0.45f) else colors.cardBorder),
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { menuExpanded = true }
                    .testTag("gesture_category_picker_${category.name.lowercase()}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = selectedStyle.shortLabel,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (enabled) colors.accentStrong else colors.textSecondary
                    )
                }
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                GestureTransitionStyle.entries.forEach { style ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = style.label,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = if (style == selectedStyle) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onSelectStyle(style)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TuningSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    colors: EditorialColors,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = colors.textPrimary
            )
            Text(
                text = valueText,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = colors.accentStrong
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = colors.accentStrong,
                activeTrackColor = colors.accentStrong,
                inactiveTrackColor = colors.cardBorder
            )
        )
    }
}

@Composable
private fun TransitionSectionCard(
    title: String,
    subtitle: String,
    colors: EditorialColors,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(22.dp), ambientColor = colors.shadowColor, spotColor = colors.shadowColor)
            .border(0.75.dp, colors.cardBorder, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Text(
                text = title,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                color = colors.accentStrong
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
