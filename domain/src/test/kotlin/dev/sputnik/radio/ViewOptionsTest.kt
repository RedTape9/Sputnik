package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewOptionsTest {
    @Test fun tilesFillRowsAndTheLastRowTakesTheRest() {
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5)), tileRows(listOf(1, 2, 3, 4, 5), 3))
        assertEquals(emptyList<List<Int>>(), tileRows(emptyList<Int>(), 2))
        assertEquals(listOf(listOf(1), listOf(2)), tileRows(listOf(1, 2), 0))
    }
}
