package com.example.ui.equalizer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.equalizer.autoeq.AutoEqCatalog
import com.example.equalizer.autoeq.AutoEqLegalNotice
import com.example.equalizer.autoeq.AutoEqProfile
import com.example.equalizer.autoeq.AutoEqState
import com.example.equalizer.autoeq.AutoEqTargetCurve
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.motion.rememberMotionAwareHaptic
import ui.theme.LocalEditorialColors
import ui.theme.LocalStudioDynamicColors
import java.util.Locale

/**
 * Prominent center AutoEq Headphone Profile Selector Pill displayed on the primary EQ console.
 * Displays the active headphone model (e.g., "Sony IER-Z1R") or "AutoEq Headphone" when unselected.
 */
@Composable
fun AutoEqProfileSelectorPill(
    autoEqState: AutoEqState,
    masterEqEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    val activeProfile = autoEqState.activeProfile
    val isActive = masterEqEnabled && autoEqState.isActive && activeProfile != null
    val borderColor = if (isActive) dynColors.supportingAccent else EqConsolePalette.BorderSubtle
    val bgColor = if (isActive) dynColors.supportingAccent.copy(alpha = 0.14f) else EqConsolePalette.SurfacePill

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = bgColor,
        border = BorderStroke(if (isActive) 1.2.dp else 0.85.dp, borderColor),
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .testTag("autoeq_selector_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = "Select AutoEq Headphone Profile",
                tint = if (isActive) dynColors.supportingAccent else EqConsolePalette.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = activeProfile?.fullName ?: "AutoEq Headphone",
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) EqConsolePalette.TextPrimary else EqConsolePalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (activeProfile != null) {
                    Text(
                        text = if (isActive) {
                            "${activeProfile.source} • ${autoEqState.resolvedFilters.size}f"
                        } else {
                            "Paused • ${activeProfile.source}"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 9.sp,
                        color = if (isActive) dynColors.supportingAccent else EqConsolePalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = EqConsolePalette.TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * AMOLED searchable AutoEq Headphone Profile Picker Bottom Sheet across all 8,850 offline verified profiles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoEqProfilePickerBottomSheet(
    autoEqState: AutoEqState,
    catalog: AutoEqCatalog,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectTargetCurve: (String) -> Unit,
    onResetAutoEq: () -> Unit,
    onSearchProfiles: (query: String, manufacturer: String?) -> List<AutoEqProfile>,
    onDismiss: () -> Unit
) {
    val dynColors = LocalStudioDynamicColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedManufacturer by rememberSaveable { mutableStateOf<String?>(null) }

    val activeProfile = autoEqState.activeProfile
    val activeTarget = autoEqState.activeTarget
    val manufacturers = remember(catalog) { catalog.manufacturers }
    val matchingProfiles = remember(searchQuery, selectedManufacturer, catalog) {
        onSearchProfiles(searchQuery, selectedManufacturer)
    }
    val modelVariants = remember(activeProfile, catalog) {
        if (activeProfile == null) emptyList()
        else catalog.getVariantsForModel(activeProfile.manufacturer, activeProfile.model)
    }
    val supportedTargets = remember(activeProfile) {
        if (activeProfile != null) AutoEqTargetCurve.supportedFor(activeProfile.formFactor) else emptyList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = dynColors.darkSurfaceTint,
        contentColor = EqConsolePalette.TextPrimary,
        modifier = Modifier.testTag("autoeq_picker_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            // Sheet Header with Enable Switch, Reset, and Explicit Close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AutoEq Headphone Calibration",
                        fontFamily = OutfitFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = EqConsolePalette.TextPrimary
                    )
                    Text(
                        text = "${catalog.profiles.size} offline verified profiles • ${catalog.manufacturers.size} brands",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = EqConsolePalette.TextSecondary
                    )
                }

                if (activeProfile != null || autoEqState.enabled) {
                    IconButton(
                        onClick = onResetAutoEq,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("autoeq_sheet_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset AutoEq",
                            tint = EqConsolePalette.TextSecondary
                        )
                    }
                }

                Switch(
                    checked = autoEqState.enabled,
                    onCheckedChange = onToggleEnabled,
                    enabled = activeProfile != null || autoEqState.enabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = dynColors.onPrimaryAccent,
                        checkedTrackColor = dynColors.supportingAccent,
                        uncheckedThumbColor = EqConsolePalette.TextMuted,
                        uncheckedTrackColor = EqConsolePalette.GrooveTrack
                    ),
                    modifier = Modifier.testTag("autoeq_sheet_enable_switch")
                )

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("autoeq_sheet_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close AutoEq Picker",
                        tint = EqConsolePalette.TextPrimary
                    )
                }
            }

            // Active Profile + Variants + Target Curve controls
            if (activeProfile != null && activeTarget != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EqConsolePalette.SurfaceElevated,
                    border = BorderStroke(1.dp, dynColors.supportingAccent.copy(alpha = 0.52f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeProfile.fullName,
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EqConsolePalette.TextPrimary
                                )
                                Text(
                                    text = "${activeProfile.source} • ${activeProfile.formFactor.displayLabel} • ${activeProfile.variant}",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = EqConsolePalette.TextSecondary
                                )
                            }
                            Text(
                                text = String.format(Locale.US, "%+.1f dB", autoEqState.effectiveAutoEqPreampDb),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = dynColors.supportingAccent
                            )
                        }

                        if (modelVariants.size > 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(modelVariants, key = { it.id }) { variant ->
                                    val label = if (variant.variant.equals("Default", ignoreCase = true)) {
                                        variant.source
                                    } else {
                                        "${variant.source} • ${variant.variant}"
                                    }
                                    ConsolePillButton(
                                        text = label,
                                        active = variant.id == activeProfile.id,
                                        activeColor = dynColors.primaryAccent,
                                        onClick = { onSelectProfile(variant.id) },
                                        testTagName = "autoeq_sheet_variant_${variant.id}"
                                    )
                                }
                            }
                        }

                        if (supportedTargets.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(supportedTargets, key = { it.id }) { target ->
                                    ConsolePillButton(
                                        text = target.shortName,
                                        active = target.id == activeTarget.id,
                                        activeColor = dynColors.supportingAccent,
                                        onClick = { onSelectTargetCurve(target.id) },
                                        testTagName = "autoeq_sheet_target_${target.id}"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search Field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search model or brand (e.g. Sony IER-Z1R, HD 650, AirPods)",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search AutoEq profiles",
                        tint = EqConsolePalette.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = EqConsolePalette.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = dynColors.supportingAccent,
                    unfocusedBorderColor = EqConsolePalette.BorderSubtle,
                    focusedTextColor = EqConsolePalette.TextPrimary,
                    unfocusedTextColor = EqConsolePalette.TextPrimary,
                    focusedPlaceholderColor = EqConsolePalette.TextMuted,
                    unfocusedPlaceholderColor = EqConsolePalette.TextMuted,
                    cursorColor = dynColors.supportingAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("autoeq_sheet_search_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Brand filter chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "sheet_brand_all") {
                    ConsolePillButton(
                        text = "All (${catalog.profiles.size})",
                        active = selectedManufacturer == null,
                        activeColor = dynColors.primaryAccent,
                        onClick = { selectedManufacturer = null }
                    )
                }
                items(manufacturers, key = { "sheet_brand_$it" }) { brand ->
                    ConsolePillButton(
                        text = brand,
                        active = selectedManufacturer == brand,
                        activeColor = dynColors.primaryAccent,
                        onClick = { selectedManufacturer = if (selectedManufacturer == brand) null else brand }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (matchingProfiles.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EqConsolePalette.SurfaceElevated,
                    border = BorderStroke(0.75.dp, EqConsolePalette.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No verified AutoEq measurement matches \"$searchQuery\". MAYUR never fabricates unmeasured headphone curves.",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = EqConsolePalette.TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .testTag("autoeq_sheet_results_list")
                ) {
                    items(matchingProfiles.take(100), key = { it.id }) { profile ->
                        val selected = activeProfile?.id == profile.id
                        Surface(
                            onClick = { onSelectProfile(profile.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) dynColors.supportingAccent.copy(alpha = 0.16f) else EqConsolePalette.SurfaceElevated,
                            border = BorderStroke(
                                width = if (selected) 1.dp else 0.75.dp,
                                color = if (selected) dynColors.supportingAccent else EqConsolePalette.BorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("autoeq_profile_${profile.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.fullName,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = EqConsolePalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${profile.source} • ${profile.formFactor.displayLabel} • ${profile.variant}",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 11.sp,
                                        color = if (selected) dynColors.supportingAccent else EqConsolePalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = dynColors.supportingAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = String.format(Locale.US, "%+.1f dB", profile.preampDb),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = EqConsolePalette.TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "AutoEq MIT License • Offline verified dataset (${catalog.commitSha.take(8)}) • Runs before 10-band EQ",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = EqConsolePalette.TextMuted
            )
        }
    }
}

/**
 * Dedicated "AutoEq Headphone Correction" section embedded inside MAYUR's Equalizer screen.
 *
 * Uses only genuine, offline-packaged parametric profiles from `jaakkopasanen/AutoEq`,
 * operates independently of the 10-band manual equalizer, and clearly displays measurement
 * sources, variants, target curves, and license/author attribution.
 */
@Composable
fun AutoEqHeadphoneCorrectionSection(
    autoEqState: AutoEqState,
    catalog: AutoEqCatalog,
    masterEqEnabled: Boolean,
    globalBypass: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectTargetCurve: (String) -> Unit,
    onResetAutoEq: () -> Unit,
    onSearchProfiles: (query: String, manufacturer: String?) -> List<AutoEqProfile>,
    modifier: Modifier = Modifier
) {
    val colors = LocalEditorialColors.current
    val performHaptic = rememberMotionAwareHaptic()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedManufacturer by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllResults by rememberSaveable { mutableStateOf(false) }
    var showFilterDetails by rememberSaveable { mutableStateOf(false) }
    var showAttribution by rememberSaveable { mutableStateOf(false) }

    val activeProfile = autoEqState.activeProfile
    val activeTarget = autoEqState.activeTarget
    val manufacturers = remember(catalog) { catalog.manufacturers }

    val matchingProfiles = remember(searchQuery, selectedManufacturer, catalog) {
        onSearchProfiles(searchQuery, selectedManufacturer)
    }

    val modelVariants = remember(activeProfile, catalog) {
        if (activeProfile == null) {
            emptyList()
        } else {
            catalog.getVariantsForModel(activeProfile.manufacturer, activeProfile.model)
        }
    }

    val supportedTargets = remember(activeProfile) {
        if (activeProfile != null) {
            AutoEqTargetCurve.supportedFor(activeProfile.formFactor)
        } else {
            emptyList()
        }
    }

    val isEffectivelyRunning = masterEqEnabled && !globalBypass && autoEqState.isActive

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(
            width = if (isEffectivelyRunning) 1.dp else 0.75.dp,
            color = if (isEffectivelyRunning) colors.accentStrong.copy(alpha = 0.55f) else colors.cardBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("autoeq_section")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header: Title, status subtitle, reset, and independent enable switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isEffectivelyRunning) colors.accentPill else colors.surfaceTinted
                        )
                        .border(0.75.dp, colors.cardBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = if (isEffectivelyRunning) colors.onAccentPill else colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AutoEq Headphone Correction",
                        fontFamily = OutfitFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            globalBypass -> "Bypassed via Global Studio Switch"
                            !masterEqEnabled && autoEqState.enabled -> "Turn on Master Equalizer to apply"
                            isEffectivelyRunning && activeProfile != null ->
                                "${activeProfile.fullName} • ${activeProfile.source}"
                            activeProfile != null -> "Paused • ${activeProfile.fullName}"
                            else -> "${catalog.profiles.size} verified profiles • ${catalog.manufacturers.size} brands"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = if (isEffectivelyRunning) colors.accentStrong else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (activeProfile != null || autoEqState.enabled) {
                    IconButton(
                        onClick = {
                            performHaptic(HapticFeedbackType.TextHandleMove)
                            showFilterDetails = false
                            onResetAutoEq()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("autoeq_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset AutoEq Correction",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Switch(
                    checked = autoEqState.enabled,
                    onCheckedChange = { checked ->
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onToggleEnabled(checked)
                    },
                    enabled = activeProfile != null || autoEqState.enabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.onAccentStrong,
                        checkedTrackColor = colors.accentStrong,
                        uncheckedThumbColor = colors.textMuted,
                        uncheckedTrackColor = colors.surfaceTinted
                    ),
                    modifier = Modifier.testTag("autoeq_enable_switch")
                )
            }

            if (autoEqState.enabled && !masterEqEnabled && !globalBypass) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceTinted,
                    border = BorderStroke(0.75.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = colors.accentStrong,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Master Equalizer is off. Turn on the top Equalizer switch to process AutoEq.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            // Active Headphone Profile Summary Card
            if (activeProfile != null && activeTarget != null) {
                Spacer(modifier = Modifier.height(12.dp))
                ActiveAutoEqProfileCard(
                    profile = activeProfile,
                    activeTarget = activeTarget,
                    state = autoEqState,
                    variants = modelVariants,
                    supportedTargets = supportedTargets,
                    showFilterDetails = showFilterDetails,
                    onToggleFilterDetails = { showFilterDetails = !showFilterDetails },
                    onSelectVariant = { variantId ->
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onSelectProfile(variantId)
                    },
                    onSelectTarget = { targetId ->
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        onSelectTargetCurve(targetId)
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Headphone Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    showAllResults = false
                },
                placeholder = {
                    Text(
                        text = "Search headphones (e.g. WH-1000XM4, HD 650, AirPods)",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search headphones",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                searchQuery = ""
                                showAllResults = false
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("autoeq_clear_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = colors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentStrong,
                    unfocusedBorderColor = colors.cardBorder,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedPlaceholderColor = colors.textMuted,
                    unfocusedPlaceholderColor = colors.textMuted,
                    cursorColor = colors.accentStrong
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("autoeq_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Manufacturer Filter Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("autoeq_manufacturer_row")
            ) {
                item(key = "all_manufacturers") {
                    AutoEqFilterChip(
                        label = "All (${catalog.profiles.size})",
                        selected = selectedManufacturer == null,
                        onClick = {
                            selectedManufacturer = null
                            showAllResults = false
                        },
                        testTagName = "autoeq_manufacturer_all"
                    )
                }
                items(manufacturers, key = { it }) { brand ->
                    AutoEqFilterChip(
                        label = brand,
                        selected = selectedManufacturer == brand,
                        onClick = {
                            selectedManufacturer = if (selectedManufacturer == brand) null else brand
                            showAllResults = false
                        },
                        testTagName = "autoeq_manufacturer_${brand.lowercase(Locale.ROOT).replace(" ", "_")}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search Results or Honest Unavailable Message
            if (matchingProfiles.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceTinted,
                    border = BorderStroke(0.75.dp, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autoeq_unavailable_message")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "No verified AutoEq measurement available",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val queryLabel = searchQuery.trim()
                            Text(
                                text = if (queryLabel.isNotEmpty()) {
                                    "\"$queryLabel\" is not in MAYUR's offline AutoEq measurement catalog. MAYUR does not estimate or fabricate unmeasured headphone curves."
                                } else {
                                    "No verified measurement profiles match this filter."
                                },
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            } else {
                val expandedLimit = minOf(matchingProfiles.size, 50)
                val visibleLimit = if (showAllResults) expandedLimit else 5
                val visibleProfiles = matchingProfiles.take(visibleLimit)

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autoeq_results_list")
                ) {
                    visibleProfiles.forEach { profile ->
                        val isSelected = activeProfile?.id == profile.id
                        AutoEqProfileResultRow(
                            profile = profile,
                            selected = isSelected,
                            onClick = {
                                performHaptic(HapticFeedbackType.TextHandleMove)
                                onSelectProfile(profile.id)
                            }
                        )
                    }
                }

                if (matchingProfiles.size > 5) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { showAllResults = !showAllResults },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("autoeq_show_more_button")
                    ) {
                        Text(
                            text = if (showAllResults) {
                                "Show fewer models"
                            } else if (matchingProfiles.size > 50) {
                                "Show top 50 matching profiles"
                            } else {
                                "Show all ${matchingProfiles.size} matching profiles"
                            },
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accentStrong
                        )
                    }
                    if (showAllResults && matchingProfiles.size >= 50) {
                        Text(
                            text = "Type a model or brand above to search across all ${catalog.profiles.size} verified profiles.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 10.sp,
                            color = colors.textMuted,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = colors.cardBorder, thickness = 0.75.dp)

            // Collapsible AutoEq MIT License & Measurement Source Attribution
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { showAttribution = !showAttribution }
                    .padding(vertical = 6.dp)
                    .testTag("autoeq_attribution_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "AutoEq MIT License & Measurement Sources",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textMuted
                )
                Icon(
                    imageVector = if (showAttribution) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (showAttribution) "Hide attribution" else "Show attribution",
                    tint = colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showAttribution) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceTinted)
                        .padding(10.dp)
                        .testTag("autoeq_attribution_text")
                ) {
                    Text(
                        text = AutoEqLegalNotice.ATTRIBUTION_SUMMARY,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Dataset snapshot: ${catalog.commitDate} (${catalog.commitSha.take(8)}) • Offline parametric biquad DSP • Zero network requests.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveAutoEqProfileCard(
    profile: AutoEqProfile,
    activeTarget: AutoEqTargetCurve,
    state: AutoEqState,
    variants: List<AutoEqProfile>,
    supportedTargets: List<AutoEqTargetCurve>,
    showFilterDetails: Boolean,
    onToggleFilterDetails: () -> Unit,
    onSelectVariant: (String) -> Unit,
    onSelectTarget: (String) -> Unit
) {
    val colors = LocalEditorialColors.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceTinted,
        border = BorderStroke(0.75.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("autoeq_selected_summary")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ACTIVE HEADPHONE PROFILE",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = colors.accentStrong
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = profile.fullName,
                        fontFamily = OutfitFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${profile.measurementBadge} • ${profile.variant}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = colors.textSecondary
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = String.format(Locale.US, "%+.1f dB", state.effectiveAutoEqPreampDb),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${state.resolvedFilters.size} filters",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 10.sp,
                        color = colors.textMuted
                    )
                }
            }

            // Measurement Variants switcher (shown whenever multiple verified sources/variants exist for the model)
            if (variants.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "MEASUREMENT VARIANTS (${variants.size})",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = colors.textMuted
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("autoeq_variants_row")
                ) {
                    items(variants, key = { it.id }) { variant ->
                        val label = if (variant.variant.equals("Default", ignoreCase = true)) {
                            variant.source
                        } else {
                            "${variant.source} • ${variant.variant}"
                        }
                        AutoEqFilterChip(
                            label = label,
                            selected = variant.id == profile.id,
                            onClick = { onSelectVariant(variant.id) },
                            testTagName = "autoeq_variant_${variant.id}"
                        )
                    }
                }
            }

            // Compatible Target Curve Selection
            if (supportedTargets.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "TARGET CURVE (${profile.formFactor.displayLabel.uppercase(Locale.ROOT)})",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = colors.textMuted
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("autoeq_target_row")
                ) {
                    items(supportedTargets, key = { it.id }) { target ->
                        AutoEqFilterChip(
                            label = target.shortName,
                            selected = target.id == activeTarget.id,
                            onClick = { onSelectTarget(target.id) },
                            testTagName = "autoeq_target_${target.id}"
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${activeTarget.displayName}: ${activeTarget.description}",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.testTag("autoeq_target_description")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Runs before your 15-band Equalizer with unified anti-clipping headroom. Your manual bands stay untouched.",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 10.sp,
                color = colors.textMuted
            )

            // Expandable parametric biquad filter inspector
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { onToggleFilterDetails() }
                    .padding(vertical = 4.dp)
                    .testTag("autoeq_inspect_filters_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = colors.accentStrong,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showFilterDetails) {
                            "Hide Parametric Filters (${state.resolvedFilters.size})"
                        } else {
                            "Inspect Parametric Filters (${state.resolvedFilters.size})"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accentStrong
                    )
                }
                Icon(
                    imageVector = if (showFilterDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.accentStrong,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(visible = showFilterDetails) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("autoeq_filter_table")
                ) {
                    state.resolvedFilters.forEachIndexed { idx, filter ->
                        val fcLabel = if (filter.fcHz >= 1000f) {
                            String.format(Locale.US, "%.2f kHz", filter.fcHz / 1000f)
                        } else {
                            String.format(Locale.US, "%.0f Hz", filter.fcHz)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. ${filter.type.wireCode} @ $fcLabel",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = colors.textPrimary
                            )
                            Text(
                                text = String.format(Locale.US, "%+.1f dB   Q %.2f", filter.gainDb, filter.qFactor),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoEqProfileResultRow(
    profile: AutoEqProfile,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalEditorialColors.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.accentPill else colors.surfaceTinted,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) colors.accentStrong else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .testTag("autoeq_profile_${profile.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.fullName,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) colors.onAccentPill else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${profile.source} • ${profile.formFactor.displayLabel} • ${profile.variant}",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = if (selected) colors.onAccentPill.copy(alpha = 0.8f) else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = colors.onAccentPill,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Text(
                    text = String.format(Locale.US, "%+.1f dB", profile.preampDb),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun AutoEqFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTagName: String
) {
    val colors = LocalEditorialColors.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.accentPill else colors.surfaceTinted,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) colors.accentStrong else colors.cardBorder
        ),
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .testTag(testTagName)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colors.onAccentPill else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
