package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class FederalWarningsTest {
    private val list = """[{"id":"mow.DE-1","payload":{"data":{"headline":"Trinkwasser...","provider":"MOWAS","severity":"Minor","msgType":"Update"}},
        "i18nTitle":{"de":"Trinkwasser verunreinigt","ru":"Загрязнение питьевой воды"},"sent":"2026-09-04T13:05:28+02:00"},
        {"id":"dwd.2","payload":{"data":{"headline":"Sturm","provider":"DWD","severity":"Severe","msgType":"Cancel"}},"i18nTitle":{},"expires":"2026-12-24T18:00:00+01:00"}]"""
    private val detail = """{"info":[{"language":"de-LS","headline":"Leicht"},
        {"language":"de-DE","headline":"Trinkwasser","description":"Zeile 1<br/>Zeile&nbsp;2 &amp; <b>mehr</b>","instruction":"Abkochen!","senderName":"Amt"},
        {"language":"ru","headline":"Вода","description":"Текст","parameter":[{"valueName":"sender_langname","value":"Ведомство"}]}]}"""
    private val here = District("10044", "Saarlouis")

    @Test fun theDistrictsWarningsAreRead() {
        val asked = mutableListOf<String>()
        val warnings = FederalWarnings { asked += it; list }.current(here)
        assertEquals(listOf("https://warnung.bund.de/api31/dashboard/100440000000.json"), asked)
        assertEquals(listOf(Severity.MINOR, Severity.SEVERE), warnings.map { it.severity })
        assertEquals("Загрязнение питьевой воды", warnings.first().headline("ru"))
        assertEquals("Sturm", warnings.last().headline("de"))
        assertTrue(warnings.last().allClear)
        assertEquals(1788519928000L, warnings.first().sentAt)
        assertNull(warnings.first().expiresAt)
        assertTrue(FederalWarnings { "[]" }.current(here).isEmpty())
    }

    @Test fun anAnswerThatIsNotUnderstoodIsNeverTakenForNoWarnings() {
        for (answer in listOf("", "<html>", "{}", "[1]", """[{"id":"x"}]""", """[{"payload":{"data":{"headline":"h"}}}]""")) {
            assertThrows(answer, IOException::class.java) { FederalWarnings { answer }.current(here) }
        }
    }

    @Test fun theFullTextComesInTheListenersLanguageOrInPlainGerman() {
        val source = FederalWarnings { detail }
        assertEquals(WarningText("Вода", "Текст", "", "Ведомство"), source.text("mow.DE-1", "ru"))
        assertEquals(WarningText("Trinkwasser", "Zeile 1\nZeile 2 & mehr", "Abkochen!", "Amt"), source.text("mow.DE-1", "de"))
        assertEquals("Trinkwasser", source.text("mow.DE-1", "en").headline)
        assertThrows(IOException::class.java) { source.text("../evil?x", "de") }
        assertThrows(IOException::class.java) { FederalWarnings { "{}" }.text("a", "de") }
    }
}
