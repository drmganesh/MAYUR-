package ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.weather.IndianStateOrUt
import domain.weather.LocationSearchState
import domain.weather.WeatherLocation
import ui.theme.EditorialColors
import kotlin.math.roundToInt

private val QUICK_INDIA_SEARCH_EXAMPLES = listOf(
    "Bhubaneswar, Odisha",
    "Baripada, Odisha",
    "Mumbai, Maharashtra",
    "Bengaluru, Karnataka",
    "Chennai, Tamil Nadu",
    "Guwahati, Assam",
    "Leh, Ladakh",
    "Port Blair, Andaman and Nicobar Islands"
)

@Composable
fun IndiaWeatherLocationSelectorDialog(
    initialSelectedLocation: WeatherLocation,
    searchState: LocationSearchState,
    isSignedIn: Boolean,
    colors: EditorialColors,
    onSearch: (query: String, stateFilter: IndianStateOrUt?) -> Unit,
    onClearSearch: () -> Unit,
    onSaveLocation: (WeatherLocation) -> Unit,
    onRequestSignIn: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = {
            onClearSearch()
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        IndiaWeatherLocationSelectorContent(
            initialSelectedLocation = initialSelectedLocation,
            searchState = searchState,
            isSignedIn = isSignedIn,
            colors = colors,
            onSearch = onSearch,
            onClearSearch = onClearSearch,
            onSaveLocation = { loc ->
                onClearSearch()
                onSaveLocation(loc)
            },
            onRequestSignIn = onRequestSignIn,
            onCancel = {
                onClearSearch()
                onDismiss()
            }
        )
    }
}

