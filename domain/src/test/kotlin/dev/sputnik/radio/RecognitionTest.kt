package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionTest {
    @Test fun aMatchNotificationNamesSongAndArtist() {
        assertEquals(Track("Полева", "Лету"), recognizedTrack(" Лету ", "Полева"))
    }

    @Test fun theAppsOwnStatusLinesAreNotSongs() {
        assertNull(recognizedTrack("Tap to Shazam", "Identify music in other apps"))
        assertNull(recognizedTrack("Auto Shazam is on", "Listening for music"))
        assertNull(recognizedTrack("Listening…", "Hold on"))
        assertNull(recognizedTrack("Song", null))
        assertNull(recognizedTrack("", "Artist"))
    }

    @Test fun aSongSharedAsTextIsUnderstoodInSeveralLanguages() {
        assertEquals(Track("Miles Davis", "So What"), sharedTrack("I used Shazam to discover So What by Miles Davis. https://www.shazam.com/track/1"))
        assertEquals(Track("Miles Davis", "So What"), sharedTrack("Ich habe Shazam benutzt, um So What von Miles Davis zu entdecken. https://www.shazam.com/track/1"))
    }

    @Test fun anUnknownWordingKeepsTheSentenceAndForeignTextIsIgnored() {
        assertEquals(Track(null, "So What – Miles Davis"), sharedTrack("So What – Miles Davis https://www.shazam.com/track/1"))
        assertNull(sharedTrack("https://example.org/track/1 So What"))
        assertNull(sharedTrack("https://www.shazam.com/track/1"))
    }

    @Test fun aRecognizedSongIsShownForAFewMinutesOnly() {
        assertFalse(recognitionExpired(1_000, 1_000 + 3 * 60_000L))
        assertTrue(recognitionExpired(1_000, 1_000 + 4 * 60_000L))
    }
}
