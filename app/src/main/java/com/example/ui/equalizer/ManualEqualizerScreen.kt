package com.example.ui.equalizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.equalizer.DynamicSoundMapper
import com.example.equalizer.EqualizerCalibration
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.LocalStudioDynamicColors
import java.util.Locale

/**
 * Precision 10-Band ISO Octave Equalizer Console + Dedicated Left Preamp Fader.
 * Matches the AMOLED studio console layout: Preamp on the left separated from
 * 31, 62, 125, 250, 500, 1K, 2K, 4K, 8K, 16K vertical neon-green faders.
 */
@Composable
fun ManualEqualizerPanel(
    bands: FloatArray,
    preampDb: Float,
    autoHeadroomDb: Float,
    isEnabled: Boolean,
    dynamicModeActive: Boolean = false,
    dynamicOffsets: FloatArray = FloatArray(EqualizerCalibration.BAND_COUNT),
    onBandChange: (Int, Float) -> Unit,
    onPreampChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val normalized = EqualizerCalibration.normalizeTo10Bands(bands)
    val dynColors = LocalStudioDynamicColors.current

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isEnabled) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isEnabled) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("eq_10band_console_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            // Top console status strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (dynamicModeActive) "10-BAND • DYNAMIC ACTIVE" else "10-BAND OCTAVE EQ",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = if (dynamicModeActive && isEnabled) dynColors.secondaryAccent else EqConsolePalette.TextMuted
                )

                val headroomLabel = if (autoHeadroomDb < -0.05f && isEnabled) {
                    String.format(Locale.US, "Headroom %.1f dB", autoHeadroomDb)
                } else {
                    "±15 dB • Double-tap reset"
                }
                Text(
                    text = headroomLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = if (autoHeadroomDb < -0.05f && isEnabled) dynColors.limiterAccent else EqConsolePalette.TextMuted,
                    modifier = Modifier.testTag("eq_auto_headroom_label")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Responsive 11-column fader bank (Preamp + 10 ISO octave bands)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fitsWithoutScroll = maxWidth >= 360.dp
                val faderTrackH = if (maxWidth >= 420.dp) 204.dp else 186.dp
                val rowModifier = if (fitsWithoutScroll) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                }

                Row(
                    modifier = rowModifier,
                    horizontalArrangement = if (fitsWithoutScroll) Arrangement.SpaceBetween else Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Dedicated Left Preamp Fader
                    ProVerticalFader(
                        label = "Pre",
                        value = preampDb,
                        minValue = EqualizerCalibration.MIN_PREAMP_DB,
                        maxValue = EqualizerCalibration.MAX_PREAMP_DB,
                        defaultValue = 0f,
                        isEnabled = isEnabled,
                        accentColor = dynColors.limiterAccent,
                        glowColor = dynColors.limiterAccent,
                        trackHeight = faderTrackH,
                        onValueChange = onPreampChange,
                        modifier = if (fitsWithoutScroll) Modifier.weight(1.05f) else Modifier.width(34.dp),
                        testTagName = "eq_preamp_slider"
                    )

                    // Subtle vertical separator between Preamp and 10 EQ bands
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .width(1.dp)
                            .height(faderTrackH - 16.dp)
                            .background(EqConsolePalette.BorderSubtle)
                    )

                    // 10 ISO Octave Band Faders: 31, 62, 125, 250, 500, 1K, 2K, 4K, 8K, 16K
                    val bandAccent = if (dynamicModeActive) dynColors.secondaryAccent else dynColors.primaryAccent
                    for (i in 0 until EqualizerCalibration.BAND_COUNT) {
                        val bandGain = normalized[i]
                        val dynOffset = if (dynamicModeActive) dynamicOffsets.getOrElse(i) { 0f } else 0f
                        ProVerticalFader(
                            label = DynamicSoundMapper.ISO_10_SHORT_LABELS[i],
                            value = bandGain,
                            minValue = EqualizerCalibration.MIN_GAIN_DB,
                            maxValue = EqualizerCalibration.MAX_GAIN_DB,
                            defaultValue = 0f,
                            dynamicOffsetDb = dynOffset,
                            isEnabled = isEnabled,
                            accentColor = bandAccent,
                            glowColor = dynColors.highlightColor,
                            trackHeight = faderTrackH,
                            onValueChange = { next -> onBandChange(i, next) },
                            modifier = if (fitsWithoutScroll) Modifier.weight(1f) else Modifier.width(32.dp),
                            testTagName = "eq_band_slider_$i"
                        )
                    }
                }
            }
        }
    }
}
