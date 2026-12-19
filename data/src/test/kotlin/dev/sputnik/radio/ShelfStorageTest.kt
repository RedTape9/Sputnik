package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfStorageTest {
    @Test fun collectionsAndPinsSurviveSaving() {
        val shelves = Shelves().create("Morning").create("Jazz").toggle(2, "a").toggle(2, "b").pin("b")
        assertEquals(shelves, ShelfStorage.decode(ShelfStorage.encode(shelves)))
    }

    @Test fun damagedEntriesAreDroppedAndAnUnreadableFileIsEmpty() {
        val text = """{"folders":[{"id":1,"name":" A ","stations":["x",null,"x"]},{"id":0,"name":"B"},{"id":2,"name":" "},null],"pinned":["p",null,"p"]}"""
        assertEquals(Shelves(listOf(Folder(1, "A", listOf("x"))), listOf("p")), ShelfStorage.decode(text))
        assertEquals(Shelves(), ShelfStorage.decode("nonsense"))
        assertEquals(Shelves(), ShelfStorage.decode("null"))
    }
}
