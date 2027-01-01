package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class PodcastDirectoryTest {
    private val results = """{"resultCount":4,"results":[
        {"collectionId":11,"collectionName":" The Daily ","artistName":"A Paper","feedUrl":"https://feeds.example/daily","artworkUrl100":"https://img.example/100.jpg","artworkUrl600":"https://img.example/600.jpg"},
        {"collectionId":12,"collectionName":"Plain Show","artistName":"B","feedUrl":"http://plain.example/feed","artworkUrl100":"http://img.example/p.jpg"},
        {"collectionId":13,"collectionName":"No feed"},
        {"collectionId":11,"collectionName":"Twice","feedUrl":"https://feeds.example/daily"}, null, 7]}"""
    private val feed = """<?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel><title>The Show</title>
          <item><title> Second &amp; last </title><guid>g2</guid><link>https://show.example/episodes/2</link><pubDate>Tue, 02 Jan 2024 10:00:00 +0000</pubDate>
            <itunes:duration>1:02:03</itunes:duration><description><![CDATA[<p>Hello <b>there</b></p>   world]]></description>
            <enclosure url="https://cdn.example/2.mp3" type="audio/mpeg" length="1"/></item>
          <item><title>First</title><link>http://show.example/episodes/1</link><pubDate>Mon, 01 Jan 2024 10:00:00 GMT</pubDate><itunes:duration>1800</itunes:duration>
            <enclosure url="https://cdn.example/1.m4a" type="audio/x-m4a"/></item>
          <item><title>Plain audio</title><guid>g3</guid><enclosure url="http://cdn.example/3.mp3" type="audio/mpeg"/></item>
          <item><title>No audio</title><guid>g4</guid></item>
          <item><guid>g5</guid><enclosure url="https://cdn.example/5.mp3"/></item>
        </channel></rss>"""

    @Test fun aSearchAsksAppleForShowsOfTheListenersCountryAndKeepsThoseThatCanBePlayed() {
        val asked = mutableListOf<String>()
        val found = PodcastDirectory { url -> asked += url; results }.search(" news & more ", "de")
        assertEquals(listOf(Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily", "https://img.example/600.jpg")), found)
        val url = asked.single()
        assertTrue(url, url.startsWith("https://itunes.apple.com/search?") && "country=DE" in url && "term=news+%26+more" in url && "media=podcast" in url)
    }

    @Test fun anEmptySearchAsksNobodyAndAnOddCountryFallsBackToAKnownOne() {
        val asked = mutableListOf<String>()
        val directory = PodcastDirectory { url -> asked += url; results }
        assertTrue(directory.search("  ", "de").isEmpty())
        assertTrue(asked.isEmpty())
        directory.search("x", "../etc")
        assertTrue("country=US" in asked.single())
    }

    @Test fun showsWithPlainFeedsAppearOnlyForAListenerWhoAllowsThem() {
        val found = PodcastDirectory(plain = { true }) { results }.search("x", "de")
        assertEquals(listOf("11", "12"), found.map { it.id })
        assertEquals("", found.last().artwork)
    }

    @Test fun theChartKeepsItsOrderAndGetsItsFeedsInOneSecondRequest() {
        val asked = mutableListOf<String>()
        val chart = """{"feed":{"entry":[{"id":{"attributes":{"im:id":"12"}}},{"id":{"attributes":{"im:id":"11"}}},{"id":{"attributes":{"im:id":"x;rm"}}}]}}"""
        val directory = PodcastDirectory(plain = { true }) { url -> asked += url; if ("/rss/" in url) chart else results }
        assertEquals(listOf("12", "11"), directory.top("DE").map { it.id })
        assertEquals(listOf("https://itunes.apple.com/de/rss/toppodcasts/limit=30/json", "https://itunes.apple.com/lookup?id=12,11"), asked)
    }

    @Test fun aGenreHasItsOwnLongerChartAndAnEmptyAnswerIsAskedForOnceMore() {
        val asked = mutableListOf<String>()
        var pauses = 0
        val chart = """{"feed":{"entry":[{"id":{"attributes":{"im:id":"11"}}}]}}"""
        val shows = """{"results":[{"collectionId":11,"collectionName":"Stars","feedUrl":"https://feeds.example/s","genreIds":["1538","26","1533"]}]}"""
        val directory = PodcastDirectory(pause = { pauses++ }) { url -> asked += url; if ("/rss/" !in url) shows else if (asked.size == 1) """{"feed":{}}""" else chart }
        assertEquals(setOf(1538, 26, 1533), directory.top("ru", Genre.ASTRONOMY).single().genres)
        assertEquals(1, pauses)
        assertEquals(List(2) { "https://itunes.apple.com/ru/rss/toppodcasts/limit=100/genre=1538/json" } + "https://itunes.apple.com/lookup?id=11", asked)
        asked.clear()
        directory.top("ru", null)
        assertEquals("https://itunes.apple.com/ru/rss/toppodcasts/limit=100/json", asked.first())
    }

    @Test fun aPassingRefusalIsOvercomeButWithoutAConnectionNobodyWaits() {
        var tries = 0
        assertEquals(listOf("11"), PodcastDirectory(pause = {}) { if (++tries < 3) throw IOException("403") else results }.search("x", "de").map { it.id })
        tries = 0
        assertThrows(IOException::class.java) { PodcastDirectory(pause = {}) { tries++; throw IOException("403") }.search("x", "de") }
        assertEquals(3, tries)
        tries = 0
        assertThrows(IOException::class.java) { PodcastDirectory(pause = {}) { tries++; throw java.net.UnknownHostException() }.search("x", "de") }
        assertEquals(1, tries)
    }

    @Test fun aChartWithOneShowOrNoneIsReadToo() {
        val one = """{"feed":{"entry":{"id":{"attributes":{"im:id":"11"}}}}}"""
        assertEquals(listOf("11"), PodcastDirectory { url -> if ("/rss/" in url) one else results }.top("de").map { it.id })
        assertTrue(PodcastDirectory { """{"feed":{}}""" }.top("de").isEmpty())
    }

    @Test(expected = IOException::class) fun anAnswerThatIsNoCatalogIsReportedAsUnavailable() {
        PodcastDirectory { "<html>blocked</html>" }.search("x", "de")
    }

    @Test fun episodesAreReadFromTheShowsFeedWithDateLengthAndPlainText() {
        val episodes = parsePodcastFeed(feed)
        assertEquals(listOf("Second & last", "First"), episodes.map { it.title })
        val second = episodes.first()
        assertEquals("g2", second.id)
        assertEquals("https://cdn.example/2.mp3", second.audio)
        assertEquals(1_704_189_600_000L, second.publishedAt)
        assertEquals(3_723_000L, second.durationMs)
        assertEquals("Hello there world", second.summary)
        assertEquals("audio/mpeg", second.type)
        assertEquals("https://show.example/episodes/2", second.link)
        assertEquals("an unencrypted page is not passed on", "", episodes.last().link)
        assertEquals("https://cdn.example/1.m4a", episodes.last().id)
        assertEquals(1_800_000L, episodes.last().durationMs)
        assertEquals(1_704_103_200_000L, episodes.last().publishedAt)
    }

    @Test fun plainAudioIsListedOnlyForAListenerWhoAllowsIt() {
        assertEquals(listOf("g2", "https://cdn.example/1.m4a", "g3"), parsePodcastFeed(feed, plain = true).map { it.id })
    }

    @Test fun whatIsNoFeedYieldsNoEpisodesAndAFeedCannotPullInOtherFiles() {
        assertTrue(parsePodcastFeed("<html><body>404</body></html>").isEmpty())
        assertTrue(parsePodcastFeed("").isEmpty())
        val hostile = """<?xml version="1.0"?><!DOCTYPE rss [<!ENTITY x SYSTEM "file:///etc/passwd">]>
            <rss><channel><item><title>&x;</title><enclosure url="https://cdn.example/1.mp3"/></item></channel></rss>"""
        assertTrue(parsePodcastFeed(hostile).none { "root" in it.title })
    }

    @Test fun aFeedAtAnAddressTheListenersRulesExcludeIsNotFetched() {
        var fetched = 0
        val plainShow = Podcast("12", "Plain", "", "http://plain.example/feed")
        val refused = runCatching { PodcastDirectory { fetched++; feed }.episodes(plainShow) }.exceptionOrNull()
        assertTrue(refused is IOException)
        assertEquals(0, fetched)
        assertEquals(3, PodcastDirectory(plain = { true }) { fetched++; feed }.episodes(plainShow).size)
    }

    @Test fun theLibrarySurvivesStorageAndDamagedTextReadsAsNothing() {
        val show = Podcast("11", "The Daily", "A Paper", "https://feeds.example/daily", "https://img.example/600.jpg")
        val episode = parsePodcastFeed(feed).first()
        val library = PodcastLibrary().follow(show, 5).heard(show, episode, 60_000, 3_723_000, 9).mark(show, parsePodcastFeed(feed).last(), true, 10)
        assertEquals(library, PodcastStorage.decode(PodcastStorage.encode(library)))
        assertEquals(PodcastLibrary(), PodcastStorage.decode("{broken"))
        assertEquals(PodcastLibrary(), PodcastStorage.decode("null"))
        val foreign = PodcastStorage.encode(library).replace("https://feeds.example/daily", "ftp://feeds.example/daily")
        assertTrue(PodcastStorage.decode(foreign).subscriptions.isEmpty())
    }

    @Test fun theQueueAndABackupWithPodcastsSurviveStorage() {
        val show = Podcast("7", "Show", "Author", "https://show.example/feed.xml")
        val episode = Episode("e1", "One", "https://show.example/1.mp3")
        val library = PodcastLibrary().follow(show, 3).enqueue(show, episode)
        assertEquals(library, PodcastStorage.decode(PodcastStorage.encode(library)))
        assertEquals(library, BackupStorage.decode(BackupStorage.encode(Backup(podcasts = library)))?.podcasts)
    }

    private val transcriptFeed = """<rss xmlns:podcast="https://podcastindex.org/namespace/1.0"><channel><item><title>One</title><guid>g</guid>
        <enclosure url="https://show.example/1.mp3" type="audio/mpeg"/>
        <podcast:transcript url="https://show.example/1.txt" type="text/plain"/>
        <podcast:transcript url="http://show.example/1.vtt" type="text/vtt"/>
        <podcast:transcript url="https://show.example/1.json" type="application/json" language="de"/></item></channel></rss>"""

    @Test fun textsNamedInTheFeedAreKnownWithTheEpisodeAndKeptOnTheDevice() {
        val episode = parsePodcastFeed(transcriptFeed).single()
        assertEquals("an unencrypted text is left out", listOf("https://show.example/1.txt", "https://show.example/1.json"), episode.transcripts.map { it.url })
        assertEquals("de", episode.transcripts.last().language)
        assertEquals(3, parsePodcastFeed(transcriptFeed, plain = true).single().transcripts.size)
        val kept = Started(Podcast("7", "Show", "", "https://show.example/feed.xml"), episode)
        assertEquals(listOf(kept), PodcastStorage.decodeEpisodes(PodcastStorage.encodeEpisodes(listOf(kept))))
    }

    @Test fun theBestTextIsLoadedAndRead() {
        val asked = mutableListOf<String>()
        val directory = PodcastDirectory(plain = { false }) { asked += it; """[{"start":16.059,"end":21.58,"text":"Hallo."},{"start":22,"end":23,"text":" "}]""" }
        val text = directory.transcript(parsePodcastFeed(transcriptFeed).single())
        assertEquals(listOf("https://show.example/1.json"), asked)
        assertEquals(listOf(TranscriptLine(16_059, "Hallo.")), text.lines)
        assertTrue(directory.transcript(Episode("e", "E", "https://show.example/e.mp3")).lines.isEmpty())
        assertEquals(1, asked.size)
    }

    @Test fun theNamespacesOwnJsonShapeIsReadToo() {
        val text = parseJsonTranscript("""{"version":"1.0.0","segments":[{"speaker":"Anna","startTime":0.5,"endTime":2,"body":"Hi."},{"speaker":"Ben","startTime":3,"endTime":4,"body":"Yes."}]}""")
        assertEquals(listOf(TranscriptLine(500, "Hi.", "Anna"), TranscriptLine(3_000, "Yes.", "Ben")), text.lines)
        assertTrue(parseJsonTranscript("<html>").lines.isEmpty())
    }
}
