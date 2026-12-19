package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DiscoverTest {
    private fun station(id: String, changed: Long? = null) =
        Station(id, "Radio $id", "DE", "de", listOf(Stream("https://$id.example/live", "MP3", 128)), changedAt = changed)
    private val many = (1..40).map { station("s$it") }

    @Test fun newestComeFirstAndStationsWithoutADateAreLeftOut() {
        val stations = listOf(station("old", 10), station("undated"), station("new", 30), station("mid", 20))
        assertEquals(listOf("new", "mid"), newest(stations, 2).map { it.id })
    }

    @Test fun randomPicksAreStableForOneSeedAndChangeWithTheNext() {
        assertEquals(randomPicks(many, 1, 8), randomPicks(many, 1, 8))
        assertNotEquals(randomPicks(many, 1, 8), randomPicks(many, 2, 8))
        assertEquals(8, randomPicks(many, 1, 8).distinct().size)
        assertEquals(many.toSet(), randomPicks(many, 5, 100).toSet())
    }

    @Test fun hiddenStationsLeaveEveryList() {
        assertEquals(listOf("s2"), withoutHidden(many.take(3), listOf(many[0], many[2])).map { it.id })
        assertEquals(many, withoutHidden(many, emptyList()))
    }
}
