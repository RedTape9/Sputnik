package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class PodcastGenresTest {
    private fun show(title: String, about: String = "", vararg genres: Int) = Podcast(title, title, feed = "https://f.example/$title", about = about, genres = genres.toSet())

    @Test fun theWordsOfAShowTellItsLanguage() {
        assertEquals(Written.In(ShowLanguage.RU), writtenIn("Голый землекоп. Биолог рассказывает о науке"))
        assertEquals(Written.In(ShowLanguage.UK), writtenIn("Історія України без міфів"))
        assertEquals(Written.In(ShowLanguage.DE), writtenIn("Sternengeschichten: Das Universum ist voll mit Sternen und Planeten"))
        assertEquals(Written.In(ShowLanguage.EN), writtenIn("Up First: the news you need to start your day"))
        assertEquals(Written.Foreign, writtenIn("新にほんご敬語トレーニング Learn the language of the office"))
        assertEquals(Written.Unclear, writtenIn("Freak Show"))
        assertEquals(Written.Unclear, writtenIn(""))
    }

    @Test fun aLanguageHidesWhatIsClearlyInAnotherAndKeepsWhatCannotBeTold() {
        val shows = listOf(show("Радио-Т", "Разговоры о технологиях"), show("Accidental", "The show for you and the people of tech"), show("linkmeup"))
        assertEquals(listOf("Радио-Т", "linkmeup"), shows.spokenIn(ShowLanguage.RU).map { it.title })
        assertEquals(shows, shows.spokenIn(null))
    }

    @Test fun aLanguageAsksItsOwnCountryUnlessTheListenerLivesInAnotherOfThem() {
        assertEquals("RU", ShowLanguage.RU.country("DE"))
        assertEquals("AT", ShowLanguage.DE.country("AT"))
        assertEquals("US", ShowLanguage.EN.country(""))
    }

    @Test fun resultsAreCountedByBroadGenreAndBranchesCountForTheirGenre() {
        val shows = listOf(show("a", "", 1487, 26), show("b", "", 1487), show("c", "", 1538))
        assertEquals(listOf(Genre.HISTORY to 2, Genre.SCIENCE to 1), genresOf(shows))
        assertTrue(shows[2].isAbout(Genre.ASTRONOMY))
        assertFalse(shows[0].isAbout(Genre.SCIENCE))
    }

    @Test fun genresFormTwoLevelsAndEachNumberIsUsedOnce() {
        assertEquals(19, Genre.broad.size)
        assertEquals(Genre.entries.size, Genre.entries.map { it.id }.toSet().size)
        assertTrue(Genre.entries.mapNotNull { it.parent }.all { it.parent == null })
    }
}
