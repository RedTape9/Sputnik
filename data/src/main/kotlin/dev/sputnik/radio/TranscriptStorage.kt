package dev.sputnik.radio

import com.google.gson.Gson

/** The text the phone wrote for an episode, as a file. */
object TranscriptStorage {
    private val gson = Gson()

    private class StoredLine(val at: Long? = null, val text: String? = null, val speaker: String? = null)
    private class Stored(val spoken: String? = null, val doneMs: Long? = null, val complete: Boolean? = null, val lines: List<StoredLine?>? = null, val about: String? = null, val published: Boolean? = null)

    /** The file also names its episode, so that all texts can be listed and searched. */
    fun encode(written: WrittenText): String = written.made.let { made ->
        gson.toJson(
            Stored(
                made.spoken.name, made.doneMs, made.complete, made.text.lines.map { StoredLine(it.startMs, it.text, it.speaker.ifEmpty { null }) },
                PodcastStorage.encodeEpisodes(listOf(written.entry)), made.published.takeIf { it },
            ),
        )
    }

    /** Null for a file that cannot be read or, from an earlier version, does not name its episode. */
    fun decodeWritten(text: String): WrittenText? {
        val made = decode(text) ?: return null
        val about = runCatching { gson.fromJson(text, Stored::class.java)?.about }.getOrNull() ?: return null
        return PodcastStorage.decodeEpisodes(about).firstOrNull()?.let { WrittenText(it, made) }
    }

    /** Null for a file that cannot be read; the episode is then simply written down again. */
    fun decode(text: String): OwnTranscript? = runCatching {
        val stored = gson.fromJson(text, Stored::class.java) ?: return null
        OwnTranscript(
            Transcript(stored.lines.orEmpty().mapNotNull { line -> line?.text?.let { TranscriptLine(line.at, it, line.speaker.orEmpty()) } }),
            stored.doneMs ?: 0, stored.complete == true, Spoken.valueOf(stored.spoken ?: return null), stored.published == true,
        )
    }.getOrNull()
}
