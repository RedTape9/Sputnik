package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class BroadcasterFeedsTest {
    private val antenne = """
        <?xml version="1.0" encoding="UTF-8"?>
        <serviceInformation xmlns="http://www.worlddab.org/schemas/spi/31" xml:lang="de-DE">
          <services>
            <serviceProvider><longName>ANTENNE</longName></serviceProvider>
            <service>
              <shortName>ANTENNE</shortName>
              <mediumName>ANTENNE BAYERN</mediumName>
              <longName> ANTENNE BAYERN </longName>
              <mediaDescription><shortDescription>Bayerns beste Musik</shortDescription></mediaDescription>
              <mediaDescription><multimedia width="32" height="32" url="https://img.antenne.example/32.png" mimeValue="image/png"/></mediaDescription>
              <mediaDescription><multimedia width="600" height="600" url="https://img.antenne.example/600.png" mimeValue="image/png"/></mediaDescription>
              <mediaDescription><multimedia width="128" height="128" url="https://img.antenne.example/128.png" mimeValue="image/png"/></mediaDescription>
              <mediaDescription><multimedia width="320" height="240" url="https://img.antenne.example/wide.png" mimeValue="image/png"/></mediaDescription>
              <mediaDescription><multimedia width="256" height="256" url="http://img.antenne.example/plain.png" mimeValue="image/png"/></mediaDescription>
              <bearer id="dab:de0.10a5.d318.0" cost="10"/>
              <bearer id="fm:de0.d318.09260" cost="20"/>
              <bearer bitrate="128" cost="70" id="https://s.antenne.example/live/mp3" mimeValue="audio/mp3"/>
              <bearer bitrate="64" cost="70" id="https://s.antenne.example/live/aacp" mimeValue="audio/aacp"/>
              <bearer bitrate="96" id="https://s.antenne.example/live/master.m3u8" mimeValue="audio/x-mpegurl"/>
              <bearer bitrate="128" id="http://plain.antenne.example/live" mimeValue="audio/mpeg"/>
              <genre href="urn:tva:metadata:cs:ContentCS:2004:3.6.10">Hit-Chart/Song Requests</genre>
              <genre href="urn:tva:metadata:cs:ContentCS:2004:3.6">Pop</genre>
              <radiodns fqdn="Antenne.de" serviceIdentifier="live"/>
            </service>
            <service>
              <mediumName>Chillout</mediumName>
              <bearer id="https://s.antenne.example/chillout" mimeValue="audio/ogg"/>
            </service>
            <service><longName>Only on air</longName><bearer id="dab:de0.10a5.d319.0"/></service>
            <service><bearer id="https://s.antenne.example/nameless" mimeValue="audio/mpeg"/></service>
          </services>
        </serviceInformation>
    """.trimIndent()

    private fun feed(name: String, address: String) = """
        <serviceInformation xmlns="http://www.worlddab.org/schemas/spi/31" xml:lang="en">
          <services><service><longName>$name</longName>
            <bearer bitrate="128" id="$address" mimeValue="audio/mpeg"/></service></services>
        </serviceInformation>
    """.trimIndent()

    @Test fun broadcasterFileBecomesStationsWithEverySecureStreamAndItsQuality() {
        val stations = parseServiceInformation(antenne, Feed("https://www.antenne.example/SI.xml", "DE"))
        val live = stations.first()
        assertEquals("official:antenne.de/live", live.id)
        assertEquals("ANTENNE BAYERN", live.name)
        assertEquals("DE", live.country)
        assertEquals("de", live.language)
        assertEquals(listOf("hit-chart/song requests", "pop"), live.tags)
        assertEquals(
            listOf(
                Stream("https://s.antenne.example/live/mp3", "MP3", 128),
                Stream("https://s.antenne.example/live/aacp", "AAC+", 64),
                Stream("https://s.antenne.example/live/master.m3u8", "", 96, hls = true),
            ),
            live.streams,
        )
        assertTrue(live.isOfficial)
        assertEquals("https://img.antenne.example/128.png", live.logo)
        assertEquals("", stations.last().logo)
    }

    @Test fun servicesWithoutAnInternetStreamOrANameAreLeftOut() {
        val stations = parseServiceInformation(antenne, Feed("https://www.antenne.example/SI.xml", "DE"))
        assertEquals(listOf("ANTENNE BAYERN", "Chillout"), stations.map { it.name })
        assertEquals("official:www.antenne.example/chillout", stations.last().id)
        assertEquals(Stream("https://s.antenne.example/chillout", "OGG", null), stations.last().streams.single())
    }

    @Test fun damagedFilesAndEmbeddedEntitiesYieldNoStations() {
        val feed = Feed("https://x.example/SI.xml", "DE")
        assertTrue(parseServiceInformation("<html>not found</html>", feed).isEmpty())
        assertTrue(parseServiceInformation("<serviceInformation><services><service>", feed).isEmpty())
        val entity = """<?xml version="1.0"?><!DOCTYPE s [<!ENTITY leak SYSTEM "file:///etc/hostname">]>""" +
            feed("&leak;", "https://x.example/live").substringAfter("\n", feed("&leak;", "https://x.example/live"))
        assertTrue(parseServiceInformation(entity, feed).none { it.name.isNotBlank() && it.name != "&leak;" })
    }

    @Test fun startListUsesOnlyBroadcastersOfTheListenersCountry() {
        val german = Feed("https://de.example/SI.xml", "DE")
        val british = Feed("https://gb.example/SI.xml", "GB")
        val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
        val feeds = BroadcasterFeeds(listOf(german, british)) { url ->
            requests += url
            if (url == german.url) feed("Bayern Hits", "https://de.example/live") else feed("London Hits", "https://gb.example/live")
        }
        assertEquals(listOf("Bayern Hits"), feeds.popular("de").map { it.name })
        assertEquals(listOf(german.url), requests)
        assertTrue(feeds.popular(null).isEmpty())
        assertTrue(feeds.popular("FR").isEmpty())
    }

    @Test fun searchCoversAllBroadcastersAndLoadsEachFileOnlyOnce() {
        val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
        val feeds = BroadcasterFeeds(listOf(Feed("https://de.example/SI.xml", "DE"), Feed("https://gb.example/SI.xml", "GB"))) { url ->
            requests += url
            if ("de." in url) feed("Bayern Hits", "https://de.example/live") else feed("London Hits", "https://gb.example/live")
        }
        assertEquals(listOf("London Hits"), feeds.search("london").map { it.name })
        assertEquals(listOf("Bayern Hits", "London Hits"), feeds.search("hits").map { it.name })
        feeds.popular("GB")
        assertEquals(2, requests.size)
    }

    @Test fun anUnreachableBroadcasterIsSkippedLeftAloneForAWhileAndThenAskedAgain() {
        var online = false
        var time = 0L
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val feeds = BroadcasterFeeds(listOf(Feed("https://de.example/SI.xml", "DE"), Feed("https://gb.example/SI.xml", "GB")), now = { time }) { url ->
            if ("de." in url) asked.incrementAndGet()
            if ("de." in url && !online) throw IOException("down")
            feed(if ("de." in url) "Bayern Hits" else "London Hits", url.replace("SI.xml", "live"))
        }
        assertEquals(listOf("London Hits"), feeds.search("hits").map { it.name })
        online = true
        time = 60_000
        assertEquals(listOf("London Hits"), feeds.search("hits").map { it.name })
        assertEquals(1, asked.get())
        time = 5 * 60_000L
        assertEquals(listOf("Bayern Hits", "London Hits"), feeds.search("hits").map { it.name })
    }

    @Test fun aSlowBroadcasterDoesNotHoldTheSearchAndIsThereTheNextTime() {
        val release = java.util.concurrent.CountDownLatch(1)
        val finished = java.util.concurrent.CountDownLatch(1)
        val feeds = BroadcasterFeeds(listOf(Feed("https://de.example/SI.xml", "DE"), Feed("https://gb.example/SI.xml", "GB")), patienceMs = 200) { url ->
            if ("de." in url) {
                release.await()
                feed("Bayern Hits", "https://de.example/live").also { finished.countDown() }
            } else feed("London Hits", "https://gb.example/live")
        }
        val started = System.nanoTime()
        assertEquals(listOf("London Hits"), feeds.search("hits").map { it.name })
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
        release.countDown()
        assertTrue(finished.await(5, java.util.concurrent.TimeUnit.SECONDS))
        Thread.sleep(100)
        assertEquals(listOf("Bayern Hits", "London Hits"), feeds.search("hits").map { it.name })
    }

    @Test fun sourcesAreAskedSideBySide() {
        // Each source only answers once the other one has been asked too; one after the other this would never finish.
        val bothAsked = java.util.concurrent.CyclicBarrier(2)
        class Waiting(private val name: String) : StationDirectory {
            override fun search(query: String): List<Station> {
                bothAsked.await(5, java.util.concurrent.TimeUnit.SECONDS)
                return listOf(Station(name, name, "DE", "de", listOf(Stream("https://$name.example/live", "MP3", 128))))
            }
            override fun popular(country: String?) = emptyList<Station>()
        }
        assertEquals(listOf("a", "b"), CombinedDirectory(listOf(Waiting("a"), Waiting("b"))).search("x").map { it.id })
    }

    @Test fun broadcasterEntriesLeadAndAbsorbTheirCommunityDuplicates() {
        val official = PopularAndSearch(listOf(Station("official:a/b", "ANTENNE", "DE", "de", listOf(Stream("https://a.example/hq", "MP3", 192)))))
        val community = PopularAndSearch(listOf(
            Station("1", "Antenne", "DE", "de", listOf(Stream("https://cdn.example/a", "MP3", 128)), popularity = 9),
            Station("2", "Other", "DE", "de", listOf(Stream("https://o.example/a", "MP3", 128))),
        ))
        val combined = CombinedDirectory(listOf(official, community))
        for (result in listOf(combined.popular("DE"), combined.search("x"))) {
            assertEquals(listOf("official:a/b", "2"), result.map { it.id })
            assertEquals(2, result.first().streams.size)
            assertEquals(9, result.first().popularity)
        }
    }

    @Test fun oneWorkingSourceIsEnoughButAllFailingIsAnOutage() {
        val broken = object : StationDirectory {
            override fun search(query: String): List<Station> = throw IOException("down")
            override fun popular(country: String?): List<Station> = throw IOException("down")
        }
        val working = PopularAndSearch(listOf(Station("2", "Other", "DE", "de", listOf(Stream("https://o.example/a", "MP3", 128)))))
        assertEquals(listOf("2"), CombinedDirectory(listOf(broken, working)).search("other").map { it.id })
        assertEquals(listOf("2"), CombinedDirectory(listOf(broken, working)).popular(null).map { it.id })
        assertThrows(IOException::class.java) { CombinedDirectory(listOf(broken, broken)).search("x") }
        assertThrows(IOException::class.java) { CombinedDirectory(listOf(broken)).popular("DE") }
        val silent = PopularAndSearch(emptyList())
        assertThrows(IOException::class.java) { CombinedDirectory(listOf(silent, broken)).search("x") }
        assertTrue(CombinedDirectory(listOf(silent, silent)).search("x").isEmpty())
    }

    private class PopularAndSearch(private val stations: List<Station>) : StationDirectory {
        override fun search(query: String) = stations
        override fun popular(country: String?) = stations
    }

    @Test fun aBroadcastersPlainStreamIsOfferedOnlyToAListenerWhoAllowsIt() {
        var allowed = false
        var downloads = 0
        val feeds = BroadcasterFeeds(listOf(Feed("https://www.antenne.example/SI.xml", "DE")), plain = { allowed }) { downloads++; antenne }
        val secure = feeds.popular("DE").flatMap { it.streams }.map { it.url }
        assertTrue(secure.none { it.startsWith("http://") })
        allowed = true
        val all = feeds.popular("DE").flatMap { it.streams }.map { it.url }
        assertTrue("http://plain.antenne.example/live" in all)
        assertEquals(1, downloads)
    }
}
