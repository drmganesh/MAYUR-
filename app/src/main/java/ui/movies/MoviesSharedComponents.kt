package ui.movies

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import domain.movies.RecentlyViewedItem
import domain.movies.TmdbCastMember
import domain.movies.TmdbCollectionSummary
import domain.movies.TmdbCrewMember
import domain.movies.TmdbDisplayFormatters
import domain.movies.TmdbImageUrls
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbPersonSummary
import domain.movies.TmdbWatchProvidersSummary

@Composable
fun TmdbAsyncArtwork(
    imageUrl: String?,
    contentDescription: String,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    decodeWidthPx: Int = 480,
    decodeHeightPx: Int = 720,
    crossfadeMs: Int = 200
) {
    val context = LocalContext.current
    val placeholderBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val iconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val placeholderPainter = remember(placeholderBg) { ColorPainter(placeholderBg) }

    if (imageUrl.isNullOrBlank()) {
        Box(
            modifier = modifier.background(placeholderBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(32.dp)
            )
        }
    } else {
        val request = remember(context, imageUrl, decodeWidthPx, decodeHeightPx, crossfadeMs) {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .size(decodeWidthPx.coerceAtLeast(64), decodeHeightPx.coerceAtLeast(64))
                .precision(Precision.INEXACT)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("tmdb_${imageUrl}_${decodeWidthPx}x${decodeHeightPx}")
                .diskCacheKey("tmdb_disk_$imageUrl")
                .allowRgb565(true)
                .crossfade(crossfadeMs)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            placeholder = placeholderPainter,
            error = placeholderPainter,
            fallback = placeholderPainter,
            modifier = modifier
        )
    }
}

@Composable
fun MoviesSectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            TextButton(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
fun RatingPill(
    voteAverage: Double,
    modifier: Modifier = Modifier
) {
    val label = TmdbDisplayFormatters.formatRating(voteAverage)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = Color(0xFFFFC947),
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }
    }
}

