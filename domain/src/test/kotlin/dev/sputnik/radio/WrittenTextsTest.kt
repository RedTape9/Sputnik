package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class WrittenTextsTest {
    private val show = Podcast("1", "Show", feed = "f")
    private fun text(id: String, vararg lines: String, complete: Boolean = true) =
        WrittenText(Started(show, Episode(id, id, "a")), OwnTranscript(Transcript(lines.mapIndexed { i, it -> TranscriptLine(i * 1000L, it) }), 9_000, complete))

    @Test fun wordsAreFoundInEveryEpisodeAndTheMostFrequentComesFirst() {
        val found = listOf(text("a", "Der Mond.", "Nichts."), text("b", "Sonne"), text("c", "mond", "Mond", "Vollmond", "Mondlicht")).search(" mond ")
        assertEquals(listOf("c" to 4, "a" to 1), found.map { it.written.entry.episode.id to it.count })
        assertEquals(listOf("mond", "Mond", "Vollmond"), found[0].passages.map { it.text })
        assertTrue(listOf(text("a", "x")).search(" ").isEmpty())
    }

    @Test fun puttingTextsTogetherLosesNoneAndPrefersFinishedOnes() {
        val mine = listOf(text("a", "mine", complete = false), text("b", "mine"))
        val all = mine.with(listOf(text("a", "theirs"), text("b", "theirs"), text("c", "theirs", complete = false)))
        assertEquals(mapOf("a" to "theirs", "b" to "mine", "c" to "theirs"), all.associate { it.entry.episode.id to it.made.text.lines[0].text })
        assertEquals("replacing keeps texts too", 3, Backup(texts = mine).restore(Backup(texts = listOf(text("c", "x"))), replace = true).texts?.size)
    }

    @Test fun songsAreJoinedWithoutTheSameOneTwice() {
        val mine = Songs(listOf(Track("Queen", "Innuendo")))
        val theirs = Songs(listOf(Track("queen", "innuendo "), Track("Kino", "Gruppa krovi")))
        assertEquals(listOf("Innuendo", "Gruppa krovi"), Backup(songs = mine).restore(Backup(songs = theirs), replace = false).songs?.items?.map { it.title })
        assertEquals(theirs, Backup(songs = mine).restore(Backup(songs = theirs), replace = true).songs)
    }
}
