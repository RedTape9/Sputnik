package dev.sputnik.radio

/** Where a show publishes the written text of an episode, and in which format. */
data class TranscriptSource(val url: String, val type: String = "", val language: String = "")

/** A passage of an episode's text. [startMs] is null when the show's file carries no times. */
data class TranscriptLine(val startMs: Long?, val text: String, val speaker: String = "")

/** The written text of an episode as its show publishes it. */
data class Transcript(val lines: List<TranscriptLine> = emptyList()) {
    /** Only a text with times can follow along and be used to jump. */
    val timed: Boolean get() = lines.any { it.startMs != null }

    /** The passage being spoken at [positionMs]; -1 before the first one or when there are no times. */
    fun at(positionMs: Long): Int = lines.indexOfLast { it.startMs != null && it.startMs <= positionMs }

    /** Passages that contain [words], ignoring upper and lower case. */
    fun find(words: String): List<Int> {
        val wanted = words.trim()
        if (wanted.isEmpty()) return emptyList()
        return lines.indices.filter { lines[it].text.contains(wanted, ignoreCase = true) }
    }
}

/**
 * The text for use outside the app, one paragraph per passage. [times] puts the place in the episode before each one.
 * A speaker is named when the voice changes, and only when there is more than one.
 */
fun Transcript.plainText(times: Boolean): String {
    val voices = lines.mapTo(mutableSetOf()) { it.speaker }.size > 1
    return lines.mapIndexed { index, line ->
        val at = line.startMs?.takeIf { times }?.let { "[${clock(it)}]" }
        val speaker = line.speaker.takeIf { voices && it.isNotEmpty() && it != lines.getOrNull(index - 1)?.speaker }?.let { "$it:" }
        listOfNotNull(at, speaker, line.text).joinToString(" ")
    }.joinToString("\n\n")
}

/** What a saved file holds: which episode it is, and its text with times. */
fun transcriptFile(podcast: Podcast, episode: Episode, text: Transcript): String =
    listOf(podcast.title, episode.title).filter(String::isNotBlank).joinToString("\n") + "\n\n" + text.plainText(times = true) + "\n"

enum class TranscriptFormat { VTT, SRT, JSON, HTML, TEXT }

/** Told by the type the feed names; feeds that name none or a vague one are told by the file's ending. */
val TranscriptSource.format: TranscriptFormat
    get() {
        val kind = type.lowercase()
        val ending = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            "vtt" in kind || ending.endsWith(".vtt") -> TranscriptFormat.VTT
            "srt" in kind || "subrip" in kind || ending.endsWith(".srt") -> TranscriptFormat.SRT
            "json" in kind || ending.endsWith(".json") -> TranscriptFormat.JSON
            "html" in kind || ending.endsWith(".html") -> TranscriptFormat.HTML
            else -> TranscriptFormat.TEXT
        }
    }

/** Shows often offer the same text several times; one with times is worth more than one without. */
fun bestTranscript(sources: List<TranscriptSource>): TranscriptSource? = sources.minByOrNull { it.format.ordinal }

private val CUE_TIMES = Regex("""^\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->.*""")
private val VOICE = Regex("""<v(?:\.[^ >]*)?\s+([^>]+)>""")
private val NUMBERED_SPEAKER = Regex("""^(Speaker \d+):\s*""")
private val TAG = Regex("<[^>]*>")
private val SPACES = Regex("""\s+""")

/** WebVTT and SubRip differ in their headers and in the decimal sign only, so one reader serves both. */
fun parseCues(text: String): Transcript {
    val lines = mutableListOf<TranscriptLine>()
    var start: Long? = null
    val spoken = StringBuilder()
    fun close() {
        val raw = spoken.toString()
        val at = start
        if (at != null) {
            val voice = VOICE.find(raw)?.groupValues?.get(1)?.trim()
            val words = tidy(raw)
            val numbered = NUMBERED_SPEAKER.find(words)
            val said = if (numbered == null) words else words.substring(numbered.range.last + 1)
            if (said.isNotEmpty()) lines += TranscriptLine(at, said, voice ?: numbered?.groupValues?.get(1).orEmpty())
        }
        start = null
        spoken.clear()
    }
    for (line in text.removePrefix("\uFEFF").lineSequence()) {
        val times = CUE_TIMES.find(line)
        when {
            times != null -> { close(); start = cueTime(times.groupValues[1]) }
            line.isBlank() -> close()
            start != null -> spoken.append(line).append(' ')
        }
    }
    close()
    return Transcript(joined(lines))
}

private fun cueTime(text: String): Long {
    val (clock, fraction) = text.split('.', ',').let { it[0] to it[1] }
    val seconds = clock.split(':').fold(0L) { sum, part -> sum * 60 + part.toLong() }
    return seconds * 1000 + fraction.padEnd(3, '0').toLong()
}

private const val PASSAGE = 90
private const val LONG_PASSAGE = 420
private val SENTENCE_END = setOf('.', '!', '?', '…', '"', '“', '»')

/**
 * Some files give every word or half sentence a time of its own. Pieces of one speaker are joined until a sentence
 * is complete and long enough to read, so that the text reads as text and not as a list of fragments.
 */
fun joined(pieces: List<TranscriptLine>): List<TranscriptLine> {
    val passages = mutableListOf<TranscriptLine>()
    for (piece in pieces) {
        val last = passages.lastOrNull()
        val open = last != null && (piece.speaker.isEmpty() || piece.speaker == last.speaker) && last.text.length < LONG_PASSAGE &&
            (last.text.length < PASSAGE || last.text.last() !in SENTENCE_END)
        if (open && last != null) passages[passages.size - 1] = last.copy(text = last.text + " " + piece.text) else passages += piece
    }
    return passages
}

private val HTML_BREAK = Regex("""(?i)</p>|<br\s*/?>|</div>|</li>|</h\d>""")

/** A web page without times: its tags go, its paragraphs stay. */
fun parseHtmlTranscript(html: String): Transcript =
    parsePlainTranscript(HTML_BREAK.replace(html.replace(Regex("(?is)<(script|style|head)\\b.*?</\\1>"), " "), "\n").let { TAG.replace(it, " ") })

/** Plain text: its own paragraphs, or, when a show writes an hour as one paragraph, passages of a few sentences. */
fun parsePlainTranscript(text: String): Transcript = Transcript(
    text.removePrefix("\uFEFF").lineSequence().map(::tidy).filter(String::isNotEmpty).flatMap { paragraph ->
        if (paragraph.length <= LONG_PASSAGE) sequenceOf(paragraph) else passages(paragraph).asSequence()
    }.map { TranscriptLine(null, it) }.toList(),
)

private fun passages(paragraph: String): List<String> {
    val found = mutableListOf<String>()
    var from = 0
    while (from < paragraph.length) {
        val rest = paragraph.length - from
        if (rest <= LONG_PASSAGE) { found += paragraph.substring(from).trim(); break }
        val window = paragraph.substring(from, from + LONG_PASSAGE)
        val end = window.indices.lastOrNull { i -> window[i] in SENTENCE_END && i + 1 < window.length && window[i + 1] == ' ' }
            ?: window.lastIndexOf(' ').takeIf { it > 0 } ?: window.lastIndex
        found += window.substring(0, end + 1).trim()
        from += end + 1
    }
    return found.filter(String::isNotEmpty)
}

private val ENTITIES = mapOf("&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&amp;" to "&")

private fun tidy(text: String): String =
    ENTITIES.entries.fold(TAG.replace(text, "")) { rest, (code, sign) -> rest.replace(code, sign) }.replace(SPACES, " ").trim()
