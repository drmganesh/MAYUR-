package ui.movies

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import domain.movies.MoviesReleaseStatusFilter
import domain.movies.MoviesSearchCategory
import domain.movies.MoviesSearchFilter
import domain.movies.MoviesSortOption
import domain.movies.TmdbImageUrls
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbPersonSummary

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoviesSearchScreen(
    state: MoviesSearchUiState,
    recentSearches: List<String>,
    movieGenres: Map<Int, String>,
    tvGenres: Map<Int, String>,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (MoviesSearchCategory) -> Unit,
    onApplyFilter: (MoviesSearchFilter) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectMedia: (TmdbMediaType, Int) -> Unit,
    onSelectPerson: (Int) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    var showFiltersSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!state.hasSearched) onRefresh()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Top search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("movies_search_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            OutlinedTextField(
                value = state.filter.query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search movies, TV, actors…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.filter.query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear query")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("movies_search_input")
            )
            IconButton(
                onClick = { showFiltersSheet = true },
                modifier = Modifier.testTag("movies_search_filters_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Filters and sorting",
                    tint = if (state.filter.hasActiveFilters) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Category chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = MoviesSearchCategory.entries,
                key = { "search_cat_${it.name}" },
                contentType = { "search_category_chip" }
            ) { category ->
                FilterChip(
                    selected = state.filter.category == category,
                    onClick = { onCategoryChange(category) },
                    label = { Text(category.label) },
                    modifier = Modifier.testTag("search_cat_${category.name.lowercase()}")
                )
            }
            if (state.filter.hasActiveFilters) {
                item(key = "reset_filters_chip", contentType = "search_category_chip") {
                    FilterChip(
                        selected = true,
                        onClick = { onApplyFilter(state.filter.clearFiltersKeepingCategoryAndQuery()) },
                        label = { Text("Reset Filters") }
                    )
                }
            }
        }

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 160.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().testTag("movies_search_results")
            ) {
                // Recent searches when query is empty
                if (state.filter.query.isBlank() && recentSearches.isNotEmpty()) {
                    item(key = "recent_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Searches",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            TextButton(onClick = onClearRecentSearches) { Text("Clear All") }
                        }
                    }
                    item(key = "recent_chips") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            recentSearches.forEach { query ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.clickable { onQueryChange(query) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                                    ) {
                                        Icon(Icons.Rounded.History, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(query, style = MaterialTheme.typography.labelMedium)
                                        IconButton(onClick = { onRemoveRecentSearch(query) }) {
                                            Icon(Icons.Rounded.Close, "Remove", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Error notice
                if (!state.errorMessage.isNullOrBlank()) {
                    item(key = "error") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = state.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onRefresh) { Text("Retry") }
                            }
                        }
                    }
                }

                // People results
                if (state.peopleResults.isNotEmpty()) {
                    item(key = "people_hdr") {
                        Text(
                            text = "People",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    items(state.peopleResults, key = { "sp_${it.id}" }) { person ->
                        SearchPersonRow(person = person, onClick = { onSelectPerson(person.id) })
                    }
                }

                // Media results
                if (state.mediaResults.isNotEmpty()) {
                    item(key = "media_hdr") {
                        Text(
                            text = "${if (state.filter.query.isBlank()) "Discover" else "Results"} (${state.totalResults})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    items(state.mediaResults, key = { "sm_${it.uniqueKey}" }) { item ->
                        SearchMediaRow(
                            item = item,
                            onClick = { onSelectMedia(item.mediaType, item.id) }
                        )
                    }
                }

                // Empty state
                if (!state.isLoading && state.hasSearched && state.errorMessage == null &&
                    state.mediaResults.isEmpty() && state.peopleResults.isEmpty()
                ) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No TMDB matches found. Try adjusting your search or filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Pagination Load More
                if (state.hasMore) {
                    item(key = "load_more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isLoadingMore) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            } else {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    modifier = Modifier.testTag("movies_search_load_more")
                                ) {
                                    Text("Load More (Page ${state.page + 1} of ${state.totalPages})")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFiltersSheet) {
        val activeGenres = if (state.filter.category == MoviesSearchCategory.TV) tvGenres else movieGenres
        MoviesFiltersBottomSheet(
            initialFilter = state.filter,
            genres = activeGenres,
            onDismiss = { showFiltersSheet = false },
            onApply = { updated ->
                showFiltersSheet = false
                onApplyFilter(updated)
            }
        )
    }
}

@Composable
private fun SearchMediaRow(item: TmdbMediaSummary, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("search_media_${item.uniqueKey}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmdbAsyncArtwork(
                imageUrl = TmdbImageUrls.poster(item.posterPath),
                contentDescription = item.title,
                fallbackIcon = if (item.mediaType == TmdbMediaType.TV) Icons.Outlined.Tv else Icons.Outlined.Movie,
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    append(item.mediaType.label)
                    if (item.displayYear.isNotBlank()) append(" • ${item.displayYear}")
                    if (item.originalLanguage.isNotBlank()) append(" • ${item.originalLanguage.uppercase()}")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (item.overview.isNotBlank()) {
                    Text(
                        text = item.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (item.voteAverage > 0.0) RatingPill(item.voteAverage)
        }
    }
}

@Composable
private fun SearchPersonRow(person: TmdbPersonSummary, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmdbAsyncArtwork(
                imageUrl = TmdbImageUrls.profile(person.profilePath),
                contentDescription = person.name,
                fallbackIcon = Icons.Outlined.Person,
                modifier = Modifier.size(52.dp).clip(CircleShape)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                val sub = buildString {
                    if (person.knownForDepartment.isNotBlank()) append(person.knownForDepartment)
                    if (person.knownForTitles.isNotEmpty()) {
                        if (isNotEmpty()) append(" • ")
                        append(person.knownForTitles.take(2).joinToString(", "))
                    }
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MoviesFiltersBottomSheet(
    initialFilter: MoviesSearchFilter,
    genres: Map<Int, String>,
    onDismiss: () -> Unit,
    onApply: (MoviesSearchFilter) -> Unit
) {
    var draft by remember(initialFilter) { mutableStateOf(initialFilter) }
    var yearInput by remember(initialFilter) { mutableStateOf(initialFilter.year?.toString().orEmpty()) }
    val ratingOptions = listOf(0f to "Any", 6f to "6+", 7f to "7+", 8f to "8+")
    val languageOptions = listOf(null to "Any", "en" to "EN", "hi" to "HI", "te" to "TE", "ta" to "TA", "ml" to "ML", "kn" to "KN")
    val countryOptions = listOf(null to "Any", "IN" to "India", "US" to "USA", "GB" to "UK", "KR" to "Korea", "JP" to "Japan")

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Filters & Sorting",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
            item {
                Text("Sort By", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoviesSortOption.entries.forEach { sort ->
                        FilterChip(
                            selected = draft.sortOption == sort,
                            onClick = { draft = draft.copy(sortOption = sort) },
                            label = { Text(sort.label) }
                        )
                    }
                }
            }
            if (genres.isNotEmpty()) {
                item {
                    Text("Genre", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.genreId == null,
                            onClick = { draft = draft.copy(genreId = null) },
                            label = { Text("Any") }
                        )
                        genres.entries.take(18).forEach { (id, name) ->
                            FilterChip(
                                selected = draft.genreId == id,
                                onClick = { draft = draft.copy(genreId = if (draft.genreId == id) null else id) },
                                label = { Text(name) }
                            )
                        }
                    }
                }
            }
            item {
                Text("Release Year", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = yearInput,
                    onValueChange = { raw -> yearInput = raw.filter(Char::isDigit).take(4) },
                    placeholder = { Text("e.g. 2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Text("Minimum TMDB Rating", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ratingOptions.forEach { (value, label) ->
                        FilterChip(
                            selected = (draft.minRating ?: 0f) == value,
                            onClick = { draft = draft.copy(minRating = value.takeIf { it > 0f }) },
                            label = { Text(label) }
                        )
                    }
                }
            }
            item {
                Text("Original Language", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    languageOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = draft.originalLanguage == code,
                            onClick = { draft = draft.copy(originalLanguage = code) },
                            label = { Text(label) }
                        )
                    }
                }
            }
            item {
                Text("Country of Origin", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    countryOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = draft.originCountry == code,
                            onClick = { draft = draft.copy(originCountry = code) },
                            label = { Text(label) }
                        )
                    }
                }
            }
            item {
                Text("Release Status", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoviesReleaseStatusFilter.entries.forEach { status ->
                        FilterChip(
                            selected = draft.releaseStatus == status,
                            onClick = { draft = draft.copy(releaseStatus = status) },
                            label = { Text(status.label) }
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            yearInput = ""
                            draft = draft.clearFiltersKeepingCategoryAndQuery()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset") }
                    Button(
                        onClick = {
                            val parsedYear = yearInput.toIntOrNull()?.takeIf { it in 1888..2100 }
                            onApply(draft.copy(year = parsedYear))
                        },
                        modifier = Modifier.weight(1f).testTag("apply_movies_filters_button")
                    ) { Text("Apply") }
                }
            }
        }
    }
}
