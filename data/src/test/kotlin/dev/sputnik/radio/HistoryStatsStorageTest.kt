package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryStatsStorageTest {
    private val jazz = Station("a", "Jazz One", "DE", "de", listOf(Stream("https://a.example/live", "MP3", 128)), tags = listOf("jazz"))

    @Test fun listeningTimeSurvivesSavingAndDamagedDaysAreDropped() {
        val history = ListeningHistory().record(jazz, 5).heard(jazz, 100, 60_000)
        assertEquals(history, HistoryStorage.decode(HistoryStorage.encode(history)))
        val damaged = """{"stations":"[]","heard":[{"id":"a","day":100,"millis":5},{"name":"x"},{"id":"b","day":1,"millis":-4}]}"""
        assertEquals(listOf(Heard("a", "", 100, 5)), HistoryStorage.decode(damaged).stats.heard)
    }

    @Test fun historySavedBeforeStatisticsExistedStillLoads() {
        assertEquals(ListeningStats(), HistoryStorage.decode("""{"stations":"[]","enabled":true}""").stats)
    }
}
