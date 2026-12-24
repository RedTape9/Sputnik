package dev.sputnik.radio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Speech recognition that holds a loaded model and has to be given back. */
interface LoadedSpeech : Speech, Closeable

/** Opens the model for [spoken]; its files must be there. */
fun loadSpeech(spoken: Spoken, store: ModelStore, threads: Int): LoadedSpeech {
    val model = modelFor(spoken)
    fun file(ending: String) = store.file(model, model.file(ending))
    val vocabulary = WordReader.pieces(file("vocab.txt").readText())
    return if (model == COHERE_MODEL) CohereSpeech(file("encoder.onnx"), file("decoder.onnx"), vocabulary, spoken, threads)
    else GigaSpeech(file("model.onnx"), vocabulary, threads)
}

private fun session(file: File, threads: Int): OrtSession = OrtSession.SessionOptions().use { options ->
    options.setIntraOpNumThreads(threads)
    options.setInterOpNumThreads(1)
    // Memory is given back after every stretch instead of being hoarded: the listener's other apps need it too.
    options.setCPUArenaAllocator(false)
    options.setMemoryPatternOptimization(false)
    OrtEnvironment.getEnvironment().createSession(file.path, options)
}

private fun floats(values: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(values), shape)
private fun longs(values: LongArray, vararg shape: Long) = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), LongBuffer.wrap(values), shape)

private fun FloatBuffer.likeliest(from: Int, count: Int): Int {
    var best = 0
    for (i in 1 until count) if (get(from + i) > get(from + best)) best = i
    return best
}

/** GigaAM: names a piece of a word for every 40 milliseconds, all at once. */
class GigaSpeech(model: File, vocabulary: List<String>, threads: Int) : LoadedSpeech {
    private val session = session(model, threads)
    private val bands = GigaBands()
    private val reader = WordReader(vocabulary)
    private val pieces = vocabulary.size

    override fun words(sound: FloatArray): List<TranscriptLine> {
        val frames = bands.frames(sound.size)
        if (frames < 1) return emptyList()
        floats(bands.of(sound), 1, bands.bands.toLong(), frames.toLong()).use { features ->
            longs(longArrayOf(frames.toLong()), 1).use { length ->
                session.run(mapOf("features" to features, "feature_lengths" to length), setOf("e2e_log_probs", "encoded_lengths")).use { answer ->
                    val scores = (answer.get("e2e_log_probs").get() as OnnxTensor).floatBuffer
                    val count = (answer.get("encoded_lengths").get() as OnnxTensor).longBuffer.get(0).toInt()
                    return reader.words(IntArray(count) { scores.likeliest(it * pieces, pieces) })
                }
            }
        }
    }

    override fun close() = session.close()
}

/** Cohere Transcribe: listens to the whole stretch first and then writes it down piece by piece, like a person would. */
class CohereSpeech(encoder: File, decoder: File, private val vocabulary: List<String>, spoken: Spoken, threads: Int) : LoadedSpeech {
    private val listening = session(encoder, threads)
    private val writing = session(decoder, threads)
    private val bands = CohereBands()
    private val numbers = vocabulary.withIndex().associate { (number, piece) -> piece to number }
    private val end = numbers.getValue("<|endoftext|>")

    // "Clean" leaves out hesitations such as "ähm", which only get in the way of reading.
    private val prompt = listOf("▁", "<|startofcontext|>", "<|startoftranscript|>", "<|pnc|>", "<|clean|>", "<|${spoken.name.lowercase()}|>")
        .map { numbers.getValue(it).toLong() }.toLongArray()

    override fun words(sound: FloatArray): List<TranscriptLine> {
        val frames = bands.frames(sound.size)
        if (frames < 2) return emptyList()
        floats(bands.of(sound), 1, bands.bands.toLong(), frames.toLong()).use { features ->
            longs(longArrayOf(frames.toLong()), 1).use { length ->
                listening.run(
                    mapOf("audio_signal" to features, "length" to length), setOf("encoder_embeddings", "encoder_mask", "word_boundary_logits"),
                ).use { heard ->
                    val text = write(heard.get("encoder_embeddings").get() as OnnxTensor, heard.get("encoder_mask").get() as OnnxTensor)
                    val boundaries = (heard.get("word_boundary_logits").get() as OnnxTensor).floatBuffer
                    return timedWords(text, frames * 10L) { count -> wordStarts(FloatArray(frames) { boundaries.get(it * 2) }, count) }
                }
            }
        }
    }

    private fun write(heard: OnnxTensor, mask: OnnxTensor): String {
        val written = mutableListOf<Int>()
        var said = prompt
        var before: OrtSession.Result? = null
        val nothing = floats(FloatArray(0), LAYERS, 1, 0, WIDTH)
        try {
            while (written.size < LONGEST) {
                val memory = before?.get("decoder_hidden_states")?.get() as OnnxTensor? ?: nothing
                val answer = longs(said, 1, said.size.toLong()).use { input ->
                    writing.run(mapOf("input_ids" to input, "encoder_embeddings" to heard, "encoder_mask" to mask, "decoder_mems" to memory))
                }
                before?.close()
                before = answer
                val next = (answer.get("logits").get() as OnnxTensor).floatBuffer.likeliest(0, vocabulary.size)
                if (next == end) break
                written += next
                if (circles(written)) break
                said = longArrayOf(next.toLong())
            }
        } finally {
            before?.close()
            nothing.close()
        }
        return joinPieces(written.map { vocabulary[it] })
    }

    override fun close() {
        listening.close()
        writing.close()
    }

    private companion object {
        const val LAYERS = 8L
        const val WIDTH = 512L
        const val LONGEST = 500
    }
}
