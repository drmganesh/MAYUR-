package data.story

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import com.example.model.Song
import domain.lyrics.SyncedLyricLine
import domain.story.StoryBackgroundMode
import domain.story.StoryEncoderCapabilities
import domain.story.StoryExportState
import domain.story.StoryProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Clean abstraction for exporting a [StoryProject] so UI & orchestration logic can be unit-tested
 * deterministically on Robolectric as well as executed natively via MediaCodec + EGL14 on device.
 */
interface StoryExportEngine {
    suspend fun export(
        project: StoryProject,
        song: Song?,
        originalLines: List<SyncedLyricLine>,
        albumArtworkBitmap: Bitmap?,
        capabilities: StoryEncoderCapabilities,
        isCancelled: AtomicBoolean,
        onState: (StoryExportState) -> Unit
    ): StoryExportState
}

/**
 * Native Android API 26+ hardware-accelerated Lyrics Story exporter.
 *
 * Pipeline:
 * 1. Pre-renders background once via [StoryCanvasRenderer].
 * 2. If audio is enabled & eligible, prepares a trimmed AAC track via [StoryAudioTrimmer]
 *    (zero transcode for AAC, sample-accurate transcode for MP3/FLAC/OGG/WAV).
 * 3. Configures [MediaCodec] (`video/avc`) with hardware encoder preference and exact
 *    actual FPS fallback (60 FPS when supported, honest 30 FPS fallback otherwise).
 * 4. Uploads each Canvas-drawn frame to an OpenGL ES 2.0 texture and stamps exact
 *    deterministic presentation timestamps via [EGLExt.eglPresentationTimeANDROID].
 * 5. Muxes video + audio into an MP4, validates real output metadata via [MediaMetadataRetriever]
 *    & [MediaExtractor], then commits atomically to Android MediaStore (`Movies/MAYUR`).
 */
