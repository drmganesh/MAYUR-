package data.playlistimport

import data.online.NewPipeInitializer
import data.online.OnlineTrackMapper
import domain.online.OnlineMusicProvider
import domain.playlistimport.ImportedPlaylistPreview
import domain.playlistimport.ImportedTrackCandidate
import domain.playlistimport.ParsedPlaylistUrl
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException

data class ExtractedYouTubeTrackItem(
    val url: String?,
    val title: String?,
    val uploaderName: String?,
    val durationSeconds: Long,
    val artworkUrl: String?,
    val isLive: Boolean = false,
    val isUnavailable: Boolean = false,
    val unavailableReason: String? = null
)

data class ExtractedYouTubePlaylistPage(
    val title: String = "",
    val creatorName: String = "",
    val artworkUrl: String? = null,
    val reportedTrackCount: Int = 0,
    val items: List<ExtractedYouTubeTrackItem> = emptyList(),
    val nextPageToken: Any? = null,
    val errorCount: Int = 0
)

/**
 * Abstraction over NewPipeExtractor playlist extraction so continuation paging,
 * unavailable videos, and error handling can be tested deterministically without live network calls.
 */
interface YouTubePlaylistDataSource {
    suspend fun fetchInitialPage(canonicalUrl: String): ExtractedYouTubePlaylistPage
    suspend fun fetchContinuationPage(canonicalUrl: String, nextPageToken: Any): ExtractedYouTubePlaylistPage
}

class NewPipeYouTubePlaylistDataSource : YouTubePlaylistDataSource {

    override suspend fun fetchInitialPage(canonicalUrl: String): ExtractedYouTubePlaylistPage =
        withContext(Dispatchers.IO) {
            NewPipeInitializer.ensureInitialized(null)
            val service = ServiceList.YouTube
            val info = PlaylistInfo.getInfo(service, canonicalUrl)
            val items = info.relatedItems.orEmpty().mapNotNull { mapStreamItem(it) }
            val nextPage = info.nextPage?.takeIf { Page.isValid(it) }
            ExtractedYouTubePlaylistPage(
                title = info.name.orEmpty().trim(),
                creatorName = info.uploaderName.orEmpty().trim(),
                artworkUrl = OnlineTrackMapper.selectBestArtworkUrl(info.thumbnails),
                reportedTrackCount = info.streamCount.coerceAtLeast(0L).toInt(),
                items = items,
                nextPageToken = nextPage,
                errorCount = info.errors?.size ?: 0
            )
        }

    override suspend fun fetchContinuationPage(
        canonicalUrl: String,
        nextPageToken: Any
    ): ExtractedYouTubePlaylistPage = withContext(Dispatchers.IO) {
        NewPipeInitializer.ensureInitialized(null)
        val service = ServiceList.YouTube
        val page = nextPageToken as? Page
            ?: throw IllegalArgumentException("Invalid continuation page token.")
        val more = PlaylistInfo.getMoreItems(service, canonicalUrl, page)
        val items = more.items.orEmpty().mapNotNull { mapStreamItem(it) }
        val next = more.nextPage?.takeIf { Page.isValid(it) }
        ExtractedYouTubePlaylistPage(
            items = items,
            nextPageToken = next,
            errorCount = more.errors?.size ?: 0
        )
    }

    private fun mapStreamItem(item: StreamInfoItem?): ExtractedYouTubeTrackItem? {
        if (item == null) return null
        val url = item.url?.trim()
        val title = item.name?.trim()
        val uploader = item.uploaderName?.trim()
        val isLive = item.streamType == StreamType.LIVE_STREAM ||
            item.streamType == StreamType.AUDIO_LIVE_STREAM
        val lowerTitle = title.orEmpty().lowercase()
        val deletedOrPrivateTitle = lowerTitle == "[deleted video]" ||
            lowerTitle == "[private video]" ||
            lowerTitle == "deleted video" ||
            lowerTitle == "private video"
        val isUnavailable = url.isNullOrBlank() || title.isNullOrBlank() || deletedOrPrivateTitle || isLive
        val reason = when {
            deletedOrPrivateTitle -> "Video is deleted or private."
            isLive -> "Live stream cannot be imported as a standard playlist track."
            url.isNullOrBlank() -> "Video link is unavailable."
            title.isNullOrBlank() -> "Missing track metadata."
            else -> null
        }
        return ExtractedYouTubeTrackItem(
            url = url,
            title = title,
            uploaderName = uploader,
            durationSeconds = item.duration,
            artworkUrl = OnlineTrackMapper.selectBestArtworkUrl(item.thumbnails),
            isLive = isLive,
            isUnavailable = isUnavailable,
            unavailableReason = reason
        )
    }
}

