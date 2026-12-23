package data.recap

import android.content.Context
import domain.recap.Recap2026Snapshot

/**
 * Local-only SharedPreferences store for MAYUR 2026 Music Recap.
 *
 * Stores popup dismissal/completion flags and the cached generated snapshot
 * so already-generated recaps remain available after 31 December 2026
 * without cloud uploads or redundant recomputation.
 */
class Recap2026Preferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isPopupDismissed: Boolean
        get() = prefs.getBoolean(KEY_POPUP_DISMISSED, false)
        set(value) { prefs.edit().putBoolean(KEY_POPUP_DISMISSED, value).apply() }

    var isPopupCompleted: Boolean
        get() = prefs.getBoolean(KEY_POPUP_COMPLETED, false)
        set(value) { prefs.edit().putBoolean(KEY_POPUP_COMPLETED, value).apply() }

    var savedPlaylistId: Long
        get() = prefs.getLong(KEY_SAVED_PLAYLIST_ID, -1L)
        set(value) { prefs.edit().putLong(KEY_SAVED_PLAYLIST_ID, value).apply() }

    fun getCachedSignature(): String? =
        prefs.getString(KEY_CACHED_SIGNATURE, null)?.takeIf { it.isNotBlank() }

    fun getCachedSnapshot(): Recap2026Snapshot? {
        val raw = prefs.getString(KEY_CACHED_SNAPSHOT_JSON, null) ?: return null
        return Recap2026Snapshot.fromJsonString(raw)
    }

    fun saveCachedSnapshot(snapshot: Recap2026Snapshot) {
        prefs.edit()
            .putString(KEY_CACHED_SIGNATURE, snapshot.signature)
            .putString(KEY_CACHED_SNAPSHOT_JSON, snapshot.toJsonString())
            .apply()
    }

    fun markDismissed() {
        isPopupDismissed = true
    }

    fun markCompleted() {
        isPopupCompleted = true
        isPopupDismissed = true
    }

    /**
     * Clears cached recap data when the user explicitly clears listening history.
     * Leaves the popup flag cleared so a fresh eligible recap can appear later if desired.
     */
    fun clearForHistoryReset() {
        prefs.edit()
            .remove(KEY_CACHED_SIGNATURE)
            .remove(KEY_CACHED_SNAPSHOT_JSON)
            .remove(KEY_SAVED_PLAYLIST_ID)
            .remove(KEY_POPUP_DISMISSED)
            .remove(KEY_POPUP_COMPLETED)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "mayur_recap_2026_prefs"
        private const val KEY_POPUP_DISMISSED = "popup_dismissed_2026"
        private const val KEY_POPUP_COMPLETED = "popup_completed_2026"
        private const val KEY_CACHED_SIGNATURE = "cached_signature_2026"
        private const val KEY_CACHED_SNAPSHOT_JSON = "cached_snapshot_json_2026"
        private const val KEY_SAVED_PLAYLIST_ID = "saved_playlist_id_2026"
    }
}
