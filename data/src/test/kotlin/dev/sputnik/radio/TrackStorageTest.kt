package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class TrackStorageTest {
    private val rock = Station("rock", "Наше Радио", "RU", "ru", listOf(Stream("https://rock", "MP3", 128)))
    private val kino = Track("Кино", "Группа крови")
    private val news = Track(null, "It's \"News\"")

    @Test fun historyRoundTripsCyrillicTracksStationsAndTimes() {
        val history = TrackHistory().record(kino, rock, 1_700_000_000_000).record(news, rock, 1_700_000_100_000)
        assertEquals(history, TrackStorage.decodeHistory(TrackStorage.encodeHistory(history)))
        assertEquals(TrackHistory(), TrackStorage.decodeHistory(TrackStorage.encodeHistory(TrackHistory())))
    }

    @Test fun songsRoundTripWithoutAnyStationOrAudioData() {
        val songs = Songs().toggle(kino).toggle(news)
        val text = TrackStorage.encodeSongs(songs)
        assertEquals(songs, TrackStorage.decodeSongs(text))
        assertFalse(text.contains("station") || text.contains("url") || text.contains("label"))
    }

    @Test fun corruptTextYieldsEmptyHistoryAndSongs() {
        listOf("", "null", "{", "{}", "[1, 2]", "\"text\"", "[[]]", "not json").forEach {
            assertEquals(it, TrackHistory(), TrackStorage.decodeHistory(it))
            assertEquals(it, Songs(), TrackStorage.decodeSongs(it))
        }
    }

    @Test fun invalidHistoryEntriesAreDroppedAndValidOnesKept() {
        val text = """[
            null,
            {"track":{"artist":"Кино","title":"Группа крови"},"stationId":"rock","stationName":"Наше Радио","at":5},
            {"track":{"artist":"No title"},"stationId":"rock","stationName":"Rock","at":4},
            {"track":{"title":"  "},"stationId":"rock","stationName":"Rock","at":4},
            {"track":null,"stationId":"rock","stationName":"Rock","at":3},
            {"stationId":"rock","stationName":"Rock","at":3},
            {"track":{"title":"No station"},"stationName":"Rock","at":2},
            {"track":{"title":"No name"},"stationId":"rock","at":2},
            {"track":{"title":"No time"},"stationId":"rock","stationName":"Rock"},
            {"track":{"artist":" ","title":"Blank artist"},"stationId":"jazz","stationName":"Jazz","at":1}
        ]"""
        assertEquals(
            listOf(Played(kino, "rock", "Наше Радио", 5), Played(Track(null, "Blank artist"), "jazz", "Jazz", 1)),
            TrackStorage.decodeHistory(text).entries,
        )
    }

    @Test fun invalidSongsAreDroppedAndValidOnesKept() {
        val text = """[null, {"artist":"Кино","title":"Группа крови"}, {"artist":"x"}, {"title":""}, {"title":"Solo"}]"""
        assertEquals(listOf(kino, Track(null, "Solo")), TrackStorage.decodeSongs(text).items)
    }

    @Test fun storedHistoryLongerThanTheLimitIsTrimmed() {
        val long = (1..600L).fold(TrackHistory(limit = 1_000)) { all, at -> all.record(Track(null, "Song $at"), rock, at) }
        val decoded = TrackStorage.decodeHistory(TrackStorage.encodeHistory(long))
        assertEquals(500, decoded.entries.size)
        assertEquals(600L, decoded.entries.first().at)
    }
}
