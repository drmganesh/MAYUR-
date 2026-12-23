package ui.recap

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun Recap2026SlideContent(
    slide: Recap2026Slide,
    snapshot: Recap2026Snapshot,
    reduceAnimations: Boolean,
    playlistSaved: Boolean,
    onPlaySong: (RecapSongStat) -> Unit,
    onSavePlaylist: () -> Unit,
    onShareCard: (Recap2026CardType) -> Unit,
    onOpenFinalSharing: () -> Unit,
    modifier: Modifier = Modifier
) {
    val identity = snapshot.visualIdentity
    val accent = Color(identity.accentColorArgb)
    val secondary = Color(identity.secondaryColorArgb)
    val textPrimary = Color(identity.textPrimaryArgb)
    val textSecondary = Color(identity.textSecondaryArgb)
    val cardBg = Color(identity.primaryColorArgb).copy(alpha = 0.44f)

    var entered by remember(slide) { mutableStateOf(reduceAnimations) }
    LaunchedEffect(slide) { entered = true }

    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = if (reduceAnimations) tween(0) else tween(320),
        label = "recap_slide_alpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (entered) 0f else 26f,
        animationSpec = if (reduceAnimations) tween(0) else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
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
            Recap2026Slide.YEAR_IN_MUSIC -> YearInMusicSlide(snapshot, reduceAnimations, accent, textPrimary, textSecondary, cardBg)
            Recap2026Slide.MUSICAL_IDENTITY -> MusicalIdentitySlide(snapshot, accent, textPrimary, textSecondary, cardBg, onShareCard)
            Recap2026Slide.TOP_SONGS -> TopSongsSlide(snapshot, accent, textPrimary, textSecondary, cardBg, onPlaySong, onShareCard)
            Recap2026Slide.NUMBER_ONE_SONG -> NumberOneSongSlide(snapshot, reduceAnimations, accent, textPrimary, textSecondary, cardBg, onPlaySong, onShareCard)
            Recap2026Slide.FAVOURITE_ARTIST -> FavouriteArtistSlide(snapshot, accent, textPrimary, textSecondary, cardBg, onPlaySong, onShareCard)
            Recap2026Slide.MUSIC_UNIVERSE -> MusicUniverseSlide(snapshot, accent, secondary, textPrimary, textSecondary, cardBg)
            Recap2026Slide.LISTENING_TIMELINE -> ListeningTimelineSlide(snapshot, reduceAnimations, accent, textPrimary, textSecondary, cardBg)
            Recap2026Slide.LISTENING_PERSONALITY -> ListeningPersonalitySlide(snapshot, accent, secondary, textPrimary, textSecondary, cardBg, onShareCard)
            Recap2026Slide.MUSICAL_MOMENTS -> MusicalMomentsSlide(snapshot, accent, textPrimary, textSecondary, cardBg, onPlaySong)
            Recap2026Slide.FINALE -> FinaleSlide(snapshot, accent, textPrimary, textSecondary, cardBg, playlistSaved, onSavePlaylist, onOpenFinalSharing)
        }
    }
}

