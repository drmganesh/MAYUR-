package data.story

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.model.Song
import domain.story.StoryTrimRange
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Prepares a trimmed audio track relative to clip time 0 ms.
 *
 * Strategy:
 * 1. If the source track is already MP4-muxable AAC (`audio/mp4a-latm`), copies compressed
 *    samples directly with zero unnecessary transcoding and exact timestamp rebasing.
 * 2. Otherwise (MP3, FLAC, OGG, WAV, etc.), decodes the trimmed window via MediaCodec and
 *    encodes to AAC-LC with sample-accurate presentation timestamps to prevent A/V drift.
 */
object StoryAudioTrimmer {

    data class PreparedAudioTrack(
        val format: MediaFormat,
        val sourceFile: File?,
        val isTempFile: Boolean,
        val startOffsetUs: Long,
        val durationUs: Long,
        val usesDirectSourceCopy: Boolean
    )

    fun prepareAudioTrack(
        context: Context,
        song: Song,
        trimRange: StoryTrimRange,
        tempDir: File,
        isCancelled: AtomicBoolean
    ): PreparedAudioTrack? {
        val extractor = MediaExtractor()
        val configured = runCatching {
            if (song.dataPath.isNotBlank() && File(song.dataPath).canRead()) {
                extractor.setDataSource(song.dataPath)
            } else {
                extractor.setDataSource(context, song.uri, null)
            }
            true
        }.getOrDefault(false)
        if (!configured) {
            runCatching { extractor.release() }
            return null
        }

        var audioTrackIndex = -1
        var sourceFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) {
                audioTrackIndex = i
                sourceFormat = fmt
                break
            }
        }
        if (audioTrackIndex < 0 || sourceFormat == null) {
            runCatching { extractor.release() }
            return null
        }

        val mime = sourceFormat.getString(MediaFormat.KEY_MIME).orEmpty()
        val startUs = trimRange.startMs.coerceAtLeast(0L) * 1_000L
        val durationUs = trimRange.durationMs.coerceAtLeast(1_000L) * 1_000L

        // Fast zero-transcode path for AAC already in an MP4/M4A/AAC container
        if (mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true) &&
            sourceFormat.containsKey("csd-0")
        ) {
            runCatching { extractor.release() }
            return PreparedAudioTrack(
                format = sourceFormat,
                sourceFile = if (song.dataPath.isNotBlank()) File(song.dataPath) else null,
                isTempFile = false,
                startOffsetUs = startUs,
                durationUs = durationUs,
                usesDirectSourceCopy = true
            )
        }

        // Transcode non-AAC local audio strictly within [startUs, startUs + durationUs] to AAC-LC
        tempDir.mkdirs()
        val outM4a = File(tempDir, "audio_trim_${System.nanoTime()}.m4a")
        val ok = runCatching {
            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            transcodeTrimmedAudioToAac(
                extractor = extractor,
                inputFormat = sourceFormat,
                startUs = startUs,
                endUs = startUs + durationUs,
                outFile = outM4a,
                isCancelled = isCancelled
            )
        }.getOrDefault(false)
        runCatching { extractor.release() }

        if (!ok || isCancelled.get() || !outM4a.exists() || outM4a.length() <= 0L) {
            runCatching { outM4a.delete() }
            return null
        }

        val m4aExtractor = MediaExtractor()
        val aacFormat = runCatching {
            m4aExtractor.setDataSource(outM4a.absolutePath)
            var found: MediaFormat? = null
            for (i in 0 until m4aExtractor.trackCount) {
                val f = m4aExtractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    found = f
                    break
                }
            }
            found
        }.getOrNull()
        runCatching { m4aExtractor.release() }

        if (aacFormat == null) {
            runCatching { outM4a.delete() }
            return null
        }

        return PreparedAudioTrack(
            format = aacFormat,
            sourceFile = outM4a,
            isTempFile = true,
            startOffsetUs = 0L,
            durationUs = durationUs,
            usesDirectSourceCopy = false
        )
    }

    fun copySamplesToMuxer(
        context: Context,
        song: Song,
        prepared: PreparedAudioTrack,
        muxer: MediaMuxer,
        muxerAudioTrackIndex: Int,
        isCancelled: AtomicBoolean
    ) {
        val extractor = MediaExtractor()
        try {
            if (prepared.sourceFile != null && prepared.sourceFile.exists()) {
                extractor.setDataSource(prepared.sourceFile.absolutePath)
            } else {
                extractor.setDataSource(context, song.uri, null)
            }

            var trackIdx = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    break
                }
            }
            if (trackIdx < 0) return

            extractor.selectTrack(trackIdx)
            if (prepared.startOffsetUs > 0L) {
                extractor.seekTo(prepared.startOffsetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var firstAcceptedPtsUs = -1L

            while (!isCancelled.get()) {
                buf.clear()
                val sampleSize = extractor.readSampleData(buf, 0)
                if (sampleSize < 0) break
                val rawPts = extractor.sampleTime
                if (rawPts < 0L) {
                    extractor.advance()
                    continue
                }
                if (rawPts < prepared.startOffsetUs - 20_000L) {
                    extractor.advance()
                    continue
                }
                if (firstAcceptedPtsUs < 0L) firstAcceptedPtsUs = rawPts
                val rebasedPts = (rawPts - firstAcceptedPtsUs).coerceAtLeast(0L)
                if (rebasedPts > prepared.durationUs) break

                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = rebasedPts
                @Suppress("WrongConstant")
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(muxerAudioTrackIndex, buf, info)
                extractor.advance()
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun transcodeTrimmedAudioToAac(
        extractor: MediaExtractor,
        inputFormat: MediaFormat,
        startUs: Long,
        endUs: Long,
        outFile: File,
        isCancelled: AtomicBoolean
    ): Boolean {
        val inputMime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return false
        val sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 96_000)
        val channelCount = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

        val encoderFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            channelCount
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }

        val decoder = MediaCodec.createDecoderByType(inputMime)
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        var muxerStarted = false
        var muxerTrack = -1
        var decoderInputDone = false
        var decoderOutputDone = false
        var encoderInputDone = false
        var encoderOutputDone = false
        var encodedFramesCount = 0L
        val decInfo = MediaCodec.BufferInfo()
        val encInfo = MediaCodec.BufferInfo()
        val bytesPerFrame = 2 * channelCount

        try {
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()
            encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            while (!encoderOutputDone && !isCancelled.get()) {
                // Feed decoder
                if (!decoderInputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val sampleTime = extractor.sampleTime
                            if (sampleSize < 0 || sampleTime > endUs + 80_000L) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                decoderInputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                // Drain decoder -> feed encoder
                if (!decoderOutputDone && !encoderInputDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 5_000L)
                    if (outIdx >= 0) {
                        val pcmBuf = decoder.getOutputBuffer(outIdx)
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (pcmBuf != null && decInfo.size > 0 && decInfo.presentationTimeUs >= startUs) {
                            pcmBuf.position(decInfo.offset)
                            pcmBuf.limit(decInfo.offset + decInfo.size)
                            while (pcmBuf.hasRemaining() && !isCancelled.get()) {
                                val encInIdx = encoder.dequeueInputBuffer(5_000L)
                                if (encInIdx < 0) break
                                val encInBuf = encoder.getInputBuffer(encInIdx) ?: break
                                encInBuf.clear()
                                val toCopy = minOf(pcmBuf.remaining(), encInBuf.remaining())
                                val oldLimit = pcmBuf.limit()
                                pcmBuf.limit(pcmBuf.position() + toCopy)
                                encInBuf.put(pcmBuf)
                                pcmBuf.limit(oldLimit)
                                val ptsUs = (encodedFramesCount * 1_000_000L) / sampleRate
                                encodedFramesCount += (toCopy / bytesPerFrame)
                                encoder.queueInputBuffer(encInIdx, 0, toCopy, ptsUs, 0)
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos || decInfo.presentationTimeUs > endUs) {
                            decoderOutputDone = true
                            val encInIdx = encoder.dequeueInputBuffer(10_000L)
                            if (encInIdx >= 0) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                encoderInputDone = true
                            }
                        }
                    }
                } else if (decoderOutputDone && !encoderInputDone) {
                    val encInIdx = encoder.dequeueInputBuffer(10_000L)
                    if (encInIdx >= 0) {
                        encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        encoderInputDone = true
                    }
                }

                // Drain encoder -> muxer
                val encOutIdx = encoder.dequeueOutputBuffer(encInfo, 5_000L)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            muxerTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    encOutIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(encOutIdx)
                        if (outBuf != null && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && encInfo.size > 0 && muxerStarted) {
                            outBuf.position(encInfo.offset)
                            outBuf.limit(encInfo.offset + encInfo.size)
                            muxer.writeSampleData(muxerTrack, outBuf, encInfo)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderOutputDone = true
                        }
                    }
                }
            }
            return muxerStarted && !isCancelled.get() && encodedFramesCount > 0L
        } finally {
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}
