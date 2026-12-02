package domain.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Strict least-privilege runtime permission policy for MAYUR.
 *
 * Only the audio media permission required for scanning and playing offline music files
 * is ever requested at runtime:
 * - Android 13+ (API 33+): [Manifest.permission.READ_MEDIA_AUDIO]
 * - Android 8.0–12L (API 26–32): [Manifest.permission.READ_EXTERNAL_STORAGE]
 *
 * Never requests location, contacts, microphone, camera, phone state, call logs, SMS,
 * nearby devices, broad all-files access, WRITE_EXTERNAL_STORAGE, or other unnecessary
 * dangerous permissions. Profile photos always use the zero-permission Android Photo Picker.
 */
object RequiredMediaPermissionPolicy {

    /**
     * Returns the single audio-reading runtime permission required for [sdkInt].
     */
    fun requiredOfflineMusicPermission(sdkInt: Int = Build.VERSION.SDK_INT): String {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    /**
     * Returns the complete list of runtime permissions MAYUR is allowed to request for [sdkInt].
     * Always contains strictly the one offline audio permission.
     */
    fun requiredRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
        return listOf(requiredOfflineMusicPermission(sdkInt))
    }

    /**
     * Returns only missing runtime permissions that still need to be requested from the user.
     */
    fun missingRuntimePermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): List<String> {
        val needed = requiredOfflineMusicPermission(sdkInt)
        val granted = ContextCompat.checkSelfPermission(context, needed) == PackageManager.PERMISSION_GRANTED
        return if (granted) emptyList() else listOf(needed)
    }

    /**
     * Checks whether the device has granted offline audio library access.
     */
    fun hasOfflineMusicPermission(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        val needed = requiredOfflineMusicPermission(sdkInt)
        return ContextCompat.checkSelfPermission(context, needed) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Returns the set of forbidden permissions MAYUR must never request.
     */
    val prohibitedRuntimePermissions: Set<String> = setOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.CAMERA,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_SMS,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO
    )
}
