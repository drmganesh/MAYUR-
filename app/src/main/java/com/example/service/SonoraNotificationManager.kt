package com.example.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.palette.graphics.Palette
import com.example.MainActivity
import com.example.R
import com.example.SonoraApplication
import com.example.model.RepeatMode
import com.example.model.Song
import com.example.util.AlbumArtHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Flagship Android MediaStyle Notification Manager for SONORA.
 *
 * Implements real AndroidX MediaStyle notification, MediaSessionCompat state & metadata integration,
 * dynamic Palette color extraction, rounded artwork generation, and lock-screen media player support.
 */
class SonoraNotificationManager(
    private val service: SonoraMusicService,
    private val scope: CoroutineScope
) {

    companion object {
        const val NOTIFICATION_ID = 2026
        private const val DEFAULT_ACCENT_COLOR = 0xFFD4AF37.toInt() // Sonora Gold

        // Actions
        const val ACTION_PLAY = "com.example.sonora.ACTION_PLAY"
        const val ACTION_PAUSE = "com.example.sonora.ACTION_PAUSE"
        const val ACTION_NEXT = "com.example.sonora.ACTION_NEXT"
        const val ACTION_PREV = "com.example.sonora.ACTION_PREV"
        const val ACTION_SHUFFLE = "com.example.sonora.ACTION_SHUFFLE"
        const val ACTION_REPEAT = "com.example.sonora.ACTION_REPEAT"
        const val ACTION_STOP = "com.example.sonora.ACTION_STOP"
        const val ACTION_SEEK = "com.example.sonora.ACTION_SEEK"
        const val EXTRA_SEEK_POSITION = "com.example.sonora.EXTRA_SEEK_POSITION"
    }

    var mediaSession: MediaSessionCompat? = null
        private set

    internal var lastPublishedMetadata: MediaMetadataCompat? = null
        private set

    // Memory cache for rounded artwork bitmaps (keyed by song ID)
    private val roundedBitmapCache = object : LruCache<Long, Bitmap>(20) {}

    // Memory cache for extracted accent colors (keyed by song ID)
    private val accentColorCache = object : LruCache<Long, Int>(50) {}

    private var currentSong: Song? = null
    private var isPlayingState: Boolean = false
    private var isShuffleState: Boolean = false
    private var repeatModeState: RepeatMode = RepeatMode.OFF
    private var currentDeviceName: String = ""
    private var isForegroundActive = false
    val isForegroundNotificationActive: Boolean
        get() = isForegroundActive
    private var artworkLoadingJob: Job? = null
    private val prefs by lazy { com.example.data.SonoraPreferences(service) }
    private val sleepTimerPrefs by lazy { com.example.sleeptimer.SleepTimerController.getInstance(service.applicationContext) }

    init {
        setupMediaSession()
    }

    private fun setupMediaSession() {
        if (service.baseContext == null) return
        try {
            mediaSession = MediaSessionCompat(service, "SonoraMediaSession").apply {
                setCallback(object : MediaSessionCompat.Callback() {
                    override fun onPlay() {
                        service.handleRemotePlay()
                    }

                    override fun onPause() {
                        service.handleRemotePause()
                    }

                    override fun onSkipToNext() {
                        service.handleRemoteNext()
                    }

                    override fun onSkipToPrevious() {
                        service.handleRemotePrev()
                    }

                    override fun onSeekTo(pos: Long) {
                        service.handleRemoteSeek(pos)
                    }

                    override fun onSetShuffleMode(shuffleMode: Int) {
                        service.handleRemoteShuffle()
                    }

                    override fun onSetRepeatMode(repeatMode: Int) {
                        service.handleRemoteRepeat()
                    }

                    override fun onStop() {
                        service.handleExplicitStop()
                    }

                    override fun onCustomAction(action: String?, extras: android.os.Bundle?) {
                        when (action) {
                            ACTION_SHUFFLE -> service.handleRemoteShuffle()
                            ACTION_REPEAT -> service.handleRemoteRepeat()
                            ACTION_STOP -> service.handleExplicitStop()
                        }
                    }
                })
                isActive = true
            }
        } catch (e: Exception) {
            Log.e("SonoraNotifManager", "Failed initializing MediaSessionCompat", e)
            mediaSession = null
        }
    }

    /**
     * Updates notification and MediaSession state.
     */
    fun updateNotification(
        song: Song?,
        isPlaying: Boolean,
        isShuffle: Boolean = isShuffleState,
        repeatMode: RepeatMode = repeatModeState,
        deviceName: String = currentDeviceName,
        currentPositionMs: Long? = null
    ) {
        this.currentSong = song
        this.isPlayingState = isPlaying
        this.isShuffleState = isShuffle
        this.repeatModeState = repeatMode
        this.currentDeviceName = deviceName

        if (song == null) {
            clearNotification(deactivateSession = true)
            return
        }

        mediaSession?.let { session ->
            runCatching {
                if (!session.isActive) {
                    session.isActive = true
                }
            }.onFailure { err ->
                Log.w("SonoraNotifManager", "Failed activating MediaSession: ${err.javaClass.simpleName}")
            }
        }

        val position = currentPositionMs
            ?: if (service.isAudioEngineInitialized) service.audioEngine.currentPosition else 0L
        val duration = when {
            song.durationMs > 0L -> song.durationMs
            service.isAudioEngineInitialized -> service.audioEngine.duration
            else -> 0L
        }

        // 1. Immediately update MediaSession playback state for lock-screen seekbar & controls
        updatePlaybackState(isPlaying, position, duration, isShuffle, repeatMode)

        // 2. Check if artwork and accent color are cached
        val cachedRounded = roundedBitmapCache.get(song.id)
        val cachedColor = accentColorCache.get(song.id)

        if (cachedRounded != null && cachedColor != null) {
            updateMediaMetadata(song, cachedRounded, duration, deviceName)
            postNotification(song, isPlaying, isShuffle, repeatMode, cachedRounded, cachedColor, deviceName)
        } else {
            val fallbackArt = getFallbackArtworkBitmap()
            val fallbackColor = DEFAULT_ACCENT_COLOR
            updateMediaMetadata(song, fallbackArt, duration, deviceName)
            postNotification(song, isPlaying, isShuffle, repeatMode, fallbackArt, fallbackColor, deviceName)

            // Asynchronously decode embedded art, round bitmap, & extract dynamic palette off Main thread
            artworkLoadingJob?.cancel()
            artworkLoadingJob = scope.launch {
                try {
                    val rawBitmap = AlbumArtHelper.loadAlbumArt(service, song)
                    val finalArt = if (rawBitmap != null) {
                        withContext(Dispatchers.Default) {
                            createRoundedBitmap(rawBitmap, cornerRadiusPx = 16f)
                        }.also {
                            roundedBitmapCache.put(song.id, it)
                        }
                    } else {
                        fallbackArt
                    }

                    val accentColor = if (rawBitmap != null) {
                        extractAdaptiveAccentColor(rawBitmap).also {
                            accentColorCache.put(song.id, it)
                        }
                    } else {
                        DEFAULT_ACCENT_COLOR
                    }

                    withContext(Dispatchers.Main) {
                        if (currentSong?.id == song.id) {
                            updateMediaMetadata(song, finalArt, duration, deviceName)
                            postNotification(song, isPlayingState, isShuffleState, repeatModeState, finalArt, accentColor, deviceName)
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w("SonoraNotifManager", "Async artwork update skipped: ${t.javaClass.simpleName}")
                }
            }
        }
    }

    /**
     * Updates MediaSessionCompat's PlaybackState with exact position, speed, and actions.
     */
    fun updatePlaybackState(
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        isShuffle: Boolean,
        repeatMode: RepeatMode
    ) {
        val session = mediaSession ?: return

        val state = if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val actions = (
            PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE or
            PlaybackStateCompat.ACTION_SET_REPEAT_MODE or
            PlaybackStateCompat.ACTION_STOP
        )

        val shuffleCustomAction = PlaybackStateCompat.CustomAction.Builder(
            ACTION_SHUFFLE,
            if (isShuffle) "Shuffle On" else "Shuffle Off",
            if (isShuffle) R.drawable.ic_notif_shuffle_on else R.drawable.ic_notif_shuffle_off
        ).build()

        val repeatCustomAction = PlaybackStateCompat.CustomAction.Builder(
            ACTION_REPEAT,
            when (repeatMode) {
                RepeatMode.ONE -> "Repeat Track"
                RepeatMode.ALL -> "Repeat All"
                RepeatMode.OFF -> "Repeat Off"
            },
            when (repeatMode) {
                RepeatMode.ONE -> R.drawable.ic_notif_repeat_one
                RepeatMode.ALL -> R.drawable.ic_notif_repeat_all
                RepeatMode.OFF -> R.drawable.ic_notif_repeat_off
            }
        ).build()

        val stopCustomAction = PlaybackStateCompat.CustomAction.Builder(
            ACTION_STOP,
            "Stop Playback",
            R.drawable.ic_notif_stop
        ).build()

        val speed = if (isPlaying && service.isAudioEngineInitialized) {
            service.audioEngine.playbackSpeed
        } else if (isPlaying) {
            1.0f
        } else {
            0f
        }
        val stateBuilder = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(state, positionMs.coerceAtLeast(0L), speed, SystemClock.elapsedRealtime())
            .addCustomAction(shuffleCustomAction)
            .addCustomAction(repeatCustomAction)
            .addCustomAction(stopCustomAction)

        runCatching {
            session.setPlaybackState(stateBuilder.build())
        }.onFailure { err ->
            Log.w("SonoraNotifManager", "Failed updating MediaSession playback state: ${err.javaClass.simpleName}")
        }
    }

    private fun updateMediaMetadata(
        song: Song,
        artworkBitmap: Bitmap?,
        durationMs: Long,
        deviceName: String
    ) {
        val session = mediaSession ?: return
        val hifiMetadata = buildHifiSubtext(song, deviceName)

        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, song.title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, song.artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, song.album)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, song.title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, "${song.artist} • ${song.album}")
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_DESCRIPTION, hifiMetadata)

        if (artworkBitmap != null && !artworkBitmap.isRecycled) {
            // Put a single compact <=256px bitmap so Binder IPC stays far below the 1 MB TransactionTooLargeException limit.
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artworkBitmap)
        }

        val builtMetadata = metadataBuilder.build()
        lastPublishedMetadata = builtMetadata
        runCatching {
            session.setMetadata(builtMetadata)
        }.onFailure { err ->
            Log.w("SonoraNotifManager", "Failed updating MediaSession metadata: ${err.javaClass.simpleName}")
        }
    }

    private fun buildNotification(
        song: Song,
        isPlaying: Boolean,
        isShuffle: Boolean,
        repeatMode: RepeatMode,
        artworkBitmap: Bitmap,
        accentColor: Int,
        deviceName: String
    ): Notification {
        val openAppIntent = Intent(service, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            service, 0, openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val dismissPendingIntent = createServicePendingIntent(5, ACTION_STOP)
        val shufflePendingIntent = createServicePendingIntent(10, ACTION_SHUFFLE)
        val prevPendingIntent = createServicePendingIntent(11, ACTION_PREV)
        val playPauseAction = if (isPlaying) ACTION_PAUSE else ACTION_PLAY
        val playPausePendingIntent = createServicePendingIntent(12, playPauseAction)
        val nextPendingIntent = createServicePendingIntent(13, ACTION_NEXT)
        val repeatPendingIntent = createServicePendingIntent(14, ACTION_REPEAT)

        val shuffleIcon = if (isShuffle) R.drawable.ic_notif_shuffle_on else R.drawable.ic_notif_shuffle_off
        val shuffleTitle = if (isShuffle) "Shuffle On" else "Shuffle Off"

        val playPauseIcon = if (isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play
        val playPauseTitle = if (isPlaying) "Pause" else "Play"

        val repeatIcon = when (repeatMode) {
            RepeatMode.ONE -> R.drawable.ic_notif_repeat_one
            RepeatMode.ALL -> R.drawable.ic_notif_repeat_all
            RepeatMode.OFF -> R.drawable.ic_notif_repeat_off
        }
        val repeatTitle = when (repeatMode) {
            RepeatMode.ONE -> "Repeat: Track"
            RepeatMode.ALL -> "Repeat: All"
            RepeatMode.OFF -> "Repeat: Off"
        }

        val mediaStyle = MediaStyle()
        mediaSession?.let {
            mediaStyle.setMediaSession(it.sessionToken)
        }
        // Compact view: Prev (1), Play/Pause (2), Next (3)
        // Expanded view: Shuffle (0), Prev (1), Play/Pause (2), Next (3), Repeat (4)
        mediaStyle.setShowActionsInCompactView(1, 2, 3)
        mediaStyle.setShowCancelButton(true)
        mediaStyle.setCancelButtonIntent(dismissPendingIntent)

        val lockStyle = prefs.lockScreenStyle
        val hifiSubtext = if (lockStyle == com.example.model.LockScreenStyle.MINIMAL_PRIVATE) {
            null
        } else {
            val base = buildHifiSubtext(song, deviceName)
            val sleepLabel = runCatching { sleepTimerPrefs.state.value.compactLabel() }.getOrNull()
            if (sleepLabel != null) {
                if (base.isBlank()) "Sleep $sleepLabel" else "$base • Sleep $sleepLabel"
            } else {
                base
            }
        }
        val contentLine = if (lockStyle == com.example.model.LockScreenStyle.MINIMAL_PRIVATE) {
            song.artist
        } else {
            "${song.artist} • ${song.album}"
        }

        val builder = NotificationCompat.Builder(service, SonoraApplication.PLAYBACK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_sonora_logo)
            .setContentTitle(song.title)
            .setContentText(contentLine)
            .apply { if (hifiSubtext != null) setSubText(hifiSubtext) }
            .setLargeIcon(artworkBitmap)
            .setColor(accentColor)
            .setColorized(lockStyle == com.example.model.LockScreenStyle.MEDIA_COLORED)
            .setVisibility(
                if (prefs.showLockScreenControls) NotificationCompat.VISIBILITY_PUBLIC
                else NotificationCompat.VISIBILITY_SECRET
            )
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(dismissPendingIntent)
            .setStyle(mediaStyle)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        // Add 5 Actions in order (Compact view shows Prev, Play/Pause, Next; Expanded adds Shuffle & Stop):
        builder.addAction(shuffleIcon, shuffleTitle, shufflePendingIntent)
        builder.addAction(R.drawable.ic_notif_prev, "Previous", prevPendingIntent)
        builder.addAction(playPauseIcon, playPauseTitle, playPausePendingIntent)
        builder.addAction(R.drawable.ic_notif_next, "Next", nextPendingIntent)
        builder.addAction(R.drawable.ic_notif_stop, "Stop", dismissPendingIntent)

        return builder.build()
    }

    private fun postNotification(
        song: Song,
        isPlaying: Boolean,
        isShuffle: Boolean,
        repeatMode: RepeatMode,
        artworkBitmap: Bitmap,
        accentColor: Int,
        deviceName: String
    ) {
        if (service.baseContext == null) return
        val notification = buildNotification(
            song = song,
            isPlaying = isPlaying,
            isShuffle = isShuffle,
            repeatMode = repeatMode,
            artworkBitmap = artworkBitmap,
            accentColor = accentColor,
            deviceName = deviceName
        )

        val hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                service,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (!isForegroundActive) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceCompat.startForeground(
                        service,
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    service.startForeground(NOTIFICATION_ID, notification)
                }
                isForegroundActive = true
            } catch (e: Throwable) {
                Log.w("SonoraNotifManager", "startForeground failed: ${e.message}")
                if (hasNotificationPermission) {
                    try {
                        NotificationManagerCompat.from(service).notify(NOTIFICATION_ID, notification)
                    } catch (_: Throwable) {}
                }
            }
        } else if (hasNotificationPermission) {
            try {
                NotificationManagerCompat.from(service).notify(NOTIFICATION_ID, notification)
            } catch (_: Throwable) {
            }
        }
    }

    private fun createServicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(service, SonoraMusicService::class.java).apply { this.action = action }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(service, requestCode, intent, flags)
        } else {
            PendingIntent.getService(service, requestCode, intent, flags)
        }
    }

    /**
     * Guarantees Android 8.0+ (API 26+) startForegroundService / PendingIntent.getForegroundService
     * contracts are satisfied synchronously during onStartCommand before stopSelf or playback actions run.
     */
    fun ensureForegroundForServiceStart(fallbackSong: Song?, isPlaying: Boolean) {
        if (isForegroundActive || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val song = fallbackSong ?: currentSong
        if (song != null) {
            val cachedArt = roundedBitmapCache.get(song.id) ?: getFallbackArtworkBitmap()
            val accent = accentColorCache.get(song.id) ?: DEFAULT_ACCENT_COLOR
            postNotification(
                song = song,
                isPlaying = isPlaying,
                isShuffle = isShuffleState,
                repeatMode = repeatModeState,
                artworkBitmap = cachedArt,
                accentColor = accent,
                deviceName = currentDeviceName
            )
            return
        }

        val minimalNotification = NotificationCompat.Builder(service, SonoraApplication.PLAYBACK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_sonora_logo)
            .setContentTitle(domain.branding.AppBranding.APP_NAME)
            .setContentText(if (isPlaying) "Playback active" else "Playback paused")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    service,
                    NOTIFICATION_ID,
                    minimalNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                service.startForeground(NOTIFICATION_ID, minimalNotification)
            }
            isForegroundActive = true
        } catch (e: Throwable) {
            Log.w("SonoraNotifManager", "Minimal startForeground failed: ${e.message}")
        }
    }

    fun clearNotification(deactivateSession: Boolean = true) {
        artworkLoadingJob?.cancel()
        currentSong = null
        isPlayingState = false
        if (isForegroundActive) {
            try {
                ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
            } catch (e: Throwable) {
                Log.w("SonoraNotifManager", "stopForeground failed: ${e.message}")
            }
            isForegroundActive = false
        }
        try {
            NotificationManagerCompat.from(service).cancel(NOTIFICATION_ID)
        } catch (_: Throwable) {}

        if (deactivateSession) {
            mediaSession?.let { session ->
                try {
                    session.setPlaybackState(
                        PlaybackStateCompat.Builder()
                            .setActions(0L)
                            .setState(PlaybackStateCompat.STATE_NONE, 0L, 0f, SystemClock.elapsedRealtime())
                            .build()
                    )
                    session.setMetadata(null)
                    session.isActive = false
                } catch (e: Throwable) {
                    Log.w("SonoraNotifManager", "Failed clearing MediaSession state: ${e.message}")
                }
            }
        }
    }

    private fun buildHifiSubtext(song: Song, deviceName: String): String {
        val brand = domain.branding.AppBranding.APP_NAME
        if (!prefs.showNotificationFormatBadge) {
            return if (deviceName.isNotBlank() && !deviceName.equals("Phone Speaker", ignoreCase = true)) {
                "$brand • $deviceName"
            } else {
                brand
            }
        }
        val formatInfo = song.audioFormatInfo
        val devTag = if (deviceName.isNotBlank() && !deviceName.equals("Phone Speaker", ignoreCase = true)) {
            " • $deviceName"
        } else {
            ""
        }
        return "$brand • $formatInfo$devTag"
    }

    private suspend fun extractAdaptiveAccentColor(bitmap: Bitmap): Int = withContext(Dispatchers.Default) {
        try {
            val palette = Palette.from(bitmap).generate()
            val swatch = palette.vibrantSwatch
                ?: palette.dominantSwatch
                ?: palette.darkVibrantSwatch
                ?: palette.lightVibrantSwatch
                ?: palette.mutedSwatch

            if (swatch != null) {
                val rgb = swatch.rgb
                val hsl = FloatArray(3)
                ColorUtils.colorToHSL(rgb, hsl)
                hsl[1] = hsl[1].coerceIn(0.4f, 0.9f)
                hsl[2] = hsl[2].coerceIn(0.35f, 0.65f)
                ColorUtils.HSLToColor(hsl)
            } else {
                DEFAULT_ACCENT_COLOR
            }
        } catch (e: Throwable) {
            DEFAULT_ACCENT_COLOR
        }
    }

    private fun createRoundedBitmap(source: Bitmap, cornerRadiusPx: Float): Bitmap {
        val size = 256
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        if (source.isRecycled || source.width <= 0 || source.height <= 0) {
            canvas.drawColor(0xFF18112C.toInt())
            return output
        }
        val scaled = Bitmap.createScaledBitmap(source, size, size, true)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, size, size)
        val rectF = RectF(rect)

        canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, rect, rect, paint)
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        return output
    }

    private val cachedFallbackArtwork: Bitmap by lazy {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val drawable = runCatching {
            ContextCompat.getDrawable(service, R.drawable.ic_default_album_art)
        }.getOrNull()
        if (drawable != null) {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        } else {
            canvas.drawColor(0xFF18112C.toInt())
        }
        val rounded = createRoundedBitmap(bitmap, 16f)
        if (rounded !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        rounded
    }

    private fun getFallbackArtworkBitmap(): Bitmap = cachedFallbackArtwork

    fun release() {
        artworkLoadingJob?.cancel()
        runCatching {
            mediaSession?.apply {
                isActive = false
                release()
            }
        }
        mediaSession = null
        roundedBitmapCache.evictAll()
        accentColorCache.evictAll()
    }
}
