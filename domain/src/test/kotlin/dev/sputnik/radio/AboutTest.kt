package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class AboutTest {
    @Test fun aDescriptionLosesItsMarkup() {
        assertEquals("News & talk – every day", aboutText(" <p>News &amp;amp; talk &#8211;<br>every&nbsp;day</p> https://example.org/x "))
        val long = aboutText("A sentence of a certain length. ".repeat(40))
        assertTrue(long.length <= 600 && long.endsWith("length."))
        assertTrue(aboutText("word ".repeat(300)).endsWith("word …"))
        assertEquals("a broken code does no harm", "a b", aboutText("a&#0;b"))
    }

    @Test fun aWebsiteSpeaksForItself() {
        val page = parseStationPage(
            """<meta content='Jazz, soul and blues around the clock.' property='og:description'><META NAME="description" CONTENT="other"><meta property="og:image" content="/img/wide pic.jpg?a=1&amp;b=2">""",
            "https://jazz.example/start/",
        )
        assertEquals(StationPage("Jazz, soul and blues around the clock.", "https://jazz.example/img/wide%20pic.jpg?a=1&b=2"), page)
    }

    @Test fun whatIsNoDescriptionIsLeftOut() {
        fun about(text: String) = parseStationPage("""<meta name="description" content="$text">""", "https://a.example").about
        assertEquals("", about("Hier findest du die Datenschutzerklärung. Aber wer sucht die freiwillig?"))
        assertEquals("", about("Home"))
        assertEquals("", about(""))
        val both = """<meta property="og:description" content="Accept all cookies to go on, please."><meta name="description" content="The best hits of the eighties, day and night.">"""
        assertEquals("the next one is taken", "The best hits of the eighties, day and night.", parseStationPage(both, "https://a.example").about)
        assertEquals("unencrypted pictures are not shown", "", parseStationPage("""<meta property="og:image" content="http://a.example/x.png">""", "https://a.example").picture)
        assertEquals(StationPage(), parseStationPage("<html>", "not an address"))
    }

    @Test fun genreAndPlaceStandIn() {
        val station = Station("1", "S", "DE", "de", emptyList(), tags = listOf("jazz", "soul", "blues", "x"))
        assertEquals("Jazz, Soul, Blues, DE", station.inShort())
    }

    @Test fun theLatestEpisodesOfAllShows() {
        val a = Podcast("a", "A", feed = "https://a.example/f"); val b = Podcast("b", "B", feed = "https://b.example/f")
        fun episode(id: String, at: Long) = Episode(id, id, "https://x.example/$id.mp3", at)
        val library = PodcastLibrary().follow(a, 100).follow(b, 0)
        val newest = Newest().with(a, listOf(episode("a1", 90), episode("a2", 200)), 1_000).with(b, (1..30).map { episode("b$it", it.toLong()) }, 2_000)
        assertEquals(1, newest.fresh(library, "a"))
        assertEquals(Newest.KEPT, newest.fresh(library, "b"))
        assertEquals(listOf("a2", "b30"), newest.leading(library).map { it.episode.id })
        assertEquals(listOf(a), newest.due(library, 2_500, 1_000))
        assertEquals("a heard one steps aside", "a1", newest.leading(library.mark(a, episode("a2", 200), true, 1)).first().episode.id)
        assertEquals(setOf("b"), newest.only(library.unfollow("a")).at.keys)
    }
}
