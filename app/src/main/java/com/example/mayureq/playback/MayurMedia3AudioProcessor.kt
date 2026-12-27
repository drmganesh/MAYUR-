package com.example.mayureq.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.mayureq.dsp.MayurAudioEngine
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Zero-resampling Media3 [AudioProcessor] bridge feeding decoded ExoPlayer PCM streams
 * (both [C.ENCODING_PCM_FLOAT] and [C.ENCODING_PCM_16BIT]) through [MayurAudioEngine].
 *
 * - Preserves exact source sample rate and channel count.
 * - Reuses scratch FloatArray buffer across callbacks to minimize GC pressure.
 * - Never blocks, locks, or restarts ExoPlayer when EQ parameters change.
 */
@OptIn(UnstableApi::class)
class MayurMedia3AudioProcessor(
    private val engine: MayurAudioEngine
) : BaseAudioProcessor() {

    private var scratchStereo = FloatArray(4096)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supportedEnc = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
        if (!supportedEnc || inputAudioFormat.channelCount !in 1..2 || inputAudioFormat.sampleRate <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        engine.onStreamFormatChanged(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        engine.onTrackDiscontinuity()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        // Bit-perfect zero-conversion pass-through when EQ is disabled and all ramps are settled
        if (engine.pipeline.isBypassSettled()) {
            val outBuf = replaceOutputBuffer(remaining).order(inputBuffer.order())
            outBuf.put(inputBuffer)
            outBuf.flip()
            return
        }

        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding
        val sampleRate = inputAudioFormat.sampleRate
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = channels * bytesPerSample
        val frameCount = remaining / bytesPerFrame
        if (frameCount <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val neededFloats = frameCount * 2
        if (scratchStereo.size < neededFloats) {
            scratchStereo = FloatArray(neededFloats)
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        if (encoding == C.ENCODING_PCM_FLOAT) {
            if (channels == 2) {
                for (i in 0 until neededFloats) {
                    val v = inputBuffer.float
                    scratchStereo[i] = if (v.isFinite()) v else 0f
                }
            } else {
                for (f in 0 until frameCount) {
                    val m = inputBuffer.float
                    val safe = if (m.isFinite()) m else 0f
                    scratchStereo[f * 2] = safe
                    scratchStereo[f * 2 + 1] = safe
                }
            }
        } else {
            if (channels == 2) {
                for (i in 0 until neededFloats) {
                    scratchStereo[i] = inputBuffer.short / 32768f
                }
            } else {
                for (f in 0 until frameCount) {
                    val safe = inputBuffer.short / 32768f
                    scratchStereo[f * 2] = safe
                    scratchStereo[f * 2 + 1] = safe
                }
            }
        }
        // Always consume any trailing unaligned byte(s) so ExoPlayer never stalls
        if (inputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
        }

        engine.pipeline.processStereoFloatInPlace(scratchStereo, frameCount, sampleRate)

        val outBytes = frameCount * bytesPerFrame
        val outBuf = replaceOutputBuffer(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (encoding == C.ENCODING_PCM_FLOAT) {
            if (channels == 2) {
                for (i in 0 until neededFloats) {
                    val s = scratchStereo[i]
                    outBuf.putFloat(if (s.isFinite()) s.coerceIn(-1f, 1f) else 0f)
                }
            } else {
                for (f in 0 until frameCount) {
                    val m = (scratchStereo[f * 2] + scratchStereo[f * 2 + 1]) * 0.5f
                    outBuf.putFloat(if (m.isFinite()) m.coerceIn(-1f, 1f) else 0f)
                }
            }
        } else {
            if (channels == 2) {
                for (i in 0 until neededFloats) {
                    val s = scratchStereo[i]
                    val clamped = if (s.isFinite()) s.coerceIn(-1f, 1f) else 0f
                    outBuf.putShort((clamped * 32767f).toInt().coerceIn(-32767, 32767).toShort())
                }
            } else {
                for (f in 0 until frameCount) {
                    val m = (scratchStereo[f * 2] + scratchStereo[f * 2 + 1]) * 0.5f
                    val clamped = if (m.isFinite()) m.coerceIn(-1f, 1f) else 0f
                    outBuf.putShort((clamped * 32767f).toInt().coerceIn(-32767, 32767).toShort())
                }
            }
        }
        outBuf.flip()
    }
}
