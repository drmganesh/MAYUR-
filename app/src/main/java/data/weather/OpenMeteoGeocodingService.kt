package data.weather

import domain.weather.IndianStateOrUt
import domain.weather.WeatherLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Public Open-Meteo Geocoding client (`https://geocoding-api.open-meteo.com/v1/search`)
 * strictly scoped to India (`countryCode=IN`) for manual location selection.
 *
 * Privacy & Rate-Limit Guarantees:
 * - Zero GPS, zero location permissions, zero IP geolocation, zero API keys required.
 * - Always passes `countryCode=IN` and validates returned `country_code` is India.
 * - Uses bounded in-memory query caching to respect Open-Meteo's free non-commercial rate limits.
 * - Supports all 28 Indian States, 8 Union Territories, cities, towns, districts, and smaller places,
 *   including disambiguation of similarly named places across different states.
 */
class OpenMeteoGeocodingService(
    private val transport: WeatherHttpTransport = defaultTransport(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class CachedSearch(
        val fetchedAtEpochMs: Long,
        val rawResults: List<WeatherLocation>
    )

    private val queryCache = ConcurrentHashMap<String, CachedSearch>()

    companion object {
        const val GEOCODING_ENDPOINT = "https://geocoding-api.open-meteo.com/v1/search"
        const val INDIA_COUNTRY_CODE = "IN"
        const val DEFAULT_LANGUAGE = "en"
        const val DEFAULT_RESULT_COUNT = 25
        const val CACHE_TTL_MS = 10L * 60L * 1000L
        private const val MAX_CACHE_ENTRIES = 48

        private val sharedHttpClient: OkHttpClient by lazy {
            val builder = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
            util.SecureUrlValidator.applyMayurNetworkSecurity(
                builder = builder,
                allowHttp = false,
                allowPrivateHosts = false,
                allowedHosts = setOf("geocoding-api.open-meteo.com")
            )
            builder.build().also {
                data.network.InternetActivityProtectionController.registerBackgroundHttpClient(it)
            }
        }

        private fun defaultTransport(): WeatherHttpTransport {
            return WeatherHttpTransport { url ->
                val safeUrl = util.SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = url,
                    allowHttp = false,
                    allowPrivateHosts = false
                ) ?: throw IOException("Rejected unsafe Open-Meteo geocoding URL")
                val request = Request.Builder()
                    .url(safeUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", "MAYUR-Android/${com.example.BuildConfig.VERSION_NAME}")
                    .get()
                    .build()
                sharedHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Open-Meteo Geocoding HTTP ${response.code}")
                    }
                    val text = util.SecureUrlValidator.readBoundedString(
                        body = response.body,
                        maxBytes = 512L * 1024L
                    )
                    if (text.isBlank()) throw IOException("Empty Open-Meteo geocoding response")
                    text
                }
            }
        }

        fun buildSearchUrl(
            query: String,
            count: Int = DEFAULT_RESULT_COUNT,
            language: String = DEFAULT_LANGUAGE
        ): String {
            val cleanQuery = query.trim().take(120)
            return GEOCODING_ENDPOINT.toHttpUrl().newBuilder()
                .addQueryParameter("name", cleanQuery)
                .addQueryParameter("count", count.coerceIn(1, 100).toString())
                .addQueryParameter("language", language.ifBlank { DEFAULT_LANGUAGE })
                .addQueryParameter("format", "json")
                .addQueryParameter("countryCode", INDIA_COUNTRY_CODE)
                .build()
                .toString()
        }

        internal fun splitQueryAndQualifier(rawQuery: String): Pair<String, String?> {
            val trimmed = rawQuery.trim()
            val commaIdx = trimmed.indexOf(',')
            if (commaIdx <= 0) return trimmed to null
            val primary = trimmed.substring(0, commaIdx).trim()
            val qualifier = trimmed.substring(commaIdx + 1)
                .replace(", India", "", ignoreCase = true)
                .replace("India", "", ignoreCase = true)
                .trim()
                .trim(',', ' ')
                .takeIf { it.isNotEmpty() }
            return (primary.ifEmpty { trimmed }) to qualifier
        }

        fun parseGeocodingJson(
            rawJson: String,
            stateFilter: IndianStateOrUt? = null,
            regionQualifier: String? = null
        ): List<WeatherLocation> {
            val root = JSONObject(rawJson)
            val results = root.optJSONArray("results") ?: return emptyList()
            val parsed = mutableListOf<WeatherLocation>()

            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val countryCode = item.optString("country_code", "").trim()
                if (!countryCode.equals(INDIA_COUNTRY_CODE, ignoreCase = true)) {
                    continue
                }

                val name = item.optString("name", "").trim()
                val lat = item.optDouble("latitude", Double.NaN)
                val lon = item.optDouble("longitude", Double.NaN)
                if (name.isEmpty() || lat.isNaN() || lon.isNaN()) continue
                if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue

                val openMeteoId = if (item.has("id") && !item.isNull("id")) item.optLong("id", -1L).takeIf { it > 0L } else null
                val rawAdmin1 = item.optString("admin1", "").trim()
                val rawAdmin2 = item.optString("admin2", "").trim()
                val rawAdmin3 = item.optString("admin3", "").trim()

                val resolvedRegion = IndianStateOrUt.fromAdminName(rawAdmin1)
                    ?: IndianStateOrUt.fromAdminName(name).takeIf { it?.isUnionTerritory == true }
                val normalizedState = resolvedRegion?.displayName ?: rawAdmin1

                val district = when {
                    rawAdmin2.isNotBlank() && !rawAdmin2.equals(normalizedState, ignoreCase = true) -> rawAdmin2
                    rawAdmin3.isNotBlank() && !rawAdmin3.equals(name, ignoreCase = true) -> rawAdmin3
                    else -> null
                }

                val country = item.optString("country", "").trim().ifEmpty { "India" }
                val elevation = if (item.has("elevation") && !item.isNull("elevation")) {
                    item.optDouble("elevation", Double.NaN).takeIf { !it.isNaN() }
                } else null
                val timezone = item.optString("timezone", "").trim().ifEmpty {
                    OpenMeteoWeatherService.TIMEZONE
                }

                val location = WeatherLocation(
                    id = WeatherLocation.canonicalIdFor(
                        openMeteoId = openMeteoId,
                        name = name,
                        state = normalizedState,
                        latitude = lat,
                        longitude = lon
                    ),
                    name = name,
                    district = district,
                    state = normalizedState,
                    country = country,
                    countryCode = INDIA_COUNTRY_CODE,
                    latitude = lat,
                    longitude = lon,
                    timezone = timezone,
                    elevationMeters = elevation,
                    isPreset = false
                )

                val isDuplicate = parsed.any { existing ->
                    existing.name.equals(location.name, ignoreCase = true) &&
                        IndianStateOrUt.normalizeAdminName(existing.state) ==
                        IndianStateOrUt.normalizeAdminName(location.state) &&
                        (existing.district.orEmpty().equals(location.district.orEmpty(), ignoreCase = true)) &&
                        abs(existing.latitude - location.latitude) < 0.02 &&
                        abs(existing.longitude - location.longitude) < 0.02
                }
                if (!isDuplicate) {
                    parsed += location
                }
            }

            return filterAndRankLocations(
                locations = parsed,
                stateFilter = stateFilter,
                regionQualifier = regionQualifier
            )
        }

        fun filterAndRankLocations(
            locations: List<WeatherLocation>,
            stateFilter: IndianStateOrUt? = null,
            regionQualifier: String? = null
        ): List<WeatherLocation> {
            var filtered = locations

            if (stateFilter != null) {
                filtered = filtered.filter { loc ->
                    stateFilter.matchesAdmin(loc.state, loc.name)
                }
            }

            if (!regionQualifier.isNullOrBlank()) {
                val qualifierState = IndianStateOrUt.fromAdminName(regionQualifier)
                val normQualifier = IndianStateOrUt.normalizeAdminName(regionQualifier)
                val qualifierMatches = filtered.filter { loc ->
                    if (qualifierState != null) {
                        qualifierState.matchesAdmin(loc.state, loc.name)
                    } else {
                        IndianStateOrUt.normalizeAdminName(loc.state).contains(normQualifier) ||
                            IndianStateOrUt.normalizeAdminName(loc.district.orEmpty()).contains(normQualifier)
                    }
                }
                if (qualifierMatches.isNotEmpty()) {
                    filtered = qualifierMatches
                }
            }

            return filtered
        }
    }

    suspend fun searchLocations(
        query: String,
        stateFilter: IndianStateOrUt? = null,
        count: Int = DEFAULT_RESULT_COUNT
    ): Result<List<WeatherLocation>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val effectiveInput = when {
            trimmed.length >= 2 -> trimmed
            trimmed.isEmpty() && stateFilter != null -> stateFilter.displayName
            else -> return@withContext Result.success(emptyList())
        }

        val (primaryQuery, commaQualifier) = splitQueryAndQualifier(effectiveInput)
        val effectiveStateFilter = stateFilter
            ?: commaQualifier?.let { IndianStateOrUt.fromAdminName(it) }

        runCatching {
            val requestCount = if (effectiveStateFilter != null) maxOf(count, 30) else count
            val rawResults = fetchUncachedOrCached(primaryQuery, requestCount)
            val matched = filterAndRankLocations(
                locations = rawResults,
                stateFilter = effectiveStateFilter,
                regionQualifier = commaQualifier
            )
            if (matched.isNotEmpty() || commaQualifier == null) {
                matched
            } else {
                val fallbackRaw = fetchUncachedOrCached(effectiveInput, requestCount)
                filterAndRankLocations(
                    locations = fallbackRaw,
                    stateFilter = stateFilter,
                    regionQualifier = null
                )
            }
        }
    }

    private fun fetchUncachedOrCached(query: String, count: Int): List<WeatherLocation> {
        val now = clockEpochMs()
        val cacheKey = "${query.lowercase(Locale.US)}#$count"
        val cached = queryCache[cacheKey]
        if (cached != null && (now - cached.fetchedAtEpochMs) in 0L until CACHE_TTL_MS) {
            return cached.rawResults
        }

        val url = buildSearchUrl(query = query, count = count)
        val body = transport.fetchUrl(url)
        val parsed = parseGeocodingJson(rawJson = body)

        if (queryCache.size >= MAX_CACHE_ENTRIES) {
            queryCache.clear()
        }
        queryCache[cacheKey] = CachedSearch(fetchedAtEpochMs = now, rawResults = parsed)
        return parsed
    }

    fun clearCache() {
        queryCache.clear()
    }
}
