package domain.auth

import data.preferences.FestivalAtmosphereSettings
import data.preferences.WeatherAmbientSettings
import domain.pet.MayurPetSettings
import domain.weather.WeatherEffectMode
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ui.player.seekbar.SeekbarStyle

/**
 * Pure JVM verification of MAYUR's centralized [FeatureAccessManager],
 * unlimited guest online music & video playback, disabled-by-default restricted features,
 * login unlocking without auto-activation, and sign-out / session-expiry restoration of guest restrictions.
 */
class FeatureAccessManagerTest {

    @Test
    fun guestMode_allowsUnlimitedOnlineMusicVideoOfflineAndDefaultSeekbar() {
        val authFlow = MutableStateFlow(AuthSessionState(isSignedIn = false))
        val manager = FeatureAccessManager(authFlow)

        assertTrue(manager.isGuest)
        assertFalse(manager.isSignedIn)
        assertTrue(manager.canPlayOnlineMusic())
        assertTrue(manager.canPlayOnlineVideo())
        assertTrue(manager.canPlayOfflineMusic())
        assertTrue(manager.canUseDefaultSeekbar())

        // Unlimited online music starts with zero counting or prompts
        for (i in 1..50) {
            assertEquals(
                GuestOnlinePlaybackPolicy.GateDecision.ALLOW,
                GuestOnlinePlaybackPolicy.evaluateStartRequest(
                    isOnlineTrack = true,
                    requestedTrackKey = "url:track_$i",
                    isSignedIn = false
                )
            )
            assertFalse(
                GuestOnlinePlaybackPolicy.shouldCountPlaybackStart(
                    isOnlineTrack = true,
                    startedTrackKey = "url:track_$i",
                    isSignedIn = false
                )
            )
        }

        // Non-restricted feature IDs remain allowed for guests
        assertTrue(manager.canAccess("online_music"))
        assertTrue(manager.canAccess("online_video"))
        assertTrue(manager.canAccess("offline_music"))
        assertTrue(manager.canAccess("playback_controls"))
        assertEquals(FeatureAccessDecision.Allowed, manager.evaluate("online_video"))
    }

    @Test
    fun restrictedFeatures_defaultToDisabled_andMatchExactFiveFeatureIds() {
        assertFalse("Virtual pet Mayur must be disabled by default", MayurPetSettings.DEFAULT.enabled)
        assertEquals(WeatherEffectMode.OFF, WeatherEffectMode.DEFAULT)
        assertEquals(WeatherEffectMode.OFF, WeatherAmbientSettings.DEFAULT.mode)
        assertFalse("Festival atmosphere must be disabled by default", FestivalAtmosphereSettings.DEFAULT.enabled)
        assertEquals(SeekbarStyle.BLOCKS, SeekbarStyle.DEFAULT)

        assertEquals(
            setOf(
                "virtual_pet",
                "online_audio_download",
                "ambient_weather",
                "festival_atmosphere",
                "seekbar_customization"
            ),
            FeatureAccessManager.RESTRICTED_FEATURE_IDS
        )
    }

    @Test
    fun guestBlockedFromAllFiveRestrictedFeatures_loginUnlocks_signOutRestoresRestrictions() {
        val authFlow = MutableStateFlow(AuthSessionState(isSignedIn = false))
        val manager = FeatureAccessManager(authFlow)

        // 1. Guest blocked on every restricted feature with feature-specific prompt
        for (feature in RestrictedFeature.entries) {
            assertFalse(manager.canAccess(feature))
            assertFalse(manager.canAccess(feature.featureId))
            val decision = manager.evaluate(feature, detailNote = "Detail")
            assertTrue(decision is FeatureAccessDecision.RequiresSignIn)
            val prompt = (decision as FeatureAccessDecision.RequiresSignIn).prompt
            assertEquals(feature, prompt.feature)
            assertEquals("Detail", prompt.detailNote)
            assertTrue(prompt.feature.promptTitle.contains("Sign in", ignoreCase = true))
        }

        // 2. Sign in unlocks all 5 features (without mutating disabled-by-default settings)
        authFlow.value = AuthSessionState(
            isSignedIn = true,
            uid = "user_123",
            email = "listener@example.com",
            provider = AuthProviderType.GOOGLE
        )
        assertTrue(manager.isSignedIn)
        for (feature in RestrictedFeature.entries) {
            assertTrue(manager.canAccess(feature))
            assertTrue(manager.canAccess(feature.featureId))
            assertEquals(FeatureAccessDecision.Allowed, manager.evaluate(feature))
        }
        assertFalse(MayurPetSettings.DEFAULT.enabled)
        assertEquals(WeatherEffectMode.OFF, WeatherAmbientSettings.DEFAULT.mode)
        assertFalse(FestivalAtmosphereSettings.DEFAULT.enabled)

        // 3. Sign out or expired session restores guest restrictions immediately
        authFlow.value = AuthSessionState(
            isSignedIn = false,
            provider = AuthProviderType.GUEST,
            sessionExpiredNotice = "Session expired"
        )
        assertTrue(manager.isGuest)
        for (feature in RestrictedFeature.entries) {
            assertFalse(manager.canAccess(feature))
            assertTrue(manager.evaluate(feature) is FeatureAccessDecision.RequiresSignIn)
        }
        // Online music, video, offline music, and default seekbar remain available
        assertTrue(manager.canPlayOnlineMusic())
        assertTrue(manager.canPlayOnlineVideo())
        assertTrue(manager.canPlayOfflineMusic())
        assertTrue(manager.canUseDefaultSeekbar())
    }
}
