package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkHealthTest {
    private fun station(id: String, checked: Long?) =
        Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)), checkedAt = checked)
    private val fresh = station("a", 1_000)
    private val unchecked = station("b", null)
    private val failing = station("c", 2_000)
    private val all = listOf(fresh, unchecked, failing)

    @Test fun onlyStationsThatPassedTheirLastCheckRemainWhenAsked() {
        assertEquals(listOf(fresh, failing), selectStations(all, Filters(checkedOnly = true)))
        assertEquals(all, selectStations(all, Filters()))
    }

    @Test fun aFailureOnThisDeviceHidesAStationOnlyUnderThatFilterAndNeverRemovesIt() {
        assertEquals(listOf(fresh), selectStations(all, Filters(checkedOnly = true), troubled = setOf("c")))
        assertEquals(all, selectStations(all, Filters(), troubled = setOf("c")))
    }

    @Test fun theConditionCanBeTakenBackLikeAnyOther() {
        val filters = Filters(query = "x", checkedOnly = true)
        assertEquals(listOf(Condition(CHECKED, Filters(query = "x"))), filters.conditions())
        assertEquals(Filters(query = "x"), filters.cleared())
    }

    @Test fun backupsCarryCollectionsAndMergingJoinsThemByName() {
        val mine = Shelves().create("Morning").toggle(1, "a").pin("a")
        val theirs = Shelves().create("Jazz").create("morning").toggle(1, "c").toggle(2, "b").pin("b")
        val merged = Backup(shelves = mine).restore(Backup(shelves = theirs), replace = false).shelves
        assertEquals(Shelves(listOf(Folder(1, "Morning", listOf("a", "b")), Folder(2, "Jazz", listOf("c"))), listOf("a", "b")), merged)
        assertEquals(theirs, Backup(shelves = mine).restore(Backup(shelves = theirs), replace = true).shelves)
        assertEquals(mine, Backup(shelves = mine).restore(Backup(), replace = true).shelves)
    }
}