/** Story 01: Your Year in Music — oversized animated counter + orbital metaphor */
@Composable
private fun YearInMusicSlide(
    snapshot: Recap2026Snapshot,
    reduceAnimations: Boolean,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color
) {
    val animatedMinutes by animateIntAsState(
        targetValue = snapshot.totalMinutes.toInt().coerceAtLeast(0),
        animationSpec = if (reduceAnimations) tween(0) else tween(durationMillis = 850),
        label = "recap_minutes_counter"
    )
    val animatedPlays by animateIntAsState(
        targetValue = snapshot.totalTracksPlayed.coerceAtLeast(0),
        animationSpec = if (reduceAnimations) tween(0) else tween(durationMillis = 750),
        label = "recap_plays_counter"
    )

    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_year_in_music"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start
    ) {
        ChapterEyebrow("STORY 01 • YOUR YEAR IN MUSIC", accent)
        Text(
            text = "Every minute\nleft a trace.",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            lineHeight = 36.sp,
            color = textPrimary
        )

        // Asymmetric hero stat band with vinyl arc visual metaphor
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val c = Offset(size.width * 0.88f, size.height * 0.50f)
                for (i in 1..4) {
                    drawCircle(
                        color = accent.copy(alpha = (0.20f - i * 0.035f).coerceAtLeast(0.05f)),
                        radius = size.minDimension * (0.28f + i * 0.22f),
                        center = c,
                        style = Stroke(width = 2.2f)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$animatedMinutes",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 78.sp,
                    lineHeight = 80.sp,
                    color = textPrimary
                )
                Text(
                    text = "minutes of real playback • ≈ ${formatRecapHoursCompact(snapshot.totalListeningMs)} hrs",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = accent
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorialStatBlock("Total Plays", "$animatedPlays", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            EditorialStatBlock("Unique Songs", "${snapshot.uniqueTracksPlayed}", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorialStatBlock("Offline Time", formatRecapDuration(snapshot.offlineListeningMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            EditorialStatBlock("Online Time", formatRecapDuration(snapshot.onlineListeningMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
        }
        if (snapshot.isHistoryIncomplete) {
            Text(
                text = snapshot.historyCoverageNote,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = textSecondary
            )
        }
    }
}

/** Story 02: Your Musical Identity — data-backed archetype */
@Composable
private fun MusicalIdentitySlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val p = snapshot.personality
    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_musical_identity"),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ChapterEyebrow("STORY 02 • YOUR MUSICAL IDENTITY", accent)

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(134.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(color = accent.copy(alpha = 0.16f), radius = size.minDimension * 0.48f, center = c)
                drawCircle(color = accent.copy(alpha = 0.55f), radius = size.minDimension * 0.48f, center = c, style = Stroke(width = 2.6f))
                drawCircle(color = textPrimary.copy(alpha = 0.25f), radius = size.minDimension * 0.34f, center = c, style = Stroke(width = 1.6f))
            }
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(54.dp))
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = accent.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
        ) {
            Text(
                text = p.badgeLabel.uppercase(),
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                color = accent,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
            )
        }

        Text(
            text = p.title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 38.sp,
            lineHeight = 42.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        Text(
            text = p.tagline,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            textAlign = TextAlign.Center,
            color = accent
        )

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, textSecondary.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = p.description,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                color = textSecondary,
                modifier = Modifier.padding(18.dp)
            )
        }

        ShareMiniButton("Share Identity Card", accent, textPrimary) { onShareCard(Recap2026CardType.IDENTITY) }
    }
}

/** Story 03: Your Top Songs — layered hero artwork + interactive top 5 list */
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
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_top_songs"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ChapterEyebrow("STORY 03 • YOUR TOP SONGS", accent)
        Text(
            text = "Five songs that\nshaped your year",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 28.sp,
            lineHeight = 32.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        // Interactive overlapping artwork hero for the top 3
        val heroSongs = snapshot.topSongs.take(3)
        if (heroSongs.size >= 2) {
            Box(
                modifier = Modifier.height(104.dp).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                heroSongs.getOrNull(2)?.let { s ->
                    RecapArtworkFrame(
                        artworkUrl = s.artworkUrl, size = 76.dp, cornerRadius = 16.dp, accent = accent,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        modifier = Modifier.offset(x = 68.dp).clickable { onPlaySong(s) }
                    )
                }
                heroSongs.getOrNull(1)?.let { s ->
                    RecapArtworkFrame(
                        artworkUrl = s.artworkUrl, size = 84.dp, cornerRadius = 18.dp, accent = accent,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        modifier = Modifier.offset(x = (-62).dp).clickable { onPlaySong(s) }
                    )
                }
                heroSongs.getOrNull(0)?.let { s ->
                    RecapArtworkFrame(
                        artworkUrl = s.artworkUrl, size = 100.dp, cornerRadius = 22.dp, accent = accent,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        modifier = Modifier.clickable { onPlaySong(s) }
                    )
                }
            }
        }

        snapshot.topSongs.take(5).forEachIndexed { idx, song ->
            Surface(
                onClick = { onPlaySong(song) },
                shape = RoundedCornerShape(18.dp),
                color = if (idx == 0) accent.copy(alpha = 0.16f) else cardBg,
                border = BorderStroke(0.9.dp, if (idx == 0) accent.copy(alpha = 0.72f) else textSecondary.copy(alpha = 0.18f)),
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
                        fontSize = 22.sp,
                        color = if (idx == 0) accent else textSecondary,
                        modifier = Modifier.width(24.dp)
                    )
                    RecapArtworkFrame(
                        artworkUrl = song.artworkUrl, size = 48.dp, cornerRadius = 12.dp, accent = accent,
                        fallbackIcon = Icons.Rounded.MusicNote
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(song.title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${song.artist} • ${song.playCount} ${if (song.playCount == 1) "play" else "plays"} • ${formatRecapDuration(song.listenedMs)}",
                            fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${song.title}", tint = accent, modifier = Modifier.size(22.dp))
                }
            }
        }

        ShareMiniButton("Share Top 5 Card", accent, textPrimary) { onShareCard(Recap2026CardType.TOP_SONGS) }
    }
}

