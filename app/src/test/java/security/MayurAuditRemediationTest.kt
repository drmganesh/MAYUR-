package security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import data.download.DownloadStorageHelper
import data.lyrics.SingAlongSyncClient
import data.video.YouTubeAccountActionClient
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import util.SecureUrlValidator
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36])
class MayurAuditRemediationTest {

    @Test
    fun singAlongSync_rejectsPrefixSpoofedPublicHosts_andDisablesRedirects() = runBlocking {
        val client = SingAlongSyncClient.defaultHttpClient()
        assertFalse("SingAlongSync client must not follow HTTP redirects", client.followRedirects)
        assertFalse("SingAlongSync client must not follow SSL redirects", client.followSslRedirects)

        // Spoofed host prefixes MUST NOT be treated as local/LAN
        assertFalse(SingAlongSyncClient.isLoopbackOrLan("http://10.attacker.com/api/health"))
        assertFalse(SingAlongSyncClient.isLoopbackOrLan("http://192.168.evil.example/api/health"))
        assertFalse(SingAlongSyncClient.isLoopbackOrLan("http://172.16.evil.example/api/health"))
        assertFalse(SingAlongSyncClient.isLoopbackOrLan("http://127.0.0.1.evil.example/api/health"))
        assertFalse(SingAlongSyncClient.isLoopbackOrLan("http://localhost.attacker.invalid/api/health"))

        // Real loopback / RFC1918 IPv4 literals remain allowed for opt-in self-hosted servers
        assertTrue(SingAlongSyncClient.isLoopbackOrLan("http://localhost:8000"))
        assertTrue(SingAlongSyncClient.isLoopbackOrLan("http://127.0.0.1:8000"))
        assertTrue(SingAlongSyncClient.isLoopbackOrLan("http://10.0.2.2:8000"))
        assertTrue(SingAlongSyncClient.isLoopbackOrLan("http://192.168.1.50:8000"))
        assertTrue(SingAlongSyncClient.isLoopbackOrLan("http://172.20.10.2:8000"))
        assertTrue(SingAlongSyncClient.isLoopbackOrLan("http://[::1]:8000"))

        // End-to-end SingAlongSyncClient blocks spoofed HTTP hosts and embedded credentials
        val syncClient = SingAlongSyncClient(client)
        assertFalse(syncClient.checkHealth("http://10.attacker.com"))
        assertFalse(syncClient.checkHealth("http://192.168.evil.example"))
        assertFalse(syncClient.checkHealth("http://user:pass@localhost:8000"))
        val result = syncClient.fetchKaraokeAlignment("http://10.attacker.com", "abc123")
        assertTrue(result is domain.lyrics.WordAlignmentResult.Unavailable)
    }

    @Test
    fun youTubeAccountActionClient_disablesRedirects_andPinsGoogleApisHost() {
        val client = YouTubeAccountActionClient.sharedHttpClient
        assertFalse("OAuth client must not follow HTTP redirects", client.followRedirects)
        assertFalse("OAuth client must not follow SSL redirects", client.followSslRedirects)

        try {
            client.newCall(Request.Builder().url("https://evil.example.com/youtube/v3/videos").build()).execute()
            fail("Non-Google API host must be blocked")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("Blocked", ignoreCase = true))
        }

        try {
            client.newCall(Request.Builder().url("http://www.googleapis.com/youtube/v3/videos").build()).execute()
            fail("Cleartext HTTP request with OAuth client must be blocked")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("Blocked", ignoreCase = true))
        }
    }

    @Test
    fun downloadStorageHelper_saveArtworkBytes_capsSizeAndContainsPath() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = DownloadStorageHelper(context)

        val oversized = ByteArray(SecureUrlValidator.MAX_IMAGE_BYTES.toInt() + 1)
        assertNull("Oversized artwork must be rejected", helper.saveArtworkBytes(42L, oversized))

        val valid = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val savedPath = helper.saveArtworkBytes(42L, valid)
        assertNotNull(savedPath)
        val savedFile = File(savedPath!!)
        val artDir = File(context.filesDir, "downloaded_art")
        assertTrue(helper.isInsideDirectory(savedFile, artDir))
        assertTrue(savedFile.exists())
        savedFile.delete()
    }

    @Test
    fun secureUrlValidator_redactsSensitiveQueryParamsAndHeaders() {
        val raw = "https://cdn.example.com/art.jpg?access_token=SECRET123&sig=ABCDEF&ok=1"
        val redacted = SecureUrlValidator.redactSensitiveForLogs(raw)
        assertFalse(redacted.contains("SECRET123"))
        assertFalse(redacted.contains("ABCDEF"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("ok=1"))
    }
}
