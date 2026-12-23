package data.celebration

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight, zero-dependency, offline synthesized celebration chime.
 *
 * Guarantees:
 * - Never interrupts currently playing music (skips if system or MAYUR music is active).
 * - Respects device silent/vibrate mode and zero volume.
 * - Uses USAGE_ASSISTANCE_SONIFICATION so it does not steal media audio focus.
 * - Cleanly stops and releases its AudioTrack immediately on mute or dismissal.
 */
class NewYear2027ChimePlayer(private val context: Context) {

    @Volatile
    private var activeTrack: AudioTrack? = null

    @Volatile
    private var playThread: Thread? = null

    @Volatile
    private var isReleased = false

    fun canPlaySound(isAppMusicPlaying: Boolean): Boolean {
        if (isAppMusicPlaying) return false
        return runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching false
            if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@runCatching false
            if (audioManager.isMusicActive) return@runCatching false
            val vol = audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            vol > 0
        }.getOrDefault(false)
    }

    fun playSoftChimeIfAllowed(isAppMusicPlaying: Boolean, isMuted: Boolean) {
        if (isMuted || isReleased || !canPlaySound(isAppMusicPlaying)) return
        stop()
        playThread = Thread({
            runCatching {
                val sampleRate = 22_050
                val notesHz = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f) // Gentle C5-E5-G5-C6 chime
                val durationSec = 1.65f
                val totalSamples = (sampleRate * durationSec).toInt()
                val pcm = ShortArray(totalSamples)

                for (i in 0 until totalSamples) {
                    val t = i.toFloat() / sampleRate
                    var sample = 0.0
                    notesHz.forEachIndexed { idx, freq ->
                        val start = idx * 0.14f
                        val localT = t - start
                        if (localT >= 0f) {
                            val envelope = exp((-localT * 3.8f).toDouble()) * (1.0 - exp((-localT * 90f).toDouble()))
                            sample += sin(2.0 * PI * freq * localT) * envelope * 0.22
                        }
                    }
                    pcm[i] = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE * 0.55).toInt().toShort()
                }

                if (isReleased || Thread.currentThread().isInterrupted) return@runCatching

                val minBuffer = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(pcm.size * 2)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuffer)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                activeTrack = track
                track.write(pcm, 0, pcm.size)
                if (!isReleased && !Thread.currentThread().isInterrupted) {
                    track.play()
                    Thread.sleep((durationSec * 1000L).toLong() + 120L)
                }
            }
            stop()
        }, "mayur-ny2027-chime").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        val thread = playThread
        playThread = null
        if (thread != null && thread !== Thread.currentThread()) {
            thread.interrupt()
        }
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    fun release() {
        isReleased = true
        stop()
    }
}
