package data.recap

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import data.analytics.ListeningEventEntity
import domain.recap.Recap2026Availability
import domain.recap.Recap2026Engine
import domain.recap.Recap2026Snapshot
import domain.recap.Recap2026UiState
import domain.recap.RecapAvailabilityWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId

/**
 * Coordinates local generation, artwork-palette personalization, caching,
 * and availability-window gating for MAYUR 2026 Music Recap.
 *
 * Strictly zero network uploads of listening history or recap statistics.
 */
class Recap2026Repository(
    private val context: Context,
    private val preferences: Recap2026Preferences,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
    private val artworkColorExtractor: (suspend (Recap2026Snapshot) -> Pair<Long, Long>?)? = null
) {
    suspend fun computeUiState(
        allEvents: List<ListeningEventEntity>,
        isIntroOverlayActive: Boolean = false
    ): Recap2026UiState = withContext(Dispatchers.Default) {
        runCatching {
            val nowMs = clockMs()
            val zoneId = zoneIdProvider()
            val today: LocalDate = Recap2026Availability.localDateFor(nowMs, zoneId)
            val window = Recap2026Availability.windowFor(today)

            val currentSignature = Recap2026Engine.computeHistorySignature(allEvents, zoneId)
            val cachedSnapshot = preferences.getCachedSnapshot()
            val cachedSignature = preferences.getCachedSignature()

            // After Dec 31, 2026, preserve an already-generated eligible recap without overwriting it
            // if it exists; during or before the window, refresh cleanly when history changes.
            val snapshot: Recap2026Snapshot = when {
                window == RecapAvailabilityWindow.AFTER_WINDOW && cachedSnapshot != null && cachedSnapshot.isEligible -> {
                    cachedSnapshot
                }
                cachedSnapshot != null && cachedSignature == currentSignature && cachedSnapshot.isEligible -> {
                    cachedSnapshot
                }
                else -> {
                    val baseSnapshot = Recap2026Engine.generate(
                        allEvents = allEvents,
                        nowMs = nowMs,
                        zoneId = zoneId
                    )
                    if (baseSnapshot.isEligible) {
                        val paletteColors = withTimeoutOrNull(2_500L) {
                            if (artworkColorExtractor != null) {
                                artworkColorExtractor.invoke(baseSnapshot)
                            } else {
                                extractTopArtworkColors(baseSnapshot)
                            }
                        }
                        val enriched = if (paletteColors != null) {
                            Recap2026Engine.generate(
                                allEvents = allEvents,
                                nowMs = nowMs,
                                zoneId = zoneId,
                                artworkDominantArgb = paletteColors.first,
                                artworkVibrantArgb = paletteColors.second
                            )
                        } else {
                            baseSnapshot
                        }
                        preferences.saveCachedSnapshot(enriched)
                        enriched
                    } else {
                        baseSnapshot
                    }
                }
            }

            val showLibraryEntry = Recap2026Availability.shouldShowLibraryEntry(
                localDate = today,
                hasGeneratedRecap = snapshot.isEligible
            )

            if (!snapshot.isEligible) {
                Recap2026UiState.NotEligible(
                    reason = "Play a little more music in 2026 to unlock your personalized recap story.",
                    window = window,
                    recordedDurationMs = snapshot.totalListeningMs,
                    showLibraryEntry = window == RecapAvailabilityWindow.ACTIVE_WINDOW
                )
            } else {
                val showPopup = Recap2026Availability.shouldShowAutoPopup(
                    localDate = today,
                    hasEligibleRecap = true,
                    isDismissed = preferences.isPopupDismissed,
                    isCompleted = preferences.isPopupCompleted,
                    isIntroActive = isIntroOverlayActive
                )
                Recap2026UiState.Ready(
                    snapshot = snapshot,
                    window = window,
                    showPopup = showPopup,
                    showLibraryEntry = showLibraryEntry
                )
            }
        }.getOrElse { err ->
            Recap2026UiState.Error(err.message ?: "Unable to build your 2026 recap right now.")
        }
    }

    fun dismissPopup() {
        preferences.markDismissed()
    }

    fun markCompleted() {
        preferences.markCompleted()
    }

    fun clearForHistoryReset() {
        preferences.clearForHistoryReset()
    }

    fun getSavedPlaylistId(): Long = preferences.savedPlaylistId

    fun setSavedPlaylistId(playlistId: Long) {
        preferences.savedPlaylistId = playlistId
    }

    private suspend fun extractTopArtworkColors(snapshot: Recap2026Snapshot): Pair<Long, Long>? =
        withContext(Dispatchers.IO) {
            val artUri = snapshot.favouriteAlbum?.artworkUrl
                ?: snapshot.mostPlayedSong?.artworkUrl
                ?: snapshot.mostListenedArtist?.artworkUrl
            val candidateModel: Any = when {
                !artUri.isNullOrBlank() -> artUri
                snapshot.mostPlayedSong != null && !snapshot.mostPlayedSong!!.isOnline -> {
                    ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/media"),
                        snapshot.mostPlayedSong!!.songId
                    )
                }
                else -> return@withContext null
            }

            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(candidateModel)
                    .size(160)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val safeBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    bitmap
                }
                val palette = Palette.from(safeBitmap).maximumColorCount(12).generate()
                val dominant = palette.getDarkMutedColor(palette.getDominantColor(0))
                val vibrant = palette.getLightVibrantColor(palette.getVibrantColor(0))
                if (dominant == 0 && vibrant == 0) {
                    null
                } else {
                    (dominant.toLong() and 0xFFFFFFFFL) to (vibrant.toLong() and 0xFFFFFFFFL)
                }
            }.getOrNull()
        }
}
