package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class PodcastsTest {
    private val show = Podcast("p1", "The Show", "Someone", "https://show.example/feed.xml", "https://show.example/art.jpg")
    private fun episode(n: Int, minutes: Long? = 40) = Episode("e$n", "Episode $n", "https://show.example/$n.mp3", publishedAt = n * 1000L, durationMs = minutes?.let { it * 60_000 })
    private val first = episode(1)
    private val second = episode(2)

    @Test fun followingAShowCountsWhatIsAlreadyOutAsSeenAndOnlyLaterEpisodesAsNew() {
        val library = PodcastLibrary().follow(show, newestAt = 2000)
        assertTrue(library.follows("p1"))
        assertEquals(0, library.newIn("p1", listOf(first, second)))
        assertEquals(1, library.newIn("p1", listOf(first, second, episode(3))))
        assertEquals(0, library.seen("p1", 3000).newIn("p1", listOf(first, second, episode(3))))
        assertEquals(0, PodcastLibrary().newIn("p1", listOf(first)))
        assertEquals(library, library.follow(show, 9000))
        assertFalse(library.unfollow("p1").follows("p1"))
    }

    @Test fun anEpisodeIsPickedUpALittleBeforeWhereItWasLeft() {
        val library = PodcastLibrary().heard(show, first, positionMs = 600_000, durationMs = null, at = 5)
        assertEquals(597_000, library.resumeAt(show, first))
        assertEquals(0, library.resumeAt(show, second))
        assertEquals(0.25f, library.progressOf(show, first)!!.share!!, 0.001f)
        assertEquals(0, PodcastLibrary().heard(show, first, 3_000, null, 5).resumeAt(show, first))
    }

    @Test fun reachingTheLastHalfMinuteCountsAsHeardAndTheNextPlayStartsOver() {
        val library = PodcastLibrary().heard(show, first, positionMs = 40 * 60_000L - 20_000, durationMs = 40 * 60_000L, at = 5)
        assertTrue(library.progressOf(show, first)!!.done)
        assertEquals(0, library.resumeAt(show, first))
        assertTrue(library.unfinished.isEmpty())
        assertEquals(1f, library.progressOf(show, first)!!.share)
    }

    @Test fun theLengthThePlayerMeasuredWinsOverWhatTheFeedClaims() {
        val library = PodcastLibrary().heard(show, first, positionMs = 50 * 60_000L, durationMs = 60 * 60_000L, at = 5)
        assertFalse(library.progressOf(show, first)!!.done)
        assertNull(PodcastLibrary().heard(show, episode(9, minutes = null), 60_000, null, 5).progressOf(show, episode(9, minutes = null))!!.share)
    }

    @Test fun whatWasBegunCanBeContinuedMostRecentFirstAndWithoutDuplicates() {
        val library = PodcastLibrary()
            .heard(show, first, 60_000, null, 1).heard(show, second, 120_000, null, 2).heard(show, first, 90_000, null, 3)
        assertEquals(listOf(first, second), library.unfinished.map { it.episode })
        assertEquals(2, library.started.size)
    }

    @Test fun anEpisodeCanBeMarkedHeardAndUnheard() {
        val heard = PodcastLibrary().heard(show, first, 60_000, null, 1).mark(show, first, done = true, at = 2)
        assertTrue(heard.progressOf(show, first)!!.done)
        assertTrue(heard.unfinished.isEmpty())
        val again = heard.mark(show, first, done = false, at = 3)
        assertFalse(again.progressOf(show, first)!!.done)
        assertEquals(0, again.resumeAt(show, first))
        assertTrue(PodcastLibrary().mark(show, second, done = true, at = 1).progressOf(show, second)!!.done)
    }

    @Test fun lengthsAreReadFromSecondsOrClockNotation() {
        assertEquals(3_723_000L, parseDuration("1:02:03"))
        assertEquals(245_000L, parseDuration("4:05"))
        assertEquals(1_800_000L, parseDuration(" 1800 "))
        assertNull(parseDuration(""))
        assertNull(parseDuration("soon"))
        assertNull(parseDuration("1:2:3:4"))
        assertNull(parseDuration("0"))
    }

    @Test fun timesAreShownAsAClock() {
        assertEquals("1:02:03", clock(3_723_000))
        assertEquals("4:05", clock(245_999))
        assertEquals("0:00", clock(-5))
    }

    @Test fun speedsCycleThroughTheListAndStartOverAtTheEnd() {
        assertEquals(1.2f, nextSpeed(1f))
        assertEquals(0.8f, nextSpeed(2f))
        assertEquals(1f, nextSpeed(0.8f))
    }

    @Test fun anEpisodeTravelsThroughThePlayerAsAStationOfItsOwnKind() {
        val carried = first.asStation(show)
        assertTrue(carried.id.startsWith(PODCAST))
        assertEquals("Episode 1", carried.name)
        assertEquals(Stream("https://show.example/1.mp3", "MP3", null), carried.streams.single())
        assertEquals("https://show.example/art.jpg", carried.logo)
        assertNotEquals(carried.id, second.asStation(show).id)
    }

    @Test fun aShowIsSharedWithItsNameAndAnAddressThatOpensAnywhere() {
        assertEquals("The Show\nhttps://podcasts.apple.com/podcast/id1200361736", shareLine(show.copy(id = "1200361736")))
        assertEquals("The Show\nhttps://show.example/feed.xml", shareLine(show))
    }

    @Test fun anEpisodeIsSharedWithItsOwnPageWhenTheFeedNamesOne() {
        val catalogued = show.copy(id = "42")
        assertEquals("Episode 1 — The Show\nhttps://show.example/episodes/1", shareLine(catalogued, first.copy(link = "https://show.example/episodes/1")))
        assertEquals("Episode 1 — The Show\nhttps://podcasts.apple.com/podcast/id42", shareLine(catalogued, first))
    }
}
