package domain.playlistimport

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Strictly validates playlist URLs and shared text from Spotify, YouTube Music, and YouTube.
 * Uses an explicit HTTPS host allowlist and strict playlist identifier validation so arbitrary
 * or malformed URLs are safely rejected before any network request is made.
 */
object PlaylistImportUrlParser {

    private val SPOTIFY_HOSTS = setOf(
        "open.spotify.com",
        "play.spotify.com",
        "spotify.com",
        "www.spotify.com"
    )

    private val YOUTUBE_MUSIC_HOSTS = setOf(
        "music.youtube.com"
    )

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "youtu.be"
    )

    private val SPOTIFY_PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9]{10,40}$")
    private val YOUTUBE_PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9_-]{10,120}$")
    private val URL_EXTRACT_REGEX = Regex(
        pattern = "(https?://[^\\s<>\"']+)|(spotify:playlist:[A-Za-z0-9]{10,40})",
        option = RegexOption.IGNORE_CASE
    )
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', ')', ']', '}', '!', '?', '"', '\'')

    /**
     * Extracts the first supported playlist URL from free-form text (e.g., Android share sheets)
     * or returns null if none is present.
     */
    fun extractCandidateUrlFromSharedText(sharedText: String?): String? {
        if (sharedText.isNullOrBlank()) return null
        val matches = URL_EXTRACT_REGEX.findAll(sharedText)
        for (match in matches) {
            val cleaned = match.value.trim().trimEnd(*TRAILING_PUNCTUATION)
            if (parse(cleaned) is PlaylistImportResult.Success) {
                return cleaned
            }
        }
        return null
    }

    /**
     * Parses and strictly validates a playlist URL or Spotify playlist URI.
     */
    fun parse(rawInput: String?): PlaylistImportResult<ParsedPlaylistUrl> {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("Paste a Spotify, YouTube Music, or YouTube playlist link.")
            )
        }

        // If user pasted a full share message containing a link, extract the embedded URL cleanly.
        val candidate = if (trimmed.contains(' ') || trimmed.contains('\n')) {
            URL_EXTRACT_REGEX.find(trimmed)?.value?.trimEnd(*TRAILING_PUNCTUATION) ?: trimmed
        } else {
            trimmed.trimEnd(*TRAILING_PUNCTUATION)
        }

        // Handle Spotify URI syntax: spotify:playlist:{id}
        if (candidate.startsWith("spotify:playlist:", ignoreCase = true)) {
            val id = candidate.substringAfter("spotify:playlist:", "").substringBefore('?').trim()
            if (!SPOTIFY_PLAYLIST_ID_REGEX.matches(id)) {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.InvalidUrl("The Spotify playlist ID appears incomplete or invalid.")
                )
            }
            return PlaylistImportResult.Success(
                ParsedPlaylistUrl(
                    provider = PlaylistImportProvider.SPOTIFY,
                    playlistId = id,
                    canonicalUrl = "https://open.spotify.com/playlist/$id",
                    rawInput = trimmed
                )
            )
        }

        val normalizedSchemeCandidate = if (
            !candidate.startsWith("http://", ignoreCase = true) &&
            !candidate.startsWith("https://", ignoreCase = true) &&
            (candidate.startsWith("open.spotify.com/", ignoreCase = true) ||
                candidate.startsWith("music.youtube.com/", ignoreCase = true) ||
                candidate.startsWith("youtube.com/", ignoreCase = true) ||
                candidate.startsWith("www.youtube.com/", ignoreCase = true) ||
                candidate.startsWith("m.youtube.com/", ignoreCase = true) ||
                candidate.startsWith("youtu.be/", ignoreCase = true))
        ) {
            "https://$candidate"
        } else {
            candidate
        }

        val uri = runCatching { URI(normalizedSchemeCandidate) }.getOrNull()
            ?: return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("This link could not be parsed. Check the URL and try again.")
            )

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https" && scheme != "http") {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("Only HTTPS playlist links from Spotify, YouTube Music, and YouTube are supported.")
            )
        }

        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isBlank()) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("The pasted link is missing a valid domain.")
            )
        }

        return when {
            host in SPOTIFY_HOSTS -> parseSpotifyUri(uri, trimmed)
            host in YOUTUBE_MUSIC_HOSTS -> parseYouTubeUri(uri, PlaylistImportProvider.YOUTUBE_MUSIC, trimmed)
            host in YOUTUBE_HOSTS -> parseYouTubeUri(uri, PlaylistImportProvider.YOUTUBE, trimmed)
            host == "spotify.link" || host == "spoti.fi" -> PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl(
                    "Shortened Spotify links cannot be inspected directly. Open the link and copy the full open.spotify.com/playlist/... URL."
                )
            )
            else -> PlaylistImportResult.Failure(
                PlaylistImportError.UnsupportedProvider(
                    "Unsupported host \"$host\". Supported providers: Spotify, YouTube Music, and YouTube."
                )
            )
        }
    }

    /**
     * Quick provider detection helper for live UI badge display while typing/pasting.
     */
    fun detectProviderOrNull(rawInput: String?): PlaylistImportProvider? {
        return when (val result = parse(rawInput)) {
            is PlaylistImportResult.Success -> result.data.provider
            is PlaylistImportResult.Failure -> null
        }
    }

    private fun parseSpotifyUri(uri: URI, rawInput: String): PlaylistImportResult<ParsedPlaylistUrl> {
        val segments = uri.path.orEmpty()
            .split('/')
            .filter { it.isNotBlank() }

        // Support:
        // /playlist/{id}
        // /intl-en/playlist/{id}
        // /user/{userId}/playlist/{id}
        // /embed/playlist/{id}
        val playlistKeywordIdx = segments.indexOfFirst { it.equals("playlist", ignoreCase = true) }
        if (playlistKeywordIdx < 0 || playlistKeywordIdx + 1 >= segments.size) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("Please paste a Spotify playlist link (open.spotify.com/playlist/...).")
            )
        }
        val playlistId = segments[playlistKeywordIdx + 1].trim()
        if (!SPOTIFY_PLAYLIST_ID_REGEX.matches(playlistId)) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("The Spotify playlist identifier is invalid.")
            )
        }
        return PlaylistImportResult.Success(
            ParsedPlaylistUrl(
                provider = PlaylistImportProvider.SPOTIFY,
                playlistId = playlistId,
                canonicalUrl = "https://open.spotify.com/playlist/$playlistId",
                rawInput = rawInput
            )
        )
    }

    private fun parseYouTubeUri(
        uri: URI,
        provider: PlaylistImportProvider,
        rawInput: String
    ): PlaylistImportResult<ParsedPlaylistUrl> {
        val queryParams = parseQueryParameters(uri.rawQuery)
        val listParam = queryParams["list"]?.trim().orEmpty()

        if (listParam.isEmpty()) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl(
                    "This ${provider.displayName} link does not include a playlist ID (?list=...)."
                )
            )
        }

        // Reject ephemeral watch-later / unsupported single-video radio mixes that are private or malformed
        if (!YOUTUBE_PLAYLIST_ID_REGEX.matches(listParam)) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.InvalidUrl("The ${provider.displayName} playlist ID format is invalid.")
            )
        }

        val canonicalBase = if (provider == PlaylistImportProvider.YOUTUBE_MUSIC) {
            "https://music.youtube.com/playlist?list=$listParam"
        } else {
            "https://www.youtube.com/playlist?list=$listParam"
        }

        return PlaylistImportResult.Success(
            ParsedPlaylistUrl(
                provider = provider,
                playlistId = listParam,
                canonicalUrl = canonicalBase,
                rawInput = rawInput
            )
        )
    }

    private fun parseQueryParameters(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0 && idx + 1 < pair.length) pair.substring(idx + 1) else ""
            val decodedKey = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
            val decodedVal = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
            if (decodedKey.isNotBlank()) {
                result[decodedKey] = decodedVal
            }
        }
        return result
    }
}