/** Story 04: Your Number One Song — dramatic #1 spotlight with Play button */
@Composable
private fun NumberOneSongSlide(
    snapshot: Recap2026Snapshot,
    reduceAnimations: Boolean,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onPlaySong: (RecapSongStat) -> Unit,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val top = snapshot.mostPlayedSong ?: return
    val animatedPlays by animateIntAsState(
        targetValue = top.playCount,
        animationSpec = if (reduceAnimations) tween(0) else tween(700),
        label = "top_song_play_counter"
    )

    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_number_one_song"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ChapterEyebrow("STORY 04 • YOUR NUMBER ONE SONG", accent)

        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "#1",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 132.sp,
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.offset(y = (-68).dp)
            )
            RecapArtworkFrame(
                artworkUrl = top.artworkUrl,
                size = 204.dp,
                cornerRadius = 32.dp,
                accent = accent,
                fallbackIcon = Icons.Rounded.MusicNote,
                modifier = Modifier.clickable { onPlaySong(top) }
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = top.title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                textAlign = TextAlign.Center,
                color = textPrimary
            )
            Text(top.artist, fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = accent)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorialStatBlock("Verified Plays", "$animatedPlays", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            EditorialStatBlock("Time Played", formatRecapDuration(top.listenedMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
        }

        Button(
            onClick = { onPlaySong(top) },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E1016)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("recap_play_number_one_button")
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Play #1 Song", fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }

        ShareMiniButton("Share #1 Song Card", accent, textPrimary) { onShareCard(Recap2026CardType.TOP_SONG) }
    }
}

/** Story 05: Your Favourite Artist — portrait spotlight + top tracks by artist */
@Composable
private fun FavouriteArtistSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onPlaySong: (RecapSongStat) -> Unit,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val artist = snapshot.mostListenedArtist ?: return
    val artistTracks = remember(snapshot, artist) {
        snapshot.topSongs.filter { it.artist.equals(artist.name, ignoreCase = true) }.take(3)
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_favourite_artist"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        ChapterEyebrow("STORY 05 • YOUR FAVOURITE ARTIST", accent)

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(182.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = accent.copy(alpha = 0.35f),
                    radius = size.minDimension * 0.49f,
                    style = Stroke(width = 2.6f)
                )
            }
            RecapArtworkFrame(
                artworkUrl = artist.artworkUrl,
                size = 156.dp,
                cornerRadius = 78.dp,
                accent = accent,
                fallbackIcon = Icons.Rounded.Person,
                modifier = Modifier.clickable { artistTracks.firstOrNull()?.let(onPlaySong) }
            )
        }

        Text(
            text = artist.name,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 34.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorialStatBlock("Listening Time", formatRecapDuration(artist.listenedMs), textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
            EditorialStatBlock("Plays", "${artist.playCount} • ${artist.uniqueTrackCount} songs", textPrimary, textSecondary, cardBg, accent, Modifier.weight(1f))
        }

        artistTracks.forEach { track ->
            Surface(
                onClick = { onPlaySong(track) },
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.7.dp, accent.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(track.title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${track.title}", tint = accent, modifier = Modifier.size(20.dp))
                }
            }
        }

        ShareMiniButton("Share Artist Card", accent, textPrimary) { onShareCard(Recap2026CardType.TOP_ARTIST) }
    }
}

