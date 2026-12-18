package dev.sputnik.radio

import java.nio.charset.Charset
import org.junit.Assert.*
import org.junit.Test

class TrackHistoryTest {
    private val rock = Station("rock", "Наше Радио", "RU", "ru", listOf(Stream("https://rock", "MP3", 128)))
    private val jazz = Station("jazz", "Jazz FM", "GB", "en", listOf(Stream("https://jazz", "AAC", 64)))
    private val kino = Track("Кино", "Группа крови")
    private val aria = Track("Ария", "Штиль")
    private val news = Track(null, "Новости")

    @Test fun playedSongsAreStoredNewestFirstWithStationAndTime() {
        val history = TrackHistory().record(kino, rock, 1_000).record(aria, rock, 2_000)
        assertEquals(listOf(Played(aria, "rock", "Наше Радио", 2_000), Played(kino, "rock", "Наше Радио", 1_000)), history.entries)
    }

    @Test fun repeatedServerMessagesForTheSameSongAddNoEntry() {
        val once = TrackHistory().record(kino, rock, 1_000)
        val repeated = once.record(kino, rock, 2_000).record(Track("КИНО", "  группа   крови "), rock, 3_000)
        assertEquals(once, repeated)
    }

    @Test fun sameSongOnAnotherStationOrAfterAnotherSongIsANewEntry() {
        val history = TrackHistory().record(kino, rock, 1).record(kino, jazz, 2).record(aria, rock, 3).record(kino, rock, 4)
        assertEquals(listOf(4L, 3L, 2L, 1L), history.entries.map { it.at })
    }

    @Test fun otherStationsInBetweenDoNotDuplicateTheCurrentSongOfAStation() {
        val history = TrackHistory().record(kino, rock, 1).record(aria, jazz, 2).record(kino, rock, 3)
        assertEquals(listOf(2L, 1L), history.entries.map { it.at })
    }

    @Test fun titleOnlyTrackDiffersFromTheSameTitleWithAnArtist() {
        assertEquals(2, TrackHistory().record(news, rock, 1).record(Track("Радио", "Новости"), rock, 2).entries.size)
    }

    @Test fun historyKeepsOnlyTheNewestEntriesUpToItsLimit() {
        val history = (1..5L).fold(TrackHistory(limit = 3)) { all, at -> all.record(Track(null, "Song $at"), rock, at) }
        assertEquals(listOf(5L, 4L, 3L), history.entries.map { it.at })
        assertEquals(500, TrackHistory().limit)
    }

    @Test fun entriesCanBeRemovedOrClearedWithoutMutatingTheOriginal() {
        val history = TrackHistory().record(kino, rock, 1).record(aria, jazz, 2)
        assertEquals(listOf(aria), history.remove(history.entries.last()).entries.map { it.track })
        assertEquals(emptyList<Played>(), history.clear().entries)
        assertEquals(history.limit, history.clear().limit)
        assertEquals(2, history.entries.size)
    }

    @Test fun searchMatchesArtistTitleAndStationIgnoringCase() {
        val history = TrackHistory().record(kino, rock, 1).record(aria, jazz, 2).record(news, jazz, 3)
        assertEquals(listOf(kino), history.search("кино").map { it.track })
        assertEquals(listOf(aria), history.search(" ШТИЛЬ ").map { it.track })
        assertEquals(listOf(news, aria), history.search("jazz").map { it.track })
        assertEquals(history.entries, history.search("  "))
        assertEquals(emptyList<Played>(), history.search("missing"))
    }

    @Test fun favouriteSongsToggleIndependentlyOfStationsNewestFirst() {
        val songs = Songs().toggle(kino).toggle(aria)
        assertEquals(listOf(aria, kino), songs.items)
        assertTrue(songs.contains(Track("кино", "Группа  крови")))
        assertFalse(songs.contains(news))
        assertEquals(listOf(aria), songs.toggle(Track("КИНО", "группа крови")).items)
    }

    @Test fun searchQueryIsPlainTextForSharingCopyingAndMusicServices() {
        assertEquals("Кино Группа крови", searchQuery(kino))
        assertEquals("Новости", searchQuery(news))
    }

    @Test fun titlesAreParsedAndRepairedIntoTheCurrentTrack() {
        val mojibake = String("Кино - Группа крови".toByteArray(Charset.forName("windows-1251")), Charsets.ISO_8859_1)
        assertEquals(NowPlaying("rock", kino), NowPlaying("rock").onTitle(mojibake))
        assertEquals(NowPlaying("rock", aria), NowPlaying("rock", kino).onTitle("Ария - Штиль"))
        listOf(null, "", " - ", "Unknown").forEach { assertNull(NowPlaying("rock", kino).onTitle(it).track) }
    }

    @Test fun sameStationKeepsTheTrackAndAnotherStationOrStopClearsIt() {
        val playing = NowPlaying("rock", kino)
        assertEquals(playing, playing.onStation("rock"))
        assertEquals(NowPlaying("jazz"), playing.onStation("jazz"))
        assertEquals(NowPlaying(), playing.onStation(null))
    }

    @Test fun switchingToAStreamWithoutTagsClearsTheTitleAndKeepsTheHistory() {
        val tagged = NowPlaying().onStation(rock.id).onTitle("Кино - Группа крови")
        val history = TrackHistory().record(tagged.track!!, rock, 1_000)
        val untagged = tagged.onStation(jazz.id).onTitle(null)
        assertNull(untagged.track)
        assertEquals(listOf(Played(kino, "rock", "Наше Радио", 1_000)), history.entries)
    }
}
