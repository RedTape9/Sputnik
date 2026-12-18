package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class StationQualityTest {
    private fun stream(url: String, kbps: Int? = 128, codec: String = "MP3") = Stream(url, codec, kbps)
    private fun station(id: String, name: String, vararg streams: Stream, country: String = "DE", clicks: Int? = null) =
        Station(id, name, country, "de", streams.toList(), popularity = clicks)

    @Test fun entriesOfOneBroadcastOnTheSameServerBecomeOneStationWithAllStreams() {
        val mp3 = station("1", "SWR3", stream("https://live.example/swr3.mp3"), clicks = 10)
        val aac = station("2", " swr3 ", stream("https://live.example/swr3.aac", 96, "AAC"), clicks = 70)
            .copy(tags = listOf("pop"), checkedAt = 9)
        val merged = mergeVariants(listOf(mp3, aac)).single()
        assertEquals("1", merged.id)
        assertEquals("SWR3", merged.name)
        assertEquals(listOf(mp3.streams.single(), aac.streams.single()), merged.streams)
        assertEquals(70, merged.popularity)
        assertEquals(listOf("pop"), merged.tags)
        assertEquals(9L, merged.checkedAt)
    }

    @Test fun sameNamedRegionalStationsOnDifferentServersStaySeparate() {
        val north = station("1", "Radio 1", stream("https://north.example/live"))
        val south = station("2", "Radio 1", stream("https://south.example/live"))
        val abroad = station("3", "Radio 1", stream("https://north.example/at"), country = "AT")
        assertEquals(listOf("1", "2", "3"), mergeVariants(listOf(north, south, abroad)).map { it.id })
    }

    @Test fun broadcasterDataWinsOverTheCommunityEntryAndKeepsItsPopularity() {
        val official = station("official:antenne.de/live", "ANTENNE BAYERN", stream("https://s1.antenne.example/hq", 192))
        val community = station("77", "Antenne Bayern", stream("https://cdn.example/antenne", null, ""), clicks = 500)
        val other = station("78", "Antenne Bayern", stream("https://third.example/copy"), clicks = 3)
        val merged = mergeVariants(listOf(official, community, other)).single()
        assertEquals("official:antenne.de/live", merged.id)
        assertEquals("ANTENNE BAYERN", merged.name)
        assertEquals(192, merged.streams.first().kbps)
        assertEquals(3, merged.streams.size)
        assertEquals(500, merged.popularity)
        val withLogo = mergeVariants(listOf(official, community.copy(logo = "https://cdn.example/logo.png"))).single()
        assertEquals("https://cdn.example/logo.png", withLogo.logo)
    }

    @Test fun theSameAddressOrIdIsNeverListedTwice() {
        val first = station("1", "Jazz One", stream("https://jazz.example/live"))
        val alias = station("2", "Jazz 1 HD", stream("https://jazz.example/live"))
        val again = first.copy(streams = listOf(stream("https://mirror.example/live")))
        val merged = mergeVariants(listOf(first, alias, again)).single()
        assertEquals(listOf("https://jazz.example/live", "https://mirror.example/live"), merged.streams.map { it.url })
    }

    @Test fun stationsWithKnownBitrateAndCodecComeFirstThenTheMostListened() {
        val vague = station("1", "A", stream("https://a.example", null), clicks = 900)
        val quiet = station("2", "B", stream("https://b.example"))
        val loud = station("3", "C", stream("https://c.example"), clicks = 40)
        val louder = station("4", "D", stream("https://d.example"), clicks = 80)
        val codecless = station("5", "E", stream("https://e.example", 128, ""), clicks = 999)
        assertEquals(listOf("4", "3", "2", "5", "1"), rankByQuality(listOf(vague, quiet, loud, louder, codecless)).map { it.id })
    }

    @Test fun namesStuffedWithKeywordsSinkBelowProperlyNamedStations() {
        val stuffed = station("1", "# TOP 100 CHARTS - Dance, EDM, House, Deep House, Techno, Top40, Latin, Reggaeton, Urban", stream("https://a.example"), clicks = 999)
        val plain = station("2", "Radio Eins vom Rundfunk Berlin-Brandenburg (rbb), Potsdam", stream("https://b.example"), clicks = 5)
        val vague = station("3", "C", stream("https://c.example", null))
        assertEquals(listOf("2", "3", "1"), rankByQuality(listOf(stuffed, plain, vague)).map { it.id })
    }

    @Test fun savedStationsTakeOverFreshDirectoryDataButStayWhenTheDirectoryForgetsThem() {
        val old = station("1", "SWR3", stream("https://old.example/swr3"))
        val gone = station("2", "Gone FM", stream("https://gone.example/live"))
        val custom = station("custom:https://my.example/live", "Mine", stream("https://my.example/live"))
        val fresh = station("1", "SWR3", stream("https://new.example/swr3", 192), clicks = 7).copy(logo = "https://new.example/logo.png")
        val updated = refreshSaved(listOf(old, gone, custom), listOf(fresh, station("9", "Other", stream("https://o.example"))))
        assertEquals(listOf(fresh, gone, custom), updated)
        assertSame(old, refreshSaved(listOf(old), emptyList()).single())
    }
}
