package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.service.SonoraMusicService
import data.network.InternetActivityProtectionController
import data.preferences.DownloadPreferences
import data.preferences.InternetActivityProtectionPreferences
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class MayurCrashAuditApi26Test {

    @Test
    fun android8Api26_corruptDataStoreAndForegroundProtectionRecoverCleanly() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dsDir = File(context.filesDir, "datastore").apply { mkdirs() }
        val corruptBytes = byteArrayOf(0xFF.toByte(), 0xEE.toByte(), 0x00, 0x7F)
        File(dsDir, "sonora_download_prefs.preferences_pb").writeBytes(corruptBytes)
        File(dsDir, "mayur_internet_protection_prefs.preferences_pb").writeBytes(corruptBytes)

        assertNotNull(DownloadPreferences(context).locationConfigFlow.first())
        assertTrue(InternetActivityProtectionPreferences(context).persistedStopInternetWhenClosedFlow.first())

        InternetActivityProtectionController.initialize(context)
        InternetActivityProtectionController.onAppTaskRemoved(context)
        InternetActivityProtectionController.onAppForegrounded(context)
        assertFalse(InternetActivityProtectionController.shouldBlockBackgroundNetwork())
    }

    @Test
    fun android8Api26_musicServiceCreatesAndDestroysWithoutCrash() {
        val controller = Robolectric.buildService(SonoraMusicService::class.java).create()
        val service = controller.get()
        assertNotNull(service.notificationManager)
        controller.destroy()
    }
}
