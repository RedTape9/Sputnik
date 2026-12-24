package dev.sputnik.radio

import kotlin.math.abs
import kotlin.math.min

/** Speech recognition hears 16 000 values a second. */
const val SPEECH_RATE = 16_000

/** Turns a stretch of sound at [SPEECH_RATE] into words; each word carries its time within that stretch. */
interface Speech {
    fun words(sound: FloatArray): List<TranscriptLine>
}

/** The languages the phone can write down. */
enum class Spoken { RU, EN, DE }

/** Text the phone wrote itself, or keeps from the show when it is [published]. [doneMs] is how far into the episode it reaches. */
data class OwnTranscript(val text: Transcript = Transcript(), val doneMs: Long = 0, val complete: Boolean = false, val spoken: Spoken = Spoken.EN, val published: Boolean = false)

private val CYRILLIC = Regex("[а-яё]{3,}", RegexOption.IGNORE_CASE)
private val WORD = Regex("""\p{L}+""")
private val GERMAN = setOf("der", "die", "das", "und", "mit", "von", "für", "ist", "ein", "eine", "wir", "über", "auf", "nicht", "den", "im", "zu", "wie", "sich", "wird")
private val ENGLISH = setOf("the", "and", "of", "with", "for", "is", "a", "an", "we", "about", "on", "not", "to", "how", "this", "that", "what", "are", "you", "by")

/** Feeds rarely name their language in a usable way, so the words of the titles and descriptions tell it. Only a first guess: the listener can change it. */
fun guessSpoken(podcast: Podcast, episode: Episode): Spoken {
    val text = listOf(podcast.title, podcast.author, episode.title, episode.summary).joinToString(" ")
    if (CYRILLIC.containsMatchIn(text)) return Spoken.RU
    val words = WORD.findAll(text.lowercase()).map { it.value }.toList()
    val german = words.count { it in GERMAN } + words.count { word -> word.any { it in "äöüß" } }
    return if (german > words.count { it in ENGLISH }) Spoken.DE else Spoken.EN
}

private const val WORD_START = '▁'

/**
 * Reads the model's answer. Every 40 milliseconds it names the likeliest of its [pieces] or "nothing" (the last one);
 * the same piece twice in a row is one long sound. Pieces that begin with "▁" begin a word.
 */
class WordReader(private val pieces: List<String>) {
    private val nothing = pieces.lastIndex

    fun words(likeliest: IntArray): List<TranscriptLine> {
        val words = mutableListOf<TranscriptLine>()
        val word = StringBuilder()
        var start = 0L
        fun close() {
            if (word.isNotEmpty()) words += TranscriptLine(start, word.toString())
            word.clear()
        }
        var before = nothing
        likeliest.forEachIndexed { at, piece ->
            if (piece != before && piece != nothing) {
                val text = pieces.getOrNull(piece).orEmpty()
                if (text.startsWith(WORD_START)) close()
                val letters = text.trimStart(WORD_START)
                if (letters.isNotEmpty() && letters != UNKNOWN) {
                    if (word.isEmpty()) start = at * PIECE_MS
                    word.append(letters)
                }
            }
            before = piece
        }
        close()
        return words
    }

    companion object {
        private const val PIECE_MS = 40L
        private const val UNKNOWN = "<unk>"

        /** The model's list names one piece per line, followed by its number. */
        fun pieces(list: String): List<String> = list.lineSequence().filter { it.isNotEmpty() }.map { it.substringBeforeLast(' ') }.toList()
    }
}

/**
 * When each of [words] words begins, in hundredths of a second. The model says for every moment how much it sounds
 * like the start of a word; the clearest moments are taken, in the order of time. Null when there are too few of them.
 */
fun wordStarts(likely: FloatArray, words: Int): IntArray? {
    val peaks = likely.indices.filter { i -> (i == 0 || likely[i] >= likely[i - 1]) && (i == likely.lastIndex || likely[i] > likely[i + 1]) }
    val taken = java.util.TreeSet<Int>()
    for (peak in peaks.sortedByDescending { likely[it] }) {
        if (taken.size == words) break
        val near = listOfNotNull(taken.floor(peak), taken.ceiling(peak)).any { abs(it - peak) < NEAREST_WORDS }
        if (!near) taken += peak
    }
    return taken.takeIf { it.size == words }?.toIntArray()
}

