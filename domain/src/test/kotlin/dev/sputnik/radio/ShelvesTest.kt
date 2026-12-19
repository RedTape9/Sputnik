package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ShelvesTest {
    private fun station(id: String) = Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)))
    private val a = station("a")
    private val b = station("b")
    private val c = station("c")
    private val saved = listOf(a, b, c)

    @Test fun collectionsAreCreatedRenamedAndReordered() {
        val shelves = Shelves().create(" Morning ").create("Jazz").rename(1, "Wake up").moveFolder(2, -1)
        assertEquals(listOf(Folder(2, "Jazz"), Folder(1, "Wake up")), shelves.folders)
        assertSame(shelves, shelves.create("  "))
        assertEquals(shelves, shelves.rename(1, " "))
        assertEquals(shelves, shelves.moveFolder(2, -1))
    }

    @Test fun aStationMayLiveInSeveralCollectionsAndDeletingOneLeavesTheOthersAlone() {
        val shelves = Shelves().create("One").create("Two").toggle(1, "a").toggle(2, "a").toggle(2, "b")
        assertEquals(listOf(a), shelves.arrange(saved, 1))
        val after = shelves.delete(1)
        assertEquals(listOf(a, b), after.arrange(saved, 2))
        assertEquals(saved, after.arrange(saved))
        assertEquals(listOf(b), after.toggle(2, "a").arrange(saved, 2))
    }

    @Test fun pinnedStationsComeFirstInTheOrderTheyWerePinned() {
        val shelves = Shelves().pin("c").pin("b")
        assertEquals(listOf(c, b, a), shelves.arrange(saved))
        assertEquals(listOf(b, c, a), shelves.movePinned("b", -1).arrange(saved))
        assertEquals(listOf(c, a, b), shelves.pin("b").arrange(saved))
    }

    @Test fun aStationMovesAmongTheUnpinnedOnesAndStopsAtTheEnds() {
        assertEquals(listOf(b, a, c), moveStation(saved, emptyList(), "a", 1))
        assertEquals(saved, moveStation(saved, emptyList(), "a", -1))
        assertEquals(listOf(c, b, a), moveStation(saved, listOf("b"), "a", 1))
        assertEquals(saved, moveStation(saved, listOf("b"), "b", 1))
    }

    @Test fun whatIsNoLongerAFavoriteLeavesCollectionsAndPins() {
        val shelves = Shelves().create("One").toggle(1, "a").toggle(1, "b").pin("a").pin("c")
        val pruned = shelves.prune(listOf(b, c))
        assertEquals(Shelves(listOf(Folder(1, "One", listOf("b"))), listOf("c")), pruned)
    }

    @Test fun anUnknownCollectionShowsAllFavorites() {
        assertEquals(saved, Shelves().arrange(saved, 9))
    }
}
