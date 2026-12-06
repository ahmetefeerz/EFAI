package app.efai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import app.efai.domain.scene.IntroVariant
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Optional sound for the launch cinematic, synthesised on the fly (no audio assets, no licences).
 * Quiet by design: a faint space ambience, a soft fifth (no heavy bass) as the hole emerges, an
 * airy rising whoosh during the approach and one short, clean chime at the horizon hand-off.
 *
 * Plays only when the user's sound setting is on, the ringer is in normal mode and no call is
 * active. Never requests audio focus (it is a ~3 s sonification cue).
 */
class IntroSound(private val context: Context) {
    private val rate = 22_050
    @Volatile private var track: AudioTrack? = null

    fun allowed(soundEnabled: Boolean): Boolean {
        if (!soundEnabled) return false
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL && am.mode == AudioManager.MODE_NORMAL
    }

    /** Call off the main thread; synthesis takes a few milliseconds. */
    fun play(variant: IntroVariant) {
        val pcm = when (variant) {
            IntroVariant.FULL -> synth(full = true)
            IntroVariant.SHORT -> synth(full = false)
            else -> return
        }
        runCatching {
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            t.write(pcm, 0, pcm.size)
            t.notificationMarkerPosition = pcm.size - 1
            t.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(tr: AudioTrack?) { stop() }
                override fun onPeriodicNotification(tr: AudioTrack?) = Unit
            })
            track = t
            t.play()
        }
    }

    fun stop() {
        val t = track ?: return
        track = null
        runCatching { t.stop() }
        runCatching { t.release() }
    }

    private fun synth(full: Boolean): ShortArray {
        val total = if (full) 3.15 else 1.05
        val whooshStart = if (full) 1.35 else 0.05
        val whooshEnd = if (full) 2.70 else 0.62
        val chimeAt = if (full) 2.72 else 0.64
        val n = (rate * total).toInt()
        val out = ShortArray(n)
        var seed = 0x2545F491
        var amb = 0.0
        var lp1 = 0.0
        var lp2 = 0.0
        var ph1 = 0.0; var ph2 = 0.0; var ph3 = 0.0
        for (i in 0 until n) {
            val t = i / rate.toDouble()
            seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
            val white = (seed and 0xFFFF) / 32768.0 - 1.0

            // Faint ambience: heavily low-passed noise.
            amb += (white - amb) * 0.035
            var s = amb * 0.35 * smooth(0.0, 0.7, t) * if (full) 1.0 else 0.6

            // Emergence pad (full only): G3 + D4 with a whisper of G2; slow swell, gentle shimmer.
            if (full) {
                val padEnv = smooth(0.35, 1.3, t) * (1.0 - smooth(2.5, 2.75, t))
                ph1 += 2 * PI * 98.0 / rate; ph2 += 2 * PI * 196.0 / rate; ph3 += 2 * PI * 293.66 / rate
                val shimmer = 1.0 + 0.08 * sin(2 * PI * 0.7 * t)
                s += padEnv * (0.012 * sin(ph1) + 0.045 * sin(ph2) * shimmer + 0.032 * sin(ph3))
            }

            // Approach whoosh: noise through a low-pass whose cutoff rises with speed.
            if (t in whooshStart..whooshEnd + 0.08) {
                val p = ((t - whooshStart) / (whooshEnd - whooshStart)).coerceIn(0.0, 1.0)
                val k = 0.02 + 0.33 * p * p
                lp1 += (white - lp1) * k
                lp2 += (lp1 - lp2) * k
                val env = smooth(0.0, 0.85, p) * (1.0 - smooth(whooshEnd, whooshEnd + 0.08, t))
                s += lp2 * env * 0.55
            }

            // Horizon hand-off: one short, clean chime (C5 G5 C6), soft attack, quick decay.
            if (t >= chimeAt) {
                val u = t - chimeAt
                val env = (1.0 - exp(-u / 0.012)) * exp(-u / 0.32)
                s += env * (0.050 * sin(2 * PI * 523.25 * u) + 0.032 * sin(2 * PI * 783.99 * u) + 0.018 * sin(2 * PI * 1046.5 * u))
            }

            s *= 1.0 - smooth(total - 0.12, total, t)
            out[i] = (s.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun smooth(e0: Double, e1: Double, x: Double): Double {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }
}
