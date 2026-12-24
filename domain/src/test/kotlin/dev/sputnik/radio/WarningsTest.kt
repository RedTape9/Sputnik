package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class WarningsTest {
    private fun warning(id: String, severity: Severity, provider: String = "DWD", clear: Boolean = false, expires: Long? = null) =
        OfficialWarning(id, mapOf("de" to "Sturm", "ru" to "Буря"), severity, provider, clear, expiresAt = expires)

    @Test fun districtsAreReadAndFoundByPartsOfTheirName() {
        val all = parseDistricts("02000;Hamburg\nrubbish\n09;Too short\n09162;München (Stadt)\n10044;Saarlouis\n01004;Neumünster\n")
        assertEquals(listOf("Hamburg", "München (Stadt)", "Saarlouis", "Neumünster"), all.map { it.name })
        assertEquals(listOf("München (Stadt)", "Neumünster"), all.named(" mün ").map { it.name })
        assertEquals(4, all.named("").size)
    }

    @Test fun mildWeatherDoesNotInterruptButCivilProtectionAlwaysDoes() {
        assertFalse(warning("a", Severity.MODERATE).pressing)
        assertTrue(warning("b", Severity.SEVERE).pressing)
        assertFalse(warning("c", Severity.UNKNOWN, "LHP").pressing)
        assertTrue(warning("d", Severity.MINOR, "MOWAS").pressing)
        assertFalse("an all-clear is good news", warning("e", Severity.MINOR, "MOWAS", clear = true).pressing)
    }

    @Test fun theGravestStandsFirstAndWhatIsOverIsGone() {
        val list = listOf(
            warning("clear", Severity.EXTREME, clear = true), warning("mild", Severity.MINOR), warning("over", Severity.EXTREME, expires = 99),
            warning("grave", Severity.EXTREME, expires = 101),
        )
        assertEquals(listOf("grave", "mild", "clear"), list.inForce(100).map { it.id })
    }

    @Test fun theHeadlineComesInTheListenersLanguageWhenThereIsOne() {
        assertEquals("Буря", warning("a", Severity.MINOR).headline("ru"))
        assertEquals("Sturm", warning("a", Severity.MINOR).headline("en"))
    }
}
