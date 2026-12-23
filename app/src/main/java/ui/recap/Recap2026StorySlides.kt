package ui.recap

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import domain.recap.formatRecapHoursCompact

@Composable
fun Recap2026SlideContent(
    slide: Recap2026Slide,
    snapshot: Recap2026Snapshot,
    reduceAnimations: Boolean,
    playlistSaved: Boolean,
    onPlaySong: (RecapSongStat) -> Unit,
    onSavePlaylist: () -> Unit,
    onShareCard: (Recap2026CardType) -> Unit,
    modifier: Modifier = Modifier
) {
    val identity = snapshot.visualIdentity
    val accent = Color(identity.accentColorArgb)
    val textPrimary = Color(identity.textPrimaryArgb)
    val textSecondary = Color(identity.textSecondaryArgb)
    val cardBg = Color(identity.primaryColorArgb).copy(alpha = 0.42f)

    var entered by remember(slide) { mutableStateOf(reduceAnimations) }
    LaunchedEffect(slide) { entered = true }
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "recap_slide_alpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (entered) 0f else 28f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "recap_slide_offset"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha
                translationY = offsetY
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (slide) {
            Recap2026Slide.OPENING -> OpeningSlide(snapshot, accent, textPrimary, textSecondary)
            Recap2026Slide.LISTENING_TIME -> ListeningTimeSlide(snapshot, accent, textPrimary, textSecondary, cardBg)
            Recap2026Slide.TOP_SONGS -> TopSongsSlide(snapshot, accent, textPrimary, textSecondary, cardBg, onPlaySong, onShareCard)
            Recap2026Slide.TOP_ARTIST -> TopArtistSlide(snapshot, accent, textPrimary, textSecondary, cardBg, onPlaySong, onShareCard)
            Recap2026Slide.TOP_ALBUM -> TopAlbumSlide(snapshot, accent, textPrimary, textSecondary, cardBg, onShareCard)
            Recap2026Slide.GENRES_AND_MOODS -> GenresAndMoodsSlide(snapshot, accent, textPrimary, textSecondary, cardBg)
            Recap2026Slide.BIGGEST_REPLAY -> BiggestReplaySlide(snapshot, accent, textPrimary, textSecondary, cardBg, onPlaySong)
            Recap2026Slide.MONTHLY_JOURNEY -> MonthlyJourneySlide(snapshot, accent, textPrimary, textSecondary, cardBg)
            Recap2026Slide.PERSONALITY -> PersonalitySlide(snapshot, accent, textPrimary, textSecondary, cardBg, onShareCard)
            Recap2026Slide.SUMMARY -> SummarySlide(snapshot, accent, textPrimary, textSecondary, cardBg, playlistSaved, onSavePlaylist, onShareCard)
        }
    }
}

