package ui.movies

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import domain.movies.TmdbMediaType

sealed interface MoviesDestination {
    data object Home : MoviesDestination
    data object Search : MoviesDestination
    data class MovieDetails(val movieId: Int) : MoviesDestination
    data class TvDetails(val tvId: Int) : MoviesDestination
    data class PersonDetails(val personId: Int) : MoviesDestination
    data class CollectionDetails(val collectionId: Int) : MoviesDestination
}

/**
 * Self-contained navigation stack for MAYUR's Movies & TV entertainment tab.
 * Handles system Back press inside sub-screens before handing back to Home tab.
 */
@Composable
fun MoviesNavigationHost(
    controller: MoviesUiController,
    onAtRootChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val backStack = remember { mutableStateListOf<MoviesDestination>(MoviesDestination.Home) }
    val homeListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    var lastNavDirection by remember { mutableIntStateOf(1) }
    val reduceAnimations = ui.theme.LocalReduceAnimations.current
    val current = backStack.lastOrNull() ?: MoviesDestination.Home
    val isAtRoot = backStack.size <= 1

    LaunchedEffect(isAtRoot) {
        onAtRootChanged(isAtRoot)
    }

    BackHandler(enabled = backStack.size > 1) {
        if (backStack.size > 1) {
            lastNavDirection = -1
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun push(dest: MoviesDestination) {
        if (backStack.lastOrNull() != dest) {
            lastNavDirection = 1
            backStack.add(dest)
        }
    }

    fun pop() {
        if (backStack.size > 1) {
            lastNavDirection = -1
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun navigateToMedia(type: TmdbMediaType, id: Int) {
        when (type) {
            TmdbMediaType.MOVIE -> push(MoviesDestination.MovieDetails(id))
            TmdbMediaType.TV -> push(MoviesDestination.TvDetails(id))
            TmdbMediaType.PERSON -> push(MoviesDestination.PersonDetails(id))
        }
    }

    val homeState by controller.homeState.collectAsStateWithLifecycle()
    val southMovies by controller.southMovies.collectAsStateWithLifecycle()
    val selectedSouthLanguage by controller.selectedSouthLanguage.collectAsStateWithLifecycle()
    val isSouthLoading by controller.isSouthLoading.collectAsStateWithLifecycle()
    val localState by controller.localState.collectAsStateWithLifecycle()
    val searchState by controller.searchState.collectAsStateWithLifecycle()
    val movieDetails by controller.movieDetailStates.collectAsStateWithLifecycle()
    val tvDetails by controller.tvDetailStates.collectAsStateWithLifecycle()
    val seasonStates by controller.seasonStates.collectAsStateWithLifecycle()
    val personDetails by controller.personDetailStates.collectAsStateWithLifecycle()
    val collectionDetails by controller.collectionDetailStates.collectAsStateWithLifecycle()

    val movieGenres = (homeState as? MoviesLoadState.Content)?.data?.movieGenres.orEmpty()
    val tvGenres = (homeState as? MoviesLoadState.Content)?.data?.tvGenres.orEmpty()

    val emphasizedDecel = remember { CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f) }
    val emphasizedAccel = remember { CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f) }

    AnimatedContent(
        targetState = current,
        transitionSpec = {
            if (reduceAnimations) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                val forward = lastNavDirection >= 0
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 280, easing = emphasizedDecel),
                    initialOffsetX = { fullWidth -> if (forward) fullWidth / 10 else -fullWidth / 12 }
                ) + fadeIn(tween(durationMillis = 220, easing = emphasizedDecel))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(durationMillis = 220, easing = emphasizedAccel),
                        targetOffsetX = { fullWidth -> if (forward) -fullWidth / 12 else fullWidth / 10 }
                    ) + fadeOut(tween(durationMillis = 160, easing = emphasizedAccel)))
            }
        },
        contentKey = { it },
        label = "movies_nav_host",
        modifier = modifier.fillMaxSize()
    ) { destination ->
        when (destination) {
            is MoviesDestination.Home -> MoviesHomeScreen(
                homeState = homeState,
                southMovies = southMovies,
                selectedSouthLanguage = selectedSouthLanguage,
                isSouthLoading = isSouthLoading,
                recentlyViewed = localState.recentlyViewed,
                watchedMovieIds = localState.watchedMovieIds,
                onEnsureLoaded = { controller.ensureHomeLoaded() },
                onRefresh = { controller.loadHome(forceRefresh = true) },
                onOpenSearch = { push(MoviesDestination.Search) },
                onSelectMedia = ::navigateToMedia,
                onSelectPerson = { push(MoviesDestination.PersonDetails(it)) },
                onSelectCollection = { push(MoviesDestination.CollectionDetails(it)) },
                onSelectSouthLanguage = { controller.selectSouthIndianLanguage(it) },
                onClearRecentlyViewed = { controller.clearRecentlyViewed() },
                listState = homeListState
            )
            is MoviesDestination.Search -> MoviesSearchScreen(
                state = searchState,
                recentSearches = localState.recentSearches,
                movieGenres = movieGenres,
                tvGenres = tvGenres,
                onBack = ::pop,
                onQueryChange = { controller.updateSearchQuery(it) },
                onCategoryChange = { controller.updateSearchCategory(it) },
                onApplyFilter = { controller.applySearchFilter(it) },
                onRefresh = { controller.refreshSearch() },
                onLoadMore = { controller.loadNextSearchPage() },
                onSelectMedia = ::navigateToMedia,
                onSelectPerson = { push(MoviesDestination.PersonDetails(it)) },
                onRemoveRecentSearch = { controller.removeSearchQuery(it) },
                onClearRecentSearches = { controller.clearSearchHistory() },
                listState = searchListState
            )
            is MoviesDestination.MovieDetails -> MovieDetailsScreen(
                movieId = destination.movieId,
                state = movieDetails[destination.movieId],
                isWatched = destination.movieId in localState.watchedMovieIds,
                watchedMovieIds = localState.watchedMovieIds,
                onLoad = { force -> controller.loadMovieDetails(destination.movieId, force) },
                onBack = ::pop,
                onToggleWatched = { controller.toggleMovieWatched(destination.movieId) },
                onSelectMovie = { push(MoviesDestination.MovieDetails(it)) },
                onSelectPerson = { push(MoviesDestination.PersonDetails(it)) },
                onSelectCollection = { push(MoviesDestination.CollectionDetails(it)) }
            )
            is MoviesDestination.TvDetails -> TvDetailsScreen(
                tvId = destination.tvId,
                state = tvDetails[destination.tvId],
                seasonStates = seasonStates,
                watchedEpisodeKeys = localState.watchedEpisodeKeys,
                onLoad = { force -> controller.loadTvDetails(destination.tvId, force) },
                onLoadSeason = { seasonNum -> controller.loadSeasonDetails(destination.tvId, seasonNum) },
                onToggleEpisodeWatched = { sNum, epNum -> controller.toggleEpisodeWatched(destination.tvId, sNum, epNum) },
                onSetSeasonWatched = { sNum, epNums, watched -> controller.setSeasonWatched(destination.tvId, sNum, epNums, watched) },
                onBack = ::pop,
                onSelectTv = { push(MoviesDestination.TvDetails(it)) },
                onSelectPerson = { push(MoviesDestination.PersonDetails(it)) }
            )
            is MoviesDestination.PersonDetails -> PersonDetailsScreen(
                personId = destination.personId,
                state = personDetails[destination.personId],
                onLoad = { force -> controller.loadPersonDetails(destination.personId, force) },
                onBack = ::pop,
                onSelectMedia = ::navigateToMedia
            )
            is MoviesDestination.CollectionDetails -> CollectionDetailsScreen(
                collectionId = destination.collectionId,
                state = collectionDetails[destination.collectionId],
                watchedMovieIds = localState.watchedMovieIds,
                onLoad = { force -> controller.loadCollectionDetails(destination.collectionId, force) },
                onBack = ::pop,
                onSelectMovie = { push(MoviesDestination.MovieDetails(it)) },
                onToggleMovieWatched = { controller.toggleMovieWatched(it) }
            )
        }
    }
}
