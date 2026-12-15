package ui.achievements

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Song
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.achievements.AchievementsDashboardState
import domain.achievements.CosmeticWithStatus
import domain.achievements.PetCosmeticSlot
import domain.achievements.PetWardrobeLoadout
import domain.festival.ActiveFestivalResolution
import domain.pet.MayurPetSettings
import domain.weather.WeatherAtmospherePlan
import domain.weather.WeatherSnapshot
import kotlinx.coroutines.flow.StateFlow
import ui.pet.MayurVirtualPet

private enum class WardrobeTab(val label: String, val slotFilter: PetCosmeticSlot?) {
    OUTFITS("Outfits", PetCosmeticSlot.OUTFIT),
    HEADPHONES("Headphones", PetCosmeticSlot.HEADPHONES),
    SUNGLASSES("Sunglasses", PetCosmeticSlot.SUNGLASSES),
    ALL("All Items", null)
}

/**
 * Dedicated "Customize Mayur" 3D Pet Wardrobe Screen.
 * Supports live 360° 3D preview of both locked and unlocked cosmetics, instant Equip/Unequip
 * (strictly blocking locked cosmetics), mix-and-match across slots, and Reset to Default.
 */
@Composable
fun PetWardrobeScreen(
    dashboardState: AchievementsDashboardState,
    petSettings: MayurPetSettings,
    currentSong: Song?,
    isPlaying: Boolean,
    visualizerFrequenciesFlow: StateFlow<FloatArray>?,
    waveformSamplesFlow: StateFlow<FloatArray>?,
    weatherPlan: WeatherAtmospherePlan,
    weatherSnapshot: WeatherSnapshot?,
    activeFestival: ActiveFestivalResolution,
    reduceAnimations: Boolean,
    onEquipCosmetic: (String) -> Unit,
    onUnequipSlot: (PetCosmeticSlot) -> Unit,
    onResetToDefault: () -> Unit,
    onPetInteracted: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableStateOf(WardrobeTab.OUTFITS) }
    var previewedCosmeticId by remember { mutableStateOf<String?>(null) }

    val equippedLoadout = dashboardState.loadout
    val previewedItem = remember(dashboardState.cosmetics, previewedCosmeticId) {
        dashboardState.cosmetics.find { it.definition.id == previewedCosmeticId }
    }

    // Live 3D preview loadout overlays the currently inspected item onto Mayur's real equipped loadout
    val livePreviewLoadout = remember(equippedLoadout, previewedItem) {
        if (previewedItem == null) {
            equippedLoadout
        } else {
            when (previewedItem.definition.slot) {
                PetCosmeticSlot.OUTFIT -> equippedLoadout.copy(outfitId = previewedItem.definition.id)
                PetCosmeticSlot.HEADPHONES -> equippedLoadout.copy(headphonesId = previewedItem.definition.id)
                PetCosmeticSlot.SUNGLASSES -> equippedLoadout.copy(sunglassesId = previewedItem.definition.id)
            }
        }
    }

    val filteredCosmetics = remember(dashboardState.cosmetics, selectedTab) {
        val filter = selectedTab.slotFilter
        if (filter == null) dashboardState.cosmetics
        else dashboardState.cosmetics.filter { it.definition.slot == filter }
    }

    // Always force-enable pet inside Wardrobe so user can customize even if Home display is paused
    val previewPetSettings = remember(petSettings) {
        petSettings.copy(enabled = true, nighttimeSleepEnabled = false)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF071625),
                        AchievementThemeColors.AmoledBg,
                        AchievementThemeColors.AmoledBg
                    )
                )
            )
            .testTag("pet_wardrobe_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        ui.backdrop.DynamicBackdropLayer(
            screenId = domain.backdrop.BackdropScreenId.ACHIEVEMENTS,
            isDarkThemeOverride = true,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("wardrobe_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = AchievementThemeColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Customize Mayur",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 21.sp,
                        color = AchievementThemeColors.TextPrimary
                    )
                    Text(
                        text = "${dashboardState.unlockedCosmeticsCount}/${dashboardState.totalCosmeticsCount} Unlocked • Drag Mayur 360°",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = AchievementThemeColors.PeacockTeal
                    )
                }
                OutlinedButton(
                    onClick = {
                        previewedCosmeticId = null
                        onResetToDefault()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.9.dp, AchievementThemeColors.CardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("wardrobe_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = AchievementThemeColors.Gold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Reset",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = AchievementThemeColors.TextPrimary
                    )
                }
            }

            // Live 3D Interactive Preview Stage
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = AchievementThemeColors.CardSurface,
                border = BorderStroke(1.dp, AchievementThemeColors.PeacockTeal.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("wardrobe_3d_stage")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF0E293C), Color(0xFF090F1B))
                            )
                        )
                        .padding(vertical = 10.dp, horizontal = 14.dp)
                ) {
                    // 360° Spin Hint Pill
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0x9908101C),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RotateRight,
                                contentDescription = null,
                                tint = AchievementThemeColors.PeacockTeal,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "360° 3D",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                color = AchievementThemeColors.TextPrimary
                            )
                        }
                    }

                    // Preview Status Badge
                    if (previewedItem != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (previewedItem.isUnlocked) Color(0xCC0D2E2A) else Color(0xCC2A1E10),
                            border = BorderStroke(
                                0.75.dp,
                                if (previewedItem.isUnlocked) AchievementThemeColors.PeacockTeal else AchievementThemeColors.Gold
                            ),
                            modifier = Modifier.align(Alignment.TopEnd)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = if (previewedItem.isUnlocked) AchievementThemeColors.PeacockTeal else AchievementThemeColors.Gold,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (previewedItem.isUnlocked) "Previewing" else "Locked Preview",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    color = AchievementThemeColors.TextPrimary
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MayurVirtualPet(
                            settings = previewPetSettings,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            visualizerFrequenciesFlow = visualizerFrequenciesFlow,
                            waveformSamplesFlow = waveformSamplesFlow,
                            weatherPlan = weatherPlan,
                            weatherSnapshot = weatherSnapshot,
                            activeFestival = activeFestival,
                            reduceAnimations = reduceAnimations,
                            screenVisible = true,
                            size = 158.dp,
                            showStatusPill = false,
                            loadout = livePreviewLoadout,
                            onReactionTriggered = { onPetInteracted() }
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Equipped Slots Summary Row (Mix & Match + Unequip)
                        ActiveLoadoutSlotBar(
                            loadout = equippedLoadout,
                            cosmetics = dashboardState.cosmetics,
                            onUnequipSlot = { slot ->
                                if (previewedItem?.definition?.slot == slot) {
                                    previewedCosmeticId = null
                                }
                                onUnequipSlot(slot)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Selected Item Detail & Equip/Unequip Action Strip
            previewedItem?.let { item ->
                SelectedCosmeticActionBar(
                    item = item,
                    onEquip = {
                        onEquipCosmetic(item.definition.id)
                    },
                    onUnequip = {
                        onUnequipSlot(item.definition.slot)
                    },
                    onClearPreview = { previewedCosmeticId = null }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Category Tabs (Outfits, Headphones, Sunglasses, All Items)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(WardrobeTab.entries.size) { index ->
                    val tab = WardrobeTab.entries[index]
                    val selected = selectedTab == tab
                    Surface(
                        onClick = { selectedTab = tab },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) AchievementThemeColors.Gold else AchievementThemeColors.CardSurface,
                        border = BorderStroke(
                            if (selected) 1.2.dp else 0.8.dp,
                            if (selected) AchievementThemeColors.Gold else AchievementThemeColors.CardBorder
                        ),
                        modifier = Modifier
                            .height(42.dp)
                            .testTag("wardrobe_tab_${tab.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = tab.label,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = if (selected) Color(0xFF0E121A) else AchievementThemeColors.TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2-Column Cosmetic Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("wardrobe_cosmetic_grid")
            ) {
                items(filteredCosmetics, key = { it.definition.id }) { item ->
                    CosmeticGridCard(
                        item = item,
                        isSelectedForPreview = previewedCosmeticId == item.definition.id,
                        onClick = { previewedCosmeticId = item.definition.id }
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveLoadoutSlotBar(
    loadout: PetWardrobeLoadout,
    cosmetics: List<CosmeticWithStatus>,
    onUnequipSlot: (PetCosmeticSlot) -> Unit
) {
    val outfitName = cosmetics.find { it.definition.id == loadout.outfitId }?.definition?.name ?: "None"
    val hpName = cosmetics.find { it.definition.id == loadout.headphonesId }?.definition?.name ?: "None"
    val sgName = cosmetics.find { it.definition.id == loadout.sunglassesId }?.definition?.name ?: "None"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SlotPill(
            slotLabel = "Outfit",
            itemName = outfitName,
            hasItem = loadout.outfitId != null,
            onClear = { onUnequipSlot(PetCosmeticSlot.OUTFIT) },
            modifier = Modifier.weight(1f)
        )
        SlotPill(
            slotLabel = "Audio",
            itemName = hpName,
            hasItem = loadout.headphonesId != null,
            onClear = { onUnequipSlot(PetCosmeticSlot.HEADPHONES) },
            modifier = Modifier.weight(1f)
        )
        SlotPill(
            slotLabel = "Shades",
            itemName = sgName,
            hasItem = loadout.sunglassesId != null,
            onClear = { onUnequipSlot(PetCosmeticSlot.SUNGLASSES) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SlotPill(
    slotLabel: String,
    itemName: String,
    hasItem: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xAA0C1320),
        border = BorderStroke(0.65.dp, if (hasItem) AchievementThemeColors.PeacockTeal.copy(alpha = 0.4f) else AchievementThemeColors.CardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slotLabel.uppercase(),
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.5.sp,
                    color = AchievementThemeColors.TextMuted
                )
                Text(
                    text = itemName,
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = if (hasItem) AchievementThemeColors.TextPrimary else AchievementThemeColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasItem) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Unequip $slotLabel",
                        tint = AchievementThemeColors.TextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedCosmeticActionBar(
    item: CosmeticWithStatus,
    onEquip: () -> Unit,
    onUnequip: () -> Unit,
    onClearPreview: () -> Unit
) {
    val rarityColor = Color(item.definition.rarity.colorArgb)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AchievementThemeColors.CardSurfaceElevated,
        border = BorderStroke(1.dp, if (item.isUnlocked) rarityColor.copy(alpha = 0.55f) else AchievementThemeColors.CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("wardrobe_action_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.definition.name,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = AchievementThemeColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.definition.rarity.label.uppercase(),
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 9.5.sp,
                        color = rarityColor
                    )
                }
                Text(
                    text = if (item.isUnlocked) item.definition.description else item.unlockRequirementLabel,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = if (item.isUnlocked) AchievementThemeColors.TextSecondary else AchievementThemeColors.Gold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.isUnlocked) {
                Button(
                    onClick = { if (item.isEquipped) onUnequip() else onEquip() },
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (item.isEquipped) Color(0xFF232E45) else AchievementThemeColors.Gold,
                        contentColor = if (item.isEquipped) AchievementThemeColors.TextPrimary else Color(0xFF0E121A)
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("wardrobe_equip_button")
                ) {
                    Text(
                        text = if (item.isEquipped) "Unequip" else "Equip",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            } else {
                Surface(
                    onClick = onClearPreview,
                    shape = RoundedCornerShape(13.dp),
                    color = AchievementThemeColors.LockedBg,
                    border = BorderStroke(0.8.dp, AchievementThemeColors.LockedStroke),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("wardrobe_locked_indicator")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Locked item",
                            tint = AchievementThemeColors.TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Locked",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = AchievementThemeColors.TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CosmeticGridCard(
    item: CosmeticWithStatus,
    isSelectedForPreview: Boolean,
    onClick: () -> Unit
) {
    val rarityColor = Color(item.definition.rarity.colorArgb)
    val borderColor = when {
        isSelectedForPreview -> AchievementThemeColors.Gold
        item.isEquipped -> AchievementThemeColors.PeacockTeal
        item.isUnlocked -> rarityColor.copy(alpha = 0.45f)
        else -> AchievementThemeColors.LockedStroke
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (item.isUnlocked) AchievementThemeColors.CardSurfaceElevated else AchievementThemeColors.LockedBg,
        border = BorderStroke(if (isSelectedForPreview || item.isEquipped) 1.4.dp else 0.8.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cosmetic_card_${item.definition.id}")
    ) {
        Box(modifier = Modifier.padding(12.dp)) {
            // Top-right status icon (Equipped / Locked)
            when {
                item.isEquipped -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Equipped",
                    tint = AchievementThemeColors.PeacockTeal,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                )
                !item.isUnlocked -> Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Locked",
                    tint = AchievementThemeColors.TextMuted,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CosmeticThumbnailCanvas(
                    cosmetic = item.definition,
                    unlocked = item.isUnlocked,
                    size = 56.dp
                )
                Text(
                    text = item.definition.name,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (item.isUnlocked) AchievementThemeColors.TextPrimary else AchievementThemeColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.definition.rarity.label,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (item.isUnlocked) rarityColor else AchievementThemeColors.TextMuted
                    )
                    Text(
                        text = "•",
                        fontSize = 10.sp,
                        color = AchievementThemeColors.TextMuted
                    )
                    Text(
                        text = when {
                            item.isEquipped -> "Equipped"
                            item.isUnlocked -> "Unlocked"
                            else -> "Tap to Preview"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = when {
                            item.isEquipped -> AchievementThemeColors.PeacockTeal
                            item.isUnlocked -> AchievementThemeColors.Gold
                            else -> AchievementThemeColors.TextMuted
                        }
                    )
                }
            }
        }
    }
}