@Composable
private fun OpeningSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.testTag("recap_slide_opening")
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = accent.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "MAYUR • 2026 MUSIC RECAP",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    color = accent
                )
            }
        }

        RecapArtworkFrame(
            artworkUrl = snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl,
            size = 186.dp,
            cornerRadius = 36.dp,
            accent = accent,
            fallbackIcon = Icons.Rounded.MusicNote
        )

        Text(
            text = "Your 2026\nsounded like this.",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 38.sp,
            lineHeight = 42.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        Text(
            text = snapshot.personality.tagline,
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            color = accent
        )

        if (snapshot.isHistoryIncomplete) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0x28FFFFFF),
                border = BorderStroke(0.8.dp, textSecondary.copy(alpha = 0.25f))
            ) {
                Text(
                    text = snapshot.historyCoverageNote,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    color = textSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun ListeningTimeSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_listening_time")
    ) {
        SlideKicker("TIME SPENT LISTENING", accent)
        Text(
            text = "${snapshot.totalMinutes}",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 72.sp,
            lineHeight = 76.sp,
            color = textPrimary
        )
        Text(
            text = "minutes • ≈ ${formatRecapHoursCompact(snapshot.totalListeningMs)} hours",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = accent
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatGlassTile("Total Plays", "${snapshot.totalTracksPlayed}", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            StatGlassTile("Unique Songs", "${snapshot.uniqueTracksPlayed}", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatGlassTile("Offline", formatRecapDuration(snapshot.offlineListeningMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            StatGlassTile("Online", formatRecapDuration(snapshot.onlineListeningMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
        }
        snapshot.mostActiveDay?.let { day ->
            StatGlassRow("Most Active Day", "${day.displayLabel} • ${formatRecapDuration(day.listenedMs)}", textPrimary, textSecondary, cardBg, accent)
        }
        snapshot.favouritePeriod?.let { period ->
            StatGlassRow("Favourite Window", "${period.label} (${period.subtitle})", textPrimary, textSecondary, cardBg, accent)
        }
    }
}

@Composable
private fun TopSongsSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onPlaySong: (RecapSongStat) -> Unit,
    onShareCard: (Recap2026CardType) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_top_songs")
    ) {
        SlideKicker("YOUR TOP SONGS", accent)
        Text(
            text = "Tracks that defined 2026",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 26.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )
        Text(
            text = "Tap any song to listen right away",
            fontFamily = PlusJakartaFontFamily,
            fontSize = 12.sp,
            color = textSecondary
        )

        snapshot.topSongs.take(5).forEachIndexed { idx, song ->
            Surface(
                onClick = { onPlaySong(song) },
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(0.8.dp, if (idx == 0) accent.copy(alpha = 0.65f) else textSecondary.copy(alpha = 0.18f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recap_top_song_$idx")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${idx + 1}",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = if (idx == 0) accent else textSecondary,
                        modifier = Modifier.width(22.dp)
                    )
                    RecapArtworkFrame(
                        artworkUrl = song.artworkUrl,
                        size = 48.dp,
                        cornerRadius = 12.dp,
                        accent = accent,
                        fallbackIcon = Icons.Rounded.MusicNote
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${song.artist} • ${song.playCount} ${if (song.playCount == 1) "play" else "plays"}",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play ${song.title}",
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        ShareMiniButton("Share Top 5 Card", accent, textPrimary) { onShareCard(Recap2026CardType.TOP_SONGS) }
    }
}

@Composable
private fun TopArtistSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onPlaySong: (RecapSongStat) -> Unit,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val top = snapshot.mostListenedArtist
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_top_artist")
    ) {
        SlideKicker("YOUR FAVOURITE ARTIST", accent)
        RecapArtworkFrame(
            artworkUrl = top?.artworkUrl,
            size = 156.dp,
            cornerRadius = 78.dp,
            accent = accent,
            fallbackIcon = Icons.Rounded.Person
        )
        Text(
            text = top?.name ?: "Your Artists",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )
        if (top != null) {
            Text(
                text = "${formatRecapDuration(top.listenedMs)} • ${top.playCount} plays • ${top.uniqueTrackCount} songs",
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = accent
            )
            snapshot.topSongs.firstOrNull { it.artist.equals(top.name, ignoreCase = true) }?.let { song ->
                OutlinedButton(
                    onClick = { onPlaySong(song) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = textPrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play ${song.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (snapshot.topArtists.size > 1) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.topArtists.drop(1).take(4).forEachIndexed { idx, artist ->
                    StatGlassRow(
                        label = "#${idx + 2} ${artist.name}",
                        value = formatRecapDuration(artist.listenedMs),
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        cardBg = cardBg,
                        accent = accent
                    )
                }
            }
        }

        if (snapshot.newArtistsDiscoveredCount > 0) {
            Text(
                text = if (snapshot.hasPre2026Baseline) {
                    "${snapshot.newArtistsDiscoveredCount} new artists discovered in 2026"
                } else {
                    "${snapshot.newArtistsDiscoveredCount} artists heard in recorded 2026 history"
                },
                fontFamily = PlusJakartaFontFamily,
                fontSize = 12.sp,
                color = textSecondary
            )
        }
        ShareMiniButton("Share Artist Card", accent, textPrimary) { onShareCard(Recap2026CardType.TOP_ARTIST) }
    }
}

@Composable
private fun TopAlbumSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val album = snapshot.favouriteAlbum
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_top_album")
    ) {
        SlideKicker("YOUR FAVOURITE ALBUM", accent)
        RecapArtworkFrame(
            artworkUrl = album?.artworkUrl,
            size = 196.dp,
            cornerRadius = 28.dp,
            accent = accent,
            fallbackIcon = Icons.Rounded.Album
        )
        Text(
            text = album?.title ?: "Your 2026 Albums",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 30.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )
        if (album != null) {
            Text(album.artist, fontFamily = PlusJakartaFontFamily, fontSize = 15.sp, color = accent)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatGlassTile("Listening Time", formatRecapDuration(album.listenedMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
                StatGlassTile("Plays", "${album.playCount}", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            }
        }
        snapshot.topAlbums.drop(1).take(3).forEachIndexed { idx, other ->
            StatGlassRow("#${idx + 2} ${other.title}", "${other.artist} • ${other.playCount} plays", textPrimary, textSecondary, cardBg, accent)
        }
        ShareMiniButton("Share Album Card", accent, textPrimary) { onShareCard(Recap2026CardType.TOP_ALBUM) }
    }
}

@Composable
private fun GenresAndMoodsSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_genres")
    ) {
        SlideKicker("SOUNDS & MOODS", accent)
        Text(
            text = "Your musical palette",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 28.sp,
            color = textPrimary
        )
        snapshot.favouriteMood?.let { mood ->
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("PRIMARY MOOD", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 1.sp, color = accent)
                    Text(mood.label, fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = textPrimary)
                    Text("Derived from your tagged listening genres", fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = textSecondary)
                }
            }
        }
        snapshot.topGenres.forEach { genre ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.6.dp, textSecondary.copy(alpha = 0.18f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(genre.label, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = textPrimary)
                        Text("${(genre.shareFraction * 100f).toInt()}%", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = accent)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(genre.shareFraction.coerceIn(0.05f, 1f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Brush.horizontalGradient(listOf(accent, textPrimary)))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BiggestReplaySlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onPlaySong: (RecapSongStat) -> Unit
) {
    val replay = snapshot.mostReplayedSong
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_replay")
    ) {
        SlideKicker("BIGGEST REPLAY OF 2026", accent)
        if (replay != null) {
            RecapArtworkFrame(
                artworkUrl = replay.artworkUrl,
                size = 166.dp,
                cornerRadius = 30.dp,
                accent = accent,
                fallbackIcon = Icons.Rounded.Repeat
            )
            Text(
                text = replay.title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                textAlign = TextAlign.Center,
                color = textPrimary
            )
            Text(replay.artist, fontFamily = PlusJakartaFontFamily, fontSize = 14.sp, color = textSecondary)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
            ) {
                Text(
                    text = "Replayed ${replay.playCount} times • ${formatRecapDuration(replay.listenedMs)}",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
            OutlinedButton(
                onClick = { onPlaySong(replay) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = textPrimary),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = accent)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play Again")
            }
        }
        if (snapshot.longestSessionMs > 0L) {
            StatGlassRow(
                label = "Longest Listening Session",
                value = formatRecapDuration(snapshot.longestSessionMs),
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                cardBg = cardBg,
                accent = accent
            )
        }
    }
}

@Composable
private fun MonthlyJourneySlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color
) {
    val maxMs = snapshot.monthlyStats.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_monthly")
    ) {
        SlideKicker("MONTHLY LISTENING JOURNEY", accent)
        Text(
            text = snapshot.trendHeadline,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, textSecondary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                    val count = snapshot.monthlyStats.size.coerceAtLeast(1)
                    val gap = 8.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(6f)
                    val peakMs = snapshot.monthlyStats.maxOfOrNull { it.listenedMs } ?: 0L
                    snapshot.monthlyStats.forEachIndexed { i, stat ->
                        val frac = if (stat.listenedMs > 0L) (stat.listenedMs.toFloat() / maxMs.toFloat()).coerceIn(0.08f, 1f) else 0.03f
                        val barH = size.height * frac
                        val x = i * (barW + gap)
                        val isPeak = peakMs > 0L && stat.listenedMs == peakMs
                        drawRoundRect(
                            color = if (isPeak) accent else if (stat.listenedMs > 0L) textPrimary.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                            topLeft = Offset(x, size.height - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    snapshot.monthlyStats.forEach { stat ->
                        Text(
                            text = stat.shortLabel.take(1),
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = if (stat.listenedMs == maxMs && stat.listenedMs > 0L) accent else textSecondary
                        )
                    }
                }
            }
        }

        snapshot.peakMonth?.let { peak ->
            StatGlassRow(
                label = "Peak Month • ${peak.shortLabel} 2026",
                value = buildString {
                    append(formatRecapDuration(peak.listenedMs))
                    peak.topArtistName?.let { append(" • $it") }
                },
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                cardBg = cardBg,
                accent = accent
            )
        }
    }
}

@Composable
private fun PersonalitySlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val p = snapshot.personality
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_personality")
    ) {
        SlideKicker("YOUR LISTENING IDENTITY", accent)
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = accent.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
        ) {
            Text(
                text = p.badgeLabel.uppercase(),
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.1.sp,
                color = accent,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
            )
        }
        Text(
            text = p.title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 36.sp,
            lineHeight = 40.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )
        Text(
            text = p.tagline,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            textAlign = TextAlign.Center,
            color = accent
        )
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, textSecondary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = p.description,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center,
                color = textSecondary,
                modifier = Modifier.padding(18.dp)
            )
        }
        ShareMiniButton("Share Identity Card", accent, textPrimary) { onShareCard(Recap2026CardType.PERSONALITY) }
    }
}

@Composable
private fun SummarySlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    playlistSaved: Boolean,
    onSavePlaylist: () -> Unit,
    onShareCard: (Recap2026CardType) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_summary")
    ) {
        SlideKicker("YOUR 2026 SUMMARY", accent)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = cardBg,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    RecapArtworkFrame(
                        artworkUrl = snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl,
                        size = 72.dp,
                        cornerRadius = 18.dp,
                        accent = accent,
                        fallbackIcon = Icons.Rounded.AutoAwesome
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${snapshot.totalMinutes} min", fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, color = textPrimary)
                        Text("${snapshot.totalTracksPlayed} plays • ${snapshot.personality.title}", fontFamily = PlusJakartaFontFamily, fontSize = 12.sp, color = accent)
                    }
                }
                snapshot.mostListenedArtist?.let {
                    Text("Top Artist: ${it.name}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textPrimary)
                }
                snapshot.mostPlayedSong?.let {
                    Text("Top Song: ${it.title}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textPrimary)
                }
                snapshot.topGenres.firstOrNull()?.let {
                    Text("Top Genre: ${it.label}", fontFamily = PlusJakartaFontFamily, fontSize = 12.5.sp, color = textSecondary)
                }
                Text(
                    text = snapshot.historyCoverageNote,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = textSecondary
                )
            }
        }

        if (snapshot.topSongs.isNotEmpty()) {
            Button(
                onClick = onSavePlaylist,
                enabled = !playlistSaved,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E1016)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("recap_save_playlist_button")
            ) {
                Icon(Icons.Rounded.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (playlistSaved) "Saved to Library" else "Save My 2026 Top Songs Playlist",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        OutlinedButton(
            onClick = { onShareCard(Recap2026CardType.SUMMARY) },
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = textPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("recap_summary_share_button")
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Share 2026 Recap Cards & Video", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SlideKicker(text: String, accent: Color) {
    Text(
        text = text,
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.5.sp,
        letterSpacing = 1.6.sp,
        color = accent,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun RecapArtworkFrame(
    artworkUrl: String?,
    size: Dp,
    cornerRadius: Dp,
    accent: Color,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f)),
        shadowElevation = 10.dp,
        modifier = Modifier.size(size)
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(fallbackIcon, contentDescription = null, tint = accent, modifier = Modifier.size(size * 0.42f))
            }
        }
    }
}

@Composable
private fun StatGlassTile(
    label: String,
    value: String,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.24f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(label, fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = textSecondary, maxLines = 1)
            Text(value, fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatGlassRow(
    label: String,
    value: String,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(0.6.dp, accent.copy(alpha = 0.22f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontFamily = PlusJakartaFontFamily, fontSize = 12.sp, color = textSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.width(10.dp))
            Text(value, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ShareMiniButton(
    label: String,
    accent: Color,
    textPrimary: Color,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = textPrimary),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Icon(Icons.Rounded.Share, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    }
}
