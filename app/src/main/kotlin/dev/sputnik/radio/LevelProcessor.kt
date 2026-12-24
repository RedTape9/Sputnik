package dev.sputnik.radio

import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer

/** How loud each station was the last time, so that it starts at the right level. */
interface LevelMemory {
    operator fun get(key: String): Double?
    operator fun set(key: String, loudness: Double)
}

class LocalLevels(context: Context) : LevelMemory {
    private val storage = context.applicationContext.getSharedPreferences("levels", Context.MODE_PRIVATE)
    override fun get(key: String): Double? = storage.getFloat(key, Float.NaN).takeUnless(Float::isNaN)?.toDouble()
    override fun set(key: String, loudness: Double) {
        // Episodes come and go; a handful of forgotten levels does no harm, an endless list would.
        if (storage.all.size > 500) storage.edit { clear() }
        storage.edit { putFloat(key, loudness.toFloat()) }
    }
}

/** Puts [Levelling] into the player's sound path. Calls come from the player's own thread, except [on] and [expect]. */
@androidx.annotation.OptIn(UnstableApi::class)
class LevelProcessor(private val memory: LevelMemory) : BaseAudioProcessor() {
    @Volatile var on = true
        set(value) { field = value; levelling?.enable(value) }
    @Volatile private var expected: String? = null
    @Volatile private var levelling: Levelling? = null
    private var playing: String? = null
    private var values = FloatArray(0)

    /** Names the station that comes next; its sound begins with the following flush. */
    fun expect(key: String) { expected = key }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val count = inputBuffer.remaining() / 2
        if (count == 0) return
        if (values.size < count) values = FloatArray(count)
        for (i in 0 until count) values[i] = inputBuffer.getShort() / 32768f
        levelling?.apply(values, count)
        val out = replaceOutputBuffer(count * 2)
        for (i in 0 until count) out.putShort((values[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        out.flip()
    }

    override fun onFlush() {
        learn()
        playing = expected
        levelling = Levelling(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, playing?.let(memory::get)).also { it.enable(on) }
    }

    override fun onReset() {
        learn()
        levelling = null
    }

    private fun learn() {
        val key = playing ?: return
        levelling?.loudness?.let { memory[key] = it }
    }
}

/** The usual audio path with Sputnik's own steps in it. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class OwnSoundPath(context: Context, private vararg val steps: BaseAudioProcessor) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(*steps)).build()
}
