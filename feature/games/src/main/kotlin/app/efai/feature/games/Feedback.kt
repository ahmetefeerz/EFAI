package app.efai.feature.games

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Tiny synthesized sound cues (no audio assets → no licensing questions). Generated once, played
 * through a static AudioTrack; respects the user's sound setting at the call site.
 */
class Blips {
    private val rate = 22_050
    private val hit by lazy { tone(880.0, 1320.0, 0.09) }
    private val miss by lazy { tone(220.0, 160.0, 0.14) }
    private val win by lazy { tone(660.0, 1760.0, 0.35) }
    private val jump by lazy { tone(420.0, 760.0, 0.07) }
    private val pickup by lazy { tone(1250.0, 1700.0, 0.06) }
    private val crash by lazy { tone(200.0, 70.0, 0.32) }

    private fun tone(f0: Double, f1: Double, seconds: Double): AudioTrack? = runCatching {
        val n = (rate * seconds).toInt()
        val pcm = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / n.toDouble()
            val f = f0 + (f1 - f0) * t
            phase += 2 * PI * f / rate
            val env = (1 - exp(-i / 60.0)) * exp(-t * 4)
            pcm[i] = (sin(phase) * env * 0.25 * Short.MAX_VALUE).toInt().toShort()
        }
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(n * 2)
            .build().also { it.write(pcm, 0, n) }
    }.getOrNull()

    private fun play(t: AudioTrack?) { runCatching { t?.stop(); t?.reloadStaticData(); t?.play() } }
    fun hit() = play(hit)
    fun miss() = play(miss)
    fun win() = play(win)
    fun jump() = play(jump)
    fun pickup() = play(pickup)
    fun crash() = play(crash)
    fun release() { listOf(hit, miss, win, jump, pickup, crash).forEach { runCatching { it?.release() } } }
}
