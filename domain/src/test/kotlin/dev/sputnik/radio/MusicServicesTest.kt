package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicServicesTest {
    private val song = Track("AC/DC", "Back in Black & more?")

    @Test fun everyServiceGetsItsOwnSearchAddressForArtistAndTitle() {
        assertEquals("https://open.spotify.com/search/AC%2FDC%20Back%20in%20Black%20%26%20more%3F", MusicService.Spotify.searchLink(song))
        assertEquals("https://www.deezer.com/search/AC%2FDC%20Back%20in%20Black%20%26%20more%3F", MusicService.Deezer.searchLink(song))
        assertEquals("https://music.youtube.com/search?q=AC%2FDC+Back+in+Black+%26+more%3F", MusicService.YouTubeMusic.searchLink(song))
        assertEquals("https://www.youtube.com/results?search_query=AC%2FDC+Back+in+Black+%26+more%3F", MusicService.YouTube.searchLink(song))
        assertEquals("https://music.apple.com/search?term=AC%2FDC+Back+in+Black+%26+more%3F", MusicService.AppleMusic.searchLink(song))
    }

    @Test fun cyrillicAndASongWithoutArtistAreEncodedToo() {
        val link = MusicService.Spotify.searchLink(Track(null, "Лету"))
        assertEquals("https://open.spotify.com/search/%D0%9B%D0%B5%D1%82%D1%83", link)
        assertTrue(MusicService.entries.all { it.searchLink(Track("Полева", "Лету")).startsWith("https://") })
    }
}
