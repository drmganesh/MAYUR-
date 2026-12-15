package domain.backdrop

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.Song
import com.example.util.AlbumArtHelper
import data.artwork.ArtworkDisplayRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Atomic snapshot of the currently active playing song's processed backdrop artwork.
 * Emitted together so [artworkKey], [displayArtwork], and [blurredArtwork] never tear or flash
 * during rapid track skips.
 */
@Immutable
data class BackdropArtworkSnapshot(
    val artworkKey: String = "default",
    val displayArtwork: ImageBitmap? = null,
    val blurredArtwork: ImageBitmap? = null
) {
    val hasArtwork: Boolean
        get() = displayArtwork != null || blurredArtwork != null
}

/**
 * Live runtime snapshot for the Dynamic Album Art Backdrop system.
 * Provided once at the application root as a single shared source of truth.
 */
@Immutable
data class DynamicBackdropRuntimeState(
    val settings: DynamicBackdropSettingsState = DynamicBackdropSettingsState(),
    val albumArtPalette: ExtractedBackdropPalette = ExtractedBackdropPalette.default(),
    val displayArtwork: ImageBitmap? = null,
    val blurredArtwork: ImageBitmap? = null,
    val activeArtworkKey: String = "default",
    val activeTrackTitle: String? = null,
    val activeTrackArtist: String? = null,
    val isLoadingArtwork: Boolean = false
) {
    val hasActualArtwork: Boolean
        get() = displayArtwork != null || blurredArtwork != null

    /**
     * Resolves the effective color palette for [config]:
     * - When `useAlbumArtColors` is enabled, uses the currently playing track's extracted palette.
     * - Otherwise uses the manual custom colors defined in [config].
     */
    fun resolvePaletteFor(config: BackdropConfiguration): ExtractedBackdropPalette {
        return if (config.useAlbumArtColors) {
            albumArtPalette
        } else {
            ExtractedBackdropPalette.fromManualConfig(config)
        }
    }
}

/**
 * Coordinates actual playing album-art processing (downsampled display cover + pre-blurred cover)
 * and color palette extraction directly from the active playing track metadata.
 *
 * Design guarantees:
 * - Single shared source of truth synced to the currently playing track (online & offline).
 * - Reuses MAYUR's existing [AlbumArtHelper] — never creates a duplicate artwork retrieval pipeline.
 * - Keeps the previous track's artwork visible while the next track's artwork loads asynchronously,
 *   then updates atomically so the UI crossfades without blank frames or flashes.
 * - Generation guard prevents stale artwork from overwriting newer tracks during rapid skips.
 * - Retains the last valid album-art backdrop when playback is paused and restores it seamlessly.
 * - Zero impact on audio playback or Media3/ExoPlayer.
 */
