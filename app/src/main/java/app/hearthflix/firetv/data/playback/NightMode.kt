package app.hearthflix.firetv.data.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * StreamFlix's Night Mode: a lift around the frequencies of speech, a compressor that holds back loud scenes,
 * and a little gain to bring quiet dialogue up. The settings are those of 07b-video-player-drawers-and-skip.js
 * in StreamFlix 1.0.3 (GPL-3.0), which hands them to the browser's Web Audio filters. This does the same work
 * on interleaved 16-bit samples. Contains no Android code.
 */
class NightMode(sampleRate: Int, private val channels: Int) {
    // Peaking filter, from the Audio EQ Cookbook that Web Audio follows.
    private val b0: Float
    private val b1: Float
    private val b2: Float
    private val a1: Float
    private val a2: Float
    private val z1 = FloatArray(channels)
    private val z2 = FloatArray(channels)

    private val attack = (1 - exp(-1.0 / (ATTACK_S * sampleRate))).toFloat()
    private val release = (1 - exp(-1.0 / (RELEASE_S * sampleRate))).toFloat()
    /** How far the compressor is turning the sound down, in dB. */
    private var reduction = 0f
    private val frame = FloatArray(channels)

    init {
        val a = 10.0.pow(VOICE_DB / 40)
        val w = 2 * PI * minOf(VOICE_HZ, sampleRate * 0.45) / sampleRate
        val alpha = sin(w) / (2 * VOICE_Q)
        val a0 = 1 + alpha / a
        b0 = ((1 + alpha * a) / a0).toFloat()
        b1 = (-2 * cos(w) / a0).toFloat()
        b2 = ((1 - alpha * a) / a0).toFloat()
        a1 = b1
        a2 = ((1 - alpha / a) / a0).toFloat()
    }

    fun reset() {
        z1.fill(0f)
        z2.fill(0f)
        reduction = 0f
    }

    /** Changes [count] samples in place. [count] should be a whole number of frames. */
    fun process(samples: ShortArray, count: Int = samples.size) {
        var at = 0
        while (at + channels <= count) {
            var peak = 0f
            for (c in 0 until channels) {
                val x = samples[at + c] / 32768f
                val y = b0 * x + z1[c]
                z1[c] = b1 * x - a1 * y + z2[c]
                z2[c] = b2 * x - a2 * y
                frame[c] = y
                val level = abs(y)
                if (level > peak) peak = level
            }
            // One gain for every channel, so voices stay in the middle.
            val wanted = if (peak < KNEE_FLOOR) 0f else reductionFor(20 * log10(peak))
            reduction += (wanted - reduction) * (if (wanted > reduction) attack else release)
            val gain = MAKEUP * (if (reduction < 0.01f) 1f else exp(-reduction * DB_TO_LOG))
            for (c in 0 until channels) {
                samples[at + c] = (limit(frame[c] * gain) * 32767f).roundToInt().toShort()
            }
            at += channels
        }
        // Denormal numbers are very slow on some processors.
        for (c in 0 until channels) {
            if (abs(z1[c]) < 1e-15f) z1[c] = 0f
            if (abs(z2[c]) < 1e-15f) z2[c] = 0f
        }
    }

    /** Rounds off the rare peak that gets past the compressor, which would otherwise crackle. */
    private fun limit(x: Float): Float {
        val level = abs(x)
        if (level <= CEILING_START) return x
        val over = (level - CEILING_START) / (1 - CEILING_START)
        val shaped = CEILING_START + (1 - CEILING_START) * over / (1 + over)
        return if (x < 0) -shaped else shaped
    }

    companion object {
        private const val VOICE_HZ = 2200.0
        private const val VOICE_Q = 1.0
        private const val VOICE_DB = 3.5
        private const val THRESHOLD_DB = -24f
        private const val KNEE_DB = 18f
        private const val RATIO = 6f
        private const val ATTACK_S = 0.005
        private const val RELEASE_S = 0.2
        private const val BOOST = 1.18
        private const val CEILING_START = 0.8f
        private const val DB_TO_LOG = 0.11512925f
        private val KNEE_FLOOR = 10.0.pow(THRESHOLD_DB / 20.0).toFloat()

        /** Web Audio's compressor adds this by itself: six tenths of what it takes off a full-scale signal. */
        private val MAKEUP = (BOOST * 10.0.pow(0.6 * reductionFor(0f) / 20)).toFloat()

        /** How many dB to take off a signal at [level] dB. As in browsers, the knee starts at the threshold. */
        internal fun reductionFor(level: Float): Float {
            val over = level - THRESHOLD_DB
            val slope = 1 - 1 / RATIO
            return when {
                over <= 0 -> 0f
                over >= KNEE_DB -> (over - KNEE_DB / 2) * slope
                else -> slope * over * over / (2 * KNEE_DB)
            }
        }
    }
}
