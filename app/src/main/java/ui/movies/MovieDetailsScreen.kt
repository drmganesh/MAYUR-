package ui.movies

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import domain.movies.TmdbDisplayFormatters
import domain.movies.TmdbImageUrls

/**
 * Movie Details screen with animated collapsing header, full TMDB metadata,
 * clickable cast & crew, separate Similar vs Recommendations, franchise card,
 * and related titles from the same director/lead actor.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MovieDetailsScreen(
    movieId: Int,
    state: MoviesLoadState<MovieDetailsBundle>?,
    isWatched: Boolean,
    watchedMovieIds: Set<Int>,
    onLoad: (Boolean) -> Unit,
    onBack: () -> Unit,
    onToggleWatched: () -> Unit,
    onSelectMovie: (Int) -> Unit,
    onSelectPerson: (Int) -> Unit,
    onSelectCollection: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(movieId) {
        if (state == null || state is MoviesLoadState.Idle) onLoad(false)
    }

    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 280 }
    }
    val isRefreshing = (state as? MoviesLoadState.Content)?.isRefreshing == true

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { onLoad(true) },
            modifier = Modifier.fillMaxSize()
        ) {
            when (state) {
                null, is MoviesLoadState.Idle, is MoviesLoadState.Loading -> MoviesLoadingView("Loading movie details…")
                is MoviesLoadState.Error -> MoviesErrorView(message = state.message, onRetry = { onLoad(true) })
                is MoviesLoadState.Content -> {
                    val bundle = state.data
                    val movie = bundle.details
                    val combinedCrew = remember(movie) {
                        (movie.directors + movie.writers + movie.producers + movie.cinematographers + movie.otherNotableCrew)
                            .distinctBy { it.id to it.job }
                    }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 160.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize().testTag("movie_details_list")
                    ) {
                        // Backdrop + poster hero header
                        item(key = "hero") {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                TmdbAsyncArtwork(
                                    imageUrl = TmdbImageUrls.backdrop(movie.backdropPath ?: movie.posterPath, highRes = true),
                                    contentDescription = movie.title,
                                    fallbackIcon = Icons.Outlined.Movie,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 10f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 10f)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Black.copy(alpha = 0.45f),
                                                    Color.Transparent,
                                                    MaterialTheme.colorScheme.background
                                                )
                                            )
                                        )
                                )
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    TmdbAsyncArtwork(
                                        imageUrl = TmdbImageUrls.poster(movie.posterPath, large = true),
                                        contentDescription = "${movie.title} poster",
                                        fallbackIcon = Icons.Outlined.Movie,
                                        modifier = Modifier
                                            .width(110.dp)
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f).padding(bottom = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = movie.title,
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.animateContentSize()
                                        )
                                        if (movie.originalTitle.isNotBlank() && !movie.originalTitle.equals(movie.title, ignoreCase = true)) {
                                            Text(
                                                text = movie.originalTitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (movie.voteAverage > 0.0) {
                                                Icon(
                                                    Icons.Rounded.Star,
                                                    contentDescription = null,
                                                    tint = Color(0xFFFFC947),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "${TmdbDisplayFormatters.formatRating(movie.voteAverage)} (${movie.voteCount})",
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                            }
                                            val rt = TmdbDisplayFormatters.formatRuntime(movie.runtimeMinutes)
                                            if (rt.isNotBlank()) {
                                                Text(
                                                    text = "• $rt",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Watched toggle + genres
                        item(key = "actions_and_genres") {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onToggleWatched,
                                    modifier = Modifier.testTag("movie_watched_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (isWatched) Icons.Rounded.CheckCircle else Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (isWatched) "Watched (Saved Locally)" else "Mark as Watched")
                                }
                                if (movie.genres.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        movie.genres.forEach { genre ->
                                            AssistChip(onClick = {}, label = { Text(genre.name) })
                                        }
                                    }
                                }
                            }
                        }

                        // Tagline + Overview
                        if (movie.tagline.isNotBlank() || movie.overview.isNotBlank()) {
                            item(key = "overview") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (movie.tagline.isNotBlank()) {
                                        Text(
                                            text = "“${movie.tagline}”",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (movie.overview.isNotBlank()) {
                                        Text(
                                            text = movie.overview,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // Metadata grid
                        item(key = "metadata") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MetadataRow("Status", movie.status)
                                    MetadataRow("Release Date", TmdbDisplayFormatters.formatDate(movie.releaseDate))
                                    MetadataRow("Theatrical (IN)", TmdbDisplayFormatters.formatDate(movie.theatricalReleaseDateIso))
                                    MetadataRow("Digital (TMDB type 4)", TmdbDisplayFormatters.formatDate(movie.digitalReleaseDateIso))
                                    MetadataRow("Original Language", TmdbDisplayFormatters.languageDisplayName(movie.originalLanguage))
                                    MetadataRow("Countries", movie.productionCountries.joinToString(", ") { TmdbDisplayFormatters.countryDisplayName(it) })
                                    MetadataRow("Production", movie.productionCompanies.joinToString(", ") { it.name })
                                    MetadataRow("Budget", TmdbDisplayFormatters.formatCurrencyUsd(movie.budgetUsd))
                                    MetadataRow("Revenue", TmdbDisplayFormatters.formatCurrencyUsd(movie.revenueUsd))
                                }
                            }
                        }

                        // Watch providers
                        if (movie.watchProviders != null) {
                            item(key = "watch_providers") {
                                WatchProvidersSection(summary = movie.watchProviders)
                            }
                        }

                        // Collection Card
                        movie.belongsToCollection?.let { col ->
                            item(key = "collection") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(title = "Part of Collection")
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .clickable { onSelectCollection(col.id) }
                                            .testTag("movie_open_collection_${col.id}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            modifier = Modifier.padding(12.dp)
                                        ) {
                                            TmdbAsyncArtwork(
                                                imageUrl = TmdbImageUrls.poster(col.posterPath ?: col.backdropPath),
                                                contentDescription = col.name,
                                                fallbackIcon = Icons.Rounded.CollectionsBookmark,
                                                modifier = Modifier
                                                    .width(64.dp)
                                                    .aspectRatio(2f / 3f)
                                                    .clip(RoundedCornerShape(10.dp))
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = col.name,
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                                )
                                                Text(
                                                    text = "Tap to explore all movies in this TMDB collection",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Cast & Crew
                        if (movie.cast.isNotEmpty() || combinedCrew.isNotEmpty()) {
                            item(key = "cast_crew") {
                                CastAndCrewStrip(
                                    cast = movie.cast,
                                    crew = combinedCrew,
                                    onSelectPerson = onSelectPerson
                                )
                            }
                        }

                        // Related Movies: TMDB Recommendations (kept strictly separate from Similar!)
                        if (movie.recommendedMovies.isNotEmpty()) {
                            item(key = "recommendations") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(
                                        title = "Recommended Movies",
                                        subtitle = "Curated by TMDB recommendations"
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(movie.recommendedMovies, key = { "rec_${it.id}" }) { item ->
                                            TmdbPosterCard(
                                                item = item,
                                                isWatched = item.id in watchedMovieIds,
                                                onClick = { onSelectMovie(item.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Related Movies: Similar Movies (kept strictly separate!)
                        if (movie.similarMovies.isNotEmpty()) {
                            item(key = "similar") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(
                                        title = "Similar Movies",
                                        subtitle = "Matched by TMDB genres and keywords"
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(movie.similarMovies, key = { "sim_${it.id}" }) { item ->
                                            TmdbPosterCard(
                                                item = item,
                                                isWatched = item.id in watchedMovieIds,
                                                onClick = { onSelectMovie(item.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Other movies featuring the same director or lead cast member
                        if (bundle.relatedByDirectorOrCast.isNotEmpty()) {
                            item(key = "related_person") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(title = bundle.relatedPersonLabel.ifBlank { "Related Titles" })
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(bundle.relatedByDirectorOrCast, key = { "rp_${it.id}" }) { item ->
                                            TmdbPosterCard(
                                                item = item,
                                                isWatched = item.id in watchedMovieIds,
                                                onClick = { onSelectMovie(item.id) }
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

        // Animated collapsing top bar
        val collapsedTitle = (state as? MoviesLoadState.Content)?.data?.details?.title.orEmpty()
        Surface(
            color = if (showCollapsedTitle) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("movie_details_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = if (showCollapsedTitle) MaterialTheme.colorScheme.onSurface else Color.White
                    )
                }
                if (showCollapsedTitle && collapsedTitle.isNotBlank()) {
                    Text(
                        text = collapsedTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun MetadataRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
}