/** Story 06: Your Music Universe — custom orbital constellation visualization (NOT a pie chart) */
@Composable
private fun MusicUniverseSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    secondary: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color
) {
    val nodes = remember(snapshot) {
        if (snapshot.topGenres.isNotEmpty()) {
            snapshot.topGenres.take(5).map { it.label to it.shareFraction.coerceIn(0.18f, 1f) }
        } else {
            val total = snapshot.topArtists.sumOf { it.listenedMs }.coerceAtLeast(1L).toFloat()
            snapshot.topArtists.take(5).map { it.name to (it.listenedMs.toFloat() / total).coerceIn(0.18f, 1f) }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_music_universe"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ChapterEyebrow("STORY 06 • YOUR MUSIC UNIVERSE", accent)
        Text(
            text = if (snapshot.topGenres.isNotEmpty()) "The sounds orbiting\nyour 2026" else "The artists orbiting\nyour 2026",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 28.sp,
            lineHeight = 32.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        // Custom orbital constellation Canvas
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, accent.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth().height(230.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val maxOrbit = size.minDimension * 0.42f
                    // Orbit paths
                    listOf(0.45f, 0.72f, 1.0f).forEach { frac ->
                        drawCircle(
                            color = textSecondary.copy(alpha = 0.18f),
                            radius = maxOrbit * frac,
                            center = c,
                            style = Stroke(width = 1.5f)
                        )
                    }
                    // Nodes placed proportionally around the center
                    nodes.forEachIndexed { idx, (_, share) ->
                        val angle = idx * (2.0 * PI / nodes.size.coerceAtLeast(1)) - PI / 2.5
                        val orbitR = if (idx == 0) 0f else maxOrbit * (0.50f + (idx % 3) * 0.24f)
                        val pos = Offset(
                            c.x + (cos(angle) * orbitR).toFloat(),
                            c.y + (sin(angle) * orbitR).toFloat()
                        )
                        val nodeR = (22f + share * 34f).coerceIn(22f, 54f)
                        drawCircle(
                            color = if (idx == 0) accent.copy(alpha = 0.85f) else secondary.copy(alpha = 0.72f),
                            radius = nodeR,
                            center = pos
                        )
                        drawCircle(
                            color = textPrimary.copy(alpha = 0.35f),
                            radius = nodeR,
                            center = pos,
                            style = Stroke(width = 2f)
                        )
                    }
                }
                // Center primary label
                nodes.firstOrNull()?.let { (label, _) ->
                    Text(
                        text = label,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        color = Color(0xFF0E1016),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        snapshot.favouriteMood?.let { mood ->
            EditorialRow("Primary Mood", mood.label, textPrimary, textSecondary, cardBg, accent)
        }
        if (snapshot.topGenres.isNotEmpty()) {
            snapshot.topGenres.take(4).forEach { g ->
                EditorialRow(g.label, "${(g.shareFraction * 100f).toInt()}% • ${g.playCount} plays", textPrimary, textSecondary, cardBg, accent)
            }
        } else {
            Text(
                text = "Add genre tags to your tracks to unlock genre breakdowns next year.",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = textSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Story 07: Your Listening Timeline — real recorded months only */
@Composable
private fun ListeningTimelineSlide(
    snapshot: Recap2026Snapshot,
    reduceAnimations: Boolean,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color
) {
    val maxMs = snapshot.monthlyStats.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
    var grown by remember(snapshot.signature) { mutableStateOf(reduceAnimations) }
    LaunchedEffect(snapshot.signature) { grown = true }
    val growthFactor by animateFloatAsState(
        targetValue = if (grown) 1f else 0f,
        animationSpec = if (reduceAnimations) tween(0) else tween(durationMillis = 700),
        label = "timeline_growth"
    )

    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_listening_timeline"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ChapterEyebrow("STORY 07 • YOUR LISTENING TIMELINE", accent)
        Text(
            text = snapshot.trendHeadline,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, textSecondary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Canvas(modifier = Modifier.fillMaxWidth().height(178.dp)) {
                    val count = snapshot.monthlyStats.size.coerceAtLeast(1)
                    val gap = 8.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(6f)
                    val peakMs = snapshot.monthlyStats.maxOfOrNull { it.listenedMs } ?: 0L
                    snapshot.monthlyStats.forEachIndexed { i, stat ->
                        val hasData = stat.listenedMs > 0L
                        val targetFrac = if (hasData) (stat.listenedMs.toFloat() / maxMs.toFloat()).coerceIn(0.10f, 1f) else 0.02f
                        val barH = size.height * targetFrac * (if (hasData) growthFactor else 1f)
                        val x = i * (barW + gap)
                        val isPeak = peakMs > 0L && stat.listenedMs == peakMs
                        drawRoundRect(
                            color = when {
                                isPeak -> accent
                                hasData -> textPrimary.copy(alpha = 0.68f)
                                else -> Color.White.copy(alpha = 0.10f)
                            },
                            topLeft = Offset(x, size.height - barH),
                            size = Size(barW, barH.coerceAtLeast(3f)),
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
                            color = if (stat.listenedMs == maxMs && stat.listenedMs > 0L) accent else textSecondary.copy(alpha = if (stat.listenedMs > 0L) 1f else 0.45f)
                        )
                    }
                }
            }
        }

        val activeMonths = snapshot.monthlyStats.count { it.listenedMs > 0L }
        snapshot.peakMonth?.let { peak ->
            EditorialRow(
                label = "Peak Month • ${peak.shortLabel} 2026",
                value = buildString {
                    append(formatRecapDuration(peak.listenedMs))
                    peak.topArtistName?.let { append(" • $it") }
                },
                textPrimary = textPrimary, textSecondary = textSecondary, cardBg = cardBg, accent = accent
            )
        }
        Text(
            text = "Only months with recorded playback are highlighted ($activeMonths of 12 months recorded).",
            fontFamily = PlusJakartaFontFamily,
            fontSize = 11.sp,
            color = textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

/** Story 08: Your Listening Personality — custom palette identity card */
@Composable
private fun ListeningPersonalitySlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    secondary: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onShareCard: (Recap2026CardType) -> Unit
) {
    val p = snapshot.personality
    val v = snapshot.visualIdentity
    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_listening_personality"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ChapterEyebrow("STORY 08 • YOUR LISTENING PERSONALITY", accent)

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cardBg,
            border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(Color(v.primaryColorArgb).copy(alpha = 0.85f), secondary.copy(alpha = 0.55f))))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(v.surfaceDeepArgb, v.primaryColorArgb, v.secondaryColorArgb, v.accentColorArgb).forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                        )
                    }
                }
                Text(
                    text = p.title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    color = textPrimary
                )
                Text(p.tagline, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = accent)
                Text(p.description, fontFamily = PlusJakartaFontFamily, fontSize = 13.5.sp, lineHeight = 20.sp, color = textSecondary)
            }
        }

        snapshot.favouritePeriod?.let { period ->
            EditorialRow("Favourite Listening Window", "${period.label} • ${period.subtitle}", textPrimary, textSecondary, cardBg, accent)
        }
        ShareMiniButton("Share Numbers Card", accent, textPrimary) { onShareCard(Recap2026CardType.IN_NUMBERS) }
    }
}

