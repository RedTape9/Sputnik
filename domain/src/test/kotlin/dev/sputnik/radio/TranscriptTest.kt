package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class TranscriptTest {
    private fun source(url: String, type: String = "") = TranscriptSource(url, type)

    @Test fun ofSeveralTextsOneWithTimesIsPreferred() {
        val plain = source("https://a.example/t.txt", "text/plain")
        val page = source("https://a.example/t.html", "text/html")
        val cues = source("https://a.example/t.vtt?v=2", "text/vtt")
        assertEquals(cues, bestTranscript(listOf(plain, page, cues)))
        assertEquals(page, bestTranscript(listOf(plain, page)))
        assertNull(bestTranscript(emptyList()))
    }

    @Test fun aVagueTypeIsToldByTheEndingOfTheAddress() {
        assertEquals(TranscriptFormat.SRT, source("https://a.example/t.srt?x=1", "application/octet-stream").format)
        assertEquals(TranscriptFormat.SRT, source("https://a.example/t?format=SubRip", "application/srt").format)
        assertEquals(TranscriptFormat.JSON, source("https://a.example/t", "application/json").format)
        assertEquals(TranscriptFormat.TEXT, source("https://a.example/t").format)
    }

    @Test fun subtitlesAreReadWithTimesAndSpeakers() {
        val vtt = "WEBVTT\n\nNOTE made by hand\n\n1\n00:01.500 --> 00:04.000 align:start\n<v Anna>Guten <i>Morgen</i> &amp; willkommen.\n\n01:00:02.250 --> 01:00:05.000\n<v Ben>Danke\nsehr."
        assertEquals(
            listOf(TranscriptLine(1_500, "Guten Morgen & willkommen.", "Anna"), TranscriptLine(3_602_250, "Danke sehr.", "Ben")),
            parseCues(vtt).lines,
        )
        val srt = "1\r\n00:00:01,490 --> 00:00:20,919\r\nSpeaker 1: Welcome.\r\n\r\n2\r\n00:00:21,360 --> 00:00:26,200\r\nSpeaker 2: Hello.\r\n"
        assertEquals(listOf(TranscriptLine(1_490, "Welcome.", "Speaker 1"), TranscriptLine(21_360, "Hello.", "Speaker 2")), parseCues(srt).lines)
    }

    @Test fun fragmentsOfOneSpeakerAreJoinedToSentencesThatCanBeRead() {
        val words = "This is one sentence whose words all carry a time of their own and it goes on and on until here.".split(" ")
        val pieces = words.mapIndexed { i, word -> TranscriptLine(i * 100L, word, "A") } + TranscriptLine(9_000, "Next.", "A") + TranscriptLine(9_500, "No!", "B")
        val lines = joined(pieces)
        assertEquals(listOf(words.joinToString(" "), "Next.", "No!"), lines.map { it.text })
        assertEquals(0L, lines.first().startMs)
        assertEquals("B", lines.last().speaker)
        assertEquals("No!", lines.last().text)
    }

    @Test fun anHourWrittenAsOneParagraphIsCutAtSentences() {
        val text = "\uFEFF" + (1..40).joinToString(" ") { "This is sentence number $it of a long talk." }
        val lines = parsePlainTranscript(text).lines
        assertTrue(lines.size > 3)
        assertTrue(lines.all { it.text.length <= 421 && it.text.endsWith(".") && it.startMs == null })
        assertEquals(text.removePrefix("\uFEFF"), lines.joinToString(" ") { it.text })
    }

    @Test fun aPageKeepsItsParagraphsAndLosesItsTags() {
        val page = "<html><head><title>x</title></head><body><p><b>Anna:</b> Hallo.</p><p>Ben: &quot;Ja&quot;</p><script>evil()</script></body></html>"
        assertEquals(listOf("Anna: Hallo.", "Ben: \"Ja\""), parseHtmlTranscript(page).lines.map { it.text })
    }

    @Test fun thePassageBeingSpokenAndPassagesWithAWordAreFound() {
        val text = Transcript(listOf(TranscriptLine(1_000, "Der Mond"), TranscriptLine(5_000, "Die Sonne"), TranscriptLine(9_000, "Noch ein Mond")))
        assertTrue(text.timed)
        assertEquals(listOf(-1, 0, 1, 2), listOf(0L, 1_000L, 8_999L, 99_000L).map(text::at))
        assertEquals(listOf(0, 2), text.find(" mond "))
        assertTrue(text.find("  ").isEmpty())
        assertEquals(-1, parsePlainTranscript("Ohne Zeiten").at(5_000))
    }

    @Test fun rubbishYieldsNothingInsteadOfFailing() {
        assertTrue(parseCues("not a subtitle file").lines.isEmpty())
        assertTrue(parseCues("").lines.isEmpty())
        assertTrue(parsePlainTranscript(" \n ").lines.isEmpty())
    }

    @Test fun theTextLeavesTheAppAsReadableParagraphs() {
        val two = Transcript(listOf(TranscriptLine(0, "Hello.", "Anna"), TranscriptLine(65_000, "Go on.", "Anna"), TranscriptLine(70_000, "Yes.", "Ben")))
        assertEquals("Anna: Hello.\n\nGo on.\n\nBen: Yes.", two.plainText(times = false))
        assertEquals("[0:00] Anna: Hello.\n\n[1:05] Go on.\n\n[1:10] Ben: Yes.", two.plainText(times = true))
        assertEquals("Alone.", Transcript(listOf(TranscriptLine(null, "Alone.", "Speaker 0"))).plainText(times = true))
        val file = transcriptFile(Podcast("1", "Radio-T", feed = "f"), Episode("e", "Folge 7", "a"), Transcript(listOf(TranscriptLine(5_000, "Привет."))))
        assertEquals("Radio-T\nFolge 7\n\n[0:05] Привет.\n", file)
    }
}
