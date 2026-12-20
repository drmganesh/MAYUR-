package data.story

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import com.example.model.Song
import domain.story.StoryAudioAvailability
import domain.story.StoryEncoderCapabilities
import domain.story.StoryResolution
import java.io.File

/**
 * Inspects real device MediaCodec encoder capabilities, memory constraints, and audio export eligibility.
 * Never fabricates 60 FPS or alpha transparency support when hardware/muxer cannot deliver it reliably.
 */
object StoryMediaCapabilities {

    fun probe(context: Context): StoryEncoderCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true || run {
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            memInfo.totalMem in 1L..(3L * 1024L * 1024L * 1024L)
        }

        val codecList = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        }.getOrDefault(emptyArray())

        var hwAvcName = ""
        var supports1080p60 = false
        var supports720p60 = false
        var supports480p60 = false

        for (info in codecList) {
            if (!info.isEncoder) continue
            if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) continue
            val isHw = isHardwareEncoder(info)
            val caps = runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull() ?: continue
            val videoCaps = caps.videoCapabilities ?: continue

            if (isHw && hwAvcName.isEmpty()) {
                hwAvcName = info.name
            }
            if (isHw || hwAvcName.isEmpty()) {
                if (videoCaps.areSizeAndRateSupported(1080, 1920, 60.0) ||
                    videoCaps.areSizeAndRateSupported(1920, 1080, 60.0)
                ) {
                    supports1080p60 = true
                }
                if (videoCaps.areSizeAndRateSupported(720, 1280, 60.0) ||
                    videoCaps.areSizeAndRateSupported(1280, 720, 60.0)
                ) {
                    supports720p60 = true
                }
                if (videoCaps.areSizeAndRateSupported(480, 854, 60.0) ||
                    videoCaps.areSizeAndRateSupported(854, 480, 60.0)
                ) {
                    supports480p60 = true
                }
            }
        }

        // Android's built-in MediaMuxer (MUXER_OUTPUT_WEBM) does NOT write VP9 Alpha BlockAdditions side-data,
        // so exporting a genuinely transparent video is not reliably supported via MediaMuxer alone.
        // We honestly report supportsVp9AlphaMuxing = false rather than silently exporting opaque video.
        val recommended = if (isLowRam) StoryResolution.P720 else StoryResolution.P1080

        return StoryEncoderCapabilities(
            supportsHardwareAvc = hwAvcName.isNotEmpty(),
            avcCodecName = hwAvcName,
            supportsAvc60FpsAt1080p = supports1080p60 && !isLowRam,
            supportsAvc60FpsAt720p = supports720p60,
            supportsAvc60FpsAt480p = supports480p60,
            supportsVp9AlphaMuxing = false,
            vp9AlphaLimitationReason = StoryEncoderCapabilities.DEFAULT_ALPHA_LIMITATION,
            isLowMemoryDevice = isLowRam,
            recommendedResolution = recommended
        )
    }

    fun checkAudioAvailability(context: Context, song: Song?): StoryAudioAvailability {
        if (song == null) return StoryAudioAvailability.UNAVAILABLE_NO_SOURCE
        if (song.isOnline || song.contentUrl.isNotBlank()) {
            return StoryAudioAvailability.UNAVAILABLE_STREAM_PROTECTED
        }
        val path = song.dataPath
        if (path.isNotBlank()) {
            val file = File(path)
            if (file.exists() && file.canRead() && file.length() > 0L) {
                return StoryAudioAvailability.AVAILABLE_LOCAL
            }
        }
        val uriScheme = song.uri.scheme?.lowercase().orEmpty()
        if (uriScheme == "content" || uriScheme == "file") {
            val canOpen = runCatching {
                context.contentResolver.openAssetFileDescriptor(song.uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
            if (canOpen) return StoryAudioAvailability.AVAILABLE_LOCAL
        }
        return StoryAudioAvailability.UNAVAILABLE_NO_SOURCE
    }

    private fun isHardwareEncoder(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            val name = info.name.lowercase()
            !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.contains(".sw.")
        }
    }
}
