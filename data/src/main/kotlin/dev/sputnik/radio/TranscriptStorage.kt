package dev.sputnik.radio

import com.google.gson.Gson

/** The text the phone wrote for an episode, as a file. */
object TranscriptStorage {
    private val gson = Gson()

    private class StoredLine(val at: Long? = null, val text: String? = null)
    private class Stored(val spoken: String? = null, val doneMs: Long? = null, val complete: Boolean? = null, val lines: List<StoredLine?>? = null)

    fun encode(made: OwnTranscript): String =
        gson.toJson(Stored(made.spoken.name, made.doneMs, made.complete, made.text.lines.map { StoredLine(it.startMs, it.text) }))

    /** Null for a file that cannot be read; the episode is then simply written down again. */
    fun decode(text: String): OwnTranscript? = runCatching {
        val stored = gson.fromJson(text, Stored::class.java) ?: return null
        OwnTranscript(
            Transcript(stored.lines.orEmpty().mapNotNull { line -> line?.text?.let { TranscriptLine(line.at, it) } }),
            stored.doneMs ?: 0, stored.complete == true, Spoken.valueOf(stored.spoken ?: return null),
        )
    }.getOrNull()
}
