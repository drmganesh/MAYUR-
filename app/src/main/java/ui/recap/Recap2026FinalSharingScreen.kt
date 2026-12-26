package ui.recap

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.recap.Recap2026CardType
import domain.recap.Recap2026Slide
import domain.recap.Recap2026Snapshot
import domain.recap.RecapSongStat
import domain.recap.formatRecapDuration

/**
 * Dedicated post-finale sharing hub for MAYUR 2026 Music Recap.
 * Gives users one clear place to share the complete recap, pick individual cards (A–E),
 * export a personalized MP4 highlight video, save images, play top songs, save/open
 * the "My 2026 Top Songs • MAYUR" playlist, or revisit any chapter.
 */
@Composable
fun Recap2026FinalSharingScreen(
    snapshot: Recap2026Snapshot,
    slides: List<Recap2026Slide>,
    playlistSaved: Boolean,
    reduceAnimations: Boolean,
    onShareCard: (Recap2026CardType) -> Unit,
    onOpenVideoExport: () -> Unit,
    onPlaySong: (RecapSongStat) -> Unit,
    onSavePlaylist: () -> Unit,
    onRevisitFromStart: () -> Unit,
    onJumpToSlide: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val identity = snapshot.visualIdentity
    val accent = Color(identity.accentColorArgb)
    val primary = Color(identity.primaryColorArgb)
    val secondary = Color(identity.secondaryColorArgb)
    val deep = Color(identity.surfaceDeepArgb)
    val textPrimary = Color(identity.textPrimaryArgb)
    val textSecondary = Color(identity.textSecondaryArgb)

    BackHandler(onBack = onBack)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(deep)
            .testTag("recap_final_sharing_screen")
    ) {
        Recap2026BackgroundCanvas(
            identity = identity,
            artworkUrl = snapshot.mostPlayedSong?.artworkUrl ?: snapshot.mostListenedArtist?.artworkUrl,
            slideIndex = slides.lastIndex.coerceAtLeast(0),
            reduceAnimations = reduceAnimations,
            isPaused = true
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("recap_final_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to finale",
                        tint = textPrimary
                    )
                }
                Text(
                    text = "Share Your 2026",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = textPrimary
                )
                IconButton(
                    onClick = onRevisitFromStart,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("recap_final_revisit_button")
                ) {
                    Icon(
                        Icons.Rounded.Replay,
                        contentDescription = "Revisit 2026 Recap",
                        tint = accent
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Hero Complete Recap Poster
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = primary.copy(alpha = 0.65f),
                    border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.9f), deep.copy(alpha = 0.92f), secondary.copy(alpha = 0.65f))))
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "MAYUR • 2026 RECAP",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    letterSpacing = 1.2.sp,
                                    color = accent
                                )
                            }
                            Text(
                                text = snapshot.personality.title,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 26.sp,
                                color = textPrimary
                            )
                            Text(
                                text = "${formatRecapDuration(snapshot.totalListeningMs)} • ${snapshot.totalTracksPlayed} plays • ${snapshot.uniqueArtistsCount} artists",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.5.sp,
                                color = textSecondary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { onShareCard(Recap2026CardType.SUMMARY) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E1016)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("recap_final_share_complete_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Share Complete Recap",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.5.sp
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenVideoExport,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("recap_final_export_video_button")
                                ) {
                                    Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Export Video", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onShareCard(Recap2026CardType.IDENTITY) },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = textPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("recap_final_save_images_button")
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Save Cards", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Individual Statistic Cards (Templates A–E)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "SHARE INDIVIDUAL CARDS",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = textSecondary
                    )
                    val shareableCards = remember {
                        Recap2026CardType.entries.filter { it != Recap2026CardType.SUMMARY }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(
                            items = shareableCards,
                            key = { it.name }
                        ) { cardType ->
                            Surface(
                                onClick = { onShareCard(cardType) },
                                shape = RoundedCornerShape(18.dp),
                                color = primary.copy(alpha = 0.52f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .width(156.dp)
                                    .heightIn(min = 104.dp)
                                    .testTag("recap_final_card_${cardType.fileSlug}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = accent.copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = "TEMPLATE ${cardType.templateCode}",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp,
                                            letterSpacing = 0.8.sp,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = cardType.displayName,
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = cardType.subtitle,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        color = textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Playlist Action
                Surface(
                    onClick = onSavePlaylist,
                    shape = RoundedCornerShape(18.dp),
                    color = primary.copy(alpha = 0.46f),
                    border = BorderStroke(1.dp, if (playlistSaved) Color(0x664ADE80) else accent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("recap_final_playlist_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (playlistSaved) Icons.Rounded.CheckCircle else Icons.Rounded.LibraryAdd,
                            contentDescription = null,
                            tint = if (playlistSaved) Color(0xFF4ADE80) else accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (playlistSaved) "Saved to Library" else "Create 2026 Top Songs Playlist",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = textPrimary
                            )
                            Text(
                                text = "My 2026 Top Songs • MAYUR",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                color = textSecondary
                            )
                        }
                    }
                }

                // Play Your Top Songs
                if (snapshot.topSongs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "PLAY YOUR TOP SONGS",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 1.sp,
                            color = textSecondary
                        )
                        snapshot.topSongs.forEachIndexed { index, song ->
                            Surface(
                                onClick = { onPlaySong(song) },
                                shape = RoundedCornerShape(16.dp),
                                color = primary.copy(alpha = 0.38f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.1f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .testTag("recap_final_song_$index")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                        color = accent,
                                        modifier = Modifier.width(18.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(secondary.copy(alpha = 0.6f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!song.artworkUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = song.artworkUrl,
                                                contentDescription = song.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = textPrimary.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${song.artist} • ${song.playCount} plays",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.sp,
                                            color = textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = accent.copy(alpha = 0.2f),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${song.title}", tint = accent, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Revisit Any Story Chapter
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "REVISIT A CHAPTER",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            count = slides.size,
                            key = { idx -> "chapter_${slides[idx].chapterNumber}_$idx" }
                        ) { idx ->
                            val slide = slides[idx]
                            Surface(
                                onClick = { onJumpToSlide(idx) },
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("recap_jump_chapter_${slide.chapterNumber}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = slide.chapterNumber,
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp,
                                        color = accent
                                    )
                                    Text(
                                        text = slide.title,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                        color = textPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
