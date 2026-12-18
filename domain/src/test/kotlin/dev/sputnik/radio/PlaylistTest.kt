package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class PlaylistTest {
    @Test fun extendedM3uYieldsEntriesWithTitlesDespiteBomCrlfCommentsAndBlankLines() {
        val text = "\uFEFF#EXTM3U\r\n\r\n#EXTINF:-1,Radio Köln, live\r\nhttps://example.org/a.mp3\r\n# note\r\n  https://example.org/b  \r\n"
        val expected = listOf(Entry("https://example.org/a.mp3", "Radio Köln, live"), Entry("https://example.org/b"))
        assertEquals(Playlist.Entries(expected), parsePlaylist(text))
    }

    @Test fun plainUrlListIsAnM3uWithoutHeader() {
        val text = "https://example.org/a\nhttp://example.org/b\n"
        assertEquals(listOf("https://example.org/a", "http://example.org/b"), entries(text).map { it.url })
    }

    @Test fun m3uKeepsRelativeAndLocalReferencesForTheResolverToJudge() {
        val text = "#EXTM3U\nlive/stream.aac\nfile:///sdcard/a.mp3\n"
        assertEquals(listOf("live/stream.aac", "file:///sdcard/a.mp3"), entries(text).map { it.url })
    }

    @Test fun headerOnlyM3uIsAnEmptyStationList() {
        assertEquals(Playlist.Entries(emptyList()), parsePlaylist("#EXTM3U\n"))
    }

    @Test fun plsEntriesAreOrderedByNumberWithCaseInsensitiveKeys() {
        val text = "[Playlist]\r\nNumberOfEntries=2\r\nfile2=https://example.org/two\r\nTITLE1 = One\r\nFile1=https://example.org/one\r\nLength1=-1\r\nVersion=2\r\n"
        val expected = listOf(Entry("https://example.org/one", "One"), Entry("https://example.org/two"))
        assertEquals(Playlist.Entries(expected), parsePlaylist(text))
    }

    @Test fun hlsMasterPlaylistIsNotAStationList() {
        val text = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS=\"mp4a.40.2\"\nchunklist.m3u8\n"
        assertEquals(Playlist.Hls, parsePlaylist(text))
    }

    @Test fun hlsMediaPlaylistWithSegmentsIsNotAStationList() {
        val text = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXTINF:9.9,\nseg1.aac\n#EXTINF:9.9,\nseg2.aac\n"
        assertEquals(Playlist.Hls, parsePlaylist(text))
    }

    @Test fun webPagesProseAndEmptyTextAreNotPlaylists() {
        assertNull(parsePlaylist("<!DOCTYPE html><html><body>https://example.org/a</body></html>"))
        assertNull(parsePlaylist("Listen at\nhttps://example.org/a\n"))
        assertNull(parsePlaylist(" \n"))
        assertNull(parsePlaylist("[general]\nFile1=https://example.org/a\n"))
    }

    private fun entries(text: String) = (parsePlaylist(text) as Playlist.Entries).items
}
