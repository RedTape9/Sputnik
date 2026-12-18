package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class CatalogSearchTest {
    private val mp3 = Stream("https://example.org/mp3", "MP3", 128)
    private val aac = Stream("https://example.org/aac", "AAC+", 64)
    private val hls = Stream("https://example.org/live.m3u8", "AAC", null, hls = true)

    private val mayak = Station(
        "1", "Маяк", "RU", "ru", listOf(mp3),
        tags = listOf("news", "talk"), place = "Москва", popularity = 900, checkedAt = 3_000,
    )
    private val jazz = Station(
        "2", "Jazz Köln", "DE", "de,en", listOf(aac, hls),
        tags = listOf("jazz"), place = "Nordrhein-Westfalen", popularity = 50, checkedAt = 9_000,
    )
    private val plain = Station("3", "alpha FM", "GB", "en", listOf(mp3.copy(kbps = 320)))
    private val all = listOf(mayak, jazz, plain)

    private fun ids(filters: Filters) = selectStations(all, filters).map { it.id }

    @Test fun queryFindsStationsByPlaceGenreLanguageAndCountry() {
        assertEquals(listOf("1"), ids(Filters(query = "москва")))
        assertEquals(listOf("2"), ids(Filters(query = "jazz westfalen")))
        assertEquals(listOf("1"), ids(Filters(query = "talk")))
        assertEquals(listOf("2"), ids(Filters(query = "DE")))
        assertTrue(ids(Filters(query = "jazz москва")).isEmpty())
    }

    @Test fun latinAndCyrillicSpellingsFindTheSameStation() {
        assertEquals(listOf("1"), ids(Filters(query = "Mayak")))
        assertEquals(listOf("1"), ids(Filters(query = "moskva")))
        assertEquals(listOf("2"), ids(Filters(query = "koln")))
        val shch = mayak.copy(name = "Радио Щука Юг")
        assertEquals(listOf(shch), selectStations(listOf(shch), Filters(query = "shchuka yug")))
    }

    @Test fun valuesOfOneListAreAlternativesAndDifferentListsMustAllMatch() {
        assertEquals(listOf("1", "2"), ids(Filters(countries = setOf("ru", "DE"))))
        assertEquals(listOf("2"), ids(Filters(countries = setOf("RU", "DE"), tags = setOf("Jazz", "rock"))))
        assertEquals(listOf("2", "3"), ids(Filters(languages = setOf("en"))))
        assertTrue(ids(Filters(countries = setOf("RU"), languages = setOf("en"))).isEmpty())
    }

    @Test fun codecAlternativesAndDeliveryMustMatchOnTheSameStream() {
        assertEquals(listOf(aac), selectStations(all, Filters(codecs = setOf("aac+", "FLAC"))).single().streams)
        assertEquals(listOf(hls), selectStations(all, Filters(hls = true)).single().streams)
        assertEquals(listOf("1", "2", "3"), ids(Filters(hls = false)))
        assertTrue(ids(Filters(codecs = setOf("AAC+"), hls = true)).isEmpty())
    }

    @Test fun sortingPutsUnknownValuesLast() {
        fun order(sort: Sort) = sortStations(all, sort).map { it.id }
        assertEquals(listOf("1", "2", "3"), order(Sort.RELEVANCE))
        assertEquals(listOf("3", "2", "1"), order(Sort.NAME))
        assertEquals(listOf("1", "2", "3"), order(Sort.POPULARITY))
        assertEquals(listOf("2", "1", "3"), order(Sort.CHECKED))
        assertEquals(listOf("3", "1", "2"), order(Sort.BITRATE))
        val silent = plain.copy(id = "4", streams = listOf(hls))
        assertEquals(listOf("3", "1", "2", "4"), sortStations(all + silent, Sort.BITRATE).map { it.id })
    }

    @Test fun onlyFiltersWithProviderDataAreOffered() {
        val facets = facets(all)
        assertEquals(listOf("DE", "GB", "RU"), facets.countries)
        assertEquals(listOf("de", "en", "ru"), facets.languages)
        assertEquals(listOf("jazz", "news", "talk"), facets.tags)
        assertEquals(listOf("AAC", "AAC+", "MP3"), facets.codecs)
        assertTrue(facets(listOf(plain.copy(country = "", language = ""))).run { countries.isEmpty() && languages.isEmpty() && tags.isEmpty() })
    }

    @Test fun genresHeardOnMoreStationsAreOfferedFirst() {
        val rock = plain.copy(id = "4", tags = listOf("rock", "talk"))
        val more = plain.copy(id = "5", tags = listOf("Rock", "talk", "news"))
        assertEquals(listOf("talk", "news", "rock", "jazz"), facets(all + rock + more).tags)
    }

    @Test fun everyActiveConditionCanBeRemovedOnItsOwn() {
        val filters = Filters(query = "fm", countries = setOf("DE", "RU"), codecs = setOf("MP3"), minimum = 96, hls = false)
        val conditions = filters.conditions()
        assertEquals(listOf("DE", "RU", "MP3", "≥ 96", "≠ HLS"), conditions.map { it.label })
        assertEquals(filters.copy(countries = setOf("RU")), conditions.first().without)
        assertEquals(filters.copy(minimum = null), conditions[3].without)
        assertEquals("fm", filters.cleared().query)
        assertTrue(filters.cleared().conditions().isEmpty())
        assertEquals(listOf("64–128", "HLS"), Filters(minimum = 64, maximum = 128, hls = true, includeUnknown = true).conditions().map { it.label })
    }

    @Test fun recentQueriesAreUniqueNewestFirstAndCanBeCleared() {
        val recents = Recents(limit = 3).add("Jazz").add("  ").add("rock").add(" JAZZ ").add("Маяк").add("news")
        assertEquals(listOf("news", "Маяк", "JAZZ"), recents.items)
        assertTrue(recents.clear().items.isEmpty())
    }
}