@Composable
fun TmdbPosterCard(
    item: TmdbMediaSummary,
    onClick: () -> Unit,
    isWatched: Boolean = false,
    showOriginalTitle: Boolean = false,
    modifier: Modifier = Modifier
) {
    val fallbackIcon = if (item.mediaType == TmdbMediaType.TV) Icons.Outlined.Tv else Icons.Outlined.Movie
    Column(
        modifier = modifier
            .width(126.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("tmdb_poster_${item.uniqueKey}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
        ) {
            TmdbAsyncArtwork(
                imageUrl = TmdbImageUrls.poster(item.posterPath),
                contentDescription = item.title,
                fallbackIcon = fallbackIcon,
                decodeWidthPx = 360,
                decodeHeightPx = 540,
                modifier = Modifier.fillMaxSize()
            )
            if (item.voteAverage > 0.0) {
                RatingPill(
                    voteAverage = item.voteAverage,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }
            if (isWatched) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Watched",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(2.dp)
                            .size(16.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val metaText = buildString {
            if (showOriginalTitle && item.originalTitle.isNotBlank() && !item.originalTitle.equals(item.title, ignoreCase = true)) {
                append(item.originalTitle)
            } else {
                if (item.displayYear.isNotBlank()) append(item.displayYear)
                val lang = item.originalLanguage.uppercase()
                if (lang.isNotBlank() && showOriginalTitle) {
                    if (isNotEmpty()) append(" • ")
                    append(lang)
                }
            }
        }
        if (metaText.isNotBlank()) {
            Text(
                text = metaText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TmdbPersonCard(
    person: TmdbPersonSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(104.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("tmdb_person_${person.id}")
    ) {
        TmdbAsyncArtwork(
            imageUrl = TmdbImageUrls.profile(person.profilePath),
            contentDescription = person.name,
            fallbackIcon = Icons.Outlined.Person,
            decodeWidthPx = 220,
            decodeHeightPx = 220,
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = person.name,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (person.knownForDepartment.isNotBlank()) {
            Text(
                text = person.knownForDepartment,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TmdbCollectionCard(
    collection: TmdbCollectionSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .width(240.dp)
            .clickable(onClick = onClick)
            .testTag("tmdb_collection_${collection.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            TmdbAsyncArtwork(
                imageUrl = TmdbImageUrls.backdrop(collection.backdropPath ?: collection.posterPath, highRes = false),
                contentDescription = collection.name,
                fallbackIcon = Icons.Rounded.CollectionsBookmark,
                decodeWidthPx = 640,
                decodeHeightPx = 360,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Text(
                    text = "COLLECTION",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFD67A)
                )
                Text(
                    text = collection.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TmdbRecentlyViewedCard(
    item: RecentlyViewedItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (item.mediaType) {
        TmdbMediaType.MOVIE -> Icons.Outlined.Movie
        TmdbMediaType.TV -> Icons.Outlined.Tv
        TmdbMediaType.PERSON -> Icons.Outlined.Person
    }
    Column(
        modifier = modifier
            .width(108.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("recently_viewed_${item.uniqueKey}")
    ) {
        TmdbAsyncArtwork(
            imageUrl = if (item.mediaType == TmdbMediaType.PERSON) {
                TmdbImageUrls.profile(item.imagePath)
            } else {
                TmdbImageUrls.poster(item.imagePath)
            },
            contentDescription = item.title,
            fallbackIcon = icon,
            decodeWidthPx = 280,
            decodeHeightPx = 420,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.mediaType.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
fun CastAndCrewStrip(
    cast: List<TmdbCastMember>,
    crew: List<TmdbCrewMember>,
    onSelectPerson: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (cast.isNotEmpty()) {
            MoviesSectionHeader(title = "Cast", subtitle = "${cast.size} credited")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(cast.take(24), key = { "cast_${it.id}" }, contentType = { "tmdb_cast" }) { member ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(96.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectPerson(member.id) }
                            .padding(vertical = 4.dp)
                            .testTag("detail_cast_${member.id}")
                    ) {
                        TmdbAsyncArtwork(
                            imageUrl = TmdbImageUrls.profile(member.profilePath),
                            contentDescription = member.name,
                            fallbackIcon = Icons.Outlined.Person,
                            decodeWidthPx = 192,
                            decodeHeightPx = 192,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = member.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (member.character.isNotBlank()) {
                            Text(
                                text = member.character,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        if (crew.isNotEmpty()) {
            MoviesSectionHeader(title = "Crew", subtitle = "${crew.size} notable roles")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(crew.take(20), key = { "crew_${it.id}_${it.job}" }, contentType = { "tmdb_crew" }) { member ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .clickable { onSelectPerson(member.id) }
                            .testTag("detail_crew_${member.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TmdbAsyncArtwork(
                                imageUrl = TmdbImageUrls.profile(member.profilePath),
                                contentDescription = member.name,
                                fallbackIcon = Icons.Outlined.Person,
                                decodeWidthPx = 128,
                                decodeHeightPx = 128,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                            )
                            Column {
                                Text(
                                    text = member.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                                Text(
                                    text = member.job.ifBlank { member.department },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
fun WatchProvidersSection(
    summary: TmdbWatchProvidersSummary?,
    modifier: Modifier = Modifier
) {
    if (summary == null || summary.providers.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MoviesSectionHeader(
            title = "Where to Watch (${summary.region})",
            subtitle = "Availability data provided by TMDB / JustWatch"
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(summary.providers, key = { "${it.providerId}_${it.category.name}" }, contentType = { "tmdb_provider" }) { provider ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TmdbAsyncArtwork(
                            imageUrl = TmdbImageUrls.logo(provider.logoPath),
                            contentDescription = provider.providerName,
                            fallbackIcon = Icons.Outlined.Tv,
                            decodeWidthPx = 96,
                            decodeHeightPx = 96,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Column {
                            Text(
                                text = provider.providerName,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                            Text(
                                text = provider.category.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MoviesLoadingView(label: String = "Loading from TMDB…", modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator()
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MoviesErrorView(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Unable to load TMDB content",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onRetry,
                modifier = Modifier.testTag("movies_retry_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Retry")
            }
        }
    }
}