/** Story 09: Your Musical Moments — verified records only */
@Composable
private fun MusicalMomentsSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onPlaySong: (RecapSongStat) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_musical_moments"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ChapterEyebrow("STORY 09 • YOUR MUSICAL MOMENTS", accent)
        Text(
            text = "Milestones from\nyour 2026",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 30.sp,
            lineHeight = 34.sp,
            textAlign = TextAlign.Center,
            color = textPrimary
        )

        snapshot.mostActiveDay?.let { day ->
            MomentRecordTile(
                icon = Icons.Rounded.CalendarMonth,
                label = "Most Active Day",
                value = day.displayLabel,
                detail = "${formatRecapDuration(day.listenedMs)} • ${day.playCount} plays",
                accent = accent, textPrimary = textPrimary, textSecondary = textSecondary, cardBg = cardBg
            )
        }
        if (snapshot.longestSessionMs > 0L) {
            MomentRecordTile(
                icon = Icons.Rounded.Timer,
                label = "Longest Continuous Session",
                value = formatRecapDuration(snapshot.longestSessionMs),
                detail = "Uninterrupted playback window",
                accent = accent, textPrimary = textPrimary, textSecondary = textSecondary, cardBg = cardBg
            )
        }
        snapshot.mostReplayedSong?.let { replay ->
            MomentRecordTile(
                icon = Icons.Rounded.Repeat,
                label = "Biggest Replay",
                value = replay.title,
                detail = "${replay.artist} • replayed ${replay.playCount} times",
                accent = accent, textPrimary = textPrimary, textSecondary = textSecondary, cardBg = cardBg,
                onClick = { onPlaySong(replay) }
            )
        }
        snapshot.mostListenedArtist?.let { artist ->
            MomentRecordTile(
                icon = Icons.Rounded.Person,
                label = "Most Revisited Artist",
                value = artist.name,
                detail = "${artist.playCount} plays across ${artist.uniqueTrackCount} songs",
                accent = accent, textPrimary = textPrimary, textSecondary = textSecondary, cardBg = cardBg
            )
        }
        if (snapshot.newArtistsDiscoveredCount > 0) {
            MomentRecordTile(
                icon = Icons.Rounded.Explore,
                label = if (snapshot.hasPre2026Baseline) "New Artists Discovered" else "Artists in 2026 History",
                value = "${snapshot.newArtistsDiscoveredCount} artists",
                detail = if (snapshot.hasPre2026Baseline) "First heard in 2026 on this device" else "Unique artists recorded this year",
                accent = accent, textPrimary = textPrimary, textSecondary = textSecondary, cardBg = cardBg
            )
        }
    }
}

