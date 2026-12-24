package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class HourNewsTest {
    private val rock = Station("rock", "Rock", "", "", emptyList())
    private val dlf = Station("dlf", "News", "", "", emptyList())
    private val wish = NewsWish(true, dlf, 5)
    private val ten = 10 * 3_600_000L

    @Test fun onTheHourItGoesToTheNewsAndComesBack() {
        val news = HourNews()
        assertNull(news.due(ten - 1, wish, rock))
        assertEquals(dlf, news.due(ten + 500, wish, rock))
        assertNull("only once", news.due(ten + 900, wish, dlf))
        assertNull(news.over(ten + 4 * 60_000, failed = false))
        assertEquals(rock, news.over(ten + 5 * 60_000, failed = false))
        assertNull(news.home)
        assertNull("not again in the same hour", news.due(ten + 1_000, wish, rock))
        assertEquals(dlf, news.due(ten + 3_600_000, wish, rock))
    }

    @Test fun nobodyIsInterruptedWithoutAskingOrInTheMiddle() {
        assertNull(HourNews().due(ten, wish.copy(on = false), rock))
        assertNull(HourNews().due(ten, wish.copy(station = null), rock))
        assertNull(HourNews().due(ten, wish, null))
        assertNull(HourNews().due(ten, wish, dlf))
        assertNull(HourNews().due(ten + 31_000, wish, rock))
    }

    @Test fun itCanLastLongerComeBackEarlyOrStayAway() {
        val news = HourNews().also { it.due(ten, wish, rock) }
        news.longer(5)
        assertNull(news.over(ten + 9 * 60_000, failed = false))
        assertEquals("a news station that does not play is left at once", rock, news.over(ten + 9 * 60_000, failed = true))
        news.due(ten + 3_600_000, wish, rock)
        news.end()
        assertNull(news.over(ten + 3_600_000 * 2, failed = false))
    }
}
