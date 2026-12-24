package dev.sputnik.radio

/** A piece of what is playing: one channel at [rate]. An empty piece marks a jump, such as a change of station. */
class HeardSound(val sound: FloatArray, val rate: Int) {
    val jump: Boolean get() = sound.isEmpty()
}

/** The language a station names, else the one its country speaks; null when the phone cannot write it down. */
fun spokenOn(station: Station): Spoken? {
    val language = station.language.lowercase().trim()
    return when {
        language.startsWith("ru") -> Spoken.RU
        language.startsWith("de") || language.startsWith("german") -> Spoken.DE
        language.startsWith("en") -> Spoken.EN
        language.isNotEmpty() -> null
        else -> when (station.country.uppercase()) {
            "RU" -> Spoken.RU
            "DE", "AT" -> Spoken.DE
            "GB", "US", "IE", "AU", "NZ" -> Spoken.EN
            else -> null
        }
    }
}

/**
 * Cuts running sound into short stretches for the recognition. Shorter ones appear sooner, longer ones are understood
 * better: between [SHORTEST_S] and [LONGEST_S] seconds nine words in ten stay the same as with half a minute at once.
 * When the phone cannot keep up, the oldest sound is left out, so that the text never trails far behind.
 */
class LiveEar {
    private val waiting = FloatArray(ROOM_S * SPEECH_RATE)
    private var count = 0
    private var resampler: Resampler? = null
    private var rate = 0

    /** How many seconds had to be left out so far. */
    var leftOut = 0
        private set

    fun hear(piece: HeardSound) {
        if (piece.jump) return forget()
        if (piece.rate != rate) {
            resampler = Resampler(piece.rate)
            rate = piece.rate
        }
        var sound = resampler?.feed(piece.sound) ?: return
        if (sound.size > waiting.size) sound = sound.copyOfRange(sound.size - waiting.size, sound.size)
        if (count + sound.size > waiting.size) {
            val gone = maxOf(count + sound.size - waiting.size, count - LONGEST_S * SPEECH_RATE).coerceAtMost(count)
            drop(gone)
            leftOut += (gone + SPEECH_RATE - 1) / SPEECH_RATE
        }
        sound.copyInto(waiting, count)
        count += sound.size
    }

    /** The next stretch, or null while there is too little. */
    fun next(): FloatArray? {
        val longest = LONGEST_S * SPEECH_RATE
        if (count < longest) return null
        val cut = TranscriptWriter.quietest(waiting, SHORTEST_S * SPEECH_RATE, longest)
        return waiting.copyOf(cut).also { drop(cut) }
    }

    fun forget() {
        count = 0
        rate = 0
    }

    private fun drop(samples: Int) {
        waiting.copyInto(waiting, 0, samples, count)
        count -= samples
    }

    companion object {
        const val SHORTEST_S = 4
        const val LONGEST_S = 7
        private const val ROOM_S = 20
    }
}

/** What was said lately, as passages; older ones fall away. */
fun List<TranscriptLine>.heard(words: List<TranscriptLine>, most: Int = 12): List<TranscriptLine> =
    if (words.isEmpty()) this else joined(this + TranscriptLine(null, words.joinToString(" ") { it.text })).takeLast(most)
