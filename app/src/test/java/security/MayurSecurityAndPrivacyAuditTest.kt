package security

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import data.download.DownloadExecutionEngine
import data.download.DownloadExecutionOutcome
import data.download.DownloadStorageHelper
import data.download.DownloadStreamSelector
import data.download.DownloadTaskEntity
import data.movies.TmdbApiClient
import data.online.NetworkConnectivityMonitor
import data.online.OnlineMusicRepository
import data.playlistimport.OkHttpSpotifyHttpClient
import data.playlistimport.SpotifyHttpClient
import data.playlistimport.SpotifyPlaylistImporter
import data.playlistimport.SpotifyTokenVault
import data.update.ApkPackageInspector
import data.update.ApkPackageVerifier
import data.update.InspectedPackageIdentity
import domain.download.DownloadQualityOption
import domain.download.DownloadState
import domain.download.DownloadTask
import domain.online.OnlineAudioStreamOption
import domain.online.OnlineResult
import domain.online.ResolvedOnlineStreamResult
import domain.online.StreamDeliveryType
import domain.playlistimport.ParsedPlaylistUrl
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import domain.update.ApkVerificationResult
import domain.update.UpdateErrorKind
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import util.SecureUrlValidator
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36])
class MayurSecurityAndPrivacyAuditTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var testDb: SonoraDatabase? = null

    @After
    fun tearDown() {
        testDb?.close()
        testDb = null
        ShadowStatFs.reset()
        data.network.InternetActivityProtectionController.resetForTesting()
    }

    private fun createMinimalApkZip(name: String): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write("BIN_MANIFEST".toByteArray())
            zip.closeEntry()
        }
        return file
    }

    @Test
    fun apkPackageVerifier_failsClosed_whenInstalledCertsUnavailableAndNoPin() {
        val apk = createMinimalApkZip("no_installed_certs.apk")
        val inspector = object : ApkPackageInspector {
            override fun inspectInstalledApp(): InspectedPackageIdentity = InspectedPackageIdentity(
                packageName = "com.aistudio.sonora.musica",
                versionCode = 15L,
                versionName = "1.4.8",
                signingCertSha256Digests = emptySet(),
                isDebuggable = false
            )

            override fun inspectApkArchive(apkFile: File): InspectedPackageIdentity = InspectedPackageIdentity(
                packageName = "com.aistudio.sonora.musica",
                versionCode = 16L,
                versionName = "1.4.9",
                signingCertSha256Digests = setOf("a".repeat(64)),
                isDebuggable = false,
                minSdkVersion = 26
            )
        }
        val verifier = ApkPackageVerifier(
            inspector = inspector,
            trustedReleaseCertSha256 = null,
            deviceSdkInt = 36,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = apk,
            expectedSizeBytes = apk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = "com.aistudio.sonora.musica",
            fallbackInstalledVersionCode = 15L
        )
        assertTrue("Verifier must fail closed when installed certs are missing", result is ApkVerificationResult.Invalid)
        assertEquals(UpdateErrorKind.SIGNATURE_MISMATCH, (result as ApkVerificationResult.Invalid).kind)
    }

    @Test
    fun apkPackageVerifier_rejectsBlankVersionName() {
        val apk = createMinimalApkZip("blank_version.apk")
        val cert = "b".repeat(64)
        val inspector = object : ApkPackageInspector {
            override fun inspectInstalledApp(): InspectedPackageIdentity = InspectedPackageIdentity(
                packageName = "com.aistudio.sonora.musica",
                versionCode = 15L,
                versionName = "1.4.8",
                signingCertSha256Digests = setOf(cert),
                isDebuggable = false
            )

            override fun inspectApkArchive(apkFile: File): InspectedPackageIdentity = InspectedPackageIdentity(
                packageName = "com.aistudio.sonora.musica",
                versionCode = 16L,
                versionName = "   ",
                signingCertSha256Digests = setOf(cert),
                isDebuggable = false,
                minSdkVersion = 26
            )
        }
        val verifier = ApkPackageVerifier(inspector = inspector, deviceSdkInt = 36, supportedAbis = listOf("arm64-v8a"))
        val result = verifier.verifyDownloadedApk(
            apkFile = apk,
            expectedSizeBytes = apk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = "com.aistudio.sonora.musica",
            fallbackInstalledVersionCode = 15L
        )
        assertTrue(result is ApkVerificationResult.Invalid)
        assertEquals(UpdateErrorKind.INVALID_APK, (result as ApkVerificationResult.Invalid).kind)
    }

    @Test
    fun spotifyAndTmdbClients_disableRedirects_andBlockUntrustedHosts() = runBlocking {
        val spotifyClient = OkHttpSpotifyHttpClient.defaultClient()
        assertFalse("Spotify client must not follow HTTP redirects", spotifyClient.followRedirects)
        assertFalse("Spotify client must not follow SSL redirects", spotifyClient.followSslRedirects)

        val tmdbClient = TmdbApiClient.defaultOkHttpClient()
        assertFalse("TMDB client must not follow HTTP redirects", tmdbClient.followRedirects)
        assertFalse("TMDB client must not follow SSL redirects", tmdbClient.followSslRedirects)

        val wrapper = OkHttpSpotifyHttpClient(spotifyClient)
        try {
            wrapper.get("https://evil.example.com/v1/playlists/abc", emptyMap())
            fail("Expected untrusted host to be blocked")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("Blocked", ignoreCase = true))
        }

        try {
            wrapper.get("http://api.spotify.com/v1/playlists/abc", emptyMap())
            fail("Expected cleartext Spotify request to be blocked")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("Blocked", ignoreCase = true))
        }
    }

    @Test
    fun spotifyPagination_rejectsSpoofedNextHost() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val requestedUrls = mutableListOf<String>()
        val fakeHttp = object : SpotifyHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): SpotifyHttpClient.HttpResponseData {
                requestedUrls.add(url)
                return SpotifyHttpClient.HttpResponseData(
                    code = 200,
                    body = """
                        {
                          "id": "pl1",
                          "name": "Test List",
                          "owner": {"display_name": "Tester"},
                          "tracks": {
                            "total": 2,
                            "next": "https://api.spotify.com.attacker.invalid/v1/playlists/pl1/tracks?offset=1",
                            "items": [
                              {
                                "is_local": false,
                                "track": {
                                  "id": "t1",
                                  "name": "Song One",
                                  "duration_ms": 210000,
                                  "artists": [{"name": "Artist One"}],
                                  "album": {"name": "Album One"}
                                }
                              }
                            ]
                          }
                        }
                    """.trimIndent()
                )
            }

            override suspend fun postForm(
                url: String,
                formParams: Map<String, String>,
                headers: Map<String, String>
            ): SpotifyHttpClient.HttpResponseData {
                return SpotifyHttpClient.HttpResponseData(
                    code = 200,
                    body = """{"access_token":"tok_123","expires_in":3600}"""
                )
            }
        }

        val importer = SpotifyPlaylistImporter(
            tokenVault = SpotifyTokenVault(context),
            clientIdProvider = { "valid_client_id_123456" },
            clientSecretProvider = { "valid_client_secret_123456" },
            httpClient = fakeHttp
        )

        val result = importer.fetchPlaylistPreview(
            ParsedPlaylistUrl(
                provider = PlaylistImportProvider.SPOTIFY,
                playlistId = "pl1",
                canonicalUrl = "https://open.spotify.com/playlist/pl1",
                rawInput = "https://open.spotify.com/playlist/pl1"
            )
        )
        assertTrue(result is PlaylistImportResult.Success)
        assertEquals("Spoofed pagination next host must never be fetched", 1, requestedUrls.size)
    }

    @Test
    fun safeRedirectGuardInterceptor_blocksLoopbackMetadataAndCleartext() {
        val guard = SecureUrlValidator.createSafeRedirectGuardInterceptor(
            allowHttp = false,
            allowPrivateHosts = false,
            allowedHosts = setOf("api.example.com")
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(guard)
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        // Metadata IP blocked
        try {
            client.newCall(Request.Builder().url("https://169.254.169.254/latest/meta-data").build()).execute()
            fail("Cloud metadata IP must be blocked")
        } catch (_: IOException) {
            // Expected
        }

        // Loopback blocked
        try {
            client.newCall(Request.Builder().url("https://127.0.0.1/secret").build()).execute()
            fail("Loopback IP must be blocked")
        } catch (_: IOException) {
            // Expected
        }

        // Cleartext HTTP blocked
        try {
            client.newCall(Request.Builder().url("http://api.example.com/v1").build()).execute()
            fail("Cleartext HTTP must be blocked")
        } catch (_: IOException) {
            // Expected
        }

        // Non-allowlisted host blocked
        try {
            client.newCall(Request.Builder().url("https://other.example.com/v1").build()).execute()
            fail("Host outside allowlist must be blocked")
        } catch (_: IOException) {
            // Expected
        }

        // Valid HTTPS allowlisted host allowed
        client.newCall(Request.Builder().url("https://api.example.com/v1").build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }
    }

    @Test
    fun downloadExecutionEngine_rejectsCleartextHttpInProduction_andRejectsHtmlErrorPayload() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        testDb = db
        val dao = db.dao()
        val connectivity = NetworkConnectivityMonitor(context)
        val onlineRepo = OnlineMusicRepository(dao, connectivity)
        val storageHelper = DownloadStorageHelper(context)
        val streamSelector = DownloadStreamSelector(onlineRepo, connectivity, storageHelper)
        val targetFolder = tempFolder.newFolder("downloads_target")
        val targetFolderUri = android.net.Uri.fromFile(targetFolder).toString()
        val stagingDir = storageHelper.getStagingDir()
        ShadowStatFs.registerStats(context.cacheDir.absolutePath, 10_000_000, 10_000_000, 10_000_000)
        ShadowStatFs.registerStats(stagingDir.absolutePath, 10_000_000, 10_000_000, 10_000_000)
        ShadowStatFs.registerStats(targetFolder.absolutePath, 10_000_000, 10_000_000, 10_000_000)

        // 1. Cleartext HTTP stream URL must be rejected when allowPrivateHostsForTests = false
        val taskHttp = DownloadTask(
            taskId = "task_http_reject",
            sourceKey = "ytm:http_reject",
            serviceId = 0,
            providerKey = "youtube_music",
            providerName = "YT Music",
            contentUrl = "https://music.youtube.com/watch?v=test1234567",
            title = "Test Song",
            artist = "Test Artist",
            album = "Downloads",
            durationMs = 180_000L,
            artworkUrl = null,
            qualityOption = DownloadQualityOption.BEST_AVAILABLE,
            selectedStreamId = "stream_http",
            formatLabel = "M4A",
            mimeType = "audio/mp4",
            fileExtension = "m4a",
            bitrateKbps = 128,
            state = DownloadState.WAITING,
            downloadedBytes = 0L,
            totalBytes = 1024L,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            targetFolderUri = targetFolderUri,
            stagingFilePath = null,
            outputFileUri = null,
            failureReason = null,
            retryCount = 0,
            createdAt = 1L,
            updatedAt = 1L
        )
        dao.upsertDownloadTask(DownloadTaskEntity.fromDomain(taskHttp))

        val prodEngine = DownloadExecutionEngine(
            dao = dao,
            onlineRepository = onlineRepo,
            storageHelper = storageHelper,
            streamSelector = streamSelector,
            requirePersistedSafPermission = false,
            allowPrivateHostsForTests = false,
            streamResolverOverride = { _, _ ->
                val stream = OnlineAudioStreamOption(
                    id = "stream_http",
                    url = "http://cdn.example.com/audio.m4a",
                    mimeType = "audio/mp4",
                    codec = "aac",
                    formatName = "M4A",
                    averageBitrateKbps = 128,
                    deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                    isAudioOnly = true
                )
                OnlineResult.Success(
                    ResolvedOnlineStreamResult(
                        serviceId = 0,
                        providerKey = taskHttp.providerKey,
                        providerName = taskHttp.providerName,
                        contentUrl = taskHttp.contentUrl,
                        title = taskHttp.title,
                        artist = taskHttp.artist,
                        artistUrl = null,
                        durationMs = taskHttp.durationMs,
                        artworkUrl = null,
                        selectedStream = stream,
                        availableStreams = listOf(stream)
                    )
                )
            }
        )
        val httpOutcome = prodEngine.executeTask("task_http_reject")
        assertTrue("Production download must reject cleartext HTTP URL, got: $httpOutcome", httpOutcome is DownloadExecutionOutcome.Failed)
        val httpReason = (httpOutcome as DownloadExecutionOutcome.Failed).reason
        assertTrue("Expected unsafe URL reason, got: $httpReason", httpReason.contains("unsafe", ignoreCase = true))

        // 2. HTML error page returned with HTTP 200 must be rejected cleanly
        val taskHtml = taskHttp.copy(taskId = "task_html_reject", sourceKey = "ytm:html_reject")
        dao.upsertDownloadTask(DownloadTaskEntity.fromDomain(taskHtml))

        val htmlMockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/html; charset=utf-8")
                    .body("<html><body>Error 503</body></html>".toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        val htmlEngine = DownloadExecutionEngine(
            dao = dao,
            onlineRepository = onlineRepo,
            storageHelper = storageHelper,
            streamSelector = streamSelector,
            okHttpClient = htmlMockClient,
            requirePersistedSafPermission = false,
            allowPrivateHostsForTests = true,
            streamResolverOverride = { _, _ ->
                val stream = OnlineAudioStreamOption(
                    id = "stream_http",
                    url = "https://cdn.example.com/audio.m4a",
                    mimeType = "audio/mp4",
                    codec = "aac",
                    formatName = "M4A",
                    averageBitrateKbps = 128,
                    deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                    isAudioOnly = true
                )
                OnlineResult.Success(
                    ResolvedOnlineStreamResult(
                        serviceId = 0,
                        providerKey = taskHtml.providerKey,
                        providerName = taskHtml.providerName,
                        contentUrl = taskHtml.contentUrl,
                        title = taskHtml.title,
                        artist = taskHtml.artist,
                        artistUrl = null,
                        durationMs = taskHtml.durationMs,
                        artworkUrl = null,
                        selectedStream = stream,
                        availableStreams = listOf(stream)
                    )
                )
            }
        )
        val htmlOutcome = htmlEngine.executeTask("task_html_reject")
        assertTrue("HTML response must be rejected as non-media", htmlOutcome is DownloadExecutionOutcome.Failed)
        assertTrue((htmlOutcome as DownloadExecutionOutcome.Failed).reason.contains("non-media", ignoreCase = true))
        assertTrue("No corrupt files committed", targetFolder.listFiles().orEmpty().isEmpty())
    }
}
