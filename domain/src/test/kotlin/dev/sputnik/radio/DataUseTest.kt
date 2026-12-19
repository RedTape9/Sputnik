package dev.sputnik.radio

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataUseTest {
    private fun day(text: String) = LocalDate.parse(text).toEpochDay()
    private val mb = 1024L * 1024L
    private val mobile = Connection(wifi = false)
    private val wifi = Connection(wifi = true)

    @Test fun wifiAndMobileAreCountedApartPerDay() {
        val use = DataUse().add(day("2026-12-19"), 5 * mb, mobile = true).add(day("2026-12-19"), 7 * mb, mobile = false)
            .add(day("2026-12-19"), mb, mobile = true).add(day("2026-12-18"), 100 * mb, mobile = true)
        assertEquals(Traffic(7 * mb, 6 * mb), use.today(day("2026-12-19")))
        assertEquals(Traffic(), use.today(day("2026-12-20")))
    }

    @Test fun theMonthSumStartsAnewOnTheFirst() {
        val use = DataUse().add(day("2026-11-30"), 50 * mb, true).add(day("2026-12-01"), 10 * mb, true).add(day("2026-12-19"), 5 * mb, true)
        assertEquals(Traffic(mobile = 15 * mb), use.month(day("2026-12-19")))
        assertEquals(Traffic(mobile = 50 * mb), use.month(day("2026-11-30")))
        assertEquals(Traffic(), use.month(day("2027-01-01")))
    }

    @Test fun oldDaysAreDroppedAndResetKeepsTheLimit() {
        val use = DataUse(limitMb = 500, atLimit = AtLimit.Stop).add(day("2026-09-01"), mb, true).add(day("2026-12-19"), mb, true)
        assertEquals(listOf(day("2026-12-19")), use.days.map { it.day })
        assertEquals(DataUse(limitMb = 500, atLimit = AtLimit.Stop), use.reset())
    }

    @Test fun theLimitCountsMobileDataOfTheMonthOnly() {
        val today = day("2026-12-19")
        val use = DataUse(limitMb = 10).add(today, 500 * mb, mobile = false).add(today, 9 * mb, mobile = true)
        assertFalse(use.exceeded(today))
        assertTrue(use.add(today, mb, mobile = true).exceeded(today))
        assertFalse(DataUse().add(today, 9_000 * mb, true).exceeded(today))
    }

    @Test fun atTheLimitTheAppWarnsOrStopsAsChosenAndNeverOnPlainWifi() {
        val today = day("2026-12-19")
        val over = DataUse(limitMb = 1).add(today, 2 * mb, true)
        assertTrue(over.warns(today, mobile))
        assertFalse(over.blocks(today, mobile))
        val stopping = over.copy(atLimit = AtLimit.Stop)
        assertTrue(stopping.blocks(today, mobile))
        assertFalse(stopping.warns(today, mobile))
        assertFalse(stopping.blocks(today, wifi))
        assertTrue(stopping.blocks(today, Connection(wifi = true, metered = true)))
        assertFalse(stopping.blocks(today, null))
    }
}
