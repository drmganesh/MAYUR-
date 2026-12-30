package ui.movies

import data.movies.MoviesEntertainmentRepository
import data.movies.TmdbApiOutcome
import data.preferences.MoviesEntertainmentLocalState
import domain.movies.MoviesHomeFeed
import domain.movies.MoviesSearchCategory
import domain.movies.MoviesSearchFilter
import domain.movies.SouthIndianLanguage
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMovieDetails
import domain.movies.TmdbPersonDetails
import domain.movies.TmdbPersonSummary
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbTvDetails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface MoviesLoadState<out T> {
    data object Idle : MoviesLoadState<Nothing>
    data object Loading : MoviesLoadState<Nothing>
    data class Content<T>(val data: T, val isRefreshing: Boolean = false, val bannerMessage: String? = null) : MoviesLoadState<T>
    data class Error(val message: String) : MoviesLoadState<Nothing>
}

data class MovieDetailsBundle(
    val details: TmdbMovieDetails,
    val relatedByDirectorOrCast: List<TmdbMediaSummary> = emptyList(),
    val relatedPersonLabel: String = ""
)

data class MoviesSearchUiState(
    val filter: MoviesSearchFilter = MoviesSearchFilter(),
    val mediaResults: List<TmdbMediaSummary> = emptyList(),
    val peopleResults: List<TmdbPersonSummary> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isRefreshing: Boolean = false,
    val page: Int = 1,
    val totalPages: Int = 1,
    val totalResults: Int = 0,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false
) {
    val hasMore: Boolean get() = page < totalPages
}

/**
 * State controller for MAYUR's TMDB-powered Movies & TV section.
 * Lifecycle-scoped to the app's `SonoraViewModel.viewModelScope` so navigation between tabs
 * preserves state without triggering unnecessary reloads or background sync.
 */
