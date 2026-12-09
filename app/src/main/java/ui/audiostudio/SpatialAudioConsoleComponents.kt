package ui.audiostudio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.WidthWide
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AroundSpatialConfig
import com.example.model.HallSpatialConfig
import com.example.model.OrbitSpatialConfig
import com.example.model.RotationDirection
import com.example.model.SpatialEngineMode
import com.example.model.SpatialTelemetry
import com.example.model.WideSpatialConfig
import com.example.ui.equalizer.EqConsolePalette
import com.example.ui.equalizer.ProRotaryKnob
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.color.StudioDynamicColorPalette
import ui.theme.LocalStudioDynamicColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The four headphone spatial listening modes in MAYUR Audio Studio.
 */
enum class SpatialConsoleTab(
    val label: String,
    val subtitle: String,
    val engineMode: SpatialEngineMode,
    val testTag: String
) {
    ORBIT("Orbit", "360° Motion", SpatialEngineMode.ORBIT, "spatial_tab_orbit"),
    AROUND("Around", "Surround", SpatialEngineMode.AROUND, "spatial_tab_around"),
    WIDE("Wide", "Open Stage", SpatialEngineMode.WIDE, "spatial_tab_wide"),
    HALL("Hall", "Concert Hall", SpatialEngineMode.HALL, "spatial_tab_hall");

    fun icon(): ImageVector = when (this) {
        ORBIT -> Icons.Rounded.SpatialAudio
        AROUND -> Icons.Rounded.SurroundSound
        WIDE -> Icons.Rounded.WidthWide
        HALL -> Icons.Rounded.AccountBalance
    }

    fun accentColor(palette: StudioDynamicColorPalette): Color = when (this) {
        ORBIT -> palette.primaryAccent
        AROUND -> palette.secondaryAccent
        WIDE -> palette.highlightColor
        HALL -> palette.supportingAccent
    }

    companion object {
        fun fromEngineMode(mode: SpatialEngineMode): SpatialConsoleTab = when (mode) {
            SpatialEngineMode.ORBIT -> ORBIT
            SpatialEngineMode.AROUND -> AROUND
            SpatialEngineMode.WIDE -> WIDE
            SpatialEngineMode.HALL -> HALL
            SpatialEngineMode.OFF -> ORBIT
        }
    }
}

object SpatialConsolePalette {
    val Background = EqConsolePalette.Background
    val SurfaceCard = EqConsolePalette.SurfaceCard
    val SurfaceElevated = EqConsolePalette.SurfaceElevated
    val SurfacePill = EqConsolePalette.SurfacePill
    val BorderSubtle = EqConsolePalette.BorderSubtle
    val BorderActive = EqConsolePalette.BorderActive

    val AccentOrbit = EqConsolePalette.NeonGreen
    val AccentAround = EqConsolePalette.DynamicCyan
    val AccentWide = EqConsolePalette.AmberMeter
    val AccentHall = EqConsolePalette.VolumeCrimson

    val TextPrimary = EqConsolePalette.TextPrimary
    val TextSecondary = EqConsolePalette.TextSecondary
    val TextMuted = EqConsolePalette.TextMuted
}

