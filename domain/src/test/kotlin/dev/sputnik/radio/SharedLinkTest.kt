package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedLinkTest {
    private val id = "9617a958-0601-11e8-ae97-52543be04c81"
    private val station = Station(id, "Jazz One", "DE", "de", listOf(Stream("https://a.example/live", "MP3", 128)))

    @Test fun whatTheAppSharesCanBeOpenedAgain() {
        assertEquals(id, sharedStationId(shareText(station)!!))
    }

    @Test fun theLinkIsFoundInsideAMessageAndInAnyLetterCase() {
        assertEquals(id, sharedStationId("Listen: HTTPS://www.Radio-Browser.info/history/${id.uppercase()} – great"))
    }

    @Test fun otherLinksAndBrokenIdsAreNotStations() {
        assertNull(sharedStationId("https://example.org/history/$id"))
        assertNull(sharedStationId("https://www.radio-browser.info/history/not-an-id"))
        assertNull(sharedStationId(""))
    }
}