class MoviesUiController(
    private val repository: MoviesEntertainmentRepository,
    private val scope: CoroutineScope
) {
    companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }

    val localState: StateFlow<MoviesEntertainmentLocalState> = repository.localStateFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = MoviesEntertainmentLocalState()
    )

    private val _homeState = MutableStateFlow<MoviesLoadState<MoviesHomeFeed>>(MoviesLoadState.Idle)
    val homeState: StateFlow<MoviesLoadState<MoviesHomeFeed>> = _homeState.asStateFlow()

    private val _selectedSouthLanguage = MutableStateFlow(SouthIndianLanguage.ALL)
    val selectedSouthLanguage: StateFlow<SouthIndianLanguage> = _selectedSouthLanguage.asStateFlow()

    private val _southMovies = MutableStateFlow<List<TmdbMediaSummary>>(emptyList())
    val southMovies: StateFlow<List<TmdbMediaSummary>> = _southMovies.asStateFlow()

    private val _isSouthLoading = MutableStateFlow(false)
    val isSouthLoading: StateFlow<Boolean> = _isSouthLoading.asStateFlow()

    private val _searchState = MutableStateFlow(MoviesSearchUiState())
    val searchState: StateFlow<MoviesSearchUiState> = _searchState.asStateFlow()

    private val _movieDetailStates = MutableStateFlow<Map<Int, MoviesLoadState<MovieDetailsBundle>>>(emptyMap())
    val movieDetailStates: StateFlow<Map<Int, MoviesLoadState<MovieDetailsBundle>>> = _movieDetailStates.asStateFlow()

    private val _tvDetailStates = MutableStateFlow<Map<Int, MoviesLoadState<TmdbTvDetails>>>(emptyMap())
    val tvDetailStates: StateFlow<Map<Int, MoviesLoadState<TmdbTvDetails>>> = _tvDetailStates.asStateFlow()

    private val _seasonStates = MutableStateFlow<Map<String, MoviesLoadState<TmdbSeasonDetails>>>(emptyMap())
    val seasonStates: StateFlow<Map<String, MoviesLoadState<TmdbSeasonDetails>>> = _seasonStates.asStateFlow()

    private val _personDetailStates = MutableStateFlow<Map<Int, MoviesLoadState<TmdbPersonDetails>>>(emptyMap())
    val personDetailStates: StateFlow<Map<Int, MoviesLoadState<TmdbPersonDetails>>> = _personDetailStates.asStateFlow()

    private val _collectionDetailStates = MutableStateFlow<Map<Int, MoviesLoadState<TmdbCollectionDetails>>>(emptyMap())
    val collectionDetailStates: StateFlow<Map<Int, MoviesLoadState<TmdbCollectionDetails>>> = _collectionDetailStates.asStateFlow()

    private var homeJob: Job? = null
    private var southJob: Job? = null
    private var searchJob: Job? = null

    fun ensureHomeLoaded() {
        val current = _homeState.value
        if (current is MoviesLoadState.Content && !current.data.isFromCache) return
        if (homeJob?.isActive == true) return
        loadHome(forceRefresh = false)
    }

    fun loadHome(forceRefresh: Boolean) {
        homeJob?.cancel()
        homeJob = scope.launch {
            val existing = (_homeState.value as? MoviesLoadState.Content)?.data
                ?: repository.loadCachedHomeFeed(_selectedSouthLanguage.value)?.first
            _homeState.value = if (existing != null) {
                MoviesLoadState.Content(existing, isRefreshing = true)
            } else {
                MoviesLoadState.Loading
            }
            when (val res = repository.fetchHomeFeed(forceRefresh = forceRefresh, southLanguage = _selectedSouthLanguage.value)) {
                is TmdbApiOutcome.Success -> {
                    _homeState.value = MoviesLoadState.Content(
                        data = res.data,
                        isRefreshing = false,
                        bannerMessage = if (res.data.isFromCache && forceRefresh) {
                            "Showing cached TMDB data. Unable to refresh right now."
                        } else null
                    )
                    if (_selectedSouthLanguage.value == SouthIndianLanguage.ALL || _southMovies.value.isEmpty()) {
                        _southMovies.value = res.data.southIndianMovies
                    }
                }
                is TmdbApiOutcome.Unauthorized -> _homeState.value = MoviesLoadState.Error(res.message)
                is TmdbApiOutcome.RateLimited -> handleHomeError(existing, res.message)
                is TmdbApiOutcome.NetworkError -> handleHomeError(existing, res.message)
                is TmdbApiOutcome.HttpError -> handleHomeError(existing, res.message)
            }
        }
    }

    private fun handleHomeError(existing: MoviesHomeFeed?, message: String) {
        _homeState.value = if (existing != null) {
            MoviesLoadState.Content(existing.copy(isFromCache = true), isRefreshing = false, bannerMessage = message)
        } else {
            MoviesLoadState.Error(message)
        }
    }

    fun selectSouthIndianLanguage(language: SouthIndianLanguage) {
        if (_selectedSouthLanguage.value == language && _southMovies.value.isNotEmpty()) return
        _selectedSouthLanguage.value = language
        southJob?.cancel()
        southJob = scope.launch {
            _isSouthLoading.value = true
            when (val res = repository.fetchSouthIndianMovies(language)) {
                is TmdbApiOutcome.Success -> _southMovies.value = res.data
                else -> Unit
            }
            _isSouthLoading.value = false
        }
    }

    fun loadMovieDetails(movieId: Int, forceRefresh: Boolean = false) {
        val existing = (_movieDetailStates.value[movieId] as? MoviesLoadState.Content)?.data
        scope.launch {
            _movieDetailStates.update { map ->
                map + (movieId to if (existing != null) MoviesLoadState.Content(existing, isRefreshing = true) else MoviesLoadState.Loading)
            }
            when (val res = repository.fetchMovieDetails(movieId, forceRefresh)) {
                is TmdbApiOutcome.Success -> {
                    val details = res.data
                    val primaryDirector = details.directors.firstOrNull()
                    val primaryLead = details.cast.firstOrNull()
                    val relatedTarget: Triple<Int, Boolean, String>? = when {
                        primaryDirector != null -> Triple(primaryDirector.id, true, "More from ${primaryDirector.name}")
                        primaryLead != null -> Triple(primaryLead.id, false, "More featuring ${primaryLead.name}")
                        else -> null
                    }
                    val relatedList = if (relatedTarget != null) {
                        repository.fetchRelatedMoviesByPerson(relatedTarget.first, isDirector = relatedTarget.second)
                            .filterNot { it.id == movieId }
                            .take(15)
                    } else emptyList()
                    val label = relatedTarget?.third.orEmpty()
                    _movieDetailStates.update { map ->
                        map + (movieId to MoviesLoadState.Content(MovieDetailsBundle(details, relatedList, label)))
                    }
                }
                is TmdbApiOutcome.Unauthorized -> updateDetailError(_movieDetailStates, movieId, existing, res.message)
                is TmdbApiOutcome.RateLimited -> updateDetailError(_movieDetailStates, movieId, existing, res.message)
                is TmdbApiOutcome.NetworkError -> updateDetailError(_movieDetailStates, movieId, existing, res.message)
                is TmdbApiOutcome.HttpError -> updateDetailError(_movieDetailStates, movieId, existing, res.message)
            }
        }
    }

    fun loadTvDetails(tvId: Int, forceRefresh: Boolean = false) {
        val existing = (_tvDetailStates.value[tvId] as? MoviesLoadState.Content)?.data
        scope.launch {
            _tvDetailStates.update { map ->
                map + (tvId to if (existing != null) MoviesLoadState.Content(existing, isRefreshing = true) else MoviesLoadState.Loading)
            }
            when (val res = repository.fetchTvDetails(tvId, forceRefresh)) {
                is TmdbApiOutcome.Success -> {
                    _tvDetailStates.update { it + (tvId to MoviesLoadState.Content(res.data)) }
                }
                is TmdbApiOutcome.Unauthorized -> updateDetailError(_tvDetailStates, tvId, existing, res.message)
                is TmdbApiOutcome.RateLimited -> updateDetailError(_tvDetailStates, tvId, existing, res.message)
                is TmdbApiOutcome.NetworkError -> updateDetailError(_tvDetailStates, tvId, existing, res.message)
                is TmdbApiOutcome.HttpError -> updateDetailError(_tvDetailStates, tvId, existing, res.message)
            }
        }
    }

    fun loadSeasonDetails(tvId: Int, seasonNumber: Int, forceRefresh: Boolean = false) {
        val key = "$tvId:$seasonNumber"
        val existing = (_seasonStates.value[key] as? MoviesLoadState.Content)?.data
        if (!forceRefresh && existing != null) return
        scope.launch {
            _seasonStates.update { map ->
                map + (key to if (existing != null) MoviesLoadState.Content(existing, isRefreshing = true) else MoviesLoadState.Loading)
            }
            when (val res = repository.fetchSeasonDetails(tvId, seasonNumber, forceRefresh)) {
                is TmdbApiOutcome.Success -> _seasonStates.update { it + (key to MoviesLoadState.Content(res.data)) }
                is TmdbApiOutcome.Unauthorized -> updateDetailError(_seasonStates, key, existing, res.message)
                is TmdbApiOutcome.RateLimited -> updateDetailError(_seasonStates, key, existing, res.message)
                is TmdbApiOutcome.NetworkError -> updateDetailError(_seasonStates, key, existing, res.message)
                is TmdbApiOutcome.HttpError -> updateDetailError(_seasonStates, key, existing, res.message)
            }
        }
    }

    fun loadPersonDetails(personId: Int, forceRefresh: Boolean = false) {
        val existing = (_personDetailStates.value[personId] as? MoviesLoadState.Content)?.data
        scope.launch {
            _personDetailStates.update { map ->
                map + (personId to if (existing != null) MoviesLoadState.Content(existing, isRefreshing = true) else MoviesLoadState.Loading)
            }
            when (val res = repository.fetchPersonDetails(personId, forceRefresh)) {
                is TmdbApiOutcome.Success -> _personDetailStates.update { it + (personId to MoviesLoadState.Content(res.data)) }
                is TmdbApiOutcome.Unauthorized -> updateDetailError(_personDetailStates, personId, existing, res.message)
                is TmdbApiOutcome.RateLimited -> updateDetailError(_personDetailStates, personId, existing, res.message)
                is TmdbApiOutcome.NetworkError -> updateDetailError(_personDetailStates, personId, existing, res.message)
                is TmdbApiOutcome.HttpError -> updateDetailError(_personDetailStates, personId, existing, res.message)
            }
        }
    }

    fun loadCollectionDetails(collectionId: Int, forceRefresh: Boolean = false) {
        val existing = (_collectionDetailStates.value[collectionId] as? MoviesLoadState.Content)?.data
        scope.launch {
            _collectionDetailStates.update { map ->
                map + (collectionId to if (existing != null) MoviesLoadState.Content(existing, isRefreshing = true) else MoviesLoadState.Loading)
            }
            when (val res = repository.fetchCollectionDetails(collectionId, forceRefresh)) {
                is TmdbApiOutcome.Success -> _collectionDetailStates.update { it + (collectionId to MoviesLoadState.Content(res.data)) }
                is TmdbApiOutcome.Unauthorized -> updateDetailError(_collectionDetailStates, collectionId, existing, res.message)
                is TmdbApiOutcome.RateLimited -> updateDetailError(_collectionDetailStates, collectionId, existing, res.message)
                is TmdbApiOutcome.NetworkError -> updateDetailError(_collectionDetailStates, collectionId, existing, res.message)
                is TmdbApiOutcome.HttpError -> updateDetailError(_collectionDetailStates, collectionId, existing, res.message)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(filter = it.filter.copy(query = query), errorMessage = null) }
        scheduleSearch(debounceMs = SEARCH_DEBOUNCE_MS, isRefresh = false)
    }

    fun updateSearchCategory(category: MoviesSearchCategory) {
        _searchState.update { it.copy(filter = it.filter.copy(category = category), errorMessage = null) }
        scheduleSearch(debounceMs = 0L, isRefresh = false)
    }

    fun applySearchFilter(filter: MoviesSearchFilter) {
        _searchState.update { it.copy(filter = filter, errorMessage = null) }
        scheduleSearch(debounceMs = 0L, isRefresh = false)
    }

    fun refreshSearch() {
        scheduleSearch(debounceMs = 0L, isRefresh = true)
    }

    fun loadNextSearchPage() {
        val current = _searchState.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        val nextPage = current.page + 1
        val snapshotFilter = current.filter
        scope.launch {
            _searchState.update { it.copy(isLoadingMore = true, errorMessage = null) }
            when (val res = repository.searchOrDiscover(snapshotFilter, page = nextPage)) {
                is TmdbApiOutcome.Success -> {
                    _searchState.update { s ->
                        if (s.filter != snapshotFilter) s
                        else s.copy(
                            mediaResults = (s.mediaResults + res.data.media).distinctBy { it.uniqueKey },
                            peopleResults = (s.peopleResults + res.data.people).distinctBy { it.id },
                            page = res.data.page,
                            totalPages = res.data.totalPages,
                            totalResults = res.data.totalResults,
                            isLoadingMore = false
                        )
                    }
                }
                is TmdbApiOutcome.Unauthorized -> _searchState.update { it.copy(isLoadingMore = false, errorMessage = res.message) }
                is TmdbApiOutcome.RateLimited -> _searchState.update { it.copy(isLoadingMore = false, errorMessage = res.message) }
                is TmdbApiOutcome.NetworkError -> _searchState.update { it.copy(isLoadingMore = false, errorMessage = res.message) }
                is TmdbApiOutcome.HttpError -> _searchState.update { it.copy(isLoadingMore = false, errorMessage = res.message) }
            }
        }
    }

    private fun scheduleSearch(debounceMs: Long, isRefresh: Boolean) {
        searchJob?.cancel()
        val filter = _searchState.value.filter
        searchJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            _searchState.update {
                it.copy(
                    isLoading = !isRefresh,
                    isRefreshing = isRefresh,
                    errorMessage = null
                )
            }
            when (val res = repository.searchOrDiscover(filter, page = 1)) {
                is TmdbApiOutcome.Success -> {
                    _searchState.update {
                        it.copy(
                            mediaResults = res.data.media,
                            peopleResults = res.data.people,
                            page = res.data.page,
                            totalPages = res.data.totalPages,
                            totalResults = res.data.totalResults,
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null,
                            hasSearched = true
                        )
                    }
                }
                is TmdbApiOutcome.Unauthorized -> _searchState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = res.message, hasSearched = true) }
                is TmdbApiOutcome.RateLimited -> _searchState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = res.message, hasSearched = true) }
                is TmdbApiOutcome.NetworkError -> _searchState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = res.message, hasSearched = true) }
                is TmdbApiOutcome.HttpError -> _searchState.update { it.copy(isLoading = false, isRefreshing = false, errorMessage = res.message, hasSearched = true) }
            }
        }
    }

    fun toggleEpisodeWatched(tvId: Int, seasonNumber: Int, episodeNumber: Int) {
        scope.launch { repository.toggleEpisodeWatched(tvId, seasonNumber, episodeNumber) }
    }

    fun setSeasonWatched(tvId: Int, seasonNumber: Int, episodeNumbers: List<Int>, watched: Boolean) {
        scope.launch { repository.setSeasonWatched(tvId, seasonNumber, episodeNumbers, watched) }
    }

    fun toggleMovieWatched(movieId: Int) {
        scope.launch { repository.toggleMovieWatched(movieId) }
    }

    fun clearRecentlyViewed() {
        scope.launch { repository.clearRecentlyViewed() }
    }

    fun removeSearchQuery(query: String) {
        scope.launch { repository.removeSearchQuery(query) }
    }

    fun clearSearchHistory() {
        scope.launch { repository.clearSearchHistory() }
    }

    fun clearCachedTmdbData() {
        homeJob?.cancel()
        southJob?.cancel()
        searchJob?.cancel()
        repository.clearApiCache()
        _homeState.value = MoviesLoadState.Idle
        _southMovies.value = emptyList()
        _movieDetailStates.value = emptyMap()
        _tvDetailStates.value = emptyMap()
        _seasonStates.value = emptyMap()
        _personDetailStates.value = emptyMap()
        _collectionDetailStates.value = emptyMap()
        _searchState.value = MoviesSearchUiState()
    }

    private fun <K, T> updateDetailError(
        flow: MutableStateFlow<Map<K, MoviesLoadState<T>>>,
        key: K,
        existing: T?,
        message: String
    ) {
        flow.update { map ->
            map + (key to if (existing != null) MoviesLoadState.Content(existing, isRefreshing = false, bannerMessage = message) else MoviesLoadState.Error(message))
        }
    }
}
