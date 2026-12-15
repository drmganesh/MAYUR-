package ui.achievements

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.achievements.AchievementCategory
import domain.achievements.AchievementWithProgress
import domain.achievements.AchievementsDashboardState
import domain.achievements.BadgeWithStatus

/**
 * Full-screen AMOLED Achievements, Profile Badges & Virtual Pet Rewards Dashboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsScreen(
    state: AchievementsDashboardState,
    reduceAnimations: Boolean,
    onToggleFeaturedBadge: (String) -> Unit,
    onEquipCosmetic: (String) -> Unit,
    onOpenPetWardrobe: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedCategory by remember { mutableStateOf<AchievementCategory?>(null) }
    var inspectedAchievement by remember { mutableStateOf<AchievementWithProgress?>(null) }
    var inspectedBadge by remember { mutableStateOf<BadgeWithStatus?>(null) }

    val filteredAchievements = remember(state.achievements, selectedCategory) {
        if (selectedCategory == null) state.achievements
        else state.achievements.filter { it.definition.category == selectedCategory }
    }

    val animatedRingProgress by animateFloatAsState(
        targetValue = (state.completionPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (reduceAnimations) 0 else 650),
        label = "achievement_completion_ring"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF07111F),
                        AchievementThemeColors.AmoledBg,
                        AchievementThemeColors.AmoledBg
                    )
                )
            )
            .testTag("achievements_screen"),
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
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("achievements_back_button")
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
                        text = "Achievements",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        color = AchievementThemeColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.rank.title} • Level ${state.rank.level}",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = AchievementThemeColors.Gold
                    )
                }
                Surface(
                    onClick = onOpenPetWardrobe,
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF12232B),
                    border = BorderStroke(1.dp, AchievementThemeColors.PeacockTeal.copy(alpha = 0.55f)),
                    modifier = Modifier.testTag("achievements_open_wardrobe_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checkroom,
                            contentDescription = "Customize Mayur",
                            tint = AchievementThemeColors.PeacockTeal,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Wardrobe",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = AchievementThemeColors.TextPrimary
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("achievements_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Hero Stats & Rank Progress Card
                item(key = "hero_stats_card") {
                    HeroAchievementsCard(
                        state = state,
                        ringProgress = animatedRingProgress,
                        onOpenRecentlyUnlocked = { state.recentlyUnlocked?.let { inspectedAchievement = it } },
                        onOpenNextAchievement = { state.nextAchievement?.let { inspectedAchievement = it } }
                    )
                }

                // 2. Profile Badges Gallery (Explicit User-Selected Showcase, Max 3)
                item(key = "profile_badges_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Profile Badges",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = AchievementThemeColors.TextPrimary
                                )
                                Text(
                                    text = "Tap an unlocked badge to feature it on your Profile",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.5.sp,
                                    color = AchievementThemeColors.TextSecondary
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AchievementThemeColors.CardSurfaceElevated,
                                border = BorderStroke(0.75.dp, AchievementThemeColors.Gold.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "${state.featuredBadges.size}/${AchievementsDashboardState.MAX_FEATURED_BADGES} Featured",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = AchievementThemeColors.Gold,
                                    modifier = Modifier
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                        .testTag("featured_badges_counter")
                                )
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_badges_gallery")
                        ) {
                            items(state.badges, key = { it.definition.id }) { badgeStatus ->
                                BadgeGalleryItem(
                                    badgeStatus = badgeStatus,
                                    onClick = { inspectedBadge = badgeStatus }
                                )
                            }
                        }
                    }
                }

                // 3. Customize Mayur Wardrobe Banner
                item(key = "pet_wardrobe_banner") {
                    Surface(
                        onClick = onOpenPetWardrobe,
                        shape = RoundedCornerShape(22.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, AchievementThemeColors.PeacockTeal.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("achievements_wardrobe_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xFF0A2431), Color(0xFF151E30), Color(0xFF231B0E))
                                    )
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(AchievementThemeColors.PeacockTeal.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pets,
                                    contentDescription = null,
                                    tint = AchievementThemeColors.PeacockTeal,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Customize Mayur 3D Wardrobe",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = AchievementThemeColors.TextPrimary
                                )
                                Text(
                                    text = "${state.unlockedCosmeticsCount} of ${state.totalCosmeticsCount} outfits, headphones & sunglasses unlocked",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.5.sp,
                                    color = AchievementThemeColors.TextSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Mayur Wardrobe",
                                tint = AchievementThemeColors.Gold,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // 4. Seven Achievement Category Filter Chips
                item(key = "category_filter_row") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Achievement Categories",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = AchievementThemeColors.TextPrimary
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "cat_all") {
                                CategoryFilterChip(
                                    label = "All (${state.unlockedCount}/${state.totalCount})",
                                    icon = Icons.Rounded.EmojiEvents,
                                    selected = selectedCategory == null,
                                    onClick = { selectedCategory = null },
                                    tag = "achievement_cat_all"
                                )
                            }
                            items(AchievementCategory.entries, key = { it.id }) { cat ->
                                val catItems = state.achievements.filter { it.definition.category == cat }
                                val catUnlocked = catItems.count { it.isUnlocked }
                                CategoryFilterChip(
                                    label = "${cat.shortLabel} ($catUnlocked/${catItems.size})",
                                    icon = categoryIcon(cat),
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    tag = "achievement_cat_${cat.id}"
                                )
                            }
                        }
                    }
                }

                // 5. Achievement Cards List
                items(filteredAchievements, key = { it.definition.id }) { item ->
                    AchievementProgressCard(
                        item = item,
                        onClick = { inspectedAchievement = item }
                    )
                }
            }
        }
    }

    // Achievement Detail Modal Bottom Sheet
    inspectedAchievement?.let { detail ->
        val latest = state.achievements.find { it.definition.id == detail.definition.id } ?: detail
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedAchievement = null },
            sheetState = sheetState,
            containerColor = AchievementThemeColors.CardSurface,
            contentColor = AchievementThemeColors.TextPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            modifier = Modifier.testTag("achievement_detail_sheet")
        ) {
            AchievementDetailSheetContent(
                item = latest,
                onEquipCosmetic = { cosmeticId ->
                    onEquipCosmetic(cosmeticId)
                    inspectedAchievement = null
                },
                onOpenWardrobe = {
                    inspectedAchievement = null
                    onOpenPetWardrobe()
                },
                onClose = { inspectedAchievement = null }
            )
        }
    }

    // Badge Detail & Feature Selector Dialog
    inspectedBadge?.let { badge ->
        val latestBadge = state.badges.find { it.definition.id == badge.definition.id } ?: badge
        val canFeatureMore = state.featuredBadges.size < AchievementsDashboardState.MAX_FEATURED_BADGES
        AlertDialog(
            onDismissRequest = { inspectedBadge = null },
            containerColor = AchievementThemeColors.CardSurfaceElevated,
            titleContentColor = AchievementThemeColors.TextPrimary,
            textContentColor = AchievementThemeColors.TextSecondary,
            shape = RoundedCornerShape(24.dp),
            title = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProfileBadgeEmblem(
                        badge = latestBadge.definition,
                        unlocked = latestBadge.isUnlocked,
                        size = 76.dp
                    )
                    Text(
                        text = latestBadge.definition.name,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        color = AchievementThemeColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = latestBadge.definition.subtitle,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = AchievementThemeColors.PeacockTeal,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (latestBadge.isUnlocked) {
                            "Unlocked via \"${latestBadge.achievementTitle}\" on ${formatUnlockDate(latestBadge.unlockedAtMs)}."
                        } else {
                            "Locked • Complete \"${latestBadge.achievementTitle}\": ${latestBadge.achievementDescription}"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.5.sp,
                        color = AchievementThemeColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (latestBadge.isUnlocked && !latestBadge.isFeatured && !canFeatureMore) {
                        Text(
                            text = "You already have 3 featured badges. Remove one to feature this badge.",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = AchievementThemeColors.Gold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            },
            confirmButton = {
                if (latestBadge.isUnlocked) {
                    Button(
                        onClick = {
                            onToggleFeaturedBadge(latestBadge.definition.id)
                            inspectedBadge = null
                        },
                        enabled = latestBadge.isFeatured || canFeatureMore,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (latestBadge.isFeatured) Color(0xFF283145) else AchievementThemeColors.Gold,
                            contentColor = if (latestBadge.isFeatured) AchievementThemeColors.TextPrimary else Color(0xFF10131C)
                        ),
                        modifier = Modifier.testTag("badge_toggle_feature_button")
                    ) {
                        Text(
                            text = if (latestBadge.isFeatured) "Remove from Profile" else "Feature on Profile",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedBadge = null }) {
                    Text(
                        text = "Close",
                        fontFamily = PlusJakartaFontFamily,
                        color = AchievementThemeColors.TextSecondary
                    )
                }
            }
        )
    }
}

@Composable
private fun HeroAchievementsCard(
    state: AchievementsDashboardState,
    ringProgress: Float,
    onOpenRecentlyUnlocked: () -> Unit,
    onOpenNextAchievement: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = AchievementThemeColors.CardSurface,
        border = BorderStroke(1.dp, AchievementThemeColors.Gold.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("achievements_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF0E182B), Color(0xFF090E17), Color(0xFF17130B))
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Animated Completion Progress Ring
                Box(
                    modifier = Modifier.size(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(
                            color = Color(0xFF1E293D),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    AchievementThemeColors.PeacockTeal,
                                    AchievementThemeColors.Gold,
                                    AchievementThemeColors.GoldDeep,
                                    AchievementThemeColors.PeacockTeal
                                )
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * ringProgress,
                            useCenter = false,
                            style = stroke
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${state.completionPercent}%",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = AchievementThemeColors.Gold
                        )
                        Text(
                            text = "${state.unlockedCount}/${state.totalCount}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = AchievementThemeColors.TextSecondary
                        )
                    }
                }

                // Rank & XP Column
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AchievementThemeColors.Gold.copy(alpha = 0.14f),
                        border = BorderStroke(0.75.dp, AchievementThemeColors.Gold.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "LVL ${state.rank.level} • ${state.rank.title.uppercase()}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.5.sp,
                            letterSpacing = 0.8.sp,
                            color = AchievementThemeColors.Gold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "${state.unlockedCount} of ${state.totalCount} Achievements",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = AchievementThemeColors.TextPrimary
                    )
                    LinearProgressIndicator(
                        progress = { state.rank.progressToNextLevel },
                        color = AchievementThemeColors.PeacockTeal,
                        trackColor = Color(0xFF1D2638),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = "${state.rank.currentXp} / ${state.rank.nextLevelXp} XP",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = AchievementThemeColors.TextSecondary
                    )
                }
            }

            // Quick Activity Stats Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroStatMiniPill(
                    icon = Icons.Rounded.LocalFireDepartment,
                    tint = Color(0xFFFF8A65),
                    label = "${state.currentStreakDays}d Streak",
                    modifier = Modifier.weight(1f)
                )
                HeroStatMiniPill(
                    icon = Icons.Rounded.Schedule,
                    tint = AchievementThemeColors.PeacockTeal,
                    label = formatMinutesShort(state.totalListeningMinutes),
                    modifier = Modifier.weight(1f)
                )
                HeroStatMiniPill(
                    icon = Icons.Rounded.Pets,
                    tint = AchievementThemeColors.Gold,
                    label = "${state.petInteractionsCount} Pet Taps",
                    modifier = Modifier.weight(1f)
                )
            }

            // Recently Unlocked Chip (if any)
            state.recentlyUnlocked?.let { recent ->
                Surface(
                    onClick = onOpenRecentlyUnlocked,
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF141D2C),
                    border = BorderStroke(0.75.dp, AchievementThemeColors.Gold.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = AchievementThemeColors.Gold,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "RECENTLY UNLOCKED",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.9.sp,
                                color = AchievementThemeColors.Gold
                            )
                            Text(
                                text = recent.definition.title,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = AchievementThemeColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = formatUnlockDate(recent.unlockedAtMs),
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = AchievementThemeColors.TextSecondary
                        )
                    }
                }
            }

            // Progress Toward Next Achievement
            state.nextAchievement?.let { next ->
                Surface(
                    onClick = onOpenNextAchievement,
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF111827),
                    border = BorderStroke(0.75.dp, AchievementThemeColors.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "NEXT UP • ${next.definition.title}",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = AchievementThemeColors.PeacockTeal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${next.clampedCurrentValue}/${next.definition.targetValue}",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = AchievementThemeColors.TextPrimary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { next.progressFraction },
                            color = AchievementThemeColors.Gold,
                            trackColor = Color(0xFF1F2A3E),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = next.definition.requirementText,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = AchievementThemeColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatMiniPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF121A29),
        border = BorderStroke(0.6.dp, AchievementThemeColors.CardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = AchievementThemeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BadgeGalleryItem(
    badgeStatus: BadgeWithStatus,
    onClick: () -> Unit
) {
    val borderColor = when {
        badgeStatus.isFeatured -> AchievementThemeColors.Gold
        badgeStatus.isUnlocked -> Color(badgeStatus.definition.glowColorArgb).copy(alpha = 0.55f)
        else -> AchievementThemeColors.LockedStroke
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (badgeStatus.isUnlocked) AchievementThemeColors.CardSurfaceElevated else AchievementThemeColors.LockedBg,
        border = BorderStroke(if (badgeStatus.isFeatured) 1.4.dp else 0.8.dp, borderColor),
        modifier = Modifier
            .width(104.dp)
            .testTag("badge_card_${badgeStatus.definition.id}")
    ) {
        Box(modifier = Modifier.padding(10.dp)) {
            if (badgeStatus.isUnlocked) {
                Icon(
                    imageVector = if (badgeStatus.isFeatured) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (badgeStatus.isFeatured) "Featured on Profile" else "Unlocked badge",
                    tint = if (badgeStatus.isFeatured) AchievementThemeColors.Gold else AchievementThemeColors.TextMuted,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(15.dp)
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProfileBadgeEmblem(
                    badge = badgeStatus.definition,
                    unlocked = badgeStatus.isUnlocked,
                    size = 54.dp
                )
                Text(
                    text = badgeStatus.definition.name,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = if (badgeStatus.isUnlocked) AchievementThemeColors.TextPrimary else AchievementThemeColors.TextMuted,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun CategoryFilterChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) AchievementThemeColors.Gold else AchievementThemeColors.CardSurface,
        border = BorderStroke(
            width = if (selected) 1.2.dp else 0.8.dp,
            color = if (selected) AchievementThemeColors.Gold else AchievementThemeColors.CardBorder
        ),
        modifier = Modifier
            .height(44.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color(0xFF0E121A) else AchievementThemeColors.PeacockTeal,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = if (selected) Color(0xFF0E121A) else AchievementThemeColors.TextPrimary
            )
        }
    }
}

@Composable
private fun AchievementProgressCard(
    item: AchievementWithProgress,
    onClick: () -> Unit
) {
    val diffColor = Color(item.definition.difficulty.accentColorArgb)
    val borderColor = if (item.isUnlocked) diffColor.copy(alpha = 0.55f) else AchievementThemeColors.CardBorder
    val containerColor = if (item.isUnlocked) AchievementThemeColors.CardSurfaceElevated else AchievementThemeColors.CardSurface

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(if (item.isUnlocked) 1.1.dp else 0.75.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("achievement_card_${item.definition.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Unique Icon Orb
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(
                        if (item.isUnlocked) diffColor.copy(alpha = 0.18f) else AchievementThemeColors.LockedBg
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = achievementIconForKey(item.definition.iconKey),
                    contentDescription = null,
                    tint = if (item.isUnlocked) diffColor else AchievementThemeColors.TextMuted,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.definition.title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (item.isUnlocked) AchievementThemeColors.TextPrimary else Color(0xFFC8D3E5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (item.isUnlocked) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Unlocked",
                            tint = AchievementThemeColors.PeacockTeal,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text(
                            text = "${item.clampedCurrentValue}/${item.definition.targetValue}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = AchievementThemeColors.Gold
                        )
                    }
                }

                Text(
                    text = item.definition.requirementText,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    color = AchievementThemeColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    color = if (item.isUnlocked) AchievementThemeColors.PeacockTeal else diffColor,
                    trackColor = Color(0xFF1B2335),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )

                // Reward Tags Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "+${item.definition.xpPoints} XP",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        color = diffColor
                    )
                    item.rewardBadge?.let { b ->
                        Text(
                            text = "• Badge: ${b.name}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            color = AchievementThemeColors.Gold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    item.rewardCosmetics.firstOrNull()?.let { c ->
                        Text(
                            text = "• Pet: ${c.name}",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            color = AchievementThemeColors.PeacockTeal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementDetailSheetContent(
    item: AchievementWithProgress,
    onEquipCosmetic: (String) -> Unit,
    onOpenWardrobe: () -> Unit,
    onClose: () -> Unit
) {
    val diffColor = Color(item.definition.difficulty.accentColorArgb)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 10.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(diffColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = achievementIconForKey(item.definition.iconKey),
                    contentDescription = null,
                    tint = diffColor,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${item.definition.category.displayName} • ${item.definition.difficulty.label}",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = diffColor
                )
                Text(
                    text = item.definition.title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    color = AchievementThemeColors.TextPrimary
                )
            }
        }

        Text(
            text = item.definition.description,
            fontFamily = PlusJakartaFontFamily,
            fontSize = 13.5.sp,
            color = AchievementThemeColors.TextSecondary
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AchievementThemeColors.CardSurfaceElevated,
            border = BorderStroke(0.75.dp, AchievementThemeColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item.definition.requirementText,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = AchievementThemeColors.TextPrimary
                    )
                    Text(
                        text = "${item.clampedCurrentValue} / ${item.definition.targetValue}",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = AchievementThemeColors.Gold
                    )
                }
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    color = if (item.isUnlocked) AchievementThemeColors.PeacockTeal else AchievementThemeColors.Gold,
                    trackColor = Color(0xFF1F2A3E),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Text(
                    text = if (item.isUnlocked) {
                        "Unlocked on ${formatUnlockDate(item.unlockedAtMs)} • +${item.definition.xpPoints} XP"
                    } else {
                        "In Progress • Reward: +${item.definition.xpPoints} XP"
                    },
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = AchievementThemeColors.TextSecondary
                )
            }
        }

        // Reward Preview Section
        if (item.rewardBadge != null || item.rewardCosmetics.isNotEmpty()) {
            Text(
                text = "REWARDS",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                color = AchievementThemeColors.TextMuted
            )

            item.rewardBadge?.let { badge ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AchievementThemeColors.CardSurfaceElevated,
                    border = BorderStroke(0.75.dp, AchievementThemeColors.Gold.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileBadgeEmblem(badge = badge, unlocked = item.isUnlocked, size = 46.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Profile Badge: ${badge.name}",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = AchievementThemeColors.TextPrimary
                            )
                            Text(
                                text = badge.subtitle,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = AchievementThemeColors.TextSecondary
                            )
                        }
                    }
                }
            }

            item.rewardCosmetics.forEach { cosmetic ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AchievementThemeColors.CardSurfaceElevated,
                    border = BorderStroke(0.75.dp, AchievementThemeColors.PeacockTeal.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CosmeticThumbnailCanvas(cosmetic = cosmetic, unlocked = item.isUnlocked, size = 46.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cosmetic.name,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = AchievementThemeColors.TextPrimary
                            )
                            Text(
                                text = "Mayur ${cosmetic.slot.displayName} • ${cosmetic.rarity.label}",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = AchievementThemeColors.PeacockTeal
                            )
                        }
                        if (item.isUnlocked) {
                            Button(
                                onClick = { onEquipCosmetic(cosmetic.id) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AchievementThemeColors.Gold,
                                    contentColor = Color(0xFF0E121A)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Equip",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Locked reward",
                                tint = AchievementThemeColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AchievementThemeColors.CardBorder),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Close", fontFamily = PlusJakartaFontFamily, color = AchievementThemeColors.TextPrimary)
            }
            if (item.rewardCosmetics.isNotEmpty()) {
                Button(
                    onClick = onOpenWardrobe,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AchievementThemeColors.PeacockTeal,
                        contentColor = Color(0xFF041418)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = "Open Wardrobe",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun formatMinutesShort(totalMinutes: Long): String {
    if (totalMinutes < 60L) return "${totalMinutes}m Listened"
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (mins == 0L) "${hours}h Listened" else "${hours}h ${mins}m"
}
