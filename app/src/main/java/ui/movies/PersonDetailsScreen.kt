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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import domain.movies.TmdbDisplayFormatters
import domain.movies.TmdbImageUrls
import domain.movies.TmdbMediaType
import domain.movies.TmdbPersonCredit
import domain.movies.TmdbPersonDetails

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonDetailsScreen(
    personId: Int,
    state: MoviesLoadState<TmdbPersonDetails>?,
    onLoad: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectMedia: (TmdbMediaType, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(personId) {
        if (state == null || state is MoviesLoadState.Idle) onLoad(false)
    }

    var expandBio by remember(personId) { mutableStateOf(false) }
    val isRefreshing = (state as? MoviesLoadState.Content)?.isRefreshing == true

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("person_details_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = (state as? MoviesLoadState.Content)?.data?.name ?: "Actor Profile",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { onLoad(true) },
            modifier = Modifier.fillMaxSize()
        ) {
            when (state) {
                null, is MoviesLoadState.Idle, is MoviesLoadState.Loading -> MoviesLoadingView("Loading actor profile…")
                is MoviesLoadState.Error -> MoviesErrorView(message = state.message, onRetry = { onLoad(true) })
                is MoviesLoadState.Content -> {
                    val person = state.data
                    val knownFor = remember(person) {
                        (person.castCredits + person.crewCredits)
                            .distinctBy { it.mediaType to it.id }
                            .sortedByDescending { it.popularity }
                            .take(12)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 160.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize().testTag("person_details_list")
                    ) {
                        item(key = "header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TmdbAsyncArtwork(
                                    imageUrl = TmdbImageUrls.profile(person.profilePath, highRes = true),
                                    contentDescription = person.name,
                                    fallbackIcon = Icons.Outlined.Person,
                                    modifier = Modifier
                                        .size(112.dp)
                                        .clip(CircleShape)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = person.name,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    if (person.knownForDepartment.isNotBlank()) {
                                        Text(
                                            text = person.knownForDepartment,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (!person.birthday.isNullOrBlank()) {
                                        Text(
                                            text = "Born: ${TmdbDisplayFormatters.formatDate(person.birthday)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!person.deathday.isNullOrBlank()) {
                                        Text(
                                            text = "Died: ${TmdbDisplayFormatters.formatDate(person.deathday)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (person.placeOfBirth.isNotBlank()) {
                                        Text(
                                            text = person.placeOfBirth,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (person.biography.isNotBlank()) {
                            item(key = "bio") {
                                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                    Text(
                                        text = "Biography",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = person.biography,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = if (expandBio) Int.MAX_VALUE else 5,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (person.biography.length > 260) {
                                        TextButton(onClick = { expandBio = !expandBio }) {
                                            Text(if (expandBio) "Show Less" else "Read More")
                                        }
                                    }
                                }
                            }
                        }

                        if (knownFor.isNotEmpty()) {
                            item(key = "known_for") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MoviesSectionHeader(title = "Known For")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(knownFor, key = { "kf_${it.uniqueKey}" }) { credit ->
                                            CreditPosterCard(
                                                credit = credit,
                                                onClick = { onSelectMedia(credit.mediaType, credit.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (person.castCredits.isNotEmpty()) {
                            item(key = "cast_header") {
                                MoviesSectionHeader(
                                    title = "Acting Credits",
                                    subtitle = "${person.castCredits.size} movies & TV series"
                                )
                            }
                            items(person.castCredits.take(40), key = { "p_cast_${it.uniqueKey}" }) { credit ->
                                CreditListRow(
                                    credit = credit,
                                    onClick = { onSelectMedia(credit.mediaType, credit.id) }
                                )
                            }
                        }

                        if (person.crewCredits.isNotEmpty()) {
                            item(key = "crew_header") {
                                MoviesSectionHeader(
                                    title = "Crew & Directing Credits",
                                    subtitle = "${person.crewCredits.size} projects"
                                )
                            }
                            items(person.crewCredits.take(30), key = { "p_crew_${it.uniqueKey}" }) { credit ->
                                CreditListRow(
                                    credit = credit,
                                    onClick = { onSelectMedia(credit.mediaType, credit.id) }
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
private fun CreditPosterCard(
    credit: TmdbPersonCredit,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(116.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        TmdbAsyncArtwork(
            imageUrl = TmdbImageUrls.poster(credit.posterPath),
            contentDescription = credit.title,
            fallbackIcon = if (credit.mediaType == TmdbMediaType.TV) Icons.Outlined.Tv else Icons.Outlined.Movie,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = credit.title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (credit.roleLabel.isNotBlank()) {
            Text(
                text = credit.roleLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CreditListRow(
    credit: TmdbPersonCredit,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmdbAsyncArtwork(
                imageUrl = TmdbImageUrls.poster(credit.posterPath),
                contentDescription = credit.title,
                fallbackIcon = if (credit.mediaType == TmdbMediaType.TV) Icons.Outlined.Tv else Icons.Outlined.Movie,
                modifier = Modifier
                    .width(44.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = credit.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildString {
                    append(credit.mediaType.label)
                    val year = credit.releaseDate?.take(4).orEmpty()
                    if (year.isNotBlank()) append(" • $year")
                    if (credit.roleLabel.isNotBlank()) append(" • ${credit.roleLabel}")
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (credit.voteAverage > 0.0) {
                RatingPill(voteAverage = credit.voteAverage)
            }
        }
    }
}
