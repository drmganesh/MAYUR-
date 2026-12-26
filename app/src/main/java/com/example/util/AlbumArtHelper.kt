package com.example.util

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object AlbumArtHelper {

    private const val TAG = "AlbumArtHelper"
    private const val DISK_CACHE_BYTES = 48L * 1024L * 1024L // 48MB persistent artwork disk cache

    // Memory cache for decoded album artwork bitmaps (~12.5% of VM heap, capped cleanly)
    private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSize = (maxMemory / 8).coerceIn(12 * 1024, 52 * 1024)
    private val memoryCache = object : LruCache<String, Bitmap>(cacheSize) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    // Companion cache for Compose ImageBitmap wrappers so recycled LazyColumn/LazyRow items
    // avoid repeated asImageBitmap() allocations on every composition.
    private val imageBitmapCache = object : LruCache<String, ImageBitmap>(256) {}

    // Negative cache to prevent repeated disk I/O and JNI calls for tracks without artwork
    private val noArtCache = object : LruCache<String, Boolean>(1000) {}

    // Bound concurrent bitmap decodes so fast scrolling never saturates all CPU cores
    private val decodeSemaphore = Semaphore(permits = 4)

    // Coalesce concurrent requests for the exact same artwork key to avoid duplicate HTTP + decodes
    private val inFlightRequests = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()

    @Volatile
    private var cachedArtHttpClient: okhttp3.OkHttpClient? = null

    private fun getDiskCachedHttpClient(context: Context): okhttp3.OkHttpClient {
        cachedArtHttpClient?.let { return it }
        return synchronized(this) {
            cachedArtHttpClient ?: run {
                val baseClient = data.online.NewPipeInitializer.getDownloader().okHttpClient
                val cacheDir = File(context.cacheDir, "mayur_album_art_cache")
                baseClient.newBuilder()
                    .cache(okhttp3.Cache(cacheDir, DISK_CACHE_BYTES))
                    .build()
                    .also { cachedArtHttpClient = it }
            }
        }
    }

    private fun buildCacheKey(
        song: Song,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD
    ): String {
        return when {
            song.isOnline -> {
                val resolved = data.artwork.AlbumArtworkQualityManager.resolveArtworkRequest(
                    rawUrl = song.artworkUrl,
                    role = role
                )
                if (!song.artworkUrl.isNullOrBlank() && resolved.cacheKey.isNotBlank()) {
                    // Share cached artwork across tracks sharing the exact same artwork URL
                    "online_${resolved.tier.cachePrefix}_${resolved.cacheKey}"
                } else {
                    "online_${resolved.tier.cachePrefix}_${resolved.cacheKey}_${song.id}"
                }
            }
            song.sourceType == "DOWNLOADED" -> {
                val artPath = song.artworkUrl?.takeIf { it.isNotBlank() }
                if (artPath != null) "dl_art_${artPath.hashCode()}_${role.name}"
                else "dl_${song.id}_${song.uri}_${role.name}"
            }
            song.albumId > 0L -> {
                // Share MediaStore album artwork across all tracks in the same album to prevent
                // 5-15x duplicate decodes and cache thrashing during library/album scrolling.
                "album_${song.albumId}_${role.name}"
            }
            else -> "art_0_${song.id}_${role.name}"
        }
    }

    internal fun cacheKeyForTesting(
        song: Song,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD
    ): String = buildCacheKey(song, role)

    internal fun putCachedBitmapForTesting(
        song: Song,
        bitmap: Bitmap,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD
    ) {
        val key = buildCacheKey(song, role)
        memoryCache.put(key, bitmap)
        imageBitmapCache.put(key, bitmap.asImageBitmap())
    }

    internal fun cacheEntryCountForTesting(): Int = memoryCache.putCount()

    fun clearOnlineArtworkCache() {
        memoryCache.evictAll()
        imageBitmapCache.evictAll()
        noArtCache.evictAll()
    }

    /**
     * Releases cached artwork proportionally when Android signals memory pressure or UI backgrounding,
     * keeping long listening sessions free of OOM/GC stutters without affecting audio playback.
     */
    fun trimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                memoryCache.evictAll()
                imageBitmapCache.evictAll()
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                imageBitmapCache.trimToSize(32)
                memoryCache.trimToSize(memoryCache.maxSize() / 2)
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                imageBitmapCache.trimToSize(64)
                memoryCache.trimToSize(memoryCache.maxSize() / 2)
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                imageBitmapCache.trimToSize(96)
                memoryCache.trimToSize((memoryCache.maxSize() * 3) / 4)
            }
        }
    }

    internal fun targetDimensionForRole(role: data.artwork.ArtworkDisplayRole): Int = when (role) {
        data.artwork.ArtworkDisplayRole.THUMBNAIL -> 224
        data.artwork.ArtworkDisplayRole.CARD -> 384
        data.artwork.ArtworkDisplayRole.ALBUM_HEADER -> 640
        data.artwork.ArtworkDisplayRole.NOW_PLAYING -> 768
    }

    /**
     * Gently warms the artwork memory/disk cache for upcoming carousel or list items
     * without saturating the decode semaphore.
     */
    suspend fun preloadAlbumArt(
        context: Context,
        songs: List<Song>,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD,
        maxCount: Int = 4
    ) = withContext(Dispatchers.IO) {
        if (songs.isEmpty() || maxCount <= 0) return@withContext
        val appCtx = context.applicationContext
        var loaded = 0
        for (song in songs) {
            if (loaded >= maxCount) break
            if (getCachedBitmap(song, role) != null) continue
            loadAlbumArt(appCtx, song, role)
            loaded++
        }
    }

    fun getCachedBitmap(
        song: Song?,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD
    ): Bitmap? {
        if (song == null || song.isDemoTrack) return null
        memoryCache.get(buildCacheKey(song, role))?.let { return it }
        // Reuse already-decoded higher-resolution artwork when requesting a smaller role to avoid flicker/re-decode
        if (role == data.artwork.ArtworkDisplayRole.THUMBNAIL) {
            memoryCache.get(buildCacheKey(song, data.artwork.ArtworkDisplayRole.CARD))?.let { return it }
            memoryCache.get(buildCacheKey(song, data.artwork.ArtworkDisplayRole.NOW_PLAYING))?.let { return it }
        } else if (role == data.artwork.ArtworkDisplayRole.CARD) {
            memoryCache.get(buildCacheKey(song, data.artwork.ArtworkDisplayRole.NOW_PLAYING))?.let { return it }
        }
        return null
    }

    /**
     * Returns a cached Compose [ImageBitmap] for [song]/[role] or wraps [bitmap] once and caches it.
     * Eliminates repeated `asImageBitmap()` wrapper creation while scrolling lists.
     */
    fun getCachedImageBitmap(
        song: Song?,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD,
        bitmap: Bitmap? = null
    ): ImageBitmap? {
        if (song == null || song.isDemoTrack) return bitmap?.asImageBitmap()
        val key = buildCacheKey(song, role)
        imageBitmapCache.get(key)?.let { return it }
        if (role == data.artwork.ArtworkDisplayRole.THUMBNAIL) {
            imageBitmapCache.get(buildCacheKey(song, data.artwork.ArtworkDisplayRole.CARD))?.let { return it }
            imageBitmapCache.get(buildCacheKey(song, data.artwork.ArtworkDisplayRole.NOW_PLAYING))?.let { return it }
        } else if (role == data.artwork.ArtworkDisplayRole.CARD) {
            imageBitmapCache.get(buildCacheKey(song, data.artwork.ArtworkDisplayRole.NOW_PLAYING))?.let { return it }
        }
        val resolvedBitmap = bitmap ?: getCachedBitmap(song, role) ?: return null
        return resolvedBitmap.asImageBitmap().also { imageBitmapCache.put(key, it) }
    }

    suspend fun loadAlbumArt(
        context: Context,
        song: Song?,
        role: data.artwork.ArtworkDisplayRole = data.artwork.ArtworkDisplayRole.CARD
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (song == null) return@withContext null

        // Demo tracks synthesized on device do not contain embedded image tags
        if (song.isDemoTrack) return@withContext null

        val cacheKey = buildCacheKey(song, role)
        getCachedBitmap(song, role)?.let { return@withContext it }
        if (noArtCache.get(cacheKey) == true) return@withContext null

        // Deduplicate concurrent requests for the same key (e.g. fast scroll recycling or shared album)
        inFlightRequests[cacheKey]?.let { existing ->
            return@withContext runCatching { existing.await() }.getOrNull()
        }
        val deferred = CompletableDeferred<Bitmap?>()
        val raced = inFlightRequests.putIfAbsent(cacheKey, deferred)
        if (raced != null) {
            return@withContext runCatching { raced.await() }.getOrNull()
        }

        try {
            val result = decodeSemaphore.withPermit {
                currentCoroutineContext().ensureActive()
                getCachedBitmap(song, role)?.let { return@withPermit it }
                if (noArtCache.get(cacheKey) == true) return@withPermit null
                loadAlbumArtInternal(context, song, role, cacheKey)
            }
            if (result != null) {
                imageBitmapCache.put(cacheKey, result.asImageBitmap())
            }
            deferred.complete(result)
            result
        } catch (ce: CancellationException) {
            deferred.cancel(ce)
            throw ce
        } catch (t: Throwable) {
            deferred.complete(null)
            Log.w(TAG, "Unexpected error loading artwork for song id=${song.id}", t)
            null
        } finally {
            inFlightRequests.remove(cacheKey, deferred)
        }
    }

    private fun loadAlbumArtInternal(
        context: Context,
        song: Song,
        role: data.artwork.ArtworkDisplayRole,
        cacheKey: String
    ): Bitmap? {
        if (song.isOnline) {
            val resolvedReq = data.artwork.AlbumArtworkQualityManager.resolveArtworkRequest(
                rawUrl = song.artworkUrl,
                role = role
            )
            val candidateUrls = listOfNotNull(resolvedReq.primaryUrl, resolvedReq.fallbackUrl).distinct()
            if (candidateUrls.isEmpty()) {
                noArtCache.put(cacheKey, true)
                return null
            }
            val maxDim = minOf(resolvedReq.maxDecodePx, targetDimensionForRole(role).coerceAtLeast(384))
            var loadedRemote: Bitmap? = null
            val client = getDiskCachedHttpClient(context.applicationContext)
            for (url in candidateUrls) {
                loadedRemote = try {
                    val request = okhttp3.Request.Builder()
                        .url(url)
                        .cacheControl(
                            okhttp3.CacheControl.Builder()
                                .maxStale(7, java.util.concurrent.TimeUnit.DAYS)
                                .build()
                        )
                        .get()
                        .build()
                    client.newCall(request).execute().use { response ->
                        val bytes = if (response.isSuccessful) {
                            response.body?.byteStream()?.use { stream ->
                                util.SecureUrlValidator.readBoundedBytes(stream, 6L * 1024L * 1024L)
                            }
                        } else {
                            null
                        }
                        if (bytes != null && bytes.isNotEmpty()) {
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            var inSampleSize = 1
                            while (bounds.outWidth / inSampleSize > maxDim || bounds.outHeight / inSampleSize > maxDim) {
                                inSampleSize *= 2
                            }
                            val decodeOpts = BitmapFactory.Options().apply {
                                this.inSampleSize = inSampleSize
                                inPreferredConfig = if (
                                    role == data.artwork.ArtworkDisplayRole.NOW_PLAYING &&
                                    resolvedReq.tier == data.artwork.ArtworkResolutionTier.HD
                                ) {
                                    Bitmap.Config.ARGB_8888
                                } else {
                                    Bitmap.Config.RGB_565
                                }
                            }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                        } else null
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val safeUrl = util.SecureUrlValidator.redactSensitiveForLogs(url)
                    Log.w(TAG, "Failed loading online artwork ($safeUrl) for ${song.title}: ${t.message}")
                    null
                }
                if (loadedRemote != null) break
            }
            if (loadedRemote != null) {
                memoryCache.put(cacheKey, loadedRemote)
            } else {
                noArtCache.put(cacheKey, true)
            }
            return loadedRemote
        }

        var bitmap: Bitmap? = null
        val roleDim = targetDimensionForRole(role)
        try {

        // WAV files do not contain embedded artwork recognized by MediaMetadataRetriever
        val isWav = song.mimeType.contains("wav", ignoreCase = true) ||
                song.dataPath.endsWith(".wav", ignoreCase = true) ||
                song.uri.path?.endsWith(".wav", ignoreCase = true) == true

        if (isWav) {
            noArtCache.put(cacheKey, true)
            return null
        }

        // 1. Try Android 10+ (API 29+) ContentResolver loadThumbnail (uses MediaStore OS thumbnail cache directly)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && song.uri.scheme == "content") {
            try {
                bitmap = context.contentResolver.loadThumbnail(song.uri, Size(roleDim, roleDim), null)
            } catch (_: Exception) {
                // MediaStore thumbnail unavailable
            }
        }

        // 2. Try legacy content://media/external/audio/albumart/<albumId>
        if (bitmap == null && song.albumId > 0 && song.uri.scheme == "content") {
            try {
                val albumArtUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),
                    song.albumId
                )
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(albumArtUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                    var inSampleSize = 1
                    while (boundsOpts.outWidth / inSampleSize > roleDim || boundsOpts.outHeight / inSampleSize > roleDim) {
                        inSampleSize *= 2
                    }
                    val decodeOpts = BitmapFactory.Options().apply {
                        this.inSampleSize = inSampleSize
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    context.contentResolver.openInputStream(albumArtUri)?.use { stream ->
                        bitmap = BitmapFactory.decodeStream(stream, null, decodeOpts)
                    }
                }
            } catch (_: Exception) {
                // Legacy URI unavailable
            }
        }

        // 3. Try extracting genuine embedded picture via MediaMetadataRetriever (ID3 APIC / FLAC Picture)
        // ONLY if pre-check confirms the file actually contains embedded picture metadata
        // to prevent native MediaMetadataRetrieverJNI getEmbeddedPicture error logs.
        if (bitmap == null && mayHaveEmbeddedArt(song)) {
            try {
                val mmr = MediaMetadataRetriever()
                try {
                    if (song.dataPath.isNotBlank() && File(song.dataPath).exists()) {
                        mmr.setDataSource(song.dataPath)
                    } else {
                        mmr.setDataSource(context, song.uri)
                    }
                    val rawBytes = mmr.embeddedPicture
                    if (rawBytes != null && rawBytes.isNotEmpty()) {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                        var inSampleSize = 1
                        while (opts.outWidth / inSampleSize > roleDim || opts.outHeight / inSampleSize > roleDim) {
                            inSampleSize *= 2
                        }
                        val decodeOpts = BitmapFactory.Options().apply {
                            this.inSampleSize = inSampleSize
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                        bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                    }
                } finally {
                    try { mmr.release() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
                // Extraction failed
            }
        }

        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Failed loading album artwork for song id=${song.id}", t)
            bitmap = null
        }

        // 4. Fallback for downloaded tracks: decode local cached thumbnail image (strictly offline, no network)
        if (bitmap == null && !song.artworkUrl.isNullOrBlank()) {
            val localPath = when {
                song.artworkUrl.startsWith("file://") -> song.artworkUrl.removePrefix("file://")
                song.artworkUrl.startsWith("/") -> song.artworkUrl
                else -> null
            }
            if (localPath != null) {
                val f = File(localPath)
                if (f.exists() && f.canRead() && f.length() > 0L) {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                        var inSampleSize = 1
                        while (opts.outWidth / inSampleSize > roleDim || opts.outHeight / inSampleSize > roleDim) {
                            inSampleSize *= 2
                        }
                        val decodeOpts = BitmapFactory.Options().apply {
                            this.inSampleSize = inSampleSize
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                        bitmap = BitmapFactory.decodeFile(f.absolutePath, decodeOpts)
                    }
                }
            }
        }

        // Cache the decoded bitmap or record negative cache
        if (bitmap != null) {
            memoryCache.put(cacheKey, bitmap)
        } else {
            noArtCache.put(cacheKey, true)
        }

        return bitmap
    }

    /**
     * Efficiently checks whether an audio file may have embedded image tags (e.g. ID3v2 APIC or FLAC Picture)
     * without invoking native MediaMetadataRetriever on formats without image tags.
     */
    private fun mayHaveEmbeddedArt(song: Song): Boolean {
        if (song.isDemoTrack) return false
        val nameLower = (song.dataPath.ifBlank { song.uri.path ?: "" }).lowercase()
        val mimeLower = song.mimeType.lowercase()
        if (nameLower.endsWith(".wav") || nameLower.endsWith(".mid") || nameLower.endsWith(".midi") ||
            nameLower.endsWith(".ogg") || nameLower.endsWith(".opus") ||
            mimeLower.contains("wav") || mimeLower.contains("midi") || mimeLower.contains("opus")
        ) {
            return false
        }

        val path = song.dataPath
        if (path.isBlank()) {
            // Scoped Storage (Android 10-16): dataPath may be unavailable; allow Uri-based extraction
            return song.uri != Uri.EMPTY
        }
        val file = File(path)
        if (!file.exists() || !file.canRead()) {
            // Direct File access blocked by Scoped Storage; fall back safely to content URI
            return song.uri != Uri.EMPTY && song.uri.scheme == "content"
        }
        if (file.length() < 1024) {
            return false
        }

        val name = file.name.lowercase()
        if (name.endsWith(".wav") || name.endsWith(".mid") || name.endsWith(".midi") ||
            name.endsWith(".ogg") || name.endsWith(".opus")) {
            return false
        }

        if (name.endsWith(".mp3")) {
            // Fast ID3v2 APIC check: An embedded picture in MP3 is always inside an ID3v2 APIC frame.
            return try {
                file.inputStream().buffered().use { input ->
                    val header = ByteArray(10)
                    if (input.read(header) < 10) return false
                    if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                        return false // No ID3v2 tag at all
                    }
                    val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                            ((header[7].toInt() and 0x7F) shl 14) or
                            ((header[8].toInt() and 0x7F) shl 7) or
                            (header[9].toInt() and 0x7F)
                    if (tagSize <= 0) return false

                    val bytesToScan = tagSize.coerceAtMost(65536)
                    val buffer = ByteArray(bytesToScan)
                    val bytesRead = input.read(buffer)
                    if (bytesRead < 4) return false

                    val apic = "APIC".toByteArray(Charsets.US_ASCII)
                    indexOfSubarray(buffer, bytesRead, apic) != -1
                }
            } catch (_: Exception) {
                false
            }
        }

        if (name.endsWith(".flac")) {
            // Fast FLAC METADATA_BLOCK_PICTURE check (block type 6)
            return try {
                file.inputStream().buffered().use { input ->
                    val magic = ByteArray(4)
                    if (input.read(magic) < 4) return false
                    if (magic[0] != 'f'.code.toByte() || magic[1] != 'L'.code.toByte() ||
                        magic[2] != 'a'.code.toByte() || magic[3] != 'C'.code.toByte()) {
                        return false
                    }
                    var isLast = false
                    while (!isLast) {
                        val blockHeader = ByteArray(4)
                        if (input.read(blockHeader) < 4) break
                        val headerByte = blockHeader[0].toInt() and 0xFF
                        isLast = (headerByte and 0x80) != 0
                        val blockType = headerByte and 0x7F
                        val blockSize = ((blockHeader[1].toInt() and 0xFF) shl 16) or
                                ((blockHeader[2].toInt() and 0xFF) shl 8) or
                                (blockHeader[3].toInt() and 0xFF)
                        if (blockType == 6) { // 6 = METADATA_BLOCK_PICTURE
                            return true
                        }
                        if (blockSize > 0) {
                            input.skip(blockSize.toLong())
                        }
                    }
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

        return true
    }

    private fun indexOfSubarray(source: ByteArray, sourceLength: Int, target: ByteArray): Int {
        if (target.isEmpty() || sourceLength < target.size) return -1
        val max = sourceLength - target.size
        for (i in 0..max) {
            if (source[i] == target[0]) {
                var match = true
                for (j in 1 until target.size) {
                    if (source[i + j] != target[j]) {
                        match = false
                        break
                    }
                }
                if (match) return i
            }
        }
        return -1
    }
}