/**
 * Extracts YouTube & YouTube Music playlists via NewPipeExtractor independently of MAYUR's
 * Media3/ExoPlayer playback engine. Supports continuation pages for large playlists and handles
 * unavailable/private/region-restricted items gracefully without crashing.
 */
class YouTubePlaylistImporter(
    private val dataSource: YouTubePlaylistDataSource = NewPipeYouTubePlaylistDataSource(),
    private val serviceIdProvider: () -> Int = {
        runCatching {
            NewPipeInitializer.ensureInitialized(null)
            ServiceList.YouTube.serviceId
        }.getOrDefault(0)
    }
) {

    companion object {
        private const val MAX_TRACKS_CAP = 2000
        private const val MAX_CONTINUATION_PAGES = 40
    }

    suspend fun fetchPlaylistPreview(
        parsedUrl: ParsedPlaylistUrl,
        onPageLoaded: ((loadedCount: Int, totalCount: Int) -> Unit)? = null
    ): PlaylistImportResult<ImportedPlaylistPreview> {
        if (parsedUrl.provider != PlaylistImportProvider.YOUTUBE &&
            parsedUrl.provider != PlaylistImportProvider.YOUTUBE_MUSIC
        ) {
            return PlaylistImportResult.Failure(PlaylistImportError.UnsupportedProvider())
        }

        val providerKey = if (parsedUrl.provider == PlaylistImportProvider.YOUTUBE_MUSIC) {
            OnlineMusicProvider.KEY_YOUTUBE_MUSIC
        } else {
            OnlineMusicProvider.KEY_YOUTUBE
        }
        val providerName = parsedUrl.provider.shortLabel
        val serviceId = serviceIdProvider()

        return try {
            val initial = dataSource.fetchInitialPage(parsedUrl.canonicalUrl)
            val collected = mutableListOf<ImportedTrackCandidate>()
            val seenTrackUrls = HashSet<String>()
            var unavailableCount = 0
            var isPartial = false
            var warningMessage: String? = null

            fun appendItems(items: List<ExtractedYouTubeTrackItem>) {
                for (item in items) {
                    if (collected.size >= MAX_TRACKS_CAP) {
                        isPartial = true
                        warningMessage = "Loaded the first $MAX_TRACKS_CAP tracks of this large playlist."
                        break
                    }
                    val order = collected.size
                    val cleanUrl = item.url?.trim().orEmpty()
                    if (!item.isUnavailable && cleanUrl.isNotBlank()) {
                        if (!seenTrackUrls.add(cleanUrl)) {
                            continue // deduplicate repeated items returned across continuation boundaries
                        }
                        val cleanTitle = item.title.orEmpty().trim().ifBlank { "Untitled Track" }
                        val cleanArtist = item.uploaderName.orEmpty()
                            .trim()
                            .removeSuffix(" - Topic")
                            .ifBlank { providerName }
                        val durationMs = if (item.durationSeconds > 0L) item.durationSeconds * 1000L else 0L
                        collected.add(
                            ImportedTrackCandidate(
                                orderIndex = order,
                                sourceTrackId = extractVideoIdFromUrl(cleanUrl) ?: "yt_$order",
                                title = cleanTitle,
                                artist = cleanArtist,
                                album = providerName,
                                durationMs = durationMs,
                                artworkUrl = item.artworkUrl,
                                isAvailable = true,
                                directPlayableUrl = cleanUrl,
                                directProviderKey = providerKey,
                                directProviderName = providerName,
                                directServiceId = serviceId
                            )
                        )
                    } else {
                        unavailableCount++
                        collected.add(
                            ImportedTrackCandidate(
                                orderIndex = order,
                                sourceTrackId = "yt_unavailable_$order",
                                title = item.title?.takeIf { it.isNotBlank() } ?: "Unavailable track",
                                artist = item.uploaderName?.takeIf { it.isNotBlank() } ?: providerName,
                                album = providerName,
                                durationMs = 0L,
                                artworkUrl = item.artworkUrl,
                                isAvailable = false,
                                unavailableReason = item.unavailableReason ?: "Track is unavailable or restricted."
                            )
                        )
                    }
                }
            }

            appendItems(initial.items)
            val reportedTotal = maxOf(initial.reportedTrackCount, collected.size)
            onPageLoaded?.invoke(collected.size, reportedTotal)

            // Follow NewPipe continuation pages for large playlists (> 100 tracks)
            var nextToken: Any? = initial.nextPageToken
            val visitedTokens = HashSet<String>()
            var pageIdx = 0

            while (nextToken != null && collected.size < MAX_TRACKS_CAP && pageIdx < MAX_CONTINUATION_PAGES) {
                currentCoroutineContext().ensureActive()
                val tokenFingerprint = fingerprintToken(nextToken)
                if (!visitedTokens.add(tokenFingerprint)) break
                pageIdx++

                val nextPage = try {
                    dataSource.fetchContinuationPage(parsedUrl.canonicalUrl, nextToken)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    isPartial = true
                    warningMessage = "Loaded ${collected.size} tracks before a continuation error occurred. You can still import loaded tracks or retry."
                    break
                }

                if (nextPage.items.isEmpty() && nextPage.nextPageToken == null) break
                appendItems(nextPage.items)
                onPageLoaded?.invoke(collected.size, maxOf(reportedTotal, collected.size))
                nextToken = nextPage.nextPageToken
            }

            if (collected.isEmpty()) {
                return PlaylistImportResult.Failure(PlaylistImportError.EmptyPlaylist())
            }

            if (warningMessage == null && (unavailableCount > 0 || initial.errorCount > 0)) {
                val skipped = maxOf(unavailableCount, initial.errorCount)
                warningMessage = "$skipped unavailable or restricted item(s) detected and marked safely."
            }

            val fallbackArtwork = initial.artworkUrl
                ?: collected.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl

            PlaylistImportResult.Success(
                ImportedPlaylistPreview(
                    provider = parsedUrl.provider,
                    playlistId = parsedUrl.playlistId,
                    sourceUrl = parsedUrl.canonicalUrl,
                    title = initial.title.ifBlank { "${parsedUrl.provider.displayName} Playlist" },
                    creatorName = initial.creatorName.ifBlank { parsedUrl.provider.displayName },
                    artworkUrl = fallbackArtwork,
                    reportedTrackCount = maxOf(reportedTotal, collected.size),
                    tracks = collected,
                    unavailableCount = unavailableCount,
                    isPartial = isPartial,
                    warningMessage = warningMessage
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: PrivateContentException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.PlaylistPrivateOrUnavailable("This ${parsedUrl.provider.displayName} playlist is private and cannot be read.")
            )
        } catch (_: GeographicRestrictionException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.PlaylistPrivateOrUnavailable("This ${parsedUrl.provider.displayName} playlist is region-restricted.")
            )
        } catch (_: PaidContentException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.PlaylistPrivateOrUnavailable("This ${parsedUrl.provider.displayName} playlist requires paid/DRM access and cannot be imported.")
            )
        } catch (_: ContentNotAvailableException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.PlaylistPrivateOrUnavailable("This ${parsedUrl.provider.displayName} playlist was deleted or is unavailable.")
            )
        } catch (_: ContentNotSupportedException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.PlaylistPrivateOrUnavailable("This ${parsedUrl.provider.displayName} playlist format is not supported.")
            )
        } catch (_: ReCaptchaException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.RateLimited(
                    retryAfterSeconds = 15,
                    detail = "${parsedUrl.provider.displayName} temporarily rate-limited playlist requests. Please wait a moment and retry."
                )
            )
        } catch (_: IOException) {
            PlaylistImportResult.Failure(
                PlaylistImportError.NetworkError("Network error while loading ${parsedUrl.provider.displayName} playlist.")
            )
        } catch (t: Throwable) {
            val msg = t.message.orEmpty()
            if (msg.contains("private", ignoreCase = true) || msg.contains("does not exist", ignoreCase = true)) {
                PlaylistImportResult.Failure(PlaylistImportError.PlaylistPrivateOrUnavailable())
            } else {
                PlaylistImportResult.Failure(
                    PlaylistImportError.NetworkError("Could not load ${parsedUrl.provider.displayName} playlist. Check the link and try again.")
                )
            }
        }
    }

    private fun fingerprintToken(token: Any): String {
        return if (token is Page) {
            "${token.url.orEmpty()}|${token.id.orEmpty()}|${token.body?.contentHashCode() ?: 0}"
        } else {
            token.toString()
        }
    }

    private fun extractVideoIdFromUrl(url: String): String? {
        val vParam = url.substringAfter("v=", "").substringBefore('&').trim()
        if (vParam.length in 6..20) return vParam
        val shortPath = url.substringAfter("youtu.be/", "").substringBefore('?').trim()
        if (shortPath.length in 6..20) return shortPath
        return null
    }
}
