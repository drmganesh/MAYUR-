package ui.movies

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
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
import domain.movies.MoviesHomeFeed
import domain.movies.RecentlyViewedItem
import domain.movies.SouthIndianLanguage
import domain.movies.TmdbDisplayFormatters
import domain.movies.TmdbImageUrls
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType

/**
 * Movies & TV discovery home featuring:
 * - Full-width cinematic hero banner backed by real TMDB artwork
 * - All 13 independently scrollable horizontal carousels
 * - South Indian language filter chips (`All`, `Telugu`, `Tamil`, `Malayalam`, `Kannada`)
 * - Honest TMDB digital/OTT release note (zero fabricated OTT dates)
 * - Pull-to-refresh preserving cached data on network errors
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoviesHomeScreen(
    homeState: MoviesLoadState<MoviesHomeFeed>,
    southMovies: List<TmdbMediaSummary>,
    selectedSouthLanguage: SouthIndianLanguage,
    isSouthLoading: Boolean,
    recentlyViewed: List<RecentlyViewedItem>,
    watchedMovieIds: Set<Int>,
    onEnsureLoaded: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectMedia: (TmdbMediaType, Int) -> Unit,
    onSelectPerson: (Int) -> Unit,
    onSelectCollection: (Int) -> Unit,
    onSelectSouthLanguage: (SouthIndianLanguage) -> Unit,
    onClearRecentlyViewed: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    LaunchedEffect(Unit) {
        onEnsureLoaded()
    }

    val isRefreshing = (homeState as? MoviesLoadState.Content)?.isRefreshing == true

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .testTag("movies_home_pull_refresh")
    ) {
        when (homeState) {
            is MoviesLoadState.Idle, is MoviesLoadState.Loading -> {
                MoviesLoadingView(label = "Loading Movies & TV from TMDB…")
            }
            is MoviesLoadState.Error -> {
                MoviesErrorView(
                    message = homeState.message,
                    onRetry = onRefresh
                )
            }
            is MoviesLoadState.Content -> {
                val feed = homeState.data
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("movies_home_list"),
                    contentPadding = PaddingValues(bottom = 172.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    // Header + Search entry
                    item(key = "header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Movies & TV",
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (feed.isFromCache) "Powered by TMDB • Cached" else "Powered by TMDB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onOpenSearch,
                                modifier = Modifier.testTag("movies_open_search_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Search movies, TV, and people"
                                )
                            }
                        }
                    }

                    // Stale/error banner while preserving cached content
                    if (!homeState.bannerMessage.isNullOrBlank()) {
                        item(key = "banner") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = homeState.bannerMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }

                    // Cinematic Hero Section
                    if (feed.heroItems.isNotEmpty()) {
                        item(key = "hero") {
                            CinematicHeroCarousel(
                                items = feed.heroItems,
                                movieGenres = feed.movieGenres,
                                tvGenres = feed.tvGenres,
                                onViewDetails = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 1. Upcoming Movies (Theatrical)
                    if (feed.upcomingTheatricalMovies.isNotEmpty()) {
                        item(key = "upcoming_theatrical") {
                            PosterCarouselSection(
                                title = "Upcoming Movies (Theatrical)",
                                subtitle = "Scheduled theatrical releases in India",
                                items = feed.upcomingTheatricalMovies,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 2. Upcoming Movies (OTT) — Honest TMDB digital release type 4 disclosure
                    item(key = "upcoming_ott") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MoviesSectionHeader(
                                title = "Digital & OTT Releases",
                                subtitle = feed.ottDataNote
                            )
                            if (feed.upcomingOttMovies.isNotEmpty()) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(feed.upcomingOttMovies, key = { "ott_${it.uniqueKey}" }) { item ->
                                        TmdbPosterCard(
                                            item = item,
                                            isWatched = item.mediaType == TmdbMediaType.MOVIE && item.id in watchedMovieIds,
                                            onClick = { onSelectMedia(item.mediaType, item.id) }
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                ) {
                                    Text(
                                        text = "No verified digital release dates returned by TMDB for this window.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3. Upcoming TV Series
                    if (feed.upcomingTvSeries.isNotEmpty()) {
                        item(key = "upcoming_tv") {
                            PosterCarouselSection(
                                title = "Upcoming TV Series",
                                items = feed.upcomingTvSeries,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 4. Trending Movies
                    if (feed.trendingMovies.isNotEmpty()) {
                        item(key = "trending_movies") {
                            PosterCarouselSection(
                                title = "Trending Movies",
                                subtitle = "Top trending on TMDB this week",
                                items = feed.trendingMovies,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 5. Popular Movies
                    if (feed.popularMovies.isNotEmpty()) {
                        item(key = "popular_movies") {
                            PosterCarouselSection(
                                title = "Popular Movies",
                                items = feed.popularMovies,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 6. Top-Rated Movies
                    if (feed.topRatedMovies.isNotEmpty()) {
                        item(key = "top_rated_movies") {
                            PosterCarouselSection(
                                title = "Top-Rated Movies",
                                items = feed.topRatedMovies,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 7. Top South Indian Movies (with language filter chips)
                    item(key = "south_indian_movies") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            MoviesSectionHeader(
                                title = "Top South Indian Movies",
                                subtitle = "Verified original Telugu, Tamil, Malayalam & Kannada cinema"
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(
                                    items = SouthIndianLanguage.entries,
                                    key = { "south_lang_${it.name}" },
                                    contentType = { "south_lang_chip" }
                                ) { lang ->
                                    FilterChip(
                                        selected = selectedSouthLanguage == lang,
                                        onClick = { onSelectSouthLanguage(lang) },
                                        label = { Text(lang.label) },
                                        modifier = Modifier.testTag("south_lang_chip_${lang.name.lowercase()}")
                                    )
                                }
                            }
                            if (isSouthLoading) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                )
                            }
                            val displaySouth = if (southMovies.isNotEmpty()) southMovies else feed.southIndianMovies
                            if (displaySouth.isNotEmpty()) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(
                                        items = displaySouth,
                                        key = { "south_${it.uniqueKey}" },
                                        contentType = { "tmdb_poster" }
                                    ) { item ->
                                        TmdbPosterCard(
                                            item = item,
                                            isWatched = item.id in watchedMovieIds,
                                            showOriginalTitle = true,
                                            onClick = { onSelectMedia(item.mediaType, item.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 8. Popular TV Series
                    if (feed.popularTvSeries.isNotEmpty()) {
                        item(key = "popular_tv") {
                            PosterCarouselSection(
                                title = "Popular TV Series",
                                items = feed.popularTvSeries,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 9. Airing Today
                    if (feed.airingTodayTv.isNotEmpty()) {
                        item(key = "airing_today") {
                            PosterCarouselSection(
                                title = "Airing Today",
                                items = feed.airingTodayTv,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 10. Currently Airing
                    if (feed.currentlyAiringTv.isNotEmpty()) {
                        item(key = "currently_airing") {
                            PosterCarouselSection(
                                title = "Currently Airing",
                                items = feed.currentlyAiringTv,
                                watchedMovieIds = watchedMovieIds,
                                onSelect = { onSelectMedia(it.mediaType, it.id) }
                            )
                        }
                    }

                    // 11. Popular Actors
                    if (feed.popularActors.isNotEmpty()) {
                        item(key = "popular_actors") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                MoviesSectionHeader(title = "Popular Actors")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(feed.popularActors, key = { "actor_${it.id}" }) { actor ->
                                        TmdbPersonCard(
                                            person = actor,
                                            onClick = { onSelectPerson(actor.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 12. Movie Collections & Franchises (authentic TMDB collections only)
                    if (feed.featuredCollections.isNotEmpty()) {
                        item(key = "collections") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                MoviesSectionHeader(
                                    title = "Movie Collections & Franchises",
                                    subtitle = "Official TMDB collections discovered from featured titles"
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(feed.featuredCollections, key = { "col_${it.id}" }) { col ->
                                        TmdbCollectionCard(
                                            collection = col,
                                            onClick = { onSelectCollection(col.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 13. Recently Viewed Titles (local only)
                    if (recentlyViewed.isNotEmpty()) {
                        item(key = "recently_viewed") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                MoviesSectionHeader(
                                    title = "Recently Viewed",
                                    subtitle = "Saved locally on this device",
                                    actionLabel = "Clear",
                                    onAction = onClearRecentlyViewed
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(recentlyViewed, key = { "rv_${it.uniqueKey}" }) { entry ->
                                        TmdbRecentlyViewedCard(
                                            item = entry,
                                            onClick = {
                                                if (entry.mediaType == TmdbMediaType.PERSON) {
                                                    onSelectPerson(entry.id)
                                                } else {
                                                    onSelectMedia(entry.mediaType, entry.id)
                                                }
                                            }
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
}

@Composable
private fun CinematicHeroCarousel(
    items: List<TmdbMediaSummary>,
    movieGenres: Map<Int, String>,
    tvGenres: Map<Int, String>,
    onViewDetails: (TmdbMediaSummary) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val reduceAnimations = ui.theme.LocalReduceAnimations.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            key = { page -> items[page].uniqueKey },
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp
        ) { page ->
            val item = items[page]
            val genreMap = if (item.mediaType == TmdbMediaType.TV) tvGenres else movieGenres
            val genreLabel = remember(item.uniqueKey, item.genreIds, genreMap) {
                item.genreIds.mapNotNull { genreMap[it] }.take(3).joinToString(" • ")
            }
            val heroBackdropUrl = remember(item.backdropPath, item.posterPath) {
                TmdbImageUrls.backdrop(item.backdropPath ?: item.posterPath, highRes = true)
            }
            val heroScrimBrush = remember {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.08f),
                        Color.Black.copy(alpha = 0.45f),
                        Color.Black.copy(alpha = 0.90f)
                    )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onViewDetails(item) }
                    .testTag("movies_hero_card_${item.uniqueKey}")
            ) {
                TmdbAsyncArtwork(
                    imageUrl = heroBackdropUrl,
                    contentDescription = item.title,
                    fallbackIcon = Icons.Outlined.Movie,
                    decodeWidthPx = 1080,
                    decodeHeightPx = 675,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(heroScrimBrush)
                )
                if (item.voteAverage > 0.0) {
                    RatingPill(
                        voteAverage = item.voteAverage,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val meta = remember(item.mediaType, item.releaseDate, genreLabel) {
                        buildString {
                            append(item.mediaType.label)
                            if (!item.releaseDate.isNullOrBlank()) {
                                append(" • ")
                                append(TmdbDisplayFormatters.formatDate(item.releaseDate))
                            }
                            if (genreLabel.isNotBlank()) {
                                append(" • ")
                                append(genreLabel)
                            }
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.originalTitle.isNotBlank() && !item.originalTitle.equals(item.title, ignoreCase = true)) {
                        Text(
                            text = item.originalTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.overview.isNotBlank()) {
                        Text(
                            text = item.overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.84f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = { onViewDetails(item) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("hero_view_details_${item.id}")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("View Details")
                    }
                }
            }
        }
        if (items.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(items.size) { index ->
                    val selected = pagerState.currentPage == index
                    val dotWidth by animateDpAsState(
                        targetValue = if (selected) 20.dp else 6.dp,
                        animationSpec = if (reduceAnimations) snap() else spring(dampingRatio = 0.82f, stiffness = 420f),
                        label = "hero_dot_width_$index"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(6.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun PosterCarouselSection(
    title: String,
    items: List<TmdbMediaSummary>,
    watchedMovieIds: Set<Int>,
    onSelect: (TmdbMediaSummary) -> Unit,
    subtitle: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MoviesSectionHeader(title = title, subtitle = subtitle)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = items,
                key = { "${title}_${it.uniqueKey}" },
                contentType = { "tmdb_poster" }
            ) { item ->
                TmdbPosterCard(
                    item = item,
                    isWatched = item.mediaType == TmdbMediaType.MOVIE && item.id in watchedMovieIds,
                    onClick = { onSelect(item) }
                )
            }
        }
    }
}
