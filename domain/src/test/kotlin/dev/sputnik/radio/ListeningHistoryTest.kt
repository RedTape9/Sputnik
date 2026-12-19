package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class ListeningHistoryTest {
    private fun station(id: String, name: String = "Radio $id") =
        Station(id, name, "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)))
    private val a = station("a", "Alpha Jazz")
    private val b = station("b", "Beta Rock")
    private val c = station("c")

    @Test fun newestStationLeadsAndEachStationAppearsOnce() {
        val history = ListeningHistory().record(a, 10).record(b, 20).record(a, 30)
        assertEquals(listOf(Listened(a, 30), Listened(b, 20)), history.entries)
        assertEquals(a, history.last)
        assertEquals(listOf(a, b), history.stations)
        assertNull(ListeningHistory().last)
    }

    @Test fun aStationHeardAgainBringsItsCurrentDetails() {
        val renamed = a.copy(name = "Alpha Jazz HD", logo = "https://a.example/logo.png")
        assertEquals(listOf(Listened(renamed, 20)), ListeningHistory().record(a, 10).record(renamed, 20).entries)
    }

    @Test fun onlyTheMostRecentStationsAreKept() {
        val history = ListeningHistory(limit = 2).record(a, 1).record(b, 2).record(c, 3)
        assertEquals(listOf("c", "b"), history.stations.map { it.id })
    }

    @Test fun singleEntriesOrEverythingCanBeForgotten() {
        val history = ListeningHistory().record(a, 1).record(b, 2)
        assertEquals(listOf(b), history.forget("a").stations)
        assertEquals(history, history.forget("unknown"))
        assertTrue(history.clear().entries.isEmpty())
    }

    @Test fun recordingCanBeSwitchedOffWithoutLosingWhatIsThere() {
        val paused = ListeningHistory().record(a, 1).recording(false)
        assertEquals(listOf(a), paused.record(b, 2).stations)
        assertEquals(listOf(b, a), paused.recording(true).record(b, 3).stations)
    }

    @Test fun historyIsSearchableInBothAlphabets() {
        val history = ListeningHistory().record(a, 1).record(b, 2).record(station("m", "Маяк"), 3)
        assertEquals(listOf("b"), history.search("rock").map { it.station.id })
        assertEquals(listOf("m"), history.search("mayak").map { it.station.id })
        assertEquals(3, history.search(" ").size)
    }

    @Test fun widgetTapStartsTheChosenFavoriteWithTheFavoritesAsItsQueue() {
        val history = ListeningHistory().record(c, 1)
        assertEquals(Resume(b, listOf(a, b)), resume("b", favorites = listOf(a, b), history = history))
    }

    @Test fun withoutAChosenStationTheLastHeardOneContinues() {
        val history = ListeningHistory().record(a, 1).record(c, 2)
        assertEquals(Resume(c, listOf(c, a)), resume(null, favorites = listOf(b), history = history))
        assertEquals(Resume(b, listOf(b)), resume(null, favorites = listOf(b), history = ListeningHistory()))
    }

    @Test fun aStationThatIsNoLongerKnownStartsNothing() {
        assertNull(resume("gone", favorites = listOf(a), history = ListeningHistory().record(b, 1)))
        assertNull(resume(null, favorites = emptyList(), history = ListeningHistory()))
        assertEquals(Resume(b, listOf(b)), resume("b", favorites = emptyList(), history = ListeningHistory().record(b, 1)))
    }
}
