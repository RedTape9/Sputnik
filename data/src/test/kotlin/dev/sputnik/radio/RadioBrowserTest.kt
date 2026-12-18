package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class RadioBrowserTest {
    private val sample = """
        [
          {"stationuuid":"x","name":"  Radio 1 ","countrycode":"de","languagecodes":"de,en",
           "url_resolved":"https://radio.example/hq","url":"http://radio.example","codec":"mp3","bitrate":192},
          {"stationuuid":"y","name":"Radio 1","languagecodes":null,
           "url_resolved":"","url":"https://other.example/live","codec":"AAC","bitrate":0,"hls":1},
          {"stationuuid":"z","name":"No audio","url":"http://notsecure.example"},
          {"stationuuid":"w","name":"Broken","url":"https://"},
          {"stationuuid":"f","name":"","url":"https://example.org"},
          {"stationuuid":"x","name":"Duplicate","url":"https://radio.example/hq"}
        ]
    """.trimIndent()

    @Test fun resolvesHttpsStreamsAndPreservesRegionalStationsWithoutDuplicateIds() {
        val result = RadioBrowser { sample }.search("Radio")
        assertEquals(listOf("x", "y"), result.map { it.id })
        assertEquals("Radio 1", result.first().name)
        assertEquals("DE", result.first().country)
        assertEquals(Stream("https://radio.example/hq", "MP3", 192), result.first().streams.single())
        assertEquals(Stream("https://other.example/live", "AAC", null, hls = true), result.last().streams.single())
        assertEquals(listOf("x"), selectStations(result, Filters(language = "en")).map { it.id })
    }

    @Test fun queryIsEncodedAsOneParameterAndFailedMirrorIsReplaced() {
        val requests = mutableListOf<String>()
        val result = RadioBrowser { url ->
            requests += url
            if (requests.size == 1) throw IOException("offline")
            sample
        }.search("Rock & Jazz")
        assertEquals(2, result.size)
        assertEquals(2, requests.size)
        assertNotEquals(java.net.URI(requests.first()).host, java.net.URI(requests.last()).host)
        assertTrue(requests.last().contains("name=Rock+%26+Jazz"))
    }

    @Test fun outageIsDifferentFromEmptySearch() {
        assertTrue(RadioBrowser { "[]" }.search("unknown").isEmpty())
        assertThrows(IOException::class.java) { RadioBrowser { "<html>" }.search("radio") }
    }

    @Test fun savedStationsKeepAllVariantsAfterRestartAndCorruptStorageIsRecoverable() {
        val station = Station("1", "Москва", "RU", "ru", listOf(
            Stream("https://example.org/a", "AAC", 96),
            Stream("https://example.org/b", "MP3", 256),
        ))
        assertEquals(listOf(station), StationStorage.decode(StationStorage.encode(listOf(station))))
        assertTrue(StationStorage.decode("invalid").isEmpty())
    }
}
