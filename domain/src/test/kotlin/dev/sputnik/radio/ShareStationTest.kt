package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class ShareStationTest {
    private fun station(id: String, url: String) = Station(id, "Radio Eins", "DE", "de", listOf(Stream(url, "MP3", 128)))

    @Test fun directoryStationIsSharedWithItsPublicDirectoryPage() {
        val shared = shareText(station("78012206-1aa1-11e9-a80b-52543be04c81", "https://live.example/eins?token=abc"))
        assertEquals("Radio Eins\nhttps://www.radio-browser.info/history/78012206-1aa1-11e9-a80b-52543be04c81", shared)
    }

    @Test fun broadcasterStationIsSharedWithItsPlainStreamAddress() {
        assertEquals("Radio Eins\nhttps://live.example/eins.mp3", shareText(station("official:eins.example/live", "https://live.example/eins.mp3")))
    }

    @Test fun addressesWithKeysOrQueriesAreNeverPassedOn() {
        assertEquals("Radio Eins", shareText(station("official:x/y", "https://live.example/eins.mp3?key=abc")))
        assertEquals("Radio Eins", shareText(station("official:x/y", "https://live.example/0123456789abcdef0123/eins.mp3")))
    }

    @Test fun stationsAddedByAddressArePrivateAndNotShared() {
        assertNull(shareText(station("custom:https://my.example/live", "https://my.example/live")))
    }
}
