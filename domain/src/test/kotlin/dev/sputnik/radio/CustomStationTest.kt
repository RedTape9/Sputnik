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

    @Test fun ownStationsCanBeRenamedButDirectoryStationsKeepTheirNames() {
        val mine = customStation(Resolution.Audio(stream, "Old"))
        val listed = Station("7", "Listed", "DE", "de", listOf(stream))
        val renamed = renameStation(listOf(mine, listed), mine.id, "  Küchenradio  ")
        assertEquals(listOf("Küchenradio", "Listed"), renamed.map { it.name })
        assertEquals(mine.id, renamed.first().id)
        assertEquals(listOf(mine, listed), renameStation(listOf(mine, listed), mine.id, "   "))
        assertEquals(listOf(mine, listed), renameStation(listOf(mine, listed), "7", "Other"))
    }
}
