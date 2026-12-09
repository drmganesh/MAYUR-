package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.service.SonoraMusicService
import data.network.InternetActivityProtectionController
import data.online.NetworkConnectivityMonitor
import data.preferences.HqAudioPreferences
import data.preferences.LyricsPreferences
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MayurCrashAuditApi30Test {

    @Test
    fun android11Api30_networkMonitorAndCorruptDataStoresRecoverSafely() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dsDir = File(context.filesDir, "datastore").apply { mkdirs() }
        val corruptBytes = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte())
        File(dsDir, "mayur_hq_audio_prefs.preferences_pb").writeBytes(corruptBytes)
        File(dsDir, "sonora_lyrics_preferences.preferences_pb").writeBytes(corruptBytes)

        assertNotNull(HqAudioPreferences(context).settingsFlow.first())
        assertNotNull(LyricsPreferences(context).appearanceFlow.first())

        val monitor = NetworkConnectivityMonitor(context)
        monitor.refreshState()
        assertNotNull(monitor.isOnline.value)
        monitor.unregister()

        InternetActivityProtectionController.initialize(context)
        InternetActivityProtectionController.onAppTaskRemoved(context)
        InternetActivityProtectionController.onAppForegrounded(context)
        assertFalse(InternetActivityProtectionController.shouldBlockBackgroundNetwork())
    }

    @Test
    fun android11Api30_musicServiceCreatesAndDestroysWithoutCrash() {
        val controller = Robolectric.buildService(SonoraMusicService::class.java).create()
        val service = controller.get()
        assertNotNull(service.notificationManager)
        controller.destroy()
    }
}
