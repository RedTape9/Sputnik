package dev.sputnik.radio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/** Lets the live captions listen to what the phone plays. The sound itself passes through unchanged. */
@androidx.annotation.OptIn(UnstableApi::class)
class SoundTap(private val listener: () -> ((HeardSound) -> Unit)?) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        listener()?.let { hear ->
            val shape = PcmShape(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, false)
            hear(HeardSound(shape.mono(inputBuffer), shape.rate))
        }
        replaceOutputBuffer(size).put(inputBuffer).flip()
    }

    override fun onFlush() { listener()?.invoke(HeardSound(FloatArray(0), 0)) }
}
