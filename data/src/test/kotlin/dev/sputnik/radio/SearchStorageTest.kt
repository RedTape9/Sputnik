package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchStorageTest {
    @Test fun everyConditionSurvivesSaving() {
        val full = Filters("jazz", setOf("DE"), setOf("de"), setOf("jazz", "live"), setOf("MP3"), 96, 320, true, false, true)
        val searches = SavedSearches().save("Everything", full).save("News", Filters(tags = setOf("news")))
        assertEquals(searches, SearchStorage.decode(SearchStorage.encode(searches)))
    }

    @Test fun damagedEntriesAreDroppedAndAnUnreadableFileIsEmpty() {
        val text = """[{"name":"Ok","query":"a"},{"query":"nameless"},{"name":"Empty"},null,{"name":"Bad","minimum":-5,"tags":[null,"x"]}]"""
        assertEquals(
            SavedSearches(listOf(SavedSearch("Ok", Filters(query = "a")), SavedSearch("Bad", Filters(tags = setOf("x"))))),
            SearchStorage.decode(text),
        )
        assertEquals(SavedSearches(), SearchStorage.decode("nonsense"))
        assertEquals(SavedSearches(), SearchStorage.decode("null"))
    }
}
