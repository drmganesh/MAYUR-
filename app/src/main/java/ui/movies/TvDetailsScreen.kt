package ui.movies

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import domain.movies.TmdbEpisode
import domain.movies.TmdbImageUrls
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbSeasonSummary
import domain.movies.TmdbTvDetails
import domain.movies.WatchedEpisodeKeys

/**
 * TV Series Details screen featuring:
 * - Full series metadata, cast & crew, watch providers
 * - Expandable/collapsible season-wise episode tracker
 * - Local-only watched/unwatched episode toggles, mark-season-watched, and progress bar
 * - Separate Similar vs Recommendations carousels
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TvDetailsScreen(
    tvId: Int,
    state: MoviesLoadState<TmdbTvDetails>?,
    seasonStates: Map<String, MoviesLoadState<TmdbSeasonDetails>>,
    watchedEpisodeKeys: Set<String>,
    onLoad: (Boolean) -> Unit,
    onLoadSeason: (Int) -> Unit,
    onToggleEpisodeWatched: (Int, Int) -> Unit,
    onSetSeasonWatched: (Int, List<Int>, Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectTv: (Int) -> Unit,
    onSelectPerson: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(tvId) {
        if (state == null || state is MoviesLoadState.Idle) onLoad(false)
    }

    val expandedSeasons = remember(tvId) { mutableStateMapOf<Int, Boolean>() }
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
                null, is MoviesLoadState.Idle, is MoviesLoadState.Loading -> MoviesLoadingView("Loading TV series details…")
                is MoviesLoadState.Error -> MoviesErrorView(message = state.message, onRetry = { onLoad(true) })
                is MoviesLoadState.Content -> {
                    val tv = state.data
                    val totalWatchedInSeries = remember(watchedEpisodeKeys, tvId) {
                        WatchedEpisodeKeys.countWatchedInSeries(watchedEpisodeKeys, tvId)
                    }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 160.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize().testTag("tv_details_list")
                    ) {
                        item(key = "hero") {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                TmdbAsyncArtwork(
                                    imageUrl = TmdbImageUrls.backdrop(tv.backdropPath ?: tv.posterPath, highRes = true),
                                    contentDescription = tv.title,
                                    fallbackIcon = Icons.Outlined.Tv,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)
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
                                        imageUrl = TmdbImageUrls.poster(tv.posterPath, large = true),
                                        contentDescription = "${tv.title} poster",
                                        fallbackIcon = Icons.Outlined.Tv,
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
                                            text = tv.title,
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        if (tv.originalTitle.isNotBlank() && !tv.originalTitle.equals(tv.title, ignoreCase = true)) {
                                            Text(
                                                text = tv.originalTitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (tv.voteAverage > 0.0) {
                                                Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFC947), modifier = Modifier.size(16.dp))
                                                Text(
                                                    text = "${TmdbDisplayFormatters.formatRating(tv.voteAverage)} (${tv.voteCount})",
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                            }
                                            Text(
                                                text = "• ${tv.numberOfSeasons}S • ${tv.numberOfEpisodes}E",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Series Watch Progress (Local only)
                        if (tv.numberOfEpisodes > 0) {
                            item(key = "progress") {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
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
                                                text = "Episode Tracker (Local)",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                text = "$totalWatchedInSeries / ${tv.numberOfEpisodes} watched",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = {
                                                (totalWatchedInSeries.toFloat() / tv.numberOfEpisodes.toFloat()).coerceIn(0f, 1f)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        // Genres & Overview
                        item(key = "overview") {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (tv.genres.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        tv.genres.forEach { AssistChip(onClick = {}, label = { Text(it.name) }) }
                                    }
                                }
                                if (tv.overview.isNotBlank()) {
                                    Text(
                                        text = tv.overview,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // Metadata card
                        item(key = "metadata") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MetadataRow("Status", tv.status)
                                    MetadataRow("First Air Date", TmdbDisplayFormatters.formatDate(tv.firstAirDate))
                                    MetadataRow("Last Air Date", TmdbDisplayFormatters.formatDate(tv.lastAirDate))
                                    MetadataRow("Original Language", TmdbDisplayFormatters.languageDisplayName(tv.originalLanguage))
                                    MetadataRow("Origin Countries", tv.originCountries.joinToString(", ") { TmdbDisplayFormatters.countryDisplayName(it) })
                                    MetadataRow("Production", tv.productionCompanies.joinToString(", ") { it.name })
                                }
                            }
                        }

                        if (tv.watchProviders != null) {
                            item(key = "watch_providers") { WatchProvidersSection(summary = tv.watchProviders) }
                        }

                        // Season-wise Episode Tracker
                        if (tv.seasons.isNotEmpty()) {
                            item(key = "seasons_header") {
                                MoviesSectionHeader(
                                    title = "Seasons & Episodes",
                                    subtitle = "Tap a season to view episodes and track progress locally"
                                )
                            }
                            items(tv.seasons, key = { "season_${it.seasonNumber}" }) { season ->
                                val isExpanded = expandedSeasons[season.seasonNumber] == true
                                val seasonState = seasonStates["$tvId:${season.seasonNumber}"]
                                SeasonTrackerCard(
                                    tvId = tvId,
                                    season = season,
                                    seasonState = seasonState,
                                    watchedEpisodeKeys = watchedEpisodeKeys,
                                    isExpanded = isExpanded,
                                    onToggleExpand = {
                                        val next = !isExpanded
                                        expandedSeasons[season.seasonNumber] = next
                                        if (next) onLoadSeason(season.seasonNumber)
                                    },
                                    onToggleEpisodeWatched = { epNum ->
                                        onToggleEpisodeWatched(season.seasonNumber, epNum)
                                    },
                                    onSetSeasonWatched = { epNums, watched ->
                                        onSetSeasonWatched(season.seasonNumber, epNums, watched)
                                    }
                                )
                            }
                        }

                        if (tv.cast.isNotEmpty() || tv.crew.isNotEmpty()) {
                            item(key = "cast_crew") {
                                CastAndCrewStrip(cast = tv.cast, crew = tv.crew, onSelectPerson = onSelectPerson)
                            }
                        }

                        if (tv.recommendedSeries.isNotEmpty()) {
                            item(key = "recommendations") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(title = "Recommended Series", subtitle = "Curated by TMDB recommendations")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(tv.recommendedSeries, key = { "tv_rec_${it.id}" }) { item ->
                                            TmdbPosterCard(item = item, onClick = { onSelectTv(item.id) })
                                        }
                                    }
                                }
                            }
                        }

                        if (tv.similarSeries.isNotEmpty()) {
                            item(key = "similar") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(title = "Similar Series", subtitle = "Matched by TMDB genres and keywords")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(tv.similarSeries, key = { "tv_sim_${it.id}" }) { item ->
                                            TmdbPosterCard(item = item, onClick = { onSelectTv(item.id) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val collapsedTitle = (state as? MoviesLoadState.Content)?.data?.title.orEmpty()
        Surface(
            color = if (showCollapsedTitle) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent,
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("tv_details_back")) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = if (showCollapsedTitle) MaterialTheme.colorScheme.onSurface else Color.White
                    )
                }
                if (showCollapsedTitle && collapsedTitle.isNotBlank()) {
                    Text(
                        text = collapsedTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
private fun SeasonTrackerCard(
    tvId: Int,
    season: TmdbSeasonSummary,
    seasonState: MoviesLoadState<TmdbSeasonDetails>?,
    watchedEpisodeKeys: Set<String>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleEpisodeWatched: (Int) -> Unit,
    onSetSeasonWatched: (List<Int>, Boolean) -> Unit
) {
    val watchedInSeason = remember(watchedEpisodeKeys, tvId, season.seasonNumber) {
        WatchedEpisodeKeys.countWatchedInSeason(watchedEpisodeKeys, tvId, season.seasonNumber)
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("tv_season_card_${season.seasonNumber}")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(12.dp)
                    .testTag("tv_season_toggle_${season.seasonNumber}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TmdbAsyncArtwork(
                    imageUrl = TmdbImageUrls.poster(season.posterPath),
                    contentDescription = season.name,
                    fallbackIcon = Icons.Outlined.Tv,
                    modifier = Modifier
                        .width(52.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = season.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = buildString {
                            append("${season.episodeCount} episodes")
                            if (!season.airDate.isNullOrBlank()) append(" • ${season.airDate.take(4)}")
                            if (watchedInSeason > 0) append(" • $watchedInSeason watched")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (season.episodeCount > 0 && watchedInSeason > 0) {
                        LinearProgressIndicator(
                            progress = { (watchedInSeason.toFloat() / season.episodeCount.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        )
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse season" else "Expand season"
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (season.overview.isNotBlank()) {
                        Text(
                            text = season.overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    when (seasonState) {
                        null, is MoviesLoadState.Idle, is MoviesLoadState.Loading -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is MoviesLoadState.Error -> {
                            Text(
                                text = seasonState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        is MoviesLoadState.Content -> {
                            val episodes = seasonState.data.episodes
                            val epNumbers = episodes.map { it.episodeNumber }
                            val allWatched = epNumbers.isNotEmpty() && epNumbers.all {
                                WatchedEpisodeKeys.build(tvId, season.seasonNumber, it) in watchedEpisodeKeys
                            }
                            if (episodes.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = { onSetSeasonWatched(epNumbers, !allWatched) },
                                        modifier = Modifier.testTag("mark_season_watched_${season.seasonNumber}")
                                    ) {
                                        Text(if (allWatched) "Mark Season Unwatched" else "Mark Season Watched")
                                    }
                                }
                                episodes.forEach { episode ->
                                    val key = WatchedEpisodeKeys.build(tvId, episode.seasonNumber, episode.episodeNumber)
                                    EpisodeRow(
                                        episode = episode,
                                        isWatched = key in watchedEpisodeKeys,
                                        onToggleWatched = { onToggleEpisodeWatched(episode.episodeNumber) }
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

@Composable
private fun EpisodeRow(
    episode: TmdbEpisode,
    isWatched: Boolean,
    onToggleWatched: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            TmdbAsyncArtwork(
                imageUrl = TmdbImageUrls.still(episode.stillPath),
                contentDescription = episode.name,
                fallbackIcon = Icons.Outlined.Tv,
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "E${episode.episodeNumber}. ${episode.name}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    if (!episode.airDate.isNullOrBlank()) append(TmdbDisplayFormatters.formatDate(episode.airDate))
                    val rt = TmdbDisplayFormatters.formatRuntime(episode.runtimeMinutes)
                    if (rt.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(rt)
                    }
                }
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (episode.overview.isNotBlank()) {
                    Text(
                        text = episode.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onToggleWatched,
                modifier = Modifier.testTag("toggle_ep_${episode.seasonNumber}_${episode.episodeNumber}")
            ) {
                Icon(
                    imageVector = if (isWatched) Icons.Rounded.CheckCircle else Icons.Outlined.CheckCircle,
                    contentDescription = if (isWatched) "Mark episode unwatched" else "Mark episode watched",
                    tint = if (isWatched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
