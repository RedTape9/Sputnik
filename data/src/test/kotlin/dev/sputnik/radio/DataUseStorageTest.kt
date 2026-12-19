package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class DataUseStorageTest {
    @Test fun countersAndLimitSurviveSaving() {
        val use = DataUse(limitMb = 1000, atLimit = AtLimit.Stop).add(20_000, 5, true).add(20_001, 7, false)
        assertEquals(use, DataUseStorage.decode(DataUseStorage.encode(use)))
    }

    @Test fun damagedDaysAreDroppedAndAnUnreadableFileStartsFromZero() {
        val text = """{"days":[{"day":5,"wifi":-3,"mobile":9},{"wifi":1},null,{"day":5,"wifi":1}],"limitMb":0}"""
        assertEquals(DataUse(listOf(DayUse(5, 0, 9))), DataUseStorage.decode(text))
        assertEquals(DataUse(), DataUseStorage.decode("nonsense"))
        assertEquals(DataUse(), DataUseStorage.decode("null"))
    }
}
