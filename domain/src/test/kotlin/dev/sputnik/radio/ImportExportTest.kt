package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class ImportExportTest {
    private fun station(id: String, name: String, url: String) = Station(id, name, "DE", "de", listOf(Stream(url, "MP3", 128)))
    private val saved = station("1", "Radio Eins", "https://eins.example/live")

    private val list = """
        #EXTM3U
        #EXTINF:-1,Jazz Lounge
        https://jazz.example/live
        #EXTINF:-1,Radio Eins again
        https://eins.example/live
        #EXTINF:-1,Plain
        http://plain.example/live
        #EXTINF:-1,Local
        file:///sdcard/music.mp3
        https://jazz.example/live
        https://untitled.example/stream.mp3
    """.trimIndent()

    @Test fun playlistPreviewShowsNewStationsAndCountsDuplicatesAndUnusableEntries() {
        val preview = previewImport(list, existing = listOf(saved))!!
        assertEquals(listOf("Jazz Lounge", "untitled.example"), preview.stations.map { it.name })
        assertEquals(listOf("https://jazz.example/live", "https://untitled.example/stream.mp3"), preview.stations.map { it.streams.single().url })
        assertTrue(preview.stations.all { it.isCustom })
        assertEquals(2, preview.duplicates)
        assertEquals(2, preview.rejected)
    }

    @Test fun plsListsAreImportedToo() {
        val pls = "[playlist]\nFile1=https://a.example/live\nTitle1=Alpha\nNumberOfEntries=1"
        assertEquals(listOf("Alpha"), previewImport(pls, emptyList())!!.stations.map { it.name })
    }

    @Test fun somethingThatIsNoStationListIsRefused() {
        assertNull(previewImport("<html>hello</html>", emptyList()))
        assertNull(previewImport("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nsegment1.ts", emptyList()))
    }

    @Test fun importingTheSameListAgainAddsNothing() {
        val first = previewImport(list, listOf(saved))!!
        val again = previewImport(list, listOf(saved) + first.stations)!!
        assertTrue(again.stations.isEmpty())
        assertEquals(4, again.duplicates)
    }

    @Test fun exportWritesNamesAndAddressesAndLeavesPrivateOnesOut() {
        val keyed = station("2", "Keyed", "https://k.example/live?token=abc")
        val custom = customStation(Resolution.Audio(Stream("https://my.example/live", "MP3", 128), "Mine"))
        val export = exportM3u(listOf(saved, keyed, custom))
        assertEquals("#EXTM3U\n#EXTINF:-1,Radio Eins\nhttps://eins.example/live\n", export.text)
        assertEquals(2, export.withheld)
        assertEquals(listOf("Radio Eins"), previewImport(export.text, emptyList())!!.stations.map { it.name })
    }

    @Test fun restoringABackupCanAddToOrReplaceWhatIsThere() {
        val other = station("9", "Other", "https://other.example/live")
        val newer = saved.copy(name = "Radio Eins neu")
        val backup = Backup(favorites = listOf(newer, other), history = ListeningHistory().record(other, 5))
        val current = Backup(favorites = listOf(saved, station("3", "Third", "https://third.example/live")), history = ListeningHistory().record(saved, 9))
        val merged = current.restore(backup, replace = false)
        assertEquals(listOf("Radio Eins", "Third", "Other"), merged.favorites.map { it.name })
        assertEquals(listOf("1", "9"), merged.history!!.stations.map { it.id })
        val replaced = current.restore(backup, replace = true)
        assertEquals(backup.favorites, replaced.favorites)
        assertEquals(backup.history, replaced.history)
        assertEquals(current.history, current.restore(backup.copy(history = null), replace = true).history)
    }

    @Test fun aListWithPlainAddressesIsTakenInFullWhenPlainStreamsAreAllowed() {
        val preview = previewImport(list, existing = listOf(saved), plain = true)!!
        assertEquals(listOf("Jazz Lounge", "Plain", "untitled.example"), preview.stations.map { it.name })
        assertEquals(1, preview.rejected)
    }
}
