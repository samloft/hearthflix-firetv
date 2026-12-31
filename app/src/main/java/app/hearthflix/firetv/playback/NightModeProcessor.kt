@file:OptIn(UnstableApi::class)

package app.hearthflix.firetv.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import app.hearthflix.firetv.data.playback.NightMode
import java.nio.ByteBuffer

/**
 * Runs [NightMode] over decoded sound. It stays in the chain while off, copying sound through unchanged, so
 * switching it takes effect at once. Only 16-bit sound is handled, which is what the sink produces when
 * float output is off.
 */
class NightModeProcessor : BaseAudioProcessor() {
    @Volatile var enabled = false
    private var effect: NightMode? = null
    private var wasOn = false
    private var samples = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount > 0) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        effect = if (isActive) NightMode(inputAudioFormat.sampleRate, inputAudioFormat.channelCount) else null
    }

    override fun onReset() {
        effect = null
        samples = ShortArray(0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val out = replaceOutputBuffer(bytes)
        val on = enabled
        val night = effect
        if (!on || night == null) {
            out.put(inputBuffer)
        } else {
            if (!wasOn) night.reset()
            val count = bytes / 2
            if (samples.size < count) samples = ShortArray(count)
            inputBuffer.asShortBuffer().get(samples, 0, count)
            inputBuffer.position(inputBuffer.limit())
            night.process(samples, count)
            out.asShortBuffer().put(samples, 0, count)
            out.position(count * 2)
        }
        wasOn = on
        out.flip()
    }
}
