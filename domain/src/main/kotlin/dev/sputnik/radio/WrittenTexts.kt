package dev.sputnik.radio

/** A text on the phone together with the episode it belongs to. */
data class WrittenText(val entry: Started, val made: OwnTranscript)

/** Where the searched words were said in one episode: the first passages, and how many there are in all. */
data class TextHits(val written: WrittenText, val passages: List<TranscriptLine>, val count: Int)

private const val SHOWN_PASSAGES = 3

/** Episodes in which [words] were said, the ones that say them most often first. */
fun List<WrittenText>.search(words: String): List<TextHits> = mapNotNull { written ->
    val found = written.made.text.find(words)
    if (found.isEmpty()) null else TextHits(written, found.take(SHOWN_PASSAGES).map { written.made.text.lines[it] }, found.size)
}.sortedByDescending { it.count }

private val WrittenText.key get() = entry.podcast.id to entry.episode.id

/** Both collections as one. A finished text wins over an unfinished one, otherwise the listener's own stays. Nothing is ever dropped: a text took the phone a long time. */
fun List<WrittenText>.with(others: List<WrittenText>): List<WrittenText> {
    val merged = associateBy { it.key }.toMutableMap()
    for (other in others) {
        val mine = merged[other.key]
        if (mine == null || !mine.made.complete && other.made.complete) merged[other.key] = other
    }
    return merged.values.toList()
}

/** Both lists of songs as one, without the same song twice. */
fun Songs.with(others: Songs): Songs = Songs(items + others.items.filterNot(::contains))
