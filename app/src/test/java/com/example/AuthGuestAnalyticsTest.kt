package com.example

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.PlaylistEntity
import com.example.data.SonoraDatabase
import com.example.model.Song
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import data.analytics.MayurAnalyticsManager
import data.analytics.MayurAnalyticsSink
import data.auth.AuthUserSnapshot
import data.auth.FirebaseUnavailableException
import data.auth.MayurAuthGateway
import data.auth.MayurAuthRepository
import data.preferences.AnalyticsConsentState
import data.preferences.MayurAuthPreferences
import data.preferences.UserProfilePreferences
import data.preferences.FestivalAtmosphereSettings
import data.preferences.WeatherAmbientSettings
import domain.auth.AuthActionResult
import domain.auth.AuthInputValidator
import domain.auth.AuthProviderType
import domain.auth.AuthScreenMode
import domain.auth.AuthSessionState
import domain.auth.FeatureAccessDecision
import domain.auth.FeatureAccessManager
import domain.auth.GuestOnlinePlaybackPolicy
import domain.auth.RestrictedFeature
import domain.pet.MayurPetSettings
import domain.weather.WeatherEffectMode
import ui.player.seekbar.SeekbarStyle
import domain.permissions.RequiredMediaPermissionPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Multi-SDK Robolectric verification for MAYUR Free Authentication, Guest Mode (2-online-track limit),
 * encrypted local storage, local profile photo compression & survival, privacy-first analytics,
 * and strict least-privilege media permissions on Android API 26 and API 36.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class AuthGuestAnalyticsTest {

    private lateinit var context: Context
    private lateinit var db: SonoraDatabase
    private lateinit var authPrefs: MayurAuthPreferences
    private lateinit var testScope: CoroutineScope

    private class RecordingAnalyticsSink : MayurAnalyticsSink {
        var isEnabled: Boolean = false
        val loggedEvents = mutableListOf<Pair<String, Map<String, String>>>()

        override fun setCollectionEnabled(enabled: Boolean) {
            isEnabled = enabled
        }

        override fun logEvent(eventName: String, params: Map<String, String>) {
            loggedEvents += eventName to params
        }
    }

    private class FakeAuthGateway(
        override var isAvailable: Boolean = true
    ) : MayurAuthGateway {
        private val registeredUsers = mutableMapOf<String, Pair<String, AuthUserSnapshot>>()
        private var signedInUser: AuthUserSnapshot? = null
        private val listeners = mutableListOf<(AuthUserSnapshot?) -> Unit>()
        var lastResetEmailSent: String? = null
        var verificationEmailSentCount = 0
        var nextError: Exception? = null

        override fun currentUser(): AuthUserSnapshot? = signedInUser

        override fun observeAuthState(onChanged: (AuthUserSnapshot?) -> Unit): () -> Unit {
            listeners += onChanged
            return { listeners.remove(onChanged) }
        }

        private fun notifyListeners() {
            listeners.forEach { it(signedInUser) }
        }

        override suspend fun signUpWithEmail(
            email: String,
            password: String,
            displayName: String?
        ): AuthUserSnapshot {
            if (!isAvailable) throw FirebaseUnavailableException()
            nextError?.let { err -> nextError = null; throw err }
            if (registeredUsers.containsKey(email.lowercase())) {
                throw FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "Email already in use")
            }
            val snap = AuthUserSnapshot(
                uid = "uid_${email.hashCode()}",
                email = email,
                displayName = displayName?.ifBlank { null } ?: "MAYUR User",
                isEmailVerified = false,
                provider = AuthProviderType.EMAIL_PASSWORD
            )
            registeredUsers[email.lowercase()] = password to snap
            signedInUser = snap
            verificationEmailSentCount++
            notifyListeners()
            return snap
        }

        override suspend fun signInWithEmail(email: String, password: String): AuthUserSnapshot {
            if (!isAvailable) throw FirebaseUnavailableException()
            nextError?.let { err -> nextError = null; throw err }
            val record = registeredUsers[email.lowercase()]
                ?: throw FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "Invalid credentials")
            if (record.first != password) {
                throw FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "Wrong password")
            }
            signedInUser = record.second
            notifyListeners()
            return record.second
        }

        override suspend fun signInWithGoogleIdToken(idToken: String): AuthUserSnapshot {
            if (!isAvailable) throw FirebaseUnavailableException()
            nextError?.let { err -> nextError = null; throw err }
            require(idToken.isNotBlank()) { "Empty Google ID token" }
            val snap = AuthUserSnapshot(
                uid = "google_uid_1",
                email = "listener@example.com",
                displayName = "Google Listener",
                isEmailVerified = true,
                provider = AuthProviderType.GOOGLE
            )
            signedInUser = snap
            notifyListeners()
            return snap
        }

        override suspend fun sendPasswordResetEmail(email: String) {
            if (!isAvailable) throw FirebaseUnavailableException()
            lastResetEmailSent = email
        }

        override suspend fun sendEmailVerification() {
            if (!isAvailable) throw FirebaseUnavailableException()
            verificationEmailSentCount++
        }

        override suspend fun reloadCurrentUser(): AuthUserSnapshot? = signedInUser

        override suspend fun signOut() {
            signedInUser = null
            notifyListeners()
        }

        override suspend fun deleteAccountWithPassword(email: String, password: String) {
            if (!isAvailable) throw FirebaseUnavailableException()
            val record = registeredUsers[email.lowercase()]
                ?: throw FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "No account")
            if (record.first != password) {
                throw FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "Wrong password")
            }
            registeredUsers.remove(email.lowercase())
            signedInUser = null
            notifyListeners()
        }

        override suspend fun deleteAccountWithGoogleIdToken(idToken: String) {
            if (!isAvailable) throw FirebaseUnavailableException()
            require(idToken.isNotBlank())
            signedInUser = null
            notifyListeners()
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        authPrefs = MayurAuthPreferences(context)
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        runBlocking {
            authPrefs.setGuestOnlinePlayCount(0)
            authPrefs.setAnalyticsConsent(AnalyticsConsentState.UNDECIDED)
            authPrefs.setExplicitGuestMode(false)
            authPrefs.setEncryptedAccountProviderHint(null)
        }
    }

    @After
    fun tearDown() {
        testScope.cancel()
        db.close()
    }

    @Test
    fun emailRegistration_login_passwordReset_andReauthDelete_workAndLogAnalyticsOnce() = runBlocking {
        val sink = RecordingAnalyticsSink()
        val analytics = MayurAnalyticsManager(authPrefs, sink, scope = testScope)
        analytics.setAnalyticsConsent(AnalyticsConsentState.GRANTED)
        val gateway = FakeAuthGateway()
        val repo = MayurAuthRepository(context, authPrefs, analytics, gateway, scope = testScope)

        // Validation checks
        assertNotNull(AuthInputValidator.validateEmail("not-an-email"))
        assertFalse(AuthInputValidator.validatePassword("weak").isValid)
        assertTrue(AuthInputValidator.validatePassword("Mayur2026").isValid)
        assertNotNull(AuthInputValidator.validateConfirmPassword("Mayur2026", "Different1"))

        // Weak password rejected before network
        val weakRes = repo.createAccountWithEmail("user@example.com", "short", "short")
        assertTrue(weakRes is AuthActionResult.Error)

        // Valid signup succeeds and logs exactly one signup_success
        val signUpRes = repo.createAccountWithEmail("user@example.com", "Mayur2026", "Mayur2026", "Arun")
        assertTrue(signUpRes is AuthActionResult.Success)
        assertTrue(repo.authState.value.isSignedIn)
        assertEquals(AuthProviderType.EMAIL_PASSWORD, repo.authState.value.provider)
        assertEquals(1, sink.loggedEvents.count { it.first == MayurAnalyticsManager.EVENT_SIGNUP_SUCCESS })

        // Duplicate registration handled cleanly
        val dupRes = repo.createAccountWithEmail("user@example.com", "Mayur2026", "Mayur2026")
        assertTrue(dupRes is AuthActionResult.Error)
        assertTrue((dupRes as AuthActionResult.Error).message.contains("already exists", ignoreCase = true))

        // Sign out returns to Guest Mode
        assertTrue(repo.signOutToGuestMode() is AuthActionResult.Success)
        assertTrue(repo.authState.value.isGuest)

        // Wrong password rejected with clear message
        val badLogin = repo.signInWithEmail("user@example.com", "WrongPass1")
        assertTrue(badLogin is AuthActionResult.Error)
        assertEquals(0, sink.loggedEvents.count { it.first == MayurAnalyticsManager.EVENT_LOGIN_SUCCESS })

        // Valid login succeeds and logs exactly one login_success
        val goodLogin = repo.signInWithEmail("user@example.com", "Mayur2026")
        assertTrue(goodLogin is AuthActionResult.Success)
        assertTrue(repo.authState.value.isSignedIn)
        assertEquals(1, sink.loggedEvents.count { it.first == MayurAnalyticsManager.EVENT_LOGIN_SUCCESS })

        // Password reset email
        assertTrue(repo.sendPasswordResetEmail("user@example.com") is AuthActionResult.Success)
        assertEquals("user@example.com", gateway.lastResetEmailSent)

        // Reauthentication required for account deletion: wrong password fails, account stays signed in
        val badDelete = repo.deleteEmailAccount("WrongPass1")
        assertTrue(badDelete is AuthActionResult.Error)
        assertTrue(repo.authState.value.isSignedIn)

        // Correct password reauth deletes account and transitions safely to Guest Mode
        val goodDelete = repo.deleteEmailAccount("Mayur2026")
        assertTrue(goodDelete is AuthActionResult.Success)
        assertTrue(repo.authState.value.isGuest)

        repo.dispose()
    }

    @Test
    fun googleLogin_andUnavailableFirebaseFallback_workWithoutCrashing() = runBlocking {
        val sink = RecordingAnalyticsSink()
        val analytics = MayurAnalyticsManager(authPrefs, sink, scope = testScope)
        analytics.setAnalyticsConsent(AnalyticsConsentState.GRANTED)

        // Unavailable Firebase degrades gracefully to Guest Mode
        val unavailableGateway = FakeAuthGateway(isAvailable = false)
        val unavailableRepo = MayurAuthRepository(context, authPrefs, analytics, unavailableGateway, scope = testScope)
        assertFalse(unavailableRepo.authState.value.isFirebaseAvailable)
        val offlineAuthAttempt = unavailableRepo.signInWithEmail("user@example.com", "Mayur2026")
        assertTrue(offlineAuthAttempt is AuthActionResult.Error)
        assertEquals(
            GuestOnlinePlaybackPolicy.GateDecision.ALLOW,
            unavailableRepo.evaluateOnlineTrackStart(isOnlineTrack = false, trackKey = "offline:1")
        )
        unavailableRepo.dispose()

        // Working Google Sign-In via ID token logs login_success(auth_method=google) and supports reauth delete
        val gateway = FakeAuthGateway(isAvailable = true)
        val repo = MayurAuthRepository(context, authPrefs, analytics, gateway, scope = testScope)
        val googleRes = repo.signInWithGoogleIdTokenInternal("valid-google-id-token")
        assertTrue(googleRes is AuthActionResult.Success)
        assertTrue(repo.authState.value.isSignedIn)
        assertEquals(AuthProviderType.GOOGLE, repo.authState.value.provider)
        val loginEvent = sink.loggedEvents.last { it.first == MayurAnalyticsManager.EVENT_LOGIN_SUCCESS }
        assertEquals("google", loginEvent.second["auth_method"])

        val deleteRes = repo.deleteGoogleAccountWithIdTokenInternal("fresh-reauth-token")
        assertTrue(deleteRes is AuthActionResult.Success)
        assertTrue(repo.authState.value.isGuest)
        repo.dispose()
    }

    @Test
    fun guestMode_allowsUnlimitedOnlineMusicAndVideo_withZeroTrackCountingOrPrompts() = runBlocking {
        val sink = RecordingAnalyticsSink()
        val analytics = MayurAnalyticsManager(authPrefs, sink, scope = testScope)
        val gateway = FakeAuthGateway()
        val repo = MayurAuthRepository(context, authPrefs, analytics, gateway, scope = testScope)
        val accessManager = FeatureAccessManager(repo.authState)

        assertTrue(repo.authState.value.isGuest)
        assertTrue(accessManager.canPlayOnlineMusic())
        assertTrue(accessManager.canPlayOnlineVideo())
        assertTrue(accessManager.canPlayOfflineMusic())
        assertTrue(accessManager.canUseDefaultSeekbar())

        // Guest can start 25+ distinct online music tracks without any limit or counter
        for (i in 1..25) {
            assertEquals(
                GuestOnlinePlaybackPolicy.GateDecision.ALLOW,
                repo.evaluateOnlineTrackStart(isOnlineTrack = true, trackKey = "url:online_track_$i")
            )
            assertFalse(
                "Guest online plays must never be counted",
                repo.recordOnlineTrackPlaybackStarted(isOnlineTrack = true, trackKey = "url:online_track_$i")
            )
        }

        // Offline tracks also remain unlimited
        for (i in 1..10) {
            assertEquals(
                GuestOnlinePlaybackPolicy.GateDecision.ALLOW,
                repo.evaluateOnlineTrackStart(isOnlineTrack = false, trackKey = "offline:$i")
            )
        }

        // Non-restricted features remain open for guests
        assertTrue(accessManager.canAccess("online_music_playback"))
        assertTrue(accessManager.canAccess("online_video_playback"))
        assertTrue(accessManager.canAccess("offline_music_playback"))
        assertTrue(accessManager.canAccess("default_seekbar"))

        repo.dispose()
    }

    @Test
    fun featureAccessManager_enforcesExactFiveRestrictedFeatures_disabledByDefault_unlockedOnLogin_restoredOnSignOut() = runBlocking {
        val sink = RecordingAnalyticsSink()
        val analytics = MayurAnalyticsManager(authPrefs, sink, scope = testScope)
        val gateway = FakeAuthGateway()
        val repo = MayurAuthRepository(context, authPrefs, analytics, gateway, scope = testScope)
        val accessManager = FeatureAccessManager(repo.authState)

        // 1. Default states for restricted features MUST be disabled/default
        assertFalse("Virtual pet Mayur must be disabled by default", MayurPetSettings.DEFAULT.enabled)
        assertEquals(
            "Ambient Weather Mode must be OFF by default",
            WeatherEffectMode.OFF,
            WeatherAmbientSettings.DEFAULT.mode
        )
        assertEquals(WeatherEffectMode.OFF, WeatherEffectMode.DEFAULT)
        assertFalse("Festival Atmosphere must be disabled by default", FestivalAtmosphereSettings.DEFAULT.enabled)
        assertEquals(SeekbarStyle.BLOCKS, SeekbarStyle.DEFAULT)

        // 2. Exact 5 restricted feature IDs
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

        // 3. In Guest Mode, all 5 restricted features are blocked with feature-specific prompts
        assertTrue(repo.authState.value.isGuest)
        for (feature in RestrictedFeature.entries) {
            assertFalse("Guest must not access ${feature.featureId}", accessManager.canAccess(feature))
            assertFalse("Guest must not access id ${feature.featureId}", accessManager.canAccess(feature.featureId))
            val decision = accessManager.evaluate(feature)
            assertTrue("Expected RequiresSignIn for ${feature.featureId}", decision is FeatureAccessDecision.RequiresSignIn)
            val prompt = (decision as FeatureAccessDecision.RequiresSignIn).prompt
            assertEquals(feature, prompt.feature)
            assertTrue(prompt.feature.promptTitle.contains("Sign in", ignoreCase = true))
        }

        // 4. After successful sign-in, all 5 features unlock (without mutating default disabled states)
        assertTrue(repo.signInWithGoogleIdTokenInternal("valid-google-id-token") is AuthActionResult.Success)
        assertTrue(repo.authState.value.isSignedIn)
        for (feature in RestrictedFeature.entries) {
            assertTrue("Signed-in user must access ${feature.featureId}", accessManager.canAccess(feature))
            assertEquals(FeatureAccessDecision.Allowed, accessManager.evaluate(feature))
        }
        // Defaults remain disabled until user explicitly opts in
        assertFalse(MayurPetSettings.DEFAULT.enabled)
        assertEquals(WeatherEffectMode.OFF, WeatherAmbientSettings.DEFAULT.mode)
        assertFalse(FestivalAtmosphereSettings.DEFAULT.enabled)

        // 5. After sign-out, guest restrictions immediately return while online playback stays unlimited
        assertTrue(repo.signOutToGuestMode() is AuthActionResult.Success)
        assertTrue(repo.authState.value.isGuest)
        for (feature in RestrictedFeature.entries) {
            assertFalse("Signed-out guest must be blocked from ${feature.featureId}", accessManager.canAccess(feature))
            assertTrue(accessManager.evaluate(feature) is FeatureAccessDecision.RequiresSignIn)
        }
        assertTrue(accessManager.canPlayOnlineMusic())
        assertTrue(accessManager.canPlayOnlineVideo())
        assertTrue(accessManager.canPlayOfflineMusic())
        assertTrue(accessManager.canUseDefaultSeekbar())

        repo.dispose()
    }

    @Test
    fun localPlaylistsAndCompressedProfilePhoto_surviveLoginAndLogoutIntact() = runBlocking {
        // Seed local Room playlist
        val playlistId = db.dao().insertPlaylist(PlaylistEntity(name = "My Local Favorites"))
        assertTrue(playlistId > 0L)

        // Create a large test PNG and import via UserProfilePreferences (must compress to local filesDir JPEG)
        val sourceImage = File(context.cacheDir, "test_avatar_source.png")
        val bmp = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        FileOutputStream(sourceImage).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        val profilePrefs = UserProfilePreferences(context)
        val storedAvatarUri = profilePrefs.persistPickedAvatar(Uri.fromFile(sourceImage))
        assertNotNull(storedAvatarUri)
        val avatarPath = Uri.parse(storedAvatarUri!!).path
        assertNotNull(avatarPath)
        val avatarFile = File(avatarPath!!)
        assertTrue("Compressed avatar must exist in app-private filesDir", avatarFile.exists())
        assertTrue("Avatar path must live inside filesDir", avatarFile.absolutePath.startsWith(context.filesDir.absolutePath))

        // Sign up, then sign out to Guest Mode
        val sink = RecordingAnalyticsSink()
        val analytics = MayurAnalyticsManager(authPrefs, sink, scope = testScope)
        val gateway = FakeAuthGateway()
        val repo = MayurAuthRepository(context, authPrefs, analytics, gateway, scope = testScope)
        assertTrue(repo.createAccountWithEmail("keepdata@example.com", "Mayur2026", "Mayur2026") is AuthActionResult.Success)
        assertTrue(repo.signOutToGuestMode() is AuthActionResult.Success)

        // Verify local Room playlists and local profile photo survived untouched
        val playlistsAfterLogout = db.dao().getAllPlaylistsFlow().first()
        assertEquals(1, playlistsAfterLogout.size)
        assertEquals("My Local Favorites", playlistsAfterLogout.first().name)
        assertTrue("Profile photo must survive login and logout", avatarFile.exists())
        assertEquals(storedAvatarUri, profilePrefs.userProfileFlow.first().avatarUri)

        sourceImage.delete()
        avatarFile.delete()
        repo.dispose()
    }

    @Test
    fun analytics_respectsOptOut_stripsPii_andFiresAllEightEventsExactlyOnce() = runBlocking {
        var nowMs = 1_000L
        val sink = RecordingAnalyticsSink()
        val analytics = MayurAnalyticsManager(
            authPreferences = authPrefs,
            sink = sink,
            clockMs = { nowMs },
            scope = testScope
        )

        // Opt-out / Undecided: zero events dispatched
        assertFalse(sink.isEnabled)
        analytics.logAppOpenIfNewSession(isSignedIn = false)
        analytics.onHomeVisibilityChanged(true)
        analytics.logPlaylistCreated(isOnlinePlaylist = false)
        assertTrue("No events may be sent before user opt-in", sink.loggedEvents.isEmpty())

        // Opt-in enabled
        analytics.setAnalyticsConsent(AnalyticsConsentState.GRANTED)
        assertTrue(sink.isEnabled)

        // Reset session/visibility for clean capture after opt-in
        analytics.onAppBackgrounded(isChangingConfigurations = false)
        nowMs += 40_000L

        // 1. app_open fires once per session (ignores duplicate foreground & rotation)
        analytics.logAppOpenIfNewSession(isSignedIn = false)
        analytics.logAppOpenIfNewSession(isSignedIn = false)
        analytics.onAppBackgrounded(isChangingConfigurations = true)
        analytics.logAppOpenIfNewSession(isSignedIn = false)

        // 2. home_view fires once per false->true transition (ignores recompositions)
        analytics.onHomeVisibilityChanged(true)
        analytics.onHomeVisibilityChanged(true)
        analytics.onHomeVisibilityChanged(true)

        // 3. login_success
        analytics.logLoginSuccess("google")

        // 4. signup_success
        analytics.logSignupSuccess("email")

        // 5. playlist_created
        analytics.logPlaylistCreated(isOnlinePlaylist = false)

        // 6. pet_interaction debounced across rapid taps
        analytics.logPetInteraction("tap")
        nowMs += 500L
        analytics.logPetInteraction("tap")

        // 7. achievement_unlocked fires strictly once per achievement ID
        analytics.logAchievementUnlocked("first_melody", "listening")
        analytics.logAchievementUnlocked("first_melody", "listening")

        // 8. cosmetic_equipped
        analytics.logCosmeticEquipped("headphones", "studio_gold_headphones")

        // Verify exact 8 custom event names, each logged exactly once
        val countsByEvent = sink.loggedEvents.groupingBy { it.first }.eachCount()
        assertEquals(MayurAnalyticsManager.ALLOWED_EVENTS, countsByEvent.keys)
        MayurAnalyticsManager.ALLOWED_EVENTS.forEach { name ->
            assertEquals("Event '$name' must fire exactly once", 1, countsByEvent[name])
        }

        // Verify PII scrubbing removes emails, URLs, tokens, and non-allowlisted keys
        val sanitized = analytics.sanitizeParams(
            mapOf(
                "auth_method" to "user@example.com",
                "playlist_scope" to "https://private.example/playlist",
                "category" to "Bearer secret_jwt_token",
                "user_email" to "secret@example.com",
                "cosmetic_slot" to "outfit"
            )
        )
        assertEquals(mapOf("cosmetic_slot" to "outfit"), sanitized)

        // Opt-out immediately halts collection
        analytics.setAnalyticsConsent(AnalyticsConsentState.DENIED)
        assertFalse(sink.isEnabled)
        val countBeforeOptOut = sink.loggedEvents.size
        analytics.logPlaylistCreated(isOnlinePlaylist = true)
        assertEquals(countBeforeOptOut, sink.loggedEvents.size)
    }

    @Test
    fun runtimePermissionPolicy_requestsStrictlyOfflineAudioPermissionOnlyAcrossApi26To36() {
        // API 26 and 32 -> strictly READ_EXTERNAL_STORAGE
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            RequiredMediaPermissionPolicy.requiredRuntimePermissions(sdkInt = 26)
        )
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            RequiredMediaPermissionPolicy.requiredRuntimePermissions(sdkInt = 32)
        )

        // API 33 and 36 -> strictly READ_MEDIA_AUDIO
        assertEquals(
            listOf(Manifest.permission.READ_MEDIA_AUDIO),
            RequiredMediaPermissionPolicy.requiredRuntimePermissions(sdkInt = 33)
        )
        assertEquals(
            listOf(Manifest.permission.READ_MEDIA_AUDIO),
            RequiredMediaPermissionPolicy.requiredRuntimePermissions(sdkInt = 36)
        )

        // Zero prohibited or unrelated permissions ever requested
        val allRequested = RequiredMediaPermissionPolicy.requiredRuntimePermissions(26) +
            RequiredMediaPermissionPolicy.requiredRuntimePermissions(36)
        assertTrue(allRequested.none { it in RequiredMediaPermissionPolicy.prohibitedRuntimePermissions })
        assertFalse(allRequested.contains(Manifest.permission.POST_NOTIFICATIONS))
    }
}
