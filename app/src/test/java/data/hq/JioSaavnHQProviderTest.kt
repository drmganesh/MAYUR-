package data.hq

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.Song
import data.preferences.HqAudioPreferences
import domain.auth.AuthSessionState
import domain.auth.FeatureAccessDecision
import domain.auth.FeatureAccessManager
import domain.hq.HqAudioSettings
import domain.hq.HqDownloadEligibility
import domain.hq.HqProviderConnectionStatus
import domain.hq.HqResolutionDecision
import domain.hq.JioSaavnAudioFormat
import domain.hq.JioSaavnLegalNotice
import domain.hq.JioSaavnTrack
import domain.online.AudioQualityPreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class JioSaavnHQProviderTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
    }

    private fun sampleOnlineSong(
        title: String = "Kesariya",
        artist: String = "Arijit Singh",
        album: String = "Brahmastra",
        durationMs: Long = 268_000L,
        contentUrl: String = "https://music.youtube.com/watch?v=BddP6PYo2gs"
    ): Song = Song(
        id = 1001L,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        uri = Uri.parse(contentUrl),
        albumId = 0L,
        dataPath = contentUrl,
        mimeType = "audio/mp4",
        sizeBytes = 0L,
        isOnline = true,
        providerKey = "youtube_music",
        providerName = "YT Music",
        serviceId = 0,
        contentUrl = contentUrl,
        artworkUrl = "https://i.ytimg.com/vi/BddP6PYo2gs/hqdefault.jpg"
    )

    private fun buildClient(
        requestCounter: AtomicInteger,
        responder: (url: String, attempt: Int) -> Pair<Int, String>
    ): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val count = requestCounter.incrementAndGet()
            val (code, body) = responder(req.url.toString(), count)
            if (code == -1) {
                throw IOException("Simulated network outage")
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .build()
    }

    private fun searchJson(vararg songObjects: String): String {
        return """{"success":true,"data":{"total":${songObjects.size},"start":1,"results":[${songObjects.joinToString(",")}]}}"""
    }

    private fun songLookupJson(songObject: String): String {
        return """{"success":true,"data":[$songObject]}"""
    }

    private fun songJsonObj(
        id: String = "yDeAS8Eh",
        name: String = "Kesariya",
        primaryArtist: String = "Arijit Singh",
        album: String = "Brahmastra",
        durationSec: Int = 268,
        language: String = "hindi",
        include320: Boolean = true,
        include160: Boolean = true,
        include96: Boolean = true,
        urlToken: String = "v1"
    ): String {
        val downloads = buildList {
            if (include96) {
                add("""{"quality":"96kbps","url":"https://aac.saavncdn.com/191/${id}_${urlToken}_96.mp4"}""")
            }
            if (include160) {
                add("""{"quality":"160kbps","url":"https://aac.saavncdn.com/191/${id}_${urlToken}_160.mp4"}""")
            }
            if (include320) {
                add("""{"quality":"320kbps","url":"https://aac.saavncdn.com/191/${id}_${urlToken}_320.mp4"}""")
            }
        }
        return """
            {
              "id": "$id",
              "name": "$name",
              "album": { "id": "alb1", "name": "$album" },
              "year": "2022",
              "duration": $durationSec,
              "language": "$language",
              "explicitContent": false,
              "artists": {
                "primary": [ { "id": "ar1", "name": "$primaryArtist" } ],
                "featured": []
              },
              "image": [
                { "quality": "500x500", "url": "https://c.saavncdn.com/191/${id}_500x500.jpg" }
              ],
              "downloadUrl": [${downloads.joinToString(",")}]
            }
        """.trimIndent()
    }

    @Test
    fun defaultHqModeIsOff_andMakesZeroJioSaavnRequests() = runBlocking {
        assertFalse("HQ Audio must default to OFF", HqAudioSettings.DEFAULT.enabled)
        val prefs = HqAudioPreferences(context)
        assertFalse(prefs.getSettings().enabled)

        val requests = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ -> 200 to searchJson(songJsonObj()) }
        )
        provider.syncState(HqAudioSettings.DEFAULT, isSignedIn = true)

        val decision = provider.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(decision is HqResolutionDecision.BypassToPrimary)
        assertEquals("Zero requests must be made when HQ mode is OFF", 0, requests.get())
    }

    @Test
    fun guestMode_blocksHqAudio_makesZeroRequests_andPreservesGuestPlayback() = runBlocking {
        val authFlow = MutableStateFlow(AuthSessionState(isSignedIn = false))
        val accessManager = FeatureAccessManager(authFlow)

        assertFalse(accessManager.canUseHqAudio())
        val accessDecision = accessManager.evaluateHqAudio()
        assertTrue(accessDecision is FeatureAccessDecision.RequiresSignIn)
        val prompt = (accessDecision as FeatureAccessDecision.RequiresSignIn).prompt
        assertTrue(prompt.customTitle?.contains("HQ Audio", ignoreCase = true) == true)

        assertTrue(accessManager.canPlayOnlineMusic())
        assertTrue(accessManager.canPlayOnlineVideo())

        val requests = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { false },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ -> 200 to searchJson(songJsonObj()) }
        )
        provider.syncState(HqAudioSettings(enabled = true), isSignedIn = false)
        assertFalse(provider.settings.value.enabled)
        assertEquals(HqProviderConnectionStatus.LOCKED_GUEST, provider.statusState.value.status)

        val decision = provider.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(decision is HqResolutionDecision.BypassToPrimary)

        val testResult = provider.testProviderConnection()
        assertFalse(testResult.reachable)
        assertEquals("Guest must NEVER trigger JioSaavn requests", 0, requests.get())
    }

    @Test
    fun signInDoesNotAutoEnable_andSignOutImmediatelyDisablesHqAccess() = runBlocking {
        val signedIn = AtomicBoolean(false)
        val requests = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { signedIn.get() },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ -> 200 to searchJson(songJsonObj()) }
        )

        signedIn.set(true)
        provider.syncState(HqAudioSettings.DEFAULT, isSignedIn = true)
        assertFalse("Signing in must not auto-enable HQ Audio", provider.settings.value.enabled)
        assertEquals(HqProviderConnectionStatus.DISABLED, provider.statusState.value.status)

        provider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        assertTrue(provider.settings.value.enabled)
        val hqDecision = provider.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(hqDecision is HqResolutionDecision.UseJioSaavnHq)
        val requestsBeforeSignOut = requests.get()
        assertTrue(requestsBeforeSignOut >= 1)

        signedIn.set(false)
        provider.disableForGuestSession()
        assertFalse(provider.settings.value.enabled)
        assertEquals(HqProviderConnectionStatus.LOCKED_GUEST, provider.statusState.value.status)

        val postSignOut = provider.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(postSignOut is HqResolutionDecision.BypassToPrimary)
        assertEquals("No new JioSaavn requests allowed after sign-out", requestsBeforeSignOut, requests.get())
    }

    @Test
    fun enabledAndAuthenticated_matching320KbpsTrack_resolvesVerifiedHqStream() = runBlocking {
        val requests = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ -> 200 to searchJson(songJsonObj()) }
        )
        provider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)

        val original = sampleOnlineSong()
        val decision = provider.fallbackManager.resolveOptionalHqStream(
            song = original,
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue("Expected UseJioSaavnHq but got $decision", decision is HqResolutionDecision.UseJioSaavnHq)
        val hq = decision as HqResolutionDecision.UseJioSaavnHq
        assertTrue(hq.isVerified320Kbps)
        assertEquals(320, hq.verifiedBitrateKbps)
        assertEquals(320, hq.resolvedStream.selectedStream.averageBitrateKbps)
        assertFalse("JioSaavn AAC must never claim lossless", hq.resolvedStream.selectedStream.isLossless)
        assertEquals(JioSaavnLegalNotice.PROVIDER_KEY, hq.resolvedStream.providerKey)
        assertEquals(original.contentUrl, hq.resolvedStream.contentUrl)
        assertEquals(original.title, hq.resolvedStream.title)
        assertEquals(original.artist, hq.resolvedStream.artist)
        assertTrue(hq.matchConfidence >= JioSaavnSongMatcher.MIN_CONFIDENCE_THRESHOLD)
    }

    @Test
    fun noMatchFound_fallsBackSilentlyToPrimaryProvider() = runBlocking {
        val requests = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ -> 200 to searchJson() }
        )
        provider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)

        val decision = provider.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(title = "Obscure Indie Demo Track 999", artist = "Unknown Local Band"),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(decision is HqResolutionDecision.FallbackToPrimary)
    }

    @Test
    fun strictSongMatcher_rejectsWrongVersionsArtistsDurationsAndLanguages() {
        val studioHindi = sampleOnlineSong(
            title = "Kesariya (From \"Brahmastra\") (Official Video)",
            artist = "Arijit Singh - Topic",
            album = "Brahmastra",
            durationMs = 268_000L
        )

        fun cand(
            title: String = "Kesariya",
            artist: String = "Arijit Singh",
            album: String = "Brahmastra",
            durationSec: Int = 268,
            language: String = "hindi"
        ) = JioSaavnTrack(
            id = "t1",
            title = title,
            primaryArtists = listOf(artist),
            albumName = album,
            durationSec = durationSec,
            language = language,
            downloadUrls = listOf(
                JioSaavnAudioFormat("320kbps", 320, "https://aac.saavncdn.com/t1_320.mp4", "m4a", "aac", "audio/mp4", true)
            )
        )

        assertTrue(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand()).isConfidentMatch)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand(title = "Kesariya (DJ Remix)")).isConfidentMatch)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand(title = "Kesariya (Live)")).isConfidentMatch)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand(title = "Kesariya - Instrumental")).isConfidentMatch)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand(title = "Kesariya (Slowed + Reverb)")).isConfidentMatch)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand(artist = "Random Cover Singer")).isConfidentMatch)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(studioHindi, cand(durationSec = 190)).isConfidentMatch)

        val tamilSong = sampleOnlineSong(title = "Kesariya (Tamil)", artist = "Sid Sriram", durationMs = 268_000L)
        assertFalse(JioSaavnSongMatcher.evaluateCandidate(tamilSong, cand(artist = "Sid Sriram", language = "hindi")).isConfidentMatch)
    }

    @Test
    fun lowerQualityStreams_neverMislabeled320Kbps_andLowBitrateFallsBack() = runBlocking {
        val requests = AtomicInteger(0)
        val provider160 = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ ->
                200 to searchJson(songJsonObj(include320 = false, include160 = true, include96 = true))
            }
        )
        provider160.syncState(HqAudioSettings(enabled = true), isSignedIn = true)

        val dec160 = provider160.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(dec160 is HqResolutionDecision.UseJioSaavnHq)
        val hq160 = dec160 as HqResolutionDecision.UseJioSaavnHq
        assertFalse(hq160.isVerified320Kbps)
        assertEquals(160, hq160.verifiedBitrateKbps)
        assertFalse(hq160.resolvedStream.providerName.contains("320"))
        assertTrue(hq160.resolvedStream.providerName.contains("160"))

        val provider96 = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { _, _ ->
                200 to searchJson(songJsonObj(include320 = false, include160 = false, include96 = true))
            }
        )
        provider96.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        val dec96 = provider96.fallbackManager.resolveOptionalHqStream(
            song = sampleOnlineSong(),
            qualityPreference = AudioQualityPreference.HIGHEST
        )
        assertTrue(dec96 is HqResolutionDecision.FallbackToPrimary)
    }

    @Test
    fun http429And403_triggerGracefulFallbackAndRateLimitCooldown() = runBlocking {
        val req429 = AtomicInteger(0)
        val provider429 = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(req429) { _, _ -> 429 to """{"success":false,"message":"Too many requests"}""" }
        )
        provider429.syncState(HqAudioSettings(enabled = true), isSignedIn = true)

        val d1 = provider429.fallbackManager.resolveOptionalHqStream(sampleOnlineSong(), AudioQualityPreference.AUTO)
        assertTrue(d1 is HqResolutionDecision.FallbackToPrimary)
        assertEquals(429, (d1 as HqResolutionDecision.FallbackToPrimary).httpStatusCode)
        assertTrue(provider429.searchRepository.isInRateLimitCooldown())
        assertEquals(HqProviderConnectionStatus.RATE_LIMITED, provider429.statusState.value.status)

        val countAfterFirst = req429.get()
        val d2 = provider429.fallbackManager.resolveOptionalHqStream(
            sampleOnlineSong(title = "Another Track", contentUrl = "https://music.youtube.com/watch?v=other"),
            AudioQualityPreference.AUTO
        )
        assertTrue(d2 is HqResolutionDecision.FallbackToPrimary)
        assertEquals(countAfterFirst, req429.get())

        val req403 = AtomicInteger(0)
        val provider403 = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(req403) { _, _ -> 403 to """{"success":false}""" }
        )
        provider403.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        val d403 = provider403.fallbackManager.resolveOptionalHqStream(sampleOnlineSong(), AudioQualityPreference.AUTO)
        assertTrue(d403 is HqResolutionDecision.FallbackToPrimary)
        assertEquals(403, (d403 as HqResolutionDecision.FallbackToPrimary).httpStatusCode)
    }

    @Test
    fun expiredStreamUrl_refreshesFreshUrlViaSongLookupEndpoint() = runBlocking {
        val requests = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(requests) { url, _ ->
                if (url.contains("/api/songs/")) {
                    200 to songLookupJson(songJsonObj(urlToken = "fresh_v2"))
                } else {
                    200 to searchJson(songJsonObj(urlToken = "expired_v1"))
                }
            }
        )
        provider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)

        val song = sampleOnlineSong()
        val initial = provider.fallbackManager.resolveOptionalHqStream(song, AudioQualityPreference.HIGHEST)
            as HqResolutionDecision.UseJioSaavnHq
        assertTrue(initial.resolvedStream.selectedStream.url.contains("expired_v1"))

        val refreshed = provider.fallbackManager.refreshExpiredHqStream(
            song = song,
            failedResolved = initial.resolvedStream,
            qualityPreference = AudioQualityPreference.HIGHEST,
            excludedStreamIds = emptySet()
        )
        assertNotNull(refreshed)
        assertTrue(refreshed!!.selectedStream.url.contains("fresh_v2"))
    }

    @Test
    fun providerOutageAndMalformedJson_fallbackSafelyWithoutCrashing() = runBlocking {
        val outageReqs = AtomicInteger(0)
        val outageProvider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(outageReqs) { _, _ -> -1 to "" }
        )
        outageProvider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        val outageDecision = outageProvider.fallbackManager.resolveOptionalHqStream(
            sampleOnlineSong(),
            AudioQualityPreference.AUTO
        )
        assertTrue(outageDecision is HqResolutionDecision.FallbackToPrimary)
        assertTrue(outageProvider.searchRepository.isInOutageCooldown())

        val badJsonReqs = AtomicInteger(0)
        val badJsonProvider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(badJsonReqs) { _, _ -> 200 to "{malformed_json_payload" }
        )
        badJsonProvider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        val badDecision = badJsonProvider.fallbackManager.resolveOptionalHqStream(
            sampleOnlineSong(),
            AudioQualityPreference.AUTO
        )
        assertTrue(badDecision is HqResolutionDecision.FallbackToPrimary)
    }

    @Test
    fun testProviderConnection_authenticatedUser_reportsReachableAndVerifiedBitrate() = runBlocking {
        val reqs = AtomicInteger(0)
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = buildClient(reqs) { _, _ -> 200 to searchJson(songJsonObj()) }
        )
        provider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)

        val result = provider.testProviderConnection()
        assertTrue(result.reachable)
        assertEquals(320, result.verifiedMaxBitrateKbps)
        assertEquals(HqProviderConnectionStatus.CONNECTED, provider.statusState.value.status)
    }

    @Test
    fun hqDownloadManager_enforcesSignInAndRightsPolicy() = runBlocking {
        val reqs = AtomicInteger(0)
        val client = buildClient(reqs) { _, _ -> 200 to searchJson(songJsonObj()) }

        val guestProvider = JioSaavnHQProvider(
            isSignedInProvider = { false },
            isNetworkOnlineProvider = { true },
            okHttpClient = client
        )
        val guestEligibility = guestProvider.downloadManager.evaluateDownloadEligibility(sampleOnlineSong())
        assertTrue(guestEligibility is HqDownloadEligibility.SignInRequired)
        assertEquals(0, reqs.get())

        val strictProvider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = client,
            rightsPolicy = HqDownloadRightsPolicy.DEFAULT_STRICT_POLICY
        )
        strictProvider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        val strictEligibility = strictProvider.downloadManager.evaluateDownloadEligibility(sampleOnlineSong())
        assertTrue(strictEligibility is HqDownloadEligibility.DisabledByRightsPolicy)

        val permittedProvider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = client,
            rightsPolicy = HqDownloadRightsPolicy { _, _ -> true }
        )
        permittedProvider.syncState(HqAudioSettings(enabled = true), isSignedIn = true)
        val permitted = permittedProvider.downloadManager.evaluateDownloadEligibility(sampleOnlineSong())
        assertTrue(permitted is HqDownloadEligibility.Permitted)
        val ok = permitted as HqDownloadEligibility.Permitted
        val candidate = permittedProvider.downloadManager.toDownloadFormatCandidate(ok.matchedTrack, ok.format)
        assertEquals(320, candidate.bitrateKbps)
        assertFalse(candidate.isLossless)
        assertTrue(candidate.summaryLabel.contains("320 kbps"))
    }

    @Test
    fun queryParamSongLookupFallback_and_catalogEndpoints_workWithAnirudhanishalSchema() = runBlocking {
        val reqs = AtomicInteger(0)
        val client = buildClient(reqs) { url, _ ->
            when {
                url.contains("/api/songs/yDeAS8Eh") -> 404 to """{"success":false}"""
                url.contains("/api/songs?id=yDeAS8Eh") -> 200 to songLookupJson(songJsonObj(urlToken = "openapi_v2"))
                url.contains("/api/search?") -> 200 to """{"success":true,"data":{"songs":{"results":[${songJsonObj()}]},"albums":{"results":[{"id":"alb1","name":"Brahmastra","year":"2022","language":"hindi"}]},"artists":{"results":[{"id":"ar1","name":"Arijit Singh"}]},"playlists":{"results":[{"id":"pl1","name":"Bollywood Hits","songCount":20}]}}}"""
                url.contains("/api/albums") -> 200 to """{"success":true,"data":{"id":"alb1","name":"Brahmastra","year":"2022","songs":[${songJsonObj()}]}}"""
                url.contains("/api/artists/ar1") -> 200 to """{"success":true,"data":{"id":"ar1","name":"Arijit Singh","followerCount":123456,"topSongs":[${songJsonObj()}]}}"""
                url.contains("/api/playlists") -> 200 to """{"success":true,"data":{"id":"pl1","name":"Bollywood Hits","songCount":1,"songs":[${songJsonObj()}]}}"""
                url.contains("/api/lyrics") -> 200 to """{"success":true,"data":{"lyrics":"Kesariya tera ishq hai piya","syncedLyrics":"[00:10.00]Kesariya tera","copyright":"Sony Music"}}"""
                else -> 404 to """{"success":false}"""
            }
        }
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = client
        )

        val meta = provider.metadataRepository.fetchTrackById("yDeAS8Eh", forceFreshStream = true)
        assertTrue(meta is JioSaavnMetadataRepository.MetadataResponse.Success)
        assertTrue((meta as JioSaavnMetadataRepository.MetadataResponse.Success).track.downloadUrls.first().url.contains("openapi_v2"))

        val searchAll = provider.catalogRepository.searchAll("Kesariya")
        assertTrue(searchAll is JioSaavnCatalogRepository.CatalogResult.Success)
        val g = (searchAll as JioSaavnCatalogRepository.CatalogResult.Success).data
        assertEquals(1, g.songs.size)
        assertEquals(1, g.albums.size)
        assertEquals(1, g.artists.size)
        assertEquals(1, g.playlists.size)

        val album = provider.catalogRepository.fetchAlbum(id = "alb1")
        assertTrue(album is JioSaavnCatalogRepository.CatalogResult.Success)
        assertEquals(1, (album as JioSaavnCatalogRepository.CatalogResult.Success).data.songs.size)

        val artist = provider.catalogRepository.fetchArtist(id = "ar1")
        assertTrue(artist is JioSaavnCatalogRepository.CatalogResult.Success)
        assertEquals("Arijit Singh", (artist as JioSaavnCatalogRepository.CatalogResult.Success).data.name)

        val playlist = provider.catalogRepository.fetchPlaylist(id = "pl1")
        assertTrue(playlist is JioSaavnCatalogRepository.CatalogResult.Success)
        assertEquals(1, (playlist as JioSaavnCatalogRepository.CatalogResult.Success).data.songs.size)

        val lyrics = provider.catalogRepository.fetchLyrics("yDeAS8Eh")
        assertTrue(lyrics is JioSaavnCatalogRepository.CatalogResult.Success)
        assertEquals("[00:10.00]Kesariya tera", (lyrics as JioSaavnCatalogRepository.CatalogResult.Success).data.syncedLyrics)
    }

    @Test
    fun verifyStreamUrl_blocksUnsafeHostsAndHttp_andAcceptsVerifiedAudio() = runBlocking {
        val reqs = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                reqs.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "audio/mp4")
                    .header("Content-Length", "1048576")
                    .body("".toResponseBody(null))
                    .build()
            }).build()
        val provider = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = client
        )

        assertFalse(provider.streamResolver.verifyStreamUrl("http://insecure.example.com/a.mp4").isValid)
        assertFalse(provider.streamResolver.verifyStreamUrl("https://169.254.169.254/latest/meta-data").isValid)
        assertFalse(provider.streamResolver.verifyStreamUrl("https://localhost/audio.mp4").isValid)
        assertEquals("Blocked URLs must never hit the network", 0, reqs.get())

        val valid = provider.streamResolver.verifyStreamUrl("https://aac.saavncdn.com/191/yDeAS8Eh_320.mp4")
        assertTrue(valid.isValid)
        assertEquals(200, valid.httpStatusCode)
        assertEquals(1048576L, valid.contentLengthBytes)
    }
}
