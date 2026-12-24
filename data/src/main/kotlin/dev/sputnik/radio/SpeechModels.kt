package dev.sputnik.radio

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One file of a model. It is only used when its fingerprint is the expected one. */
data class ModelFile(val name: String, val address: String, val bytes: Long, val sha256: String)

/** A speech recognition model that is fetched once and then works without a connection. */
data class SpeechModel(val id: String, val languages: Set<Spoken>, val files: List<ModelFile>) {
    val bytes: Long get() = files.sumOf { it.bytes }
    fun file(ending: String): ModelFile = files.first { it.name.endsWith(ending) }
}

private const val GIGA = "https://huggingface.co/istupakov/gigaam-v4-onnx/resolve/8dc5855a691fb7f77081a46bf74c33980647c137"
private const val COHERE = "https://huggingface.co/istupakov/cohere-transcribe-2.0-nano-onnx/resolve/f9ea5867af8688f80787dc1eac46125de7d4d30b"

/** GigaAM v4 by SaluteDevices (MIT): Russian and English. */
val GIGA_MODEL = SpeechModel(
    "gigaam-v4", setOf(Spoken.RU, Spoken.EN),
    listOf(
        ModelFile("model.onnx", "$GIGA/v4_ctc.int8.onnx", 250_327_515, "5e186aac1fdd2e3a0e6e94a7f80d3ba827b1c28f3a4a68d7aad96f0cf6a1fef9"),
        ModelFile("vocab.txt", "$GIGA/v4_ctc_e2e_vocab.txt", 843, "c6a37fab667d53c37e66835c90083808daa116c3993c5e93ce518b5a3896de6e"),
    ),
)

/** Cohere Transcribe 2.0 Nano (Apache 2.0): used for German. */
val COHERE_MODEL = SpeechModel(
    "cohere-nano-2", setOf(Spoken.DE),
    listOf(
        ModelFile("encoder.onnx", "$COHERE/encoder-model.int8.onnx", 395_855_083, "7523ada1a369782df4e3339ec556c2d444f7a24475d8e9bd1ea15e74b6b43276"),
        ModelFile("decoder.onnx", "$COHERE/decoder-model.int8.onnx", 93_112_634, "634268cdee509a86d81546e1074cc657f864fc3b01c6c58544118347bc300be3"),
        ModelFile("vocab.txt", "$COHERE/vocab.txt", 207_432, "21ab6cd6f8e45f78021764f2e904e66434ff3a82508463a7f0a218eada320899"),
    ),
)

fun modelFor(spoken: Spoken): SpeechModel = if (spoken in COHERE_MODEL.languages) COHERE_MODEL else GIGA_MODEL

/** What a server sends from a given place on; [resumed] is false when it starts from the beginning after all. */
class Delivery(val resumed: Boolean, val content: InputStream)

/** Keeps models in [folder]. A broken-off download goes on where it stopped; a file that is not the expected one is thrown away. */
class ModelStore(private val folder: File, private val open: (address: String, from: Long) -> Delivery = ::deliver) {
    fun ready(model: SpeechModel): Boolean = model.files.all { file(model, it).length() == it.bytes }

    fun file(model: SpeechModel, file: ModelFile): File = File(File(folder, model.id), file.name)

    /** How much still has to be fetched before the model can be used. */
    fun missing(model: SpeechModel): Long = model.files.filter { file(model, it).length() != it.bytes }.sumOf { it.bytes - part(model, it).length() }

    /** What models and begun downloads take up. */
    fun bytes(): Long = folder.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun clear() { folder.deleteRecursively() }

    /** Fetches what is missing; false when [going] said to stop. [progress] hears the bytes that are there so far. */
    @Throws(IOException::class)
    fun fetch(model: SpeechModel, going: () -> Boolean = { true }, progress: (Long) -> Unit = {}): Boolean {
        var before = 0L
        for (wanted in model.files) {
            val target = file(model, wanted)
            if (target.length() != wanted.bytes) {
                target.parentFile?.mkdirs()
                if (!fetch(wanted, part(model, wanted), going) { progress(before + it) }) return false
                if (!part(model, wanted).renameTo(target)) throw IOException("The model could not be put in place")
            }
            before += wanted.bytes
            progress(before)
        }
        return true
    }

    private fun fetch(wanted: ModelFile, part: File, going: () -> Boolean, progress: (Long) -> Unit): Boolean {
        if (part.length() > wanted.bytes) part.delete()
        if (part.length() < wanted.bytes) {
            val delivery = open(wanted.address, part.length())
            delivery.content.use { source ->
                java.io.FileOutputStream(part, delivery.resumed).use { target ->
                    val piece = ByteArray(64 * 1024)
                    var there = if (delivery.resumed) part.length() else 0
                    while (true) {
                        if (!going()) return false
                        val read = source.read(piece)
                        if (read < 0) break
                        there += read
                        if (there > wanted.bytes) break
                        target.write(piece, 0, read)
                        progress(there)
                    }
                }
            }
            if (part.length() < wanted.bytes) throw IOException("The download broke off")
        }
        if (fingerprint(part) != wanted.sha256) {
            part.delete()
            throw IOException("The downloaded file is not the expected one")
        }
        return true
    }

    private fun part(model: SpeechModel, file: ModelFile) = File(File(folder, model.id), file.name + ".part")
}

private fun fingerprint(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { source ->
        val piece = ByteArray(1 shl 18)
        while (true) {
            val read = source.read(piece)
            if (read < 0) break
            digest.update(piece, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun deliver(address: String, from: Long): Delivery {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
    val answer = connection.responseCode
    if (answer != HttpURLConnection.HTTP_OK && answer != HttpURLConnection.HTTP_PARTIAL) {
        connection.disconnect()
        throw IOException("The server answered $answer")
    }
    return Delivery(answer == HttpURLConnection.HTTP_PARTIAL, connection.inputStream)
}
