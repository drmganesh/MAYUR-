package data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.achievements.AchievementCatalog
import domain.achievements.AchievementsDashboardState
import domain.achievements.PetWardrobeLoadout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

private const val ACH_PREFS_TAG = "AchievementPreferences"
private const val ACH_CACHE_PREFS = "mayur_achievements_wardrobe_sync_cache"

private val Context.mayurAchievementDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_achievements_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { ex ->
        Log.e(ACH_PREFS_TAG, "Corrupted achievements DataStore recovered with defaults", ex)
        emptyPreferences()
    }
)

/**
 * Lightweight DataStore + synchronous mirror cache storing the user's currently equipped
 * 3D Mayur wardrobe loadout and up to 3 featured profile badges.
 */
data class AchievementUserCustomization(
    val loadout: PetWardrobeLoadout = PetWardrobeLoadout.DEFAULT,
    val featuredBadgeIds: List<String> = emptyList()
)

class AchievementPreferences(private val context: Context) {
    private val cachePrefs = context.getSharedPreferences(ACH_CACHE_PREFS, Context.MODE_PRIVATE)
    private val writeMutex = Mutex()

    companion object {
        private const val NONE_SENTINEL = "__NONE__"

        val KEY_EQUIPPED_OUTFIT = stringPreferencesKey("equipped_outfit_id")
        val KEY_EQUIPPED_HEADPHONES = stringPreferencesKey("equipped_headphones_id")
        val KEY_EQUIPPED_SUNGLASSES = stringPreferencesKey("equipped_sunglasses_id")
        val KEY_FEATURED_BADGES = stringPreferencesKey("featured_badge_ids_csv")

        private const val CACHE_INITIALIZED = "initialized"
        private const val CACHE_OUTFIT = "outfit"
        private const val CACHE_HEADPHONES = "headphones"
        private const val CACHE_SUNGLASSES = "sunglasses"
        private const val CACHE_FEATURED_BADGES = "featured_badges"
    }

    private val safeData: Flow<Preferences> = context.mayurAchievementDataStore.data.catch { ex ->
        if (ex is IOException) {
            Log.e(ACH_PREFS_TAG, "IO error reading achievements DataStore", ex)
            emit(emptyPreferences())
        } else {
            throw ex
        }
    }

    val customizationFlow: Flow<AchievementUserCustomization> = safeData.map { prefs ->
        val fallback = getInitialCustomization()
        val outfitId = decodeNullable(prefs[KEY_EQUIPPED_OUTFIT], fallback.loadout.outfitId)
        val headphonesId = decodeNullable(prefs[KEY_EQUIPPED_HEADPHONES], fallback.loadout.headphonesId)
        val sunglassesId = decodeNullable(prefs[KEY_EQUIPPED_SUNGLASSES], fallback.loadout.sunglassesId)
        val badgesRaw = prefs[KEY_FEATURED_BADGES]
        val featuredBadges = if (badgesRaw != null) {
            parseFeaturedBadges(badgesRaw)
        } else {
            fallback.featuredBadgeIds
        }
        AchievementUserCustomization(
            loadout = PetWardrobeLoadout(
                outfitId = outfitId,
                headphonesId = headphonesId,
                sunglassesId = sunglassesId
            ),
            featuredBadgeIds = featuredBadges
        )
    }

    fun getInitialCustomization(): AchievementUserCustomization {
        if (!cachePrefs.getBoolean(CACHE_INITIALIZED, false)) {
            return AchievementUserCustomization()
        }
        return AchievementUserCustomization(
            loadout = PetWardrobeLoadout(
                outfitId = decodeNullable(cachePrefs.getString(CACHE_OUTFIT, null), PetWardrobeLoadout.DEFAULT_OUTFIT_ID),
                headphonesId = decodeNullable(cachePrefs.getString(CACHE_HEADPHONES, null), PetWardrobeLoadout.DEFAULT_HEADPHONES_ID),
                sunglassesId = decodeNullable(cachePrefs.getString(CACHE_SUNGLASSES, null), PetWardrobeLoadout.DEFAULT_SUNGLASSES_ID)
            ),
            featuredBadgeIds = parseFeaturedBadges(cachePrefs.getString(CACHE_FEATURED_BADGES, "").orEmpty())
        )
    }

    suspend fun saveLoadout(loadout: PetWardrobeLoadout) {
        writeMutex.withLock {
            writeLoadoutCache(loadout)
            runCatching {
                context.mayurAchievementDataStore.edit { prefs ->
                    prefs[KEY_EQUIPPED_OUTFIT] = encodeNullable(loadout.outfitId)
                    prefs[KEY_EQUIPPED_HEADPHONES] = encodeNullable(loadout.headphonesId)
                    prefs[KEY_EQUIPPED_SUNGLASSES] = encodeNullable(loadout.sunglassesId)
                }
            }.onFailure { e ->
                Log.w(ACH_PREFS_TAG, "Failed saving wardrobe loadout: ${e.message}")
            }
        }
    }

    suspend fun saveFeaturedBadgeIds(badgeIds: List<String>) {
        val sanitized = badgeIds
            .distinct()
            .filter { AchievementCatalog.badgesById.containsKey(it) }
            .take(AchievementsDashboardState.MAX_FEATURED_BADGES)
        val csv = sanitized.joinToString(",")
        writeMutex.withLock {
            cachePrefs.edit()
                .putBoolean(CACHE_INITIALIZED, true)
                .putString(CACHE_FEATURED_BADGES, csv)
                .apply()
            runCatching {
                context.mayurAchievementDataStore.edit { prefs ->
                    prefs[KEY_FEATURED_BADGES] = csv
                }
            }.onFailure { e ->
                Log.w(ACH_PREFS_TAG, "Failed saving featured badges: ${e.message}")
            }
        }
    }

    suspend fun resetLoadoutToDefault(): PetWardrobeLoadout {
        val defaultLoadout = PetWardrobeLoadout.DEFAULT
        saveLoadout(defaultLoadout)
        return defaultLoadout
    }

    private fun writeLoadoutCache(loadout: PetWardrobeLoadout) {
        cachePrefs.edit()
            .putBoolean(CACHE_INITIALIZED, true)
            .putString(CACHE_OUTFIT, encodeNullable(loadout.outfitId))
            .putString(CACHE_HEADPHONES, encodeNullable(loadout.headphonesId))
            .putString(CACHE_SUNGLASSES, encodeNullable(loadout.sunglassesId))
            .apply()
    }

    private fun encodeNullable(id: String?): String = id ?: NONE_SENTINEL

    private fun decodeNullable(raw: String?, fallback: String?): String? {
        if (raw == null) return fallback
        return if (raw == NONE_SENTINEL) null else raw
    }

    private fun parseFeaturedBadges(csv: String): List<String> {
        if (csv.isBlank()) return emptyList()
        return csv.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && AchievementCatalog.badgesById.containsKey(it) }
            .distinct()
            .take(AchievementsDashboardState.MAX_FEATURED_BADGES)
    }
}