/** Story 10: Your 2026 Finale — spectacular poster + closing note + Final Sharing launch */
@Composable
private fun FinaleSlide(
    snapshot: Recap2026Snapshot,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    playlistSaved: Boolean,
    onSavePlaylist: () -> Unit,
    onOpenFinalSharing: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("recap_slide_finale"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ChapterEyebrow("STORY 10 • YOUR 2026 FINALE", accent)

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cardBg,
            border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    RecapArtworkFrame(
                        artworkUrl = snapshot.mostPlayedSong?.artworkUrl ?: snapshot.favouriteAlbum?.artworkUrl,
                        size = 80.dp,
                        cornerRadius = 20.dp,
                        accent = accent,
                        fallbackIcon = Icons.Rounded.AutoAwesome
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${snapshot.totalMinutes} min", fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, color = textPrimary)
                        Text("${snapshot.totalTracksPlayed} plays • ${snapshot.personality.title}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = accent)
                    }
                }
                snapshot.mostListenedArtist?.let {
                    Text("Top Artist: ${it.name}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textPrimary)
                }
                snapshot.mostPlayedSong?.let {
                    Text("Top Song: ${it.title}", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textPrimary)
                }
                Text(
                    text = "Thank you for making MAYUR part of your 2026 soundtrack. Every memory here stays privately on your device.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = textSecondary
                )
            }
        }

        if (snapshot.topSongs.isNotEmpty()) {
            OutlinedButton(
                onClick = onSavePlaylist,
                enabled = !playlistSaved,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = textPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("recap_save_playlist_button")
            ) {
                Icon(Icons.Rounded.LibraryAdd, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (playlistSaved) "Saved to Library" else "Save My 2026 Top Songs Playlist",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Button(
            onClick = onOpenFinalSharing,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E1016)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("recap_summary_share_button")
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Explore Sharing & Video Export", fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
        }
    }
}

@Composable
private fun ChapterEyebrow(text: String, accent: Color) {
    Text(
        text = text,
        fontFamily = PlusJakartaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 1.6.sp,
        color = accent,
        textAlign = TextAlign.Center
    )
}

@Composable
internal fun RecapArtworkFrame(
    artworkUrl: String?,
    size: Dp,
    cornerRadius: Dp,
    accent: Color,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f)),
        shadowElevation = 10.dp,
        modifier = modifier.size(size)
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
private fun EditorialStatBlock(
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
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = textSecondary, maxLines = 1)
            Text(value, fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 17.5.sp, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EditorialRow(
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
        border = BorderStroke(0.7.dp, accent.copy(alpha = 0.22f)),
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
private fun MomentRecordTile(
    icon: ImageVector,
    label: String,
    value: String,
    detail: String,
    accent: Color,
    textPrimary: Color,
    textSecondary: Color,
    cardBg: Color,
    onClick: (() -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(label, fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = textSecondary)
                Text(value, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, accent.copy(alpha = 0.34f)),
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(0.7.dp, accent.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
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
