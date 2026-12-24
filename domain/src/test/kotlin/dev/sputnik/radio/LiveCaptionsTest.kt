package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class LiveCaptionsTest {
    private fun loud(seconds: Double) = FloatArray((seconds * SPEECH_RATE).toInt()) { if (it % 2 == 0) .5f else -.5f }
    private fun quiet(seconds: Double) = FloatArray((seconds * SPEECH_RATE).toInt())
    private fun heard(sound: FloatArray) = HeardSound(sound, SPEECH_RATE)

    @Test fun soundIsCutWhereTheVoicePauses() {
        val ear = LiveEar()
        ear.hear(heard(loud(5.0)))
        assertNull("a few seconds are waited for", ear.next())
        ear.hear(heard(quiet(.4) + loud(3.0)))
        val first = ear.next()
        assertNotNull(first)
        assertEquals("cut inside the pause", 5.2, first!!.size / SPEECH_RATE.toDouble(), .2)
        assertNull("the rest waits for more", ear.next())
        assertEquals(0, ear.leftOut)
    }

    @Test fun aSlowPhoneLeavesTheOldestOut() {
        val ear = LiveEar()
        repeat(60) { ear.hear(heard(loud(1.0))) }
        assertTrue(ear.leftOut in 30..56)
        var seconds = 0
        while (true) seconds += (ear.next() ?: break).size / SPEECH_RATE
        assertTrue("never far behind: $seconds", seconds <= 20)
        ear.hear(heard(loud(90.0)))
        assertNotNull("one huge piece does no harm", ear.next())
    }

    @Test fun anotherStationStartsAfresh() {
        val ear = LiveEar()
        ear.hear(heard(loud(6.5)))
        ear.hear(HeardSound(FloatArray(0), 0))
        ear.hear(HeardSound(FloatArray(44_100 * 3) { .1f }, 44_100))
        assertNull(ear.next())
        ear.hear(HeardSound(FloatArray(44_100 * 5) { .1f }, 44_100))
        assertNotNull(ear.next())
    }

    @Test fun theStationTellsItsLanguage() {
        fun station(language: String, country: String = "") = Station("1", "S", country, language, emptyList())
        assertEquals(Spoken.RU, spokenOn(station("russian")))
        assertEquals(Spoken.DE, spokenOn(station("de")))
        assertEquals(Spoken.DE, spokenOn(station("", "AT")))
        assertEquals(Spoken.EN, spokenOn(station("english")))
        assertEquals(Spoken.RU, spokenOn(station("", "RU")))
        assertNull("French is not written down", spokenOn(station("french", "GB")))
    }

    @Test fun onlyTheLastPassagesStay() {
        var lines = emptyList<TranscriptLine>()
        repeat(100) { n -> lines = lines.heard(listOf(TranscriptLine(0, "This is"), TranscriptLine(200, "sentence number $n, and it goes on for quite a while so that it fills a passage."))) }
        assertEquals(12, lines.size)
        assertTrue(lines.last().text.contains("number 99"))
        assertEquals(lines, lines.heard(emptyList()))
    }
}
