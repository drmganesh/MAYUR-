package ui.movies

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import domain.movies.CollectionOrderMode
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbDisplayFormatters
import domain.movies.TmdbImageUrls

/**
 * Displays authentic TMDB collection/franchise data strictly from `/3/collection/{id}`.
 * Never fabricates collections or story-chronology orders; only exposes the story-order toggle
 * when verified chronology data is explicitly available.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailsScreen(
    collectionId: Int,
    state: MoviesLoadState<TmdbCollectionDetails>?,
    watchedMovieIds: Set<Int>,
    onLoad: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectMovie: (Int) -> Unit,
    onToggleMovieWatched: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(collectionId) {
        if (state == null || state is MoviesLoadState.Idle) onLoad(false)
    }

    var orderMode by remember(collectionId) { mutableStateOf(CollectionOrderMode.RELEASE_ORDER) }
    val isRefreshing = (state as? MoviesLoadState.Content)?.isRefreshing == true

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { onLoad(true) },
            modifier = Modifier.fillMaxSize()
        ) {
            when (state) {
                null, is MoviesLoadState.Idle, is MoviesLoadState.Loading -> MoviesLoadingView("Loading collection…")
                is MoviesLoadState.Error -> MoviesErrorView(message = state.message, onRetry = { onLoad(true) })
                is MoviesLoadState.Content -> {
                    val collection = state.data
                    val orderedParts = remember(collection, orderMode) {
                        collection.orderedParts(orderMode)
                    }
                    val watchedCount = remember(orderedParts, watchedMovieIds) {
                        orderedParts.count { it.id in watchedMovieIds }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 160.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize().testTag("collection_details_list")
                    ) {
                        item(key = "hero") {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                TmdbAsyncArtwork(
                                    imageUrl = TmdbImageUrls.backdrop(collection.backdropPath ?: collection.posterPath, highRes = true),
                                    contentDescription = collection.name,
                                    fallbackIcon = Icons.Rounded.CollectionsBookmark,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Black.copy(alpha = 0.40f),
                                                    Color.Transparent,
                                                    MaterialTheme.colorScheme.background
                                                )
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "TMDB COLLECTION",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = collection.name,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                        }

                        if (collection.overview.isNotBlank()) {
                            item(key = "overview") {
                                Text(
                                    text = collection.overview,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }

                        // Progress + Order mode
                        item(key = "progress_and_order") {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Collection Progress (Local)",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                text = "$watchedCount / ${orderedParts.size} watched",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (orderedParts.isNotEmpty()) {
                                            LinearProgressIndicator(
                                                progress = { (watchedCount.toFloat() / orderedParts.size.toFloat()).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }

                                if (collection.hasVerifiedStoryChronology) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CollectionOrderMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = orderMode == mode,
                                                onClick = { orderMode = mode },
                                                label = { Text(mode.label) }
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Ordered by TMDB release date. Story-chronology order is not verified by TMDB for this collection.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(orderedParts, key = { "col_part_${it.id}" }) { movie ->
                            val isWatched = movie.id in watchedMovieIds
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clickable { onSelectMovie(movie.id) }
                                    .testTag("collection_movie_${movie.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TmdbAsyncArtwork(
                                        imageUrl = TmdbImageUrls.poster(movie.posterPath),
                                        contentDescription = movie.title,
                                        fallbackIcon = Icons.Outlined.Movie,
                                        modifier = Modifier
                                            .width(64.dp)
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = movie.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!movie.releaseDate.isNullOrBlank()) {
                                            Text(
                                                text = TmdbDisplayFormatters.formatDate(movie.releaseDate),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (movie.overview.isNotBlank()) {
                                            Text(
                                                text = movie.overview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onToggleMovieWatched(movie.id) },
                                        modifier = Modifier.testTag("collection_watched_${movie.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isWatched) Icons.Rounded.CheckCircle else Icons.Outlined.CheckCircle,
                                            contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
                                            tint = if (isWatched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(8.dp)
                .testTag("collection_details_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }
    }
}