@Composable
fun IndiaWeatherLocationSelectorContent(
    initialSelectedLocation: WeatherLocation,
    searchState: LocationSearchState,
    isSignedIn: Boolean,
    colors: EditorialColors,
    onSearch: (query: String, stateFilter: IndianStateOrUt?) -> Unit,
    onClearSearch: () -> Unit,
    onSaveLocation: (WeatherLocation) -> Unit,
    onRequestSignIn: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCancel)

    val keyboardController = LocalSoftwareKeyboardController.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedStateId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedState: IndianStateOrUt? = remember(selectedStateId) {
        IndianStateOrUt.fromId(selectedStateId)
    }
    var showStatePicker by rememberSaveable { mutableStateOf(false) }
    var candidateLocation by remember(initialSelectedLocation.id) {
        mutableStateOf<WeatherLocation?>(null)
    }

    LaunchedEffect(searchQuery, selectedState) {
        val trimmed = searchQuery.trim()
        if (trimmed.length >= 2 || (trimmed.isEmpty() && selectedState != null)) {
            onSearch(trimmed, selectedState)
        } else {
            onClearSearch()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("india_location_selector_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Select India Location",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "All 28 States & 8 Union Territories • Manual search (No GPS)",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("india_location_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close location selector",
                        tint = colors.textPrimary
                    )
                }
            }

            // Search + State/UT Filter Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("india_location_search_field"),
                    placeholder = {
                        Text(
                            text = "Search any city, town, district, or place in India",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 13.sp,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search India locations",
                            tint = colors.accentStrong
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("india_location_search_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search query",
                                    tint = colors.textSecondary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboardController?.hide()
                            val trimmed = searchQuery.trim()
                            if (trimmed.length >= 2 || selectedState != null) {
                                onSearch(trimmed, selectedState)
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentStrong,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        cursorColor = colors.accentStrong
                    )
                )

                // State / Union Territory Selector Row
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selectedState != null) colors.surfaceTinted else colors.surface,
                    border = BorderStroke(
                        1.dp,
                        if (selectedState != null) colors.accentStrong.copy(alpha = 0.55f) else colors.cardBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showStatePicker = true }
                        .testTag("india_state_filter_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = "Filter by state or union territory",
                            tint = colors.accentStrong,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "State / Union Territory",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                            Text(
                                text = selectedState?.let { "${it.displayName} (${it.categoryLabel})" }
                                    ?: "All India (28 States & 8 Union Territories)",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selectedState != null) {
                            TextButton(
                                onClick = { selectedStateId = null },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("india_state_filter_clear")
                            ) {
                                Text(
                                    text = "Clear",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = colors.accentStrong
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Open state and union territory picker",
                                tint = colors.textSecondary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Search Results / Examples / States List
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("india_location_results_list"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (searchState) {
                    is LocationSearchState.Idle -> {
                        item(key = "quick_examples_header") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "TRY SEARCHING ANYWHERE IN INDIA",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    color = colors.textMuted
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    QUICK_INDIA_SEARCH_EXAMPLES.forEach { example ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = colors.surface,
                                            border = BorderStroke(1.dp, colors.cardBorder),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    selectedStateId = null
                                                    searchQuery = example
                                                }
                                                .testTag("india_quick_example_${example.lowercase().replace(Regex("[^a-z0-9]+"), "_")}")
                                        ) {
                                            Text(
                                                text = example,
                                                fontFamily = PlusJakartaFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                color = colors.textPrimary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.surface,
                                    border = BorderStroke(1.dp, colors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Public,
                                            contentDescription = "All India geocoding",
                                            tint = colors.accentStrong,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Type at least 2 characters to search cities, towns, districts, and smaller places across India, or pick a State / Union Territory filter above to narrow similarly named places.",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 12.5.sp,
                                            lineHeight = 18.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is LocationSearchState.Loading -> {
                        item(key = "search_loading") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.2.dp,
                                        color = colors.accentStrong
                                    )
                                    Text(
                                        text = "Searching India locations via Open-Meteo...",
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 13.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    is LocationSearchState.Error -> {
                        item(key = "search_error") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("india_search_error_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudOff,
                                            contentDescription = "Search unavailable",
                                            tint = colors.accentStrong,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = if (searchState.isOffline) "Offline — Location search unavailable" else "Unable to search locations",
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = colors.textPrimary
                                        )
                                    }
                                    Text(
                                        text = searchState.message,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 12.5.sp,
                                        color = colors.textSecondary
                                    )
                                    TextButton(
                                        onClick = { onSearch(searchQuery.trim(), selectedState) },
                                        modifier = Modifier.testTag("india_search_retry_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = colors.accentStrong,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Retry Search",
                                            fontFamily = PlusJakartaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.accentStrong
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is LocationSearchState.Empty -> {
                        item(key = "search_empty") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("india_search_empty_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "No matching India locations found",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = if (searchState.stateFilter != null) {
                                            "No places matched \"${searchState.query}\" in ${searchState.stateFilter.displayName}. Try clearing the State/UT filter or searching a nearby town or district."
                                        } else {
                                            "Try searching with a town, city, or district name in India (for example: \"Bhubaneswar, Odisha\" or \"Leh, Ladakh\")."
                                        },
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 12.5.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    is LocationSearchState.Results -> {
                        item(key = "results_count_header") {
                            Text(
                                text = "${searchState.items.size} INDIA ${if (searchState.items.size == 1) "LOCATION" else "LOCATIONS"} FOUND",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 0.8.sp,
                                color = colors.textMuted
                            )
                        }
                        items(
                            items = searchState.items,
                            key = { it.id }
                        ) { loc ->
                            val isChosen = candidateLocation?.isSamePlace(loc) == true ||
                                (candidateLocation == null && initialSelectedLocation.isSamePlace(loc))
                            IndiaSearchResultRow(
                                location = loc,
                                isSelected = isChosen,
                                colors = colors,
                                onClick = {
                                    candidateLocation = loc
                                    keyboardController?.hide()
                                }
                            )
                        }
                    }
                }
            }

            // Selected Location Preview + Save / Cancel Action Footer
            val previewLocation = candidateLocation ?: initialSelectedLocation
            Surface(
                color = colors.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectedLocationPreviewCard(
                        location = previewLocation,
                        isNewSelection = candidateLocation != null,
                        colors = colors
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onCancel,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("india_location_cancel_button")
                        ) {
                            Text(
                                text = "Cancel",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = colors.textPrimary
                            )
                        }

                        Button(
                            onClick = {
                                if (!isSignedIn) {
                                    onRequestSignIn()
                                } else {
                                    onSaveLocation(previewLocation)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentStrong,
                                contentColor = colors.onAccentStrong
                            ),
                            modifier = Modifier
                                .weight(1.35f)
                                .heightIn(min = 48.dp)
                                .testTag("india_location_save_button")
                        ) {
                            if (!isSignedIn) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Sign In to Save",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            } else {
                                Text(
                                    text = "Save Location",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Local privacy guarantee",
                            tint = colors.accentStrong,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Stored only on your device • Powered by Open-Meteo (non-commercial)",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showStatePicker) {
        IndianStateOrUtPickerDialog(
            selected = selectedState,
            colors = colors,
            onSelect = { region ->
                selectedStateId = region?.id
                showStatePicker = false
            },
            onDismiss = { showStatePicker = false }
        )
    }
}

@Composable
private fun IndiaSearchResultRow(
    location: WeatherLocation,
    isSelected: Boolean,
    colors: EditorialColors,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) colors.surfaceTinted else colors.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) colors.accentStrong else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("india_search_result_${location.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) colors.accentStrong else colors.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = if (isSelected) colors.onAccentStrong else colors.accentStrong,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = location.name,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = location.administrativeSubtitle,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 12.5.sp,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = location.coordinatesLabel,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = colors.textMuted
                    )
                    location.elevationMeters?.let { elev ->
                        Text(
                            text = "• ${elev.roundToInt()} m",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected location",
                    tint = colors.accentStrong,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectedLocationPreviewCard(
    location: WeatherLocation,
    isNewSelection: Boolean,
    colors: EditorialColors
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceTinted.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("india_selected_location_preview")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = colors.accentStrong,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (isNewSelection) "SELECTED PREVIEW" else "CURRENT LOCATION",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 0.7.sp,
                    color = colors.accentStrong
                )
                Text(
                    text = "• ${location.coordinatesLabel}",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.5.sp,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                location.elevationMeters?.let { elev ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terrain,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "${elev.roundToInt()} m",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 10.5.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }
            Text(
                text = location.fullDisplayName,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${location.administrativeSubtitle} • ${location.timezone}",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun IndianStateOrUtPickerDialog(
    selected: IndianStateOrUt?,
    colors: EditorialColors,
    onSelect: (IndianStateOrUt?) -> Unit,
    onDismiss: () -> Unit
) {
    var filterText by rememberSaveable { mutableStateOf("") }

    val filteredStates = remember(filterText) {
        val q = filterText.trim()
        if (q.isEmpty()) IndianStateOrUt.STATES
        else IndianStateOrUt.STATES.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.shortCode.equals(q, ignoreCase = true) ||
                it.aliases.any { alias -> alias.contains(q, ignoreCase = true) }
        }
    }
    val filteredUts = remember(filterText) {
        val q = filterText.trim()
        if (q.isEmpty()) IndianStateOrUt.UNION_TERRITORIES
        else IndianStateOrUt.UNION_TERRITORIES.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.shortCode.equals(q, ignoreCase = true) ||
                it.aliases.any { alias -> alias.contains(q, ignoreCase = true) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 540.dp)
                .heightIn(max = 640.dp)
                .testTag("india_state_picker_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "State or Union Territory",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "28 States & 8 Union Territories of India",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("india_state_picker_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close state picker",
                            tint = colors.textPrimary
                        )
                    }
                }

                OutlinedTextField(
                    value = filterText,
                    onValueChange = { filterText = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "Filter states or union territories...",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 13.sp,
                            color = colors.textMuted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.accentStrong
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentStrong,
                        unfocusedBorderColor = colors.cardBorder,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        cursorColor = colors.accentStrong
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("india_state_picker_search")
                )

                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .testTag("india_state_picker_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = "all_india_option") {
                        StatePickerOptionRow(
                            title = "All India",
                            subtitle = "Search across all 28 States & 8 Union Territories",
                            isSelected = selected == null,
                            colors = colors,
                            testTag = "state_filter_all_india",
                            onClick = { onSelect(null) }
                        )
                    }

                    if (filteredStates.isNotEmpty()) {
                        item(key = "states_section_header") {
                            Text(
                                text = "STATES (${filteredStates.size})",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 0.8.sp,
                                color = colors.textMuted,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }
                        items(filteredStates, key = { it.id }) { state ->
                            StatePickerOptionRow(
                                title = state.displayName,
                                subtitle = "State • ${state.shortCode}",
                                isSelected = selected == state,
                                colors = colors,
                                testTag = "state_filter_${state.id}",
                                onClick = { onSelect(state) }
                            )
                        }
                    }

                    if (filteredUts.isNotEmpty()) {
                        item(key = "uts_section_header") {
                            Column {
                                HorizontalDivider(
                                    color = colors.cardBorder,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                                Text(
                                    text = "UNION TERRITORIES (${filteredUts.size})",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    color = colors.textMuted,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                        }
                        items(filteredUts, key = { it.id }) { ut ->
                            StatePickerOptionRow(
                                title = ut.displayName,
                                subtitle = "Union Territory • ${ut.shortCode}",
                                isSelected = selected == ut,
                                colors = colors,
                                testTag = "state_filter_${ut.id}",
                                onClick = { onSelect(ut) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatePickerOptionRow(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    colors: EditorialColors,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) colors.surfaceTinted else colors.surfaceElevated.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            if (isSelected) colors.accentStrong else colors.cardBorder.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected region",
                    tint = colors.accentStrong,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
