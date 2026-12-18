package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class RecommendTest {
    private fun station(id: String, tags: String = "", clicks: Int? = null, language: String = "de", country: String = "DE") =
        Station(id, "Radio $id", country, language, listOf(Stream("https://$id.example/live", "MP3", 128)),
            tags = tags.split(',').filter(String::isNotBlank), popularity = clicks)

    private val jazzA = station("jazz-a", "jazz,smooth", 5)
    private val jazzB = station("jazz-b", "Jazz", 90)
    private val jazzRock = station("fusion", "jazz,rock", 1)
    private val rock = station("rock", "rock", 500)
    private val news = station("news", "news", 900, language = "en", country = "GB")
    private val untagged = station("plain", "", 700)
    private val all = listOf(jazzA, jazzB, jazzRock, rock, news, untagged)

    @Test fun othersLikeListsTheMostListenedStationsWithKnownAudience() {
        val unknown = station("quiet")
        assertEquals(listOf("news", "plain", "rock"), mostListened(all + unknown, 3).map { it.id })
        assertTrue(mostListened(listOf(unknown), 3).isEmpty())
    }

    @Test fun suggestionsShareGenresWithFavoritesAndLeaveOutWhatIsAlreadySaved() {
        val picks = recommend(all, liked = listOf(jazzA), limit = 5).map { it.id }
        assertEquals(listOf("jazz-b", "fusion"), picks.take(2))
        assertFalse("jazz-a" in picks)
    }

    @Test fun genresLikedMoreOftenWeighMoreAndPopularityBreaksTies() {
        val liked = listOf(jazzA, jazzB, station("liked-rock", "rock"))
        assertEquals(listOf("fusion", "rock"), recommend(all, liked, 2).map { it.id })
        assertEquals(listOf("jazz-b", "jazz-a"), recommend(listOf(jazzA, jazzB), listOf(jazzRock), 2).map { it.id })
    }

    @Test fun withoutSharedGenresLanguageAndCountryStillPointTheWay() {
        val liked = listOf(station("fav", "", language = "en", country = "GB"))
        assertEquals(listOf("news"), recommend(all, liked, 3).map { it.id })
    }

    @Test fun nothingIsSuggestedBeforeTheListenerHasSavedAnything() {
        assertTrue(recommend(all, liked = emptyList(), limit = 5).isEmpty())
    }

    @Test fun shortMarkNamesAStationWithoutALogo() {
        assertEquals("AB", monogram("ANTENNE BAYERN"))
        assertEquals("S3", monogram("SWR3"))
        assertEquals("1L", monogram("1LIVE"))
        assertEquals("DE", monogram("Deutschlandfunk"))
        assertEquals("RP", monogram("  radio   paradise  main mix"))
        assertEquals("ЁF", monogram("ёлка fm"))
        assertEquals("TD", monogram("# TOP 100 - Dance"))
        assertEquals("?", monogram(" - "))
        assertEquals(tint("SWR3", 6), tint("SWR3", 6))
        assertTrue((0 until 50).map { tint("Radio $it", 6) }.toSet().size > 3)
        assertTrue((0 until 50).all { tint("Radio $it", 6) in 0..5 })
    }
}