// =========================================================================================
// MODE 1: ORBIT (Moving 360° Headphone Rotation — 10.0s default full circle)
// =========================================================================================
@Composable
fun OrbitControlsPanel(
    isModeActive: Boolean,
    config: OrbitSpatialConfig,
    globalBypass: Boolean,
    onToggleMode: (Boolean) -> Unit,
    onUpdate: (OrbitSpatialConfig) -> Unit,
    onTogglePause: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    val accent = dynColors.primaryAccent
    val active = isModeActive && !globalBypass

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (active) dynColors.darkSurfaceTint else SpatialConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (active) accent.copy(alpha = 0.42f) else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("orbit_controls_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ModePanelHeader(
                title = "Orbit Mode",
                description = "Smooth 360° circular motion around your head (10.0s default cycle)",
                isActive = isModeActive,
                globalBypass = globalBypass,
                accent = accent,
                onAccent = dynColors.onPrimaryAccent,
                switchTag = "orbit_enable_switch",
                onToggle = onToggleMode
            )

            // Quick Action Row: Pause / Resume & Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpatialActionPill(
                    icon = if (config.rotationPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    label = if (config.rotationPaused) "Resume Orbit" else "Pause Orbit",
                    accent = accent,
                    enabled = active && config.rotationEnabled,
                    active = config.rotationPaused,
                    onClick = onTogglePause,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("orbit_pause_resume_button")
                )
                SpatialActionPill(
                    icon = Icons.Rounded.Refresh,
                    label = "Reset Orbit",
                    accent = SpatialConsolePalette.TextSecondary,
                    enabled = !globalBypass,
                    active = false,
                    onClick = onReset,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("orbit_reset_button")
                )
            }

            // Direction Selector: Clockwise / Counter-Clockwise
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ROTATION DIRECTION",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.9.sp,
                    color = SpatialConsolePalette.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DirectionButton(
                        icon = Icons.AutoMirrored.Rounded.RotateRight,
                        label = "Clockwise",
                        selected = config.direction == RotationDirection.CLOCKWISE,
                        enabled = !globalBypass,
                        accent = accent,
                        onClick = { onUpdate(config.copy(direction = RotationDirection.CLOCKWISE)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("orbit_direction_cw")
                    )
                    DirectionButton(
                        icon = Icons.AutoMirrored.Rounded.RotateLeft,
                        label = "Counter-CW",
                        selected = config.direction == RotationDirection.ANTICLOCKWISE,
                        enabled = !globalBypass,
                        accent = accent,
                        onClick = { onUpdate(config.copy(direction = RotationDirection.ANTICLOCKWISE)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("orbit_direction_ccw")
                    )
                }
            }

            // 3 Precision Rotary Knobs: Speed (10s default), Spatial Intensity, Depth
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Speed",
                    value = config.rotationSpeed,
                    minValue = OrbitSpatialConfig.MIN_SPEED,
                    maxValue = OrbitSpatialConfig.MAX_SPEED,
                    defaultValue = OrbitSpatialConfig.DEFAULT_SPEED,
                    valueText = String.format(Locale.US, "%.1fs", config.rotationPeriodSeconds),
                    isEnabled = active && config.rotationEnabled,
                    onValueChange = { onUpdate(config.copy(rotationSpeed = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "orbit_speed_knob"
                )
                ProRotaryKnob(
                    label = "Intensity",
                    value = config.spatialIntensity,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.72f,
                    valueText = "${(config.spatialIntensity * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(spatialIntensity = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "orbit_intensity_knob"
                )
                ProRotaryKnob(
                    label = "Depth",
                    value = config.depth,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.45f,
                    valueText = "${(config.depth * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(depth = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "orbit_depth_knob"
                )
            }

            // Continuous Rotation Toggle (or Manual Hold Angle)
            SpatialToggleTile(
                title = "Continuous 360° Rotation",
                subtitle = if (config.rotationEnabled) {
                    "Sample-clock orbit continues smoothly during background playback"
                } else {
                    "Rotation paused—hold the virtual soundstage at any custom angle"
                },
                checked = config.rotationEnabled,
                enabled = !globalBypass,
                accent = accent,
                onCheckedChange = { onUpdate(config.copy(rotationEnabled = it, rotationPaused = false)) },
                testTag = "orbit_rotation_enable_switch"
            )

            AnimatedVisibility(visible = !config.rotationEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Hold Azimuth Angle",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = SpatialConsolePalette.TextPrimary
                        )
                        Text(
                            text = "${config.manualAzimuthDeg.roundToInt()}°",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = accent
                        )
                    }
                    Slider(
                        value = config.manualAzimuthDeg,
                        onValueChange = { onUpdate(config.copy(manualAzimuthDeg = it)) },
                        valueRange = 0f..359f,
                        enabled = active,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = SpatialConsolePalette.BorderSubtle
                        ),
                        modifier = Modifier.testTag("orbit_manual_angle_slider")
                    )
                }
            }
        }
    }
}

