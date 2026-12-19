package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ListeningStatsTest {
    private val stream = Stream("https://a.example/live", "MP3", 128)
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(stream))
    private val rock = Station("b", "Rock Two", "DE", "de", listOf(stream))
    private val minute = 60_000L

    @Test fun timeIsSummedPerStationAndOrderedByTheMostHeard() {
        val stats = ListeningStats().add(jazz, 100, 10 * minute).add(rock, 100, 30 * minute).add(jazz, 99, 5 * minute)
        val week = stats.summary(Period.Week, today = 100)
        assertEquals(45 * minute, week.total)
        assertEquals(listOf(StationTime("Rock Two", 30 * minute), StationTime("Jazz One", 15 * minute)), week.stations)
    }

    @Test fun favouriteGenresComeFromTheFirstTagsOfTheStationsHeard() {
        val bebop = jazz.copy(id = "c", name = "Bebop", tags = listOf("jazz", "bebop", "live", "ignored"))
        val stats = ListeningStats()
            .add(jazz.copy(tags = listOf("jazz")), 100, 10 * minute).add(bebop, 100, 5 * minute)
            .add(rock.copy(tags = listOf("rock")), 100, 12 * minute)
        val genres = stats.summary(Period.Week, 100).genres
        assertEquals(listOf(StationTime("jazz", 15 * minute), StationTime("rock", 12 * minute), StationTime("bebop", 5 * minute), StationTime("live", 5 * minute)), genres)
    }

    @Test fun weekCoversSevenDaysAndMonthThirty() {
        val stats = ListeningStats().add(jazz, 100, minute).add(jazz, 94, minute).add(jazz, 93, minute).add(jazz, 71, minute)
        assertEquals(2 * minute, stats.summary(Period.Week, 100).total)
        assertEquals(4 * minute, stats.summary(Period.Month, 100).total)
        assertEquals(3 * minute, stats.summary(Period.Month, 101).total)
    }

    @Test fun daysOlderThanAMonthAreDroppedWhenNewTimeArrives() {
        val stats = ListeningStats().add(jazz, 10, minute).add(jazz, 100, minute)
        assertEquals(listOf(100L), stats.heard.map { it.day })
    }

    @Test fun aRenamedStationShowsItsNewestName() {
        val stats = ListeningStats().add(jazz, 99, minute).add(jazz.copy(name = "Jazz 1"), 100, minute)
        assertEquals(listOf(StationTime("Jazz 1", 2 * minute)), stats.summary(Period.Week, 100).stations)
    }

    @Test fun nothingIsCountedWhileRecordingIsOffAndForgettingAStationRemovesItsTime() {
        val off = ListeningHistory(enabled = false)
        assertSame(off, off.heard(jazz, 100, minute))
        val history = ListeningHistory().record(jazz, 1).heard(jazz, 100, minute).heard(rock, 100, minute)
        assertEquals(listOf("Rock Two"), history.forget("a").stats.summary(Period.Week, 100).stations.map { it.name })
        assertEquals(ListeningStats(), history.clear().stats)
        assertEquals(listOf(jazz), history.clearStats().stations)
        assertEquals(ListeningStats(), history.clearStats().stats)
    }
}
