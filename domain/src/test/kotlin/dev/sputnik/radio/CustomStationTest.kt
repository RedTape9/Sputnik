package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class CustomStationTest {
    private val stream = Stream("https://radio.example/live/stream.mp3?x=1", "MP3", 128)

    @Test fun broadcasterNameIsUsedAndTheAddressIdentifiesTheStation() {
        val station = customStation(Resolution.Audio(stream, "  Radio Example  "))
        assertEquals(Station("custom:${stream.url}", "Radio Example", "", "", listOf(stream)), station)
        assertTrue(station.isCustom)
        assertFalse(Station("x", "Catalog", "", "", listOf(stream)).isCustom)
    }

    @Test fun unnamedStreamIsCalledByItsHost() {
        assertEquals("radio.example", customStation(Resolution.Audio(stream, null)).name)
        assertEquals("radio.example", customStation(Resolution.Audio(stream, " ")).name)
    }
}