private const val NEAREST_WORDS = 5

/** Pieces of words as text. Letters outside the model's list arrive as single bytes such as "<0xC3>"; other signs in brackets are not text. */
fun joinPieces(pieces: List<String>): String {
    val bytes = java.io.ByteArrayOutputStream()
    for (piece in pieces) when {
        piece.length == 6 && piece.startsWith("<0x") -> piece.substring(3, 5).toIntOrNull(16)?.let(bytes::write)
        piece.startsWith("<|") || piece == "<unk>" || piece == "<pad>" -> Unit
        else -> bytes.write(piece.replace(WORD_START, ' ').toByteArray())
    }
    return bytes.toString("UTF-8").trim()
}

/** Whether a model that writes piece by piece has got stuck and keeps repeating itself, as such models do over music. */
fun circles(written: List<Int>): Boolean = (1..12).any { length ->
    val times = maxOf(4, 24 / length)
    written.size >= length * times && (1 until length * times - length + 1).all { written[written.size - it] == written[written.size - it - length] }
}

/** Whole text whose words get their times from [starts], or, without them, spread evenly by length over [lengthMs]. */
fun timedWords(text: String, lengthMs: Long, starts: (Int) -> IntArray?): List<TranscriptLine> {
    val words = text.trim().split(Regex("""\s+""")).filter(String::isNotEmpty)
    if (words.isEmpty()) return emptyList()
    starts(words.size)?.let { times -> return words.mapIndexed { i, word -> TranscriptLine(times[i] * 10L, word) } }
    val letters = words.sumOf { it.length + 1 }
    var before = 0
    return words.map { word -> TranscriptLine(lengthMs * before / letters, word).also { before += word.length + 1 } }
}

/**
 * Writes an episode down while its sound arrives. The model cannot hear an hour at once, so the sound is cut into
 * stretches of at most [LONGEST_S] seconds, each cut where it is quietest so that no word is torn apart.
 * [from] is what was written earlier; the sound is expected to go on at its end.
 */
class TranscriptWriter(private val speech: Speech, private val from: OwnTranscript = OwnTranscript(), private val written: (OwnTranscript) -> Unit) {
    private val words = from.text.lines.toMutableList()
    private var waiting = FloatArray(LONGEST_S * SPEECH_RATE)
    private var count = 0
    private var doneSamples = from.doneMs * SPEECH_RATE / 1000

    fun feed(sound: FloatArray) {
        var at = 0
        while (at < sound.size) {
            val taken = min(sound.size - at, waiting.size - count)
            sound.copyInto(waiting, count, at, at + taken)
            at += taken
            count += taken
            if (count == waiting.size) listen(quietest(waiting, SHORTEST_S * SPEECH_RATE, count))
        }
    }

    /** The sound has ended: what is left is written down as well. */
    fun finish(): OwnTranscript {
        if (count > 0) listen(count)
        return state(complete = true).also(written)
    }

    private fun listen(samples: Int) {
        val startMs = doneSamples * 1000 / SPEECH_RATE
        // Shorter than a syllable: nothing to hear.
        if (samples >= SPEECH_RATE / 5) words += speech.words(waiting.copyOf(samples)).map { it.copy(startMs = startMs + (it.startMs ?: 0)) }
        waiting.copyInto(waiting, 0, samples, count)
        count -= samples
        doneSamples += samples
        written(state(complete = false))
    }

    // Passages already joined stay as they are and only the open last one grows, so joining again changes nothing before it.
    private fun state(complete: Boolean): OwnTranscript {
        val passages = joined(words)
        words.clear()
        words += passages
        return OwnTranscript(Transcript(passages), doneSamples * 1000 / SPEECH_RATE, complete, from.spoken)
    }

    companion object {
        const val LONGEST_S = 24
        private const val SHORTEST_S = 14
        private const val PAUSE = SPEECH_RATE / 5

        /** The middle of the quietest fifth of a second between [from] and [to]. */
        internal fun quietest(sound: FloatArray, from: Int, to: Int): Int {
            var best = to
            var least = Float.MAX_VALUE
            var at = from
            while (at + PAUSE <= to) {
                var sum = 0f
                for (i in at until at + PAUSE) sum += sound[i] * sound[i]
                if (sum < least) {
                    least = sum
                    best = at + PAUSE / 2
                }
                at += PAUSE / 4
            }
            return best
        }
    }
}
