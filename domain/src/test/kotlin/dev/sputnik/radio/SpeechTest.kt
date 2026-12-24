package dev.sputnik.radio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class SpeechTest {
    private fun tone(hertz: Double, rate: Int, seconds: Double, strength: Double = 0.5) =
        FloatArray((rate * seconds).toInt()) { (strength * sin(2 * PI * hertz * it / rate)).toFloat() }

    private fun FloatArray.loudness() = sqrt(sumOf { (it * it).toDouble() } / size)

    @Test fun soundKeepsItsLengthPitchAndLoudnessAtTheNewRate() {
        for (rate in listOf(22_050, 24_000, 44_100, 48_000, 8_000)) {
            val out = Resampler(rate).feed(tone(440.0, rate, 2.0))
            assertEquals("length from $rate", 32_000.0, out.size.toDouble(), 100.0)
            val middle = out.copyOfRange(4_000, 28_000)
            val expected = tone(440.0, SPEECH_RATE, 2.0).copyOfRange(4_000, 28_000)
            assertTrue("wave from $rate", middle.indices.all { abs(middle[it] - expected[it]) < 0.01 })
        }
    }

    @Test fun soundArrivingInPiecesGivesTheSameResult() {
        val sound = tone(300.0, 44_100, 1.0)
        val whole = Resampler(44_100).feed(sound)
        val pieces = Resampler(44_100).let { r -> sound.toList().chunked(1_152).map { r.feed(it.toFloatArray()) }.reduce { a, b -> a + b } }
        assertArrayEquals(whole, pieces, 1e-6f)
    }

    @Test fun whatIsTooHighForTheNewRateDisappearsInsteadOfTurningIntoNoise() {
        assertTrue(Resampler(44_100).feed(tone(12_000.0, 44_100, 1.0)).copyOfRange(1_000, 15_000).loudness() < 0.002)
    }

    @Test fun pitchBandsMatchTheReferenceOfTheModel() {
        val sound = FloatArray(16_000) { (0.5 * sin(2 * PI * 440 * it / 16_000) + 0.2 * sin(2 * PI * 3000 * it / 16_000 + 1)).toFloat() }
        val bands = GigaBands()
        val values = bands.of(sound)
        assertEquals(99, bands.frames(sound.size))
        for ((band, frame, expected) in REFERENCE) assertEquals("band $band frame $frame", expected, values[band * 99 + frame], 0.02f)
        assertEquals(0, bands.of(FloatArray(100)).size)
    }

    private val reader = WordReader(WordReader.pieces("<unk> 0\n▁ 1\n▁при 2\nвет 3\nл 4\n. 5\n<blk> 6\n"))

    @Test fun piecesBecomeWordsWithTheirTimes() {
        val words = reader.words(intArrayOf(6, 6, 2, 2, 3, 6, 5, 6, 1, 6, 4, 6, 4))
        assertEquals(listOf(TranscriptLine(80, "привет."), TranscriptLine(400, "лл")), words)
        assertTrue(reader.words(intArrayOf(6, 6, 0, 6)).isEmpty())
    }

    /** Hears one word at the start of every stretch and remembers how long the stretches were. */
    private class Pretended : Speech {
        val lengths = mutableListOf<Int>()
        override fun words(sound: FloatArray): List<TranscriptLine> { lengths += sound.size; return listOf(TranscriptLine(500, "Слово${lengths.size}.")) }
    }

    @Test fun longSoundIsCutInAPauseAndTimesGoOn() {
        val sound = tone(200.0, SPEECH_RATE, 40.0).also { it.fill(0f, 20 * SPEECH_RATE, 20 * SPEECH_RATE + 8_000) }
        val speech = Pretended()
        val steps = mutableListOf<OwnTranscript>()
        val writer = TranscriptWriter(speech, written = steps::add)
        sound.toList().chunked(5_000).forEach { writer.feed(it.toFloatArray()) }
        val made = writer.finish()
        assertEquals(sound.size, speech.lengths.sum())
        assertEquals(20.25, speech.lengths[0] / 16_000.0, 0.2)
        assertTrue(made.complete)
        assertEquals(40_000, made.doneMs)
        assertEquals("Слово1. Слово2.", made.text.lines.single().text)
        assertEquals(500L, made.text.lines.single().startMs)
        assertFalse(steps.first().complete)
        assertEquals(speech.lengths[0] * 1000L / SPEECH_RATE, steps.first().doneMs)
    }

    @Test fun writingGoesOnWhereItStopped() {
        val earlier = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Начало " + "а".repeat(100) + "."))), 60_000)
        val writer = TranscriptWriter(Pretended(), earlier) {}
        writer.feed(tone(200.0, SPEECH_RATE, 5.0))
        val made = writer.finish()
        assertEquals(listOf(0L, 60_500L), made.text.lines.map { it.startMs })
        assertEquals(65_000, made.doneMs)
    }

    @Test fun theOtherModelsBandsMatchTheirReferenceToo() {
        val sound = FloatArray(16_000) { ((0.5 * sin(2 * PI * 440 * it / 16_000) + 0.2 * sin(2 * PI * 3000 * it / 16_000 + 1)) * (0.2 + 0.8 * it / 15_999)).toFloat() }
        val bands = CohereBands()
        val values = bands.of(sound)
        assertEquals(100, bands.frames(sound.size))
        for ((band, frame, expected) in OTHER_REFERENCE) assertEquals("band $band frame $frame", expected, values[band * 100 + frame], 0.03f)
    }

    @Test fun wordsBeginWhereTheModelHearsThemMostClearly() {
        val likely = FloatArray(100) { -5f }.also { it[10] = 3f; it[12] = 2.5f; it[40] = 1f; it[70] = 2f; it[90] = -1f }
        assertArrayEquals(intArrayOf(10, 40, 70), wordStarts(likely, 3))
        assertNull(wordStarts(likely, 60))
        val timed = timedWords("Eins zwei drei.", 1_000) { wordStarts(likely, it) }
        assertEquals(listOf(100L, 400L, 700L), timed.map { it.startMs })
        assertEquals(listOf(0L, 250L, 500L), timedWords("aaaa bbbb ccccccccc", 1_000) { null }.map { it.startMs })
        assertTrue(timedWords("  ", 1_000) { null }.isEmpty())
    }

    @Test fun piecesAndSingleBytesBecomeText() {
        assertEquals("Grüße an alle", joinPieces(listOf("▁Gr", "<0xC3>", "<0xBC>", "ße", "<|nospeech|>", "▁an", "▁alle")))
        assertEquals("", joinPieces(emptyList()))
    }

    @Test fun goingRoundInCirclesIsNoticed() {
        assertTrue(circles(List(24) { 7 }))
        assertTrue(circles(listOf(1, 2) + List(24) { listOf(5, 6, 7)[it % 3] }))
        assertFalse(circles(listOf(5, 6, 5, 6, 5, 6)))
        assertFalse(circles((1..200).toList()))
    }

    @Test fun theLanguageIsGuessedFromTheWordsOfTheShow() {
        val podcast = Podcast("1", "Radio-T", feed = "f")
        fun guess(title: String, summary: String = "") = guessSpoken(podcast, Episode("e", title, "a", summary = summary))
        assertEquals(Spoken.RU, guess("Radio-T 1043", "Темы недели"))
        assertEquals(Spoken.DE, guess("Wie wird das Wetter und die Welt?"))
        assertEquals(Spoken.DE, guess("Glück", "Über Politik"))
        assertEquals(Spoken.EN, guess("The return of the mammoth", "What it is and how we got here"))
        assertEquals(Spoken.EN, guess("Napoleon"))
    }

    private companion object {
        /** Taken from the reference implementation for the sound of the test; only bands that carry some of it. */
        val REFERENCE = listOf(
            Triple(5, 10, -5.971f), Triple(9, 50, 0.648f), Triple(12, 98, 7.121f), Triple(41, 60, 3.691f),
        )
        val OTHER_REFERENCE = listOf(Triple(20, 10, -1.534f), Triple(25, 50, 0.081f), Triple(26, 99, 3.33f), Triple(80, 60, 0.032f), Triple(81, 5, -0.89f))
    }
}