// =========================================================================================
// MODE 2: AROUND (Stationary Surrounding Soundstage)
// =========================================================================================
@Composable
fun AroundControlsPanel(
    isModeActive: Boolean,
    config: AroundSpatialConfig,
    globalBypass: Boolean,
    onToggleMode: (Boolean) -> Unit,
    onUpdate: (AroundSpatialConfig) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    val accent = dynColors.secondaryAccent
    val active = isModeActive && !globalBypass

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (active) dynColors.darkSurfaceTint else SpatialConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (active) accent.copy(alpha = 0.42f) else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("around_controls_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ModePanelHeader(
                title = "Around Mode",
                description = "Stationary surrounding stage: vocals front-centered, ambience wraps around",
                isActive = isModeActive,
                globalBypass = globalBypass,
                accent = accent,
                onAccent = dynColors.onSecondaryAccent,
                switchTag = "around_enable_switch",
                onToggle = onToggleMode
            )

            // Row 1: Surround Intensity, Front-to-Side Balance, Depth
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Surround",
                    value = config.surroundIntensity,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.68f,
                    valueText = "${(config.surroundIntensity * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(surroundIntensity = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "around_surround_knob"
                )
                ProRotaryKnob(
                    label = "Front / Side",
                    value = config.frontToSideBalance,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.50f,
                    valueText = when {
                        config.frontToSideBalance < 0.38f -> "Front"
                        config.frontToSideBalance > 0.62f -> "Side"
                        else -> "Balanced"
                    },
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(frontToSideBalance = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    bipolar = true,
                    testTagName = "around_balance_knob"
                )
                ProRotaryKnob(
                    label = "Depth",
                    value = config.depth,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.50f,
                    valueText = "${(config.depth * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(depth = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "around_depth_knob"
                )
            }

            // Row 2: Room Ambience, Reflection Level
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Ambience",
                    value = config.roomAmbience,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.36f,
                    valueText = "${(config.roomAmbience * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(roomAmbience = it)) },
                    knobSize = 80.dp,
                    accentColor = dynColors.supportingAccent,
                    testTagName = "around_ambience_knob"
                )
                ProRotaryKnob(
                    label = "Reflections",
                    value = config.reflectionLevel,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.45f,
                    valueText = "${(config.reflectionLevel * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(reflectionLevel = it)) },
                    knobSize = 80.dp,
                    accentColor = dynColors.supportingAccent,
                    testTagName = "around_reflections_knob"
                )
            }

            AcousticInfoBanner(
                text = "Stationary soundstage preserves natural L/R instrument placement, anchors center vocals in front, and keeps sub-bass (<140 Hz) untouched.",
                accent = accent
            )

            SpatialActionPill(
                icon = Icons.Rounded.Refresh,
                label = "Reset Around",
                accent = SpatialConsolePalette.TextSecondary,
                enabled = !globalBypass,
                active = false,
                onClick = onReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("around_reset_button")
            )
        }
    }
}

