package playback

import android.net.Uri
import androidx.media3.common.MimeTypes
import domain.online.StreamDeliveryType
import java.util.Locale

/**
 * Resolves Media3 container/manifest MIME types for online audio and video streams.
 *
 * Key invariant:
 * - Adaptive manifests (HLS `.m3u8` and DASH `.mpd`) MUST pass [MimeTypes.APPLICATION_M3U8] or
 *   [MimeTypes.APPLICATION_MPD] so Media3's `DefaultMediaSourceFactory` routes them to
 *   `HlsMediaSource` / `DashMediaSource` even when the stream URL has no file extension or the
 *   upstream extractor reported the inner codec MIME type (e.g. SoundCloud HLS reporting
 *   `audio/mpeg` or `audio/ogg`).
 * - Progressive HTTP streams MUST return `null` so Media3's `ProgressiveMediaSource` sniffs the
 *   actual container bytes via `BundledExtractorsAdapter` instead of being forced into the wrong
 *   source type or misled by inaccurate upstream MIME metadata.
 */
object OnlineMediaItemHelper {

    private val PROGRESSIVE_FILE_EXTENSIONS = setOf(
        ".m4a",
        ".mp4",
        ".webm",
        ".opus",
        ".ogg",
        ".oga",
        ".mp3",
        ".aac",
        ".flac",
        ".wav"
    )

    fun isHlsStream(
        url: String,
        deliveryType: StreamDeliveryType = StreamDeliveryType.UNKNOWN,
        mimeType: String = ""
    ): Boolean {
        if (deliveryType == StreamDeliveryType.HLS) return true

        val lowerMime = mimeType.trim().lowercase(Locale.US)
        if (lowerMime.contains("mpegurl") || lowerMime.contains("m3u8")) {
            return true
        }

        val lowerUrl = url.trim().lowercase(Locale.US)
        if (lowerUrl.isBlank()) return false

        val path = runCatching { Uri.parse(lowerUrl).path.orEmpty() }.getOrDefault(lowerUrl)
        if (path.endsWith(".m3u8") ||
            path.contains(".m3u8/") ||
            path.contains("/hls_playlist") ||
            path.contains("/hls_variant") ||
            path.contains("/manifest/hls") ||
            path.contains("/hls/")
        ) {
            return true
        }

        return lowerUrl.contains(".m3u8?") ||
            lowerUrl.contains("cf-hls-media") ||
            lowerUrl.contains("format=m3u8")
    }

    fun isDashManifestStream(
        url: String,
        deliveryType: StreamDeliveryType = StreamDeliveryType.UNKNOWN,
        mimeType: String = ""
    ): Boolean {
        if (isHlsStream(url, deliveryType, mimeType)) return false

        val lowerMime = mimeType.trim().lowercase(Locale.US)
        if (lowerMime.contains("dash+xml") || lowerMime == "application/mpd") {
            return true
        }

        val lowerUrl = url.trim().lowercase(Locale.US)
        if (lowerUrl.isBlank()) return false

        val path = runCatching { Uri.parse(lowerUrl).path.orEmpty() }.getOrDefault(lowerUrl)
        if (path.endsWith(".mpd") ||
            path.contains(".mpd/") ||
            path.contains("/manifest/dash") ||
            path.contains("/dash_manifest") ||
            lowerUrl.contains(".mpd?")
        ) {
            return true
        }

        // Single-file adaptive streams (e.g. YouTube/Piped/Invidious `videoplayback?itag=...`
        // or direct .m4a/.webm/.mp4 files) are sometimes tagged StreamDeliveryType.DASH by
        // extractors even though they are standalone progressive containers, NOT XML MPD manifests.
        if (deliveryType == StreamDeliveryType.DASH) {
            val looksLikeSingleProgressiveFile =
                lowerUrl.contains("videoplayback") ||
                    lowerUrl.contains("itag=") ||
                    PROGRESSIVE_FILE_EXTENSIONS.any { ext -> path.endsWith(ext) }
            return !looksLikeSingleProgressiveFile
        }

        return false
    }

    /**
     * Returns [MimeTypes.APPLICATION_M3U8] for HLS, [MimeTypes.APPLICATION_MPD] for DASH XML
     * manifests, or `null` for progressive streams so Media3 sniffs container bytes natively.
     */
    fun resolveMedia3MimeType(
        url: String,
        deliveryType: StreamDeliveryType = StreamDeliveryType.UNKNOWN,
        mimeType: String = ""
    ): String? {
        return when {
            isHlsStream(url, deliveryType, mimeType) -> MimeTypes.APPLICATION_M3U8
            isDashManifestStream(url, deliveryType, mimeType) -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    fun isAdaptiveManifestStream(
        url: String,
        deliveryType: StreamDeliveryType = StreamDeliveryType.UNKNOWN,
        mimeType: String = ""
    ): Boolean = resolveMedia3MimeType(url, deliveryType, mimeType) != null
}
