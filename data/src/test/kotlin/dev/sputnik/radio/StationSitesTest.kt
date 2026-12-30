package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StationSitesTest {
    @get:Rule val folder = TemporaryFolder()
    private var time = 1_000_000_000_000L
    private var allowed = true
    private val asked = mutableListOf<String>()
    private fun station(homepage: String) = Station("1", "S", "", "", emptyList(), homepage = homepage)
    private fun sites(answer: String = """<meta name="description" content="Jazz, soul and blues around the clock.">""") =
        StationSites(folder.root.resolve("sites.json"), { allowed }, { allowed = it }, { false }, { time }) { asked += it; if (answer.isEmpty()) throw IOException() else PageHead(answer, it) }

    @Test fun aSiteIsAskedOnceAndRemembered() {
        val station = station("https://jazz.example")
        assertNull(sites().known(station))
        assertEquals("Jazz, soul and blues around the clock.", sites().page(station)?.about)
        assertEquals("another start of the app", "Jazz, soul and blues around the clock.", sites().known(station)?.about)
        sites().page(station)
        assertEquals(1, asked.size)
        time += 15 * 24 * 3_600_000L
        sites().page(station)
        assertEquals("after two weeks it may have changed", 2, asked.size)
    }

    @Test fun nobodyIsAskedAgainstTheRules() {
        assertNull(sites().page(station("http://plain.example")))
        assertNull(sites().page(station("")))
        val jazz = station("https://jazz.example")
        sites().page(jazz)
        allowed = false
        assertNull("switched off, nothing is shown either", sites().known(jazz))
        assertNull(sites().page(station("https://other.example")))
        assertEquals(1, asked.size)
    }

    @Test fun aSiteThatDoesNotAnswerIsLeftAlone() {
        val sites = sites("")
        repeat(3) { assertNull(sites.page(station("https://gone.example"))) }
        assertEquals(1, asked.size)
        folder.root.resolve("sites.json").writeText("{broken")
        assertNull(sites().known(station("https://jazz.example")))
    }

    @Test fun aShowTellsWhatItIsAbout() {
        val feed = """<?xml version="1.0"?><rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel><title>T</title>
            <description><![CDATA[<p>Researchers tell what keeps them awake.</p>]]></description><itunes:summary>Short</itunes:summary>
            <item><title>One</title><description>Not this</description><enclosure url="https://a.example/1.mp3" type="audio/mpeg"/></item></channel></rss>"""
        val show = PodcastDirectory(load = { feed }).feed(Podcast("1", "T", feed = "https://a.example/feed"))
        assertEquals("Researchers tell what keeps them awake.", show.about)
        assertEquals("One", show.episodes.single().title)
        assertEquals("", parseShowAbout("nonsense"))
    }
}