// =========================================================================================
// MODE 3: WIDE (Expanded Spacious Soundstage — Phase-Safe, Minimal Reverb)
// =========================================================================================
@Composable
fun WideControlsPanel(
    isModeActive: Boolean,
    config: WideSpatialConfig,
    telemetry: SpatialTelemetry,
    globalBypass: Boolean,
    onToggleMode: (Boolean) -> Unit,
    onUpdate: (WideSpatialConfig) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    val accent = dynColors.highlightColor
    val active = isModeActive && !globalBypass

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (active) dynColors.darkSurfaceTint else SpatialConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (active) accent.copy(alpha = 0.42f) else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("wide_controls_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ModePanelHeader(
                title = "Wide Mode",
                description = "Expanded stereo stage with mono-compatible separation & minimal reverb",
                isActive = isModeActive,
                globalBypass = globalBypass,
                accent = accent,
                onAccent = dynColors.onPrimaryAccent,
                switchTag = "wide_enable_switch",
                onToggle = onToggleMode
            )

            // 2x2 Grid: Width, Separation, Spatial Depth, Intensity
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Width",
                    value = config.width,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.65f,
                    valueText = "${(config.width * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(width = it)) },
                    knobSize = 84.dp,
                    accentColor = accent,
                    testTagName = "wide_width_knob"
                )
                ProRotaryKnob(
                    label = "Separation",
                    value = config.separation,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.55f,
                    valueText = "${(config.separation * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(separation = it)) },
                    knobSize = 84.dp,
                    accentColor = accent,
                    testTagName = "wide_separation_knob"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Depth",
                    value = config.spatialDepth,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.40f,
                    valueText = "${(config.spatialDepth * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(spatialDepth = it)) },
                    knobSize = 84.dp,
                    accentColor = dynColors.primaryAccent,
                    testTagName = "wide_depth_knob"
                )
                ProRotaryKnob(
                    label = "Intensity",
                    value = config.intensity,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.70f,
                    valueText = "${(config.intensity * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(intensity = it)) },
                    knobSize = 84.dp,
                    accentColor = dynColors.primaryAccent,
                    testTagName = "wide_intensity_knob"
                )
            }

            AcousticInfoBanner(
                text = String.format(
                    Locale.US,
                    "Real-time phase guard active (correlation %.2f). Widening applies strictly above 140 Hz so vocals stay solid and kick punch stays tight.",
                    telemetry.phaseCorrelation
                ),
                accent = accent
            )

            SpatialActionPill(
                icon = Icons.Rounded.Refresh,
                label = "Reset Wide",
                accent = SpatialConsolePalette.TextSecondary,
                enabled = !globalBypass,
                active = false,
                onClick = onReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wide_reset_button")
            )
        }
    }
}

