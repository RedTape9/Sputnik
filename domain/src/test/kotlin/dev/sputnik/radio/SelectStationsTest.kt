package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class SelectStationsTest {
    private val mp3 = Stream("https://example.org/hq", "MP3", 320)
    private val aac = Stream("https://example.org/mobile", "AAC", 96)
    private val unknown = Stream("https://example.org/vbr", "AAC", null)
    private val station = Station("1", "Radio Köln", "DE", "de", listOf(mp3, aac, unknown))

    @Test fun codecAndBitrateMustMatchTheSameStream() {
        val result = selectStations(listOf(station), Filters(codecs = setOf("AAC"), minimum = 192))
        assertTrue(result.isEmpty())
    }

    @Test fun onlyPlayableVariantsAreKeptIncludingBothBounds() {
        val bounds = Filters(minimum = 96, maximum = 320)
        assertEquals(listOf(mp3, aac), selectStations(listOf(station), bounds).single().streams)
        val mobile = Filters(codecs = setOf("aac"), maximum = 96)
        assertEquals(listOf(aac), selectStations(listOf(station), mobile).single().streams)
        assertEquals(3, station.streams.size)
    }

    @Test fun unknownRatesRequireOptInOnlyWhenFilteringByRate() {
        val unbounded = selectStations(listOf(station), Filters())
        assertEquals(listOf(station), unbounded)
        val optedIn = Filters(minimum = 128, includeUnknown = true)
        assertEquals(listOf(mp3, unknown), selectStations(listOf(station), optedIn).single().streams)
    }

    @Test fun searchNormalizesCaseSpacesAndUmlautsButKeepsStationLanguageIndependent() {
        val other = station.copy(id = "2", language = "en")
        val filtered = selectStations(listOf(other, station), Filters(query = "  RADIO   koln ", languages = setOf("de")))
        assertEquals(listOf("1"), filtered.map { it.id })
    }

    @Test fun cyrillicSearchHandlesYoAndWhitespace() {
        val radio = station.copy(name = "Ёлка FM")
        assertEquals(listOf(radio), selectStations(listOf(station, radio), Filters(query = "елка")))
    }

    @Test fun rateEstimateUsesDecimalMegabytesAndKeepsMissingValuesUnknown() {
        assertEquals(57.6, Stream("https://radio.example", "MP3", 128).megabytesPerHour!!, 0.001)
        assertNull(unknown.megabytesPerHour)
    }
}
