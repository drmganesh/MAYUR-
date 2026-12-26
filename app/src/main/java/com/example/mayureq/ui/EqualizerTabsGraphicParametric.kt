package com.example.mayureq.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mayureq.model.FrequencyRangePreset
import com.example.mayureq.model.GraphicBandCount
import com.example.mayureq.model.MayurEqBounds
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurFilterType
import com.example.mayureq.model.ParametricBand
import com.example.mayureq.model.formatFrequencyHz
import com.example.mayureq.model.snapToStep
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.EditorialColors
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

@Composable
internal fun GraphicEqTabContent(
    config: MayurEqConfig,
    sampleRateHz: Int,
    colors: EditorialColors,
    onUpdate: ((MayurEqConfig) -> MayurEqConfig) -> Unit
) {
    val g = config.graphic.normalized()
    val freqs = remember(g.bandCount, g.minFreqHz, g.maxFreqHz, sampleRateHz) {
        g.bandFrequencies(sampleRateHz)
    }
    val qValue = remember(g.bandCount, g.minFreqHz, g.maxFreqHz) { g.computedBandQ() }

    var showCustomBandsDialog by remember { mutableStateOf(false) }
    var showCustomRangeDialog by remember { mutableStateOf(false) }
    var editingBandIndex by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mode active banner if user is inspecting Graphic while Parametric is active
        if (config.mode != MayurEqMode.GRAPHIC) {
            Surface(
                onClick = { onUpdate { it.copy(mode = MayurEqMode.GRAPHIC, enabled = true) } },
                shape = RoundedCornerShape(14.dp),
                color = colors.accentPill,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mayur_eq_activate_graphic_banner")
            ) {
                Text(
                    text = "Tap to activate Graphic EQ mode",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = colors.onAccentPill,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                )
            }
        }

        // Band Count Selector
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BANDS (${g.bandCount})",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Q ≈ ${String.format(Locale.US, "%.2f", qValue)}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GraphicBandCount.entries.forEach { preset ->
                        FilterChip(
                            selected = g.bandCount == preset.count,
                            onClick = {
                                onUpdate { prev ->
                                    val oldG = prev.graphic.normalized()
                                    val resized = resampleGains(oldG.gainsDb, preset.count)
                                    prev.copy(
                                        mode = MayurEqMode.GRAPHIC,
                                        graphic = oldG.copy(bandCount = preset.count, gainsDb = resized),
                                        activePresetName = "Custom"
                                    )
                                }
                            },
                            label = { Text(preset.label, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
                            modifier = Modifier.testTag("mayur_eq_band_count_${preset.count}")
                        )
                    }
                    FilterChip(
                        selected = GraphicBandCount.entries.none { it.count == g.bandCount },
                        onClick = { showCustomBandsDialog = true },
                        label = { Text("Custom", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
                        modifier = Modifier.testTag("mayur_eq_band_count_custom")
                    )
                }
            }
        }

        // Frequency Range Selector
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RANGE",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${formatFrequencyHz(g.minFreqHz)} Hz – ${formatFrequencyHz(g.maxFreqHz)} Hz",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = colors.accentStrong
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FrequencyRangePreset.entries.forEach { range ->
                        val isMatch = kotlin.math.abs(g.minFreqHz - range.minHz) < 1f &&
                            kotlin.math.abs(g.maxFreqHz - range.maxHz) < 10f
                        FilterChip(
                            selected = isMatch,
                            onClick = {
                                onUpdate { prev ->
                                    prev.copy(
                                        graphic = prev.graphic.copy(
                                            minFreqHz = range.minHz,
                                            maxFreqHz = range.maxHz
                                        ),
                                        activePresetName = "Custom"
                                    )
                                }
                            },
                            label = { Text(range.label, fontFamily = PlusJakartaFontFamily, fontSize = 12.sp) }
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { showCustomRangeDialog = true },
                        label = { Text("Custom…", fontFamily = PlusJakartaFontFamily, fontSize = 12.sp) }
                    )
                }
            }
        }

        // Sliders Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BAND GAINS (±18 dB)",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                        color = colors.textPrimary
                    )
                    TextButton(
                        onClick = {
                            onUpdate { prev ->
                                prev.copy(
                                    graphic = prev.graphic.copy(gainsDb = List(prev.graphic.bandCount) { 0f }),
                                    activePresetName = "Flat"
                                )
                            }
                        },
                        modifier = Modifier.testTag("mayur_eq_graphic_flatten_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Zero All")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Responsive vertical fader bank with identical dimensions across all band counts
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val faderHeight = when {
                        maxWidth >= 600.dp -> 276.dp
                        maxWidth < 340.dp -> 236.dp
                        else -> 252.dp
                    }
                    val cardInnerWidth = maxWidth
                    val hScrollState = rememberScrollState()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(hScrollState)
                            .widthIn(min = cardInnerWidth)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                    ) {
                        freqs.forEachIndexed { idx, hz ->
                            val gain = g.gainsDb.getOrElse(idx) { 0f }
                            Column(
                                modifier = Modifier
                                    .width(64.dp)
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    onClick = { editingBandIndex = idx },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (kotlin.math.abs(gain) > 0.05f) {
                                        colors.accentPill
                                    } else {
                                        colors.surfaceTinted
                                    }
                                ) {
                                    Text(
                                        text = formatSignedDb(gain),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp,
                                        color = if (kotlin.math.abs(gain) > 0.05f) {
                                            colors.onAccentPill
                                        } else {
                                            colors.textSecondary
                                        },
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 5.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                VerticalGraphicEqFader(
                                    value = gain,
                                    valueRange = MayurEqBounds.MIN_BAND_GAIN_DB..MayurEqBounds.MAX_BAND_GAIN_DB,
                                    frequencyHz = hz,
                                    colors = colors,
                                    touchWidth = 64.dp,
                                    height = faderHeight,
                                    trackThickness = 10.dp,
                                    thumbDiameter = 28.dp,
                                    stepDb = 0.5f,
                                    onValueChange = { nextGain ->
                                        onUpdate { prev ->
                                            val cur = prev.graphic.normalized()
                                            val updated = cur.gainsDb.toMutableList()
                                            if (idx in updated.indices) updated[idx] = nextGain
                                            prev.copy(
                                                enabled = true,
                                                mode = MayurEqMode.GRAPHIC,
                                                graphic = cur.copy(gainsDb = updated),
                                                activePresetName = "Custom"
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("mayur_eq_graphic_band_$idx")
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = formatFrequencyHz(hz),
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (kotlin.math.abs(gain) > 0.05f) colors.accentStrong else colors.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomBandsDialog) {
        NumericInputDialog(
            title = "Custom Band Count",
            label = "Bands (${MayurEqBounds.MIN_BANDS} – ${MayurEqBounds.MAX_BANDS})",
            initialValue = g.bandCount.toString(),
            onDismiss = { showCustomBandsDialog = false },
            onConfirm = { text ->
                text.toIntOrNull()?.let { count ->
                    val safe = count.coerceIn(MayurEqBounds.MIN_BANDS, MayurEqBounds.MAX_BANDS)
                    onUpdate { prev ->
                        val oldG = prev.graphic.normalized()
                        prev.copy(
                            mode = MayurEqMode.GRAPHIC,
                            graphic = oldG.copy(bandCount = safe, gainsDb = resampleGains(oldG.gainsDb, safe)),
                            activePresetName = "Custom"
                        )
                    }
                }
                showCustomBandsDialog = false
            }
        )
    }

    if (showCustomRangeDialog) {
        RangeInputDialog(
            initialMin = g.minFreqHz,
            initialMax = g.maxFreqHz,
            onDismiss = { showCustomRangeDialog = false },
            onConfirm = { minHz, maxHz ->
                onUpdate { prev ->
                    prev.copy(
                        graphic = prev.graphic.copy(minFreqHz = minHz, maxFreqHz = maxHz).normalized(),
                        activePresetName = "Custom"
                    )
                }
                showCustomRangeDialog = false
            }
        )
    }

    editingBandIndex?.let { idx ->
        val current = g.gainsDb.getOrElse(idx) { 0f }
        val hz = freqs.getOrElse(idx) { 1000f }
        NumericInputDialog(
            title = "Band ${idx + 1} (${formatFrequencyHz(hz)} Hz)",
            label = "Gain in dB (-18.0 to +18.0)",
            initialValue = String.format(Locale.US, "%.1f", current),
            onDismiss = { editingBandIndex = null },
            onConfirm = { text ->
                text.toFloatOrNull()?.let { v ->
                    val safe = v.coerceIn(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB)
                    onUpdate { prev ->
                        val cur = prev.graphic.normalized()
                        val updated = cur.gainsDb.toMutableList()
                        if (idx in updated.indices) updated[idx] = safe
                        prev.copy(enabled = true, mode = MayurEqMode.GRAPHIC, graphic = cur.copy(gainsDb = updated), activePresetName = "Custom")
                    }
                }
                editingBandIndex = null
            }
        )
    }
}

@Composable
internal fun ParametricEqTabContent(
    config: MayurEqConfig,
    colors: EditorialColors,
    onUpdate: ((MayurEqConfig) -> MayurEqConfig) -> Unit
) {
    val bands = config.parametricBands
    var editingBand by remember { mutableStateOf<ParametricBand?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (config.mode != MayurEqMode.PARAMETRIC) {
            Surface(
                onClick = { onUpdate { it.copy(mode = MayurEqMode.PARAMETRIC, enabled = true) } },
                shape = RoundedCornerShape(14.dp),
                color = colors.accentPill,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mayur_eq_activate_parametric_banner")
            ) {
                Text(
                    text = "Tap to activate Parametric EQ mode",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = colors.onAccentPill,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PARAMETRIC BANDS (${bands.size}/${MayurEqBounds.MAX_BANDS})",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.6.sp,
                color = colors.textPrimary
            )
            OutlinedButton(
                onClick = {
                    if (bands.size < MayurEqBounds.MAX_BANDS) {
                        val nextId = (bands.maxOfOrNull { it.id } ?: 0L) + 1L
                        val newBand = ParametricBand(
                            id = nextId,
                            frequencyHz = 1_000f,
                            gainDb = 0f,
                            q = 1.4f,
                            filterType = MayurFilterType.PEAKING,
                            enabled = true
                        )
                        onUpdate { prev ->
                            prev.copy(
                                enabled = true,
                                mode = MayurEqMode.PARAMETRIC,
                                parametricBands = prev.parametricBands + newBand,
                                activePresetName = "Custom"
                            )
                        }
                    }
                },
                enabled = bands.size < MayurEqBounds.MAX_BANDS,
                modifier = Modifier.testTag("mayur_eq_add_parametric_band")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Band")
            }
        }

        bands.forEachIndexed { idx, band ->
            ParametricBandCard(
                index = idx,
                total = bands.size,
                band = band,
                colors = colors,
                onBandChanged = { updated ->
                    onUpdate { prev ->
                        val next = prev.parametricBands.toMutableList()
                        if (idx in next.indices) next[idx] = updated.normalized()
                        prev.copy(enabled = true, mode = MayurEqMode.PARAMETRIC, parametricBands = next, activePresetName = "Custom")
                    }
                },
                onMoveUp = {
                    if (idx > 0) {
                        onUpdate { prev ->
                            val next = prev.parametricBands.toMutableList()
                            val tmp = next[idx - 1]
                            next[idx - 1] = next[idx]
                            next[idx] = tmp
                            prev.copy(parametricBands = next, activePresetName = "Custom")
                        }
                    }
                },
                onMoveDown = {
                    if (idx < bands.lastIndex) {
                        onUpdate { prev ->
                            val next = prev.parametricBands.toMutableList()
                            val tmp = next[idx + 1]
                            next[idx + 1] = next[idx]
                            next[idx] = tmp
                            prev.copy(parametricBands = next, activePresetName = "Custom")
                        }
                    }
                },
                onRemove = {
                    if (bands.size > 1) {
                        onUpdate { prev ->
                            prev.copy(
                                parametricBands = prev.parametricBands.filterIndexed { i, _ -> i != idx },
                                activePresetName = "Custom"
                            )
                        }
                    }
                },
                onOpenNumericEdit = { editingBand = band }
            )
        }
    }

    editingBand?.let { target ->
        ParametricNumericEditDialog(
            band = target,
            onDismiss = { editingBand = null },
            onConfirm = { updated ->
                onUpdate { prev ->
                    val next = prev.parametricBands.map { if (it.id == updated.id) updated.normalized() else it }
                    prev.copy(enabled = true, mode = MayurEqMode.PARAMETRIC, parametricBands = next, activePresetName = "Custom")
                }
                editingBand = null
            }
        )
    }
}

@Composable
private fun ParametricBandCard(
    index: Int,
    total: Int,
    band: ParametricBand,
    colors: EditorialColors,
    onBandChanged: (ParametricBand) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onOpenNumericEdit: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (band.enabled) colors.cardBorder else colors.cardBorder.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mayur_eq_param_band_$index")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Switch(
                    checked = band.enabled,
                    onCheckedChange = { onBandChanged(band.copy(enabled = it)) }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenNumericEdit),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Band ${index + 1} • ${band.filterType.displayName}",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (band.enabled) colors.textPrimary else colors.textSecondary
                    )
                    Text(
                        text = "${formatFrequencyHz(band.frequencyHz)} Hz" +
                            (if (band.filterType.usesGain) " • ${formatSignedDb(band.gainDb)}" else "") +
                            " • Q ${String.format(Locale.US, "%.2f", band.q)}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.accentStrong
                    )
                }
                IconButton(onClick = onOpenNumericEdit) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Edit numeric values", tint = colors.textSecondary)
                }
                IconButton(onClick = onMoveUp, enabled = index > 0) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move band up", tint = colors.textSecondary)
                }
                IconButton(onClick = onMoveDown, enabled = index < total - 1) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move band down", tint = colors.textSecondary)
                }
                IconButton(onClick = onRemove, enabled = total > 1) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove band", tint = colors.textSecondary)
                }
            }

            // Filter Type selector row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MayurFilterType.entries.forEach { ft ->
                    FilterChip(
                        selected = band.filterType == ft,
                        onClick = { onBandChanged(band.copy(filterType = ft)) },
                        label = { Text(ft.shortLabel, fontSize = 11.sp, fontFamily = PlusJakartaFontFamily) }
                    )
                }
            }

            // Frequency Slider (Logarithmic 20 Hz .. 20 kHz)
            val logMin = ln(20.0)
            val logMax = ln(20_000.0)
            val freqNorm = ((ln(band.frequencyHz.toDouble().coerceIn(20.0, 20_000.0)) - logMin) / (logMax - logMin)).toFloat()
            LabeledPrecisionSlider(
                label = "Frequency",
                valueText = "${formatFrequencyHz(band.frequencyHz)} Hz",
                value = freqNorm,
                valueRange = 0f..1f,
                colors = colors,
                onValueChange = { norm ->
                    val hz = kotlin.math.exp(logMin + norm * (logMax - logMin)).toFloat()
                    onBandChanged(band.copy(frequencyHz = hz.coerceIn(20f, 20_000f)))
                }
            )

            if (band.filterType.usesGain) {
                LabeledPrecisionSlider(
                    label = "Gain",
                    valueText = formatSignedDb(band.gainDb),
                    value = band.gainDb,
                    valueRange = MayurEqBounds.MIN_BAND_GAIN_DB..MayurEqBounds.MAX_BAND_GAIN_DB,
                    colors = colors,
                    onValueChange = { onBandChanged(band.copy(gainDb = snapToStep(it, 0.25f))) }
                )
            }

            if (band.filterType.usesQ) {
                val qMinLog = ln(MayurEqBounds.MIN_Q.toDouble())
                val qMaxLog = ln(MayurEqBounds.MAX_Q.toDouble())
                val qNorm = ((ln(band.q.toDouble().coerceIn(0.1, 12.0)) - qMinLog) / (qMaxLog - qMinLog)).toFloat()
                LabeledPrecisionSlider(
                    label = "Q Factor",
                    valueText = String.format(Locale.US, "%.2f", band.q),
                    value = qNorm,
                    valueRange = 0f..1f,
                    colors = colors,
                    onValueChange = { norm ->
                        val q = kotlin.math.exp(qMinLog + norm * (qMaxLog - qMinLog)).toFloat()
                        onBandChanged(band.copy(q = q.coerceIn(MayurEqBounds.MIN_Q, MayurEqBounds.MAX_Q)))
                    }
                )
            }
        }
    }
}