// =========================================================================================
// MODE 4: HALL (Concert Hall Acoustic Environment)
// =========================================================================================
@Composable
fun HallControlsPanel(
    isModeActive: Boolean,
    config: HallSpatialConfig,
    hallOwnsReverb: Boolean,
    globalBypass: Boolean,
    onToggleMode: (Boolean) -> Unit,
    onUpdate: (HallSpatialConfig) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    val accent = dynColors.supportingAccent
    val active = isModeActive && !globalBypass

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (active) dynColors.darkSurfaceTint else SpatialConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (active) accent.copy(alpha = 0.42f) else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hall_controls_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ModePanelHeader(
                title = "Hall Mode",
                description = "Concert hall acoustics with pre-delay, early reflections & damped FDN",
                isActive = isModeActive,
                globalBypass = globalBypass,
                accent = accent,
                onAccent = dynColors.onSecondaryAccent,
                switchTag = "hall_enable_switch",
                onToggle = onToggleMode
            )

            // Row 1: Hall Size, Decay Time, Pre-Delay
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Hall Size",
                    value = config.hallSize,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.62f,
                    valueText = "${(config.hallSize * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(hallSize = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "hall_size_knob"
                )
                ProRotaryKnob(
                    label = "Decay",
                    value = config.decayTimeSec,
                    minValue = HallSpatialConfig.MIN_DECAY_SEC,
                    maxValue = HallSpatialConfig.MAX_DECAY_SEC,
                    defaultValue = 1.85f,
                    valueText = String.format(Locale.US, "%.1fs", config.decayTimeSec),
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(decayTimeSec = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "hall_decay_knob"
                )
                ProRotaryKnob(
                    label = "Pre-Delay",
                    value = config.preDelayMs,
                    minValue = HallSpatialConfig.MIN_PREDELAY_MS,
                    maxValue = HallSpatialConfig.MAX_PREDELAY_MS,
                    defaultValue = 24f,
                    valueText = "${config.preDelayMs.roundToInt()}ms",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(preDelayMs = it)) },
                    knobSize = 80.dp,
                    accentColor = accent,
                    testTagName = "hall_predelay_knob"
                )
            }

            // Row 2: HF Damping, Reverb Mix
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Damping",
                    value = config.damping,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.48f,
                    valueText = "${(config.damping * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(damping = it)) },
                    knobSize = 82.dp,
                    accentColor = dynColors.secondaryAccent,
                    testTagName = "hall_damping_knob"
                )
                ProRotaryKnob(
                    label = "Reverb Mix",
                    value = config.reverbMix,
                    minValue = 0f,
                    maxValue = HallSpatialConfig.MAX_REVERB_MIX,
                    defaultValue = 0.34f,
                    valueText = "${(config.reverbMix * 100f).roundToInt()}%",
                    isEnabled = active,
                    onValueChange = { onUpdate(config.copy(reverbMix = it)) },
                    knobSize = 82.dp,
                    accentColor = dynColors.secondaryAccent,
                    testTagName = "hall_mix_knob"
                )
            }

            AcousticInfoBanner(
                text = if (hallOwnsReverb || active) {
                    "Hall owns room acoustics: EQ & Room Preset Reverb are automatically deferred to prevent double reverb. Sub-bass (<185 Hz) bypasses the reverb tank for clean punch."
                } else {
                    "Pre-delay keeps lead vocals clear and upfront while high-frequency air damping creates a natural, non-muddy concert hall decay."
                },
                accent = accent,
                modifier = Modifier.testTag("hall_reverb_ownership_banner")
            )

            SpatialActionPill(
                icon = Icons.Rounded.Refresh,
                label = "Reset Hall",
                accent = SpatialConsolePalette.TextSecondary,
                enabled = !globalBypass,
                active = false,
                onClick = onReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hall_reset_button")
            )
        }
    }
}

// =========================================================================================
// Shared Tactile Console Primitives
// =========================================================================================
@Composable
private fun ModePanelHeader(
    title: String,
    description: String,
    isActive: Boolean,
    globalBypass: Boolean,
    accent: Color,
    onAccent: Color,
    switchTag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = SpatialConsolePalette.TextPrimary
            )
            Text(
                text = description,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = SpatialConsolePalette.TextSecondary
            )
        }
        Switch(
            checked = isActive,
            onCheckedChange = onToggle,
            enabled = !globalBypass,
            colors = SwitchDefaults.colors(
                checkedThumbColor = onAccent,
                checkedTrackColor = accent
            ),
            modifier = Modifier.testTag(switchTag)
        )
    }
}

@Composable
private fun AcousticInfoBanner(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SpatialConsolePalette.SurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = text,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = SpatialConsolePalette.TextSecondary
            )
        }
    }
}

@Composable
private fun DirectionButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected && enabled) accent.copy(alpha = 0.16f) else SpatialConsolePalette.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (selected && enabled) accent else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected && enabled) accent else SpatialConsolePalette.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = if (selected && enabled) accent else SpatialConsolePalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SpatialToggleTile(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SpatialConsolePalette.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (checked && enabled) accent.copy(alpha = 0.36f) else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = SpatialConsolePalette.TextPrimary
                )
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = SpatialConsolePalette.TextSecondary
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = dynColors.onPrimaryAccent,
                    checkedTrackColor = accent
                ),
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}

@Composable
fun SpatialActionPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active && enabled) accent.copy(alpha = 0.16f) else SpatialConsolePalette.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (active && enabled) accent else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) accent else SpatialConsolePalette.TextMuted,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = if (enabled) SpatialConsolePalette.TextPrimary else SpatialConsolePalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
