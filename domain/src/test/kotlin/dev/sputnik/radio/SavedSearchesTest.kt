package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SavedSearchesTest {
    private val jazz = Filters(query = "jazz", minimum = 192, countries = setOf("DE"))

    @Test fun conditionsAreKeptUnderANameAndComeBackUnchanged() {
        val saved = SavedSearches().save(" Jazz from 192 ", jazz)
        assertEquals(listOf(SavedSearch("Jazz from 192", jazz)), saved.items)
    }

    @Test fun savingUnderTheSameNameReplacesAndRemovingForgets() {
        val saved = SavedSearches().save("Jazz", jazz).save("News", Filters(tags = setOf("news"))).save("jazz", Filters(query = "bebop"))
        assertEquals(listOf("News", "jazz"), saved.items.map { it.name })
        assertEquals(listOf("jazz"), saved.remove("News").items.map { it.name })
    }

    @Test fun anEmptySearchOrABlankNameIsNotSaved() {
        val none = SavedSearches()
        assertSame(none, none.save("Everything", Filters()))
        assertSame(none, none.save("  ", jazz))
    }

    @Test fun theSuggestedNameListsQueryAndConditions() {
        assertEquals("jazz · DE · ≥ 192", jazz.suggestedName())
        assertEquals("", Filters().suggestedName())
    }
}
