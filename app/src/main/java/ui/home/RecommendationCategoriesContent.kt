package ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.artwork.ArtworkDisplayRole
import data.online.OnlineTrackMapper
import domain.online.CategorizedRecommendationSection
import domain.online.MusicDnaSummary
import domain.online.OnlineTrack
import domain.online.RecommendationCategory
import domain.online.RecommendedSongItem
import ui.home.animations.AlbumArtworkAnimator
import ui.home.animations.HomeAnimationLevel
import ui.theme.EditorialColors

/**
 * Renders the privacy-safe "Your Music DNA" summary card plus additional
 * categorized recommendation shelves generated locally by MAYUR's hybrid engine
 * (Current Mood, More Like Your Favourites, Your Favourite Artists, Rediscover,
 * Your Next Discovery, Beyond Your Taste, Hidden Gems, New Releases).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecommendationCategoriesContent(
    sections: List<CategorizedRecommendationSection>,
    musicDna: MusicDnaSummary?,
    currentSongId: Long?,
    isPlaying: Boolean,
    colors: EditorialColors,
    animationLevel: HomeAnimationLevel,
    screenVisible: Boolean,
    onPlayTrack: (OnlineTrack, List<OnlineTrack>) -> Unit,
    onMoreOptions: (OnlineTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    val secondarySections = remember(sections) {
        sections.filter { it.category != RecommendationCategory.MADE_FOR_YOU && it.items.isNotEmpty() }
    }
    if (secondarySections.isEmpty() && musicDna == null) return

    Column(
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("recommendation_categories_content")
    ) {
        if (musicDna != null &&
            (musicDna.topArtists.isNotEmpty() || musicDna.topGenres.isNotEmpty() ||
                musicDna.topLanguages.isNotEmpty() || musicDna.topMoods.isNotEmpty())
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceTinted,
                border = BorderStroke(0.75.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("music_dna_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(colors.accentStrong, colors.accentPill))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = colors.onAccentStrong,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Your Music DNA",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Kept privately on this device • Never uploaded",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }
                    }

                    val dnaChips = remember(musicDna) {
                        buildList {
                            musicDna.topLanguages.take(3).forEach { add(it) }
                            musicDna.topMoods.take(3).forEach { add(it) }
                            musicDna.topGenres.take(3).forEach { add(it) }
                            musicDna.topArtists.take(3).forEach { add(it) }
                        }.distinct().take(8)
                    }
                    if (dnaChips.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            dnaChips.forEach { label ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surface,
                                    border = BorderStroke(0.6.dp, colors.cardBorder)
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        secondarySections.forEach { section ->
            val tracksInSection = remember(section.items) { section.items.map { it.track } }
            val listState = rememberLazyListState()
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rec_category_${section.category.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = iconForCategory(section.category),
                        contentDescription = null,
                        tint = colors.accentStrong,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = section.title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = section.subtitle,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        items = section.items,
                        key = { _, item -> "cat_${section.category.id}_${item.track.stableId}_${item.track.contentUrl}" },
                        contentType = { _, _ -> "rec_category_card" }
                    ) { _, recItem ->
                        CompactRecommendationCard(
                            item = recItem,
                            isCurrent = currentSongId == recItem.track.stableId,
                            isPlaying = isPlaying,
                            colors = colors,
                            animationLevel = animationLevel,
                            screenVisible = screenVisible,
                            onClick = { onPlayTrack(recItem.track, tracksInSection) },
                            onMore = { onMoreOptions(recItem.track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactRecommendationCard(
    item: RecommendedSongItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    colors: EditorialColors,
    animationLevel: HomeAnimationLevel,
    screenVisible: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit
) {
    val track = item.track
    val mappedSong = remember(track) { OnlineTrackMapper.toUnifiedSong(track) }
    val cardShape = remember { RoundedCornerShape(18.dp) }
    val artShape = remember { RoundedCornerShape(14.dp) }

    Surface(
        onClick = onClick,
        shape = cardShape,
        color = colors.surface.copy(alpha = 0.88f),
        border = BorderStroke(if (isCurrent) 1.5.dp else 0.75.dp, if (isCurrent) colors.accentStrong else colors.cardBorder),
        modifier = Modifier
            .width(142.dp)
            .testTag("rec_cat_card_${item.category.id}_${track.stableId}")
    ) {
        Column(modifier = Modifier.padding(5.dp)) {
            Box(modifier = Modifier.size(132.dp)) {
                AlbumArtworkAnimator(
                    song = mappedSong,
                    contentDescription = "${track.title} artwork",
                    level = animationLevel,
                    screenVisible = screenVisible,
                    shape = artShape,
                    fallbackTint = colors.surfaceTinted,
                    iconTint = colors.accentStrong,
                    fallbackLabel = track.title,
                    artworkRole = ArtworkDisplayRole.CARD,
                    enableSongCrossfade = false,
                    modifier = Modifier.size(132.dp),
                    overlayContent = {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.62f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                        ) {
                            Text(
                                text = item.reasonLabel,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 9.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (isCurrent) colors.accentStrong else colors.accentPill),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isCurrent && isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                                contentDescription = "Play ${track.title}",
                                tint = if (isCurrent) colors.onAccentStrong else colors.onAccentPill,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = track.title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = if (isCurrent) colors.accentStrong else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Text(
                text = track.artist.ifBlank { track.providerName },
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

private fun iconForCategory(category: RecommendationCategory): ImageVector = when (category) {
    RecommendationCategory.MADE_FOR_YOU -> Icons.Rounded.AutoAwesome
    RecommendationCategory.YOUR_MUSIC_DNA -> Icons.Rounded.Psychology
    RecommendationCategory.MORE_LIKE_FAVOURITES -> Icons.Rounded.Favorite
    RecommendationCategory.FAVOURITE_ARTISTS -> Icons.Rounded.Verified
    RecommendationCategory.REDISCOVER -> Icons.Rounded.History
    RecommendationCategory.NEXT_DISCOVERY -> Icons.Rounded.Explore
    RecommendationCategory.BEYOND_YOUR_TASTE -> Icons.Rounded.Explore
    RecommendationCategory.CURRENT_MOOD -> Icons.Rounded.GraphicEq
    RecommendationCategory.HIDDEN_GEMS -> Icons.Rounded.AutoAwesome
    RecommendationCategory.NEW_RELEASES -> Icons.Rounded.NewReleases
}