class DynamicBackdropManager(
    private val appContext: Context,
    private val scope: CoroutineScope
) {
    private val _paletteState = MutableStateFlow(ExtractedBackdropPalette.default())
    val paletteState: StateFlow<ExtractedBackdropPalette> = _paletteState.asStateFlow()

    private val _artworkSnapshot = MutableStateFlow(BackdropArtworkSnapshot())
    val artworkSnapshot: StateFlow<BackdropArtworkSnapshot> = _artworkSnapshot.asStateFlow()

    private val _blurredArtwork = MutableStateFlow<ImageBitmap?>(null)
    val blurredArtwork: StateFlow<ImageBitmap?> = _blurredArtwork.asStateFlow()

    private val _activeArtworkKey = MutableStateFlow("default")
    val activeArtworkKey: StateFlow<String> = _activeArtworkKey.asStateFlow()

    private val _isLoadingArtwork = MutableStateFlow(false)
    val isLoadingArtwork: StateFlow<Boolean> = _isLoadingArtwork.asStateFlow()

    private var extractionJob: Job? = null
    private val activeGeneration = AtomicLong(0L)
    private var lastHandledKey: String? = null
    private var lastLoadedHadArtwork: Boolean = false
    @Volatile
    private var backdropEnabled: Boolean = false
    private var pendingSong: Song? = null

    val isBackdropProcessingEnabled: Boolean
        get() = backdropEnabled

    companion object {
        private const val TAG = "DynamicBackdropManager"

        /**
         * Builds a stable cache & deduplication key reflecting BOTH track identity AND artwork URL,
         * so late-arriving artwork metadata triggers an automatic refresh cleanly.
         */
        fun buildArtworkKey(song: Song?): String {
            if (song == null) return "none"
            val remote = song.artworkUrl?.trim().orEmpty()
            val uriStr = song.uri.toString()
            return if (song.isOnline) {
                "bd_online_${song.id}_${remote.hashCode()}"
            } else {
                "bd_local_${song.id}_${song.albumId}_${uriStr.hashCode()}_${remote.hashCode()}"
            }
        }
    }

    /**
     * Enables or disables backdrop artwork loading and palette extraction.
     *
     * When [enabled] is false (the default for every fresh installation), all active extraction work
     * is immediately cancelled and subsequent song changes perform ZERO artwork IO, bitmap scaling,
     * blur processing, or palette extraction until the user enables Dynamic Backdrop.
     */
    fun setBackdropEnabled(enabled: Boolean, currentSong: Song? = pendingSong) {
        if (currentSong != null) {
            pendingSong = currentSong
        }
        val changed = backdropEnabled != enabled
        backdropEnabled = enabled
        if (!enabled) {
            activeGeneration.incrementAndGet()
            extractionJob?.cancel()
            extractionJob = null
            lastHandledKey = null
            _isLoadingArtwork.value = false
        } else if (changed || lastHandledKey == null) {
            onCurrentSongChanged(currentSong ?: pendingSong)
        }
    }

    /**
     * Synchronizes the actual album art backdrop and palette to [song].
     *
     * - When Dynamic Backdrop is OFF ([backdropEnabled] == false), records [song] and returns
     *   immediately without doing any image decoding, blur processing, or palette extraction.
     * - When [song] is null (playback cleared), falls back gracefully to default palette.
     * - When playback is paused, [song] remains non-null so the last valid artwork is preserved.
     * - While the new track's artwork loads asynchronously, the previous artwork remains visible
     *   until the new artwork is ready (preventing blank frames or sudden flashes).
     * - Rapid track changes cancel prior jobs and guard commits with [activeGeneration] so stale
     *   artwork can never overwrite a newer track.
     */
    fun onCurrentSongChanged(song: Song?) {
        pendingSong = song
        if (!backdropEnabled) {
            extractionJob?.cancel()
            extractionJob = null
            _isLoadingArtwork.value = false
            return
        }
        val key = buildArtworkKey(song)
        if (key == lastHandledKey && (song == null || lastLoadedHadArtwork || !_isLoadingArtwork.value)) {
            return
        }
        lastHandledKey = key
        val generation = activeGeneration.incrementAndGet()
        extractionJob?.cancel()

        if (song == null) {
            lastLoadedHadArtwork = false
            _isLoadingArtwork.value = false
            _activeArtworkKey.value = "default"
            _paletteState.value = ExtractedBackdropPalette.default("default")
            _artworkSnapshot.value = BackdropArtworkSnapshot(artworkKey = "default")
            _blurredArtwork.value = null
            return
        }

        // Fast-path 1: Processed backdrop bitmaps + palette already in our bounded backdrop cache
        val cachedPalette = AlbumArtPaletteExtractor.getCachedPalette(key)
        val cachedDisplay = AlbumArtPaletteExtractor.getCachedProcessedDisplayBitmap(key)
        val cachedBlur = AlbumArtPaletteExtractor.getCachedProcessedBlurredBitmap(key)
        if (cachedPalette != null && cachedDisplay != null && cachedBlur != null) {
            commitResult(
                generation = generation,
                key = key,
                palette = cachedPalette,
                displayBitmap = cachedDisplay,
                blurredBitmap = cachedBlur,
                hasArt = true
            )
            _isLoadingArtwork.value = false
            return
        }

        // Fast-path 2: Check AlbumArtHelper memory cache before dispatching network/disk IO
        val memorySourceBitmap = AlbumArtHelper.getCachedBitmap(song, ArtworkDisplayRole.ALBUM_HEADER)
            ?: AlbumArtHelper.getCachedBitmap(song, ArtworkDisplayRole.NOW_PLAYING)
            ?: AlbumArtHelper.getCachedBitmap(song, ArtworkDisplayRole.CARD)

        if (memorySourceBitmap != null && !memorySourceBitmap.isRecycled) {
            extractionJob = scope.launch(Dispatchers.Default) {
                try {
                    _isLoadingArtwork.value = true
                    val palette = cachedPalette ?: AlbumArtPaletteExtractor.extractFromBitmap(memorySourceBitmap, key)
                    val (display, blur) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(memorySourceBitmap, key)
                    commitResult(
                        generation = generation,
                        key = key,
                        palette = palette,
                        displayBitmap = display,
                        blurredBitmap = blur,
                        hasArt = display != null || blur != null
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "Fast-path backdrop processing failed for key=$key", t)
                } finally {
                    if (activeGeneration.get() == generation) {
                        _isLoadingArtwork.value = false
                    }
                }
            }
            return
        }

        // Async IO path: keep previous artwork visible while the new cover loads seamlessly
        extractionJob = scope.launch(Dispatchers.Default) {
            try {
                _isLoadingArtwork.value = true

                val bitmap: Bitmap? = withContext(Dispatchers.IO) {
                    AlbumArtHelper.loadAlbumArt(appContext, song, ArtworkDisplayRole.ALBUM_HEADER)
                        ?: AlbumArtHelper.loadAlbumArt(appContext, song, ArtworkDisplayRole.CARD)
                }

                if (activeGeneration.get() != generation) return@launch

                if (bitmap == null || bitmap.isRecycled) {
                    commitResult(
                        generation = generation,
                        key = key,
                        palette = cachedPalette ?: ExtractedBackdropPalette.default(key),
                        displayBitmap = null,
                        blurredBitmap = null,
                        hasArt = false
                    )
                    return@launch
                }

                val palette = cachedPalette ?: AlbumArtPaletteExtractor.extractFromBitmap(bitmap, key)
                val (display, blur) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(bitmap, key)

                commitResult(
                    generation = generation,
                    key = key,
                    palette = palette,
                    displayBitmap = display,
                    blurredBitmap = blur,
                    hasArt = display != null || blur != null
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Backdrop artwork loading failed for key=$key", t)
                commitResult(
                    generation = generation,
                    key = key,
                    palette = cachedPalette ?: ExtractedBackdropPalette.default(key),
                    displayBitmap = null,
                    blurredBitmap = null,
                    hasArt = false
                )
            } finally {
                if (activeGeneration.get() == generation) {
                    _isLoadingArtwork.value = false
                }
            }
        }
    }

    /**
     * Direct bitmap injection helper (used by automated tests or local verified bitmap paths)
     * that honors the same generation guard and atomic snapshot emission.
     */
    internal suspend fun processBitmapForTest(artworkKey: String, bitmap: Bitmap?) {
        val generation = activeGeneration.incrementAndGet()
        lastHandledKey = artworkKey
        if (bitmap == null || bitmap.isRecycled) {
            commitResult(
                generation = generation,
                key = artworkKey,
                palette = ExtractedBackdropPalette.default(artworkKey),
                displayBitmap = null,
                blurredBitmap = null,
                hasArt = false
            )
            return
        }
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(bitmap, artworkKey)
        val (display, blur) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(bitmap, artworkKey)
        commitResult(
            generation = generation,
            key = artworkKey,
            palette = palette,
            displayBitmap = display,
            blurredBitmap = blur,
            hasArt = display != null || blur != null
        )
    }

    private fun commitResult(
        generation: Long,
        key: String,
        palette: ExtractedBackdropPalette,
        displayBitmap: Bitmap?,
        blurredBitmap: Bitmap?,
        hasArt: Boolean
    ) {
        if (activeGeneration.get() != generation) return
        lastLoadedHadArtwork = hasArt
        val displayImg = displayBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
        val blurImg = blurredBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
        _activeArtworkKey.value = key
        _paletteState.value = palette
        _blurredArtwork.value = blurImg
        _artworkSnapshot.value = BackdropArtworkSnapshot(
            artworkKey = key,
            displayArtwork = displayImg,
            blurredArtwork = blurImg
        )
    }

    fun release() {
        activeGeneration.incrementAndGet()
        extractionJob?.cancel()
        extractionJob = null
    }
}