@Composable
internal fun LabeledPrecisionSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    colors: EditorialColors,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
            Text(
                text = valueText,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = colors.textPrimary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.accentStrong,
                activeTrackColor = colors.accentStrong,
                inactiveTrackColor = colors.cardBorder
            )
        )
    }
}

@Composable
private fun NumericInputDialog(
    title: String,
    label: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        },
        confirmButton = { Button(onClick = { onConfirm(text) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RangeInputDialog(
    initialMin: Float,
    initialMax: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float, Float) -> Unit
) {
    var minText by remember { mutableStateOf(initialMin.toInt().toString()) }
    var maxText by remember { mutableStateOf(initialMax.toInt().toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Frequency Range", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = minText,
                    onValueChange = { minText = it },
                    label = { Text("Start Hz (20 – 4000)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { maxText = it },
                    label = { Text("End Hz (1000 – 20000)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val lo = (minText.toFloatOrNull() ?: initialMin).coerceIn(20f, 4_000f)
                val hi = (maxText.toFloatOrNull() ?: initialMax).coerceIn(lo * 2f, 20_000f)
                onConfirm(lo, hi)
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ParametricNumericEditDialog(
    band: ParametricBand,
    onDismiss: () -> Unit,
    onConfirm: (ParametricBand) -> Unit
) {
    var freqText by remember { mutableStateOf(String.format(Locale.US, "%.0f", band.frequencyHz)) }
    var gainText by remember { mutableStateOf(String.format(Locale.US, "%.1f", band.gainDb)) }
    var qText by remember { mutableStateOf(String.format(Locale.US, "%.2f", band.q)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${band.filterType.displayName}", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = freqText,
                    onValueChange = { freqText = it },
                    label = { Text("Frequency (20 – 20000 Hz)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                if (band.filterType.usesGain) {
                    OutlinedTextField(
                        value = gainText,
                        onValueChange = { gainText = it },
                        label = { Text("Gain (-18.0 to +18.0 dB)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                if (band.filterType.usesQ) {
                    OutlinedTextField(
                        value = qText,
                        onValueChange = { qText = it },
                        label = { Text("Q Factor (0.10 – 12.0)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(
                    band.copy(
                        frequencyHz = (freqText.toFloatOrNull() ?: band.frequencyHz).coerceIn(20f, 20_000f),
                        gainDb = (gainText.toFloatOrNull() ?: band.gainDb).coerceIn(-18f, 18f),
                        q = (qText.toFloatOrNull() ?: band.q).coerceIn(0.1f, 12f)
                    )
                )
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

internal fun formatSignedDb(db: Float): String {
    val safe = if (kotlin.math.abs(db) < 0.05f) 0f else db
    val sign = if (safe > 0f) "+" else ""
    return "$sign${String.format(Locale.US, "%.1f", safe)} dB"
}

private fun resampleGains(oldGains: List<Float>, newCount: Int): List<Float> {
    val safeCount = newCount.coerceIn(MayurEqBounds.MIN_BANDS, MayurEqBounds.MAX_BANDS)
    if (oldGains.isEmpty()) return List(safeCount) { 0f }
    if (oldGains.size == 1) return List(safeCount) { oldGains[0] }
    return List(safeCount) { i ->
        val pos = i.toFloat() / (safeCount - 1).coerceAtLeast(1).toFloat() * (oldGains.size - 1)
        val lo = pos.toInt().coerceIn(0, oldGains.lastIndex)
        val hi = (lo + 1).coerceIn(0, oldGains.lastIndex)
        val frac = pos - lo
        snapToStep(oldGains[lo] * (1f - frac) + oldGains[hi] * frac, 0.5f)
    }
}