class StoryVideoExporter(
    private val context: Context,
    private val mediaStoreRepo: StoryMediaStoreRepository = StoryMediaStoreRepository(context)
) : StoryExportEngine {

    override suspend fun export(
        project: StoryProject,
        song: Song?,
        originalLines: List<SyncedLyricLine>,
        albumArtworkBitmap: Bitmap?,
        capabilities: StoryEncoderCapabilities,
        isCancelled: AtomicBoolean,
        onState: (StoryExportState) -> Unit
    ): StoryExportState = withContext(Dispatchers.Default) {
        if (project.background.mode == StoryBackgroundMode.TRANSPARENT && !capabilities.supportsVp9AlphaMuxing) {
            val err = StoryExportState.Error(capabilities.vp9AlphaLimitationReason)
            onState(err)
            return@withContext err
        }

        val trim = project.trimRange.normalized()
        val width = project.outputWidth
        val height = project.outputHeight
        val targetFps = capabilities.resolveOutputFps(project.resolution, project.prefer60Fps)
        val totalFrames = ((trim.durationMs * targetFps) / 1000L).toInt().coerceAtLeast(targetFps)
        val frameDurationNs = 1_000_000_000L / targetFps.toLong()

        onState(StoryExportState.Preparing)

        val tempFile = mediaStoreRepo.createTempExportFile("mp4")
        val clippedLines = trim.shiftLinesToClip(
            originalLines = originalLines,
            userOffsetMs = project.userOffsetMs,
            embeddedOffsetMs = project.embeddedOffsetMs
        )

        var preparedAudio: StoryAudioTrimmer.PreparedAudioTrack? = null
        var renderer: StoryCanvasRenderer? = null
        var frameBitmap: Bitmap? = null
        var encoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var eglHelper: EglSurfaceWriter? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            if (isCancelled.get()) {
                return@withContext StoryExportState.Cancelled.also(onState)
            }

            if (project.effectiveIncludeAudio && song != null) {
                onState(
                    StoryExportState.Rendering(
                        progress = 0.02f,
                        frameIndex = 0,
                        totalFrames = totalFrames,
                        actualFps = targetFps,
                        stageLabel = "Preparing audio segment..."
                    )
                )
                preparedAudio = StoryAudioTrimmer.prepareAudioTrack(
                    context = context,
                    song = song,
                    trimRange = trim,
                    tempDir = tempFile.parentFile ?: context.cacheDir,
                    isCancelled = isCancelled
                )
            }

            if (isCancelled.get()) {
                return@withContext StoryExportState.Cancelled.also(onState)
            }

            renderer = StoryCanvasRenderer(context, project.copy(trimRange = trim), clippedLines)
            renderer.prepare(albumArtworkBitmap)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, project.resolution.videoBitrateBps(targetFps))
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_PRIORITY, 0)
            }

            val created = createConfiguredVideoEncoder(format, capabilities, targetFps)
            encoder = created.first
            val actualFps = created.second
            val effectiveTotalFrames = ((trim.durationMs * actualFps) / 1000L).toInt().coerceAtLeast(actualFps)
            val effectiveFrameNs = 1_000_000_000L / actualFps.toLong()

            inputSurface = encoder.createInputSurface()
            encoder.start()

            eglHelper = EglSurfaceWriter(inputSurface, width, height)
            eglHelper.initGl()

            val activeMuxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()

            frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val frameCanvas = Canvas(frameBitmap)

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    runCatching { encoder.signalEndOfInputStream() }
                }
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = activeMuxer.addTrack(encoder.outputFormat)
                                if (preparedAudio != null) {
                                    audioTrackIndex = activeMuxer.addTrack(preparedAudio.format)
                                }
                                activeMuxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outIdx)
                            if (outBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                bufferInfo.size > 0 && muxerStarted
                            ) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                activeMuxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                        else -> break
                    }
                }
            }

            // Deterministic frame render loop — zero black frames, zero drift
            for (frameIdx in 0 until effectiveTotalFrames) {
                if (isCancelled.get()) {
                    return@withContext StoryExportState.Cancelled.also(onState)
                }
                val clipTimeMs = (frameIdx * 1000L) / actualFps.toLong()
                renderer.renderFrame(frameCanvas, clipTimeMs)
                eglHelper.drawBitmapFrame(frameBitmap, frameIdx.toLong() * effectiveFrameNs)
                drainEncoder(endOfStream = false)

                if (frameIdx == 0 || frameIdx % 6 == 0 || frameIdx == effectiveTotalFrames - 1) {
                    val ratio = (frameIdx + 1).toFloat() / effectiveTotalFrames.toFloat()
                    onState(
                        StoryExportState.Rendering(
                            progress = 0.06f + ratio * 0.80f,
                            frameIndex = frameIdx + 1,
                            totalFrames = effectiveTotalFrames,
                            actualFps = actualFps,
                            stageLabel = "Rendering frames (${actualFps} FPS)..."
                        )
                    )
                }
            }

            drainEncoder(endOfStream = true)

            if (isCancelled.get()) {
                return@withContext StoryExportState.Cancelled.also(onState)
            }

            // Mux trimmed audio track tightly synced to clip start 0 ms
            if (preparedAudio != null && song != null && muxerStarted && audioTrackIndex >= 0) {
                onState(
                    StoryExportState.Rendering(
                        progress = 0.90f,
                        frameIndex = effectiveTotalFrames,
                        totalFrames = effectiveTotalFrames,
                        actualFps = actualFps,
                        stageLabel = "Syncing audio track..."
                    )
                )
                StoryAudioTrimmer.copySamplesToMuxer(
                    context = context,
                    song = song,
                    prepared = preparedAudio,
                    muxer = muxer,
                    muxerAudioTrackIndex = audioTrackIndex,
                    isCancelled = isCancelled
                )
            }

            onState(StoryExportState.Finalizing)

            if (muxerStarted) {
                muxer.stop()
                muxerStarted = false
            }
            muxer.release()
            muxer = null

            if (isCancelled.get()) {
                return@withContext StoryExportState.Cancelled.also(onState)
            }

            val report = mediaStoreRepo.validateVideoFile(tempFile, MediaFormat.MIMETYPE_VIDEO_AVC, actualFps)
            if (!report.isValid) {
                val err = StoryExportState.Error(report.validationNote.ifBlank { "Exported video failed validation." })
                onState(err)
                return@withContext err
            }

            val displayName = mediaStoreRepo.sanitizeFileName(project.songTitle, "mp4")
            val savedUri = mediaStoreRepo.saveToMediaStore(tempFile, displayName, "video/mp4")
            if (savedUri == null) {
                val err = StoryExportState.Error("Could not save video to Movies/MAYUR. Check available storage space.")
                onState(err)
                return@withContext err
            }

            val success = StoryExportState.Success(
                outputUriString = savedUri.toString(),
                displayName = displayName,
                mimeType = "video/mp4",
                report = report,
                isTransparent = false
            )
            onState(success)
            success
        } catch (t: Throwable) {
            if (isCancelled.get()) {
                StoryExportState.Cancelled.also(onState)
            } else {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Video export failed on this device."
                StoryExportState.Error("Export failed: $msg").also(onState)
            }
        } finally {
            runCatching { renderer?.release() }
            runCatching { frameBitmap?.recycle() }
            runCatching { eglHelper?.release() }
            runCatching { inputSurface?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            if (preparedAudio?.isTempFile == true) {
                mediaStoreRepo.cleanupTempFile(preparedAudio.sourceFile)
            }
            mediaStoreRepo.cleanupTempFile(tempFile)
        }
    }

    private fun createConfiguredVideoEncoder(
        format: MediaFormat,
        capabilities: StoryEncoderCapabilities,
        targetFps: Int
    ): Pair<MediaCodec, Int> {
        val candidates = buildList {
            if (capabilities.avcCodecName.isNotBlank()) add(capabilities.avcCodecName)
            add("")
        }
        var lastError: Throwable? = null
        for (codecName in candidates) {
            for (fpsTry in listOf(targetFps, 30).distinct()) {
                val codec = runCatching {
                    if (codecName.isNotBlank()) MediaCodec.createByCodecName(codecName)
                    else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                }.getOrNull() ?: continue
                try {
                    format.setInteger(MediaFormat.KEY_FRAME_RATE, fpsTry)
                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    return codec to fpsTry
                } catch (e: Throwable) {
                    lastError = e
                    runCatching { codec.release() }
                }
            }
        }
        throw IllegalStateException("No compatible H.264 encoder available", lastError)
    }

    /**
     * Minimal EGL14 + GLES20 textured quad renderer pushing Canvas bitmaps directly onto
     * `MediaCodec.createInputSurface()` with exact nanosecond PTS stamping.
     */
    private class EglSurfaceWriter(
        surface: Surface,
        private val width: Int,
        private val height: Int
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var programId = 0
        private var textureId = 0
        private var posHandle = 0
        private var texHandle = 0

        private val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(QUAD_VERTS.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(QUAD_VERTS)
                position(0)
            }
        private val texBuffer: FloatBuffer = ByteBuffer.allocateDirect(TEX_COORDS.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(TEX_COORDS)
                position(0)
            }

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "eglInitialize failed" }

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            check(EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, configs.size, numConfigs, 0)) {
                "eglChooseConfig failed"
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfaceAttribs, 0)
            check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }
        }

        fun initGl() {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
            programId = GLES20.glCreateProgram()
            GLES20.glAttachShader(programId, vs)
            GLES20.glAttachShader(programId, fs)
            GLES20.glLinkProgram(programId)
            posHandle = GLES20.glGetAttribLocation(programId, "aPosition")
            texHandle = GLES20.glGetAttribLocation(programId, "aTexCoord")

            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            textureId = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glViewport(0, 0, width, height)
        }

        fun drawBitmapFrame(bitmap: Bitmap, ptsNs: Long) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)

            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(programId)

            vertexBuffer.position(0)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

            texBuffer.position(0)
            GLES20.glEnableVertexAttribArray(texHandle)
            GLES20.glVertexAttribPointer(texHandle, 2, GLES20.GL_FLOAT, false, 0, texBuffer)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            return shader
        }

        fun release() {
            if (textureId != 0) runCatching { GLES20.glDeleteTextures(1, intArrayOf(textureId), 0) }
            if (programId != 0) runCatching { GLES20.glDeleteProgram(programId) }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }

        companion object {
            private const val EGL_RECORDABLE_ANDROID = 0x3142
            private val QUAD_VERTS = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            private val TEX_COORDS = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
            private const val VERTEX_SHADER = """
                attribute vec4 aPosition;
                attribute vec2 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = aPosition;
                    vTexCoord = aTexCoord;
                }
            """
            private const val FRAGMENT_SHADER = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D uTexture;
                void main() {
                    gl_FragColor = texture2D(uTexture, vTexCoord);
                }
            """
        }
    }
}
