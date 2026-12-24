package dev.sputnik.radio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class LevellingTest {
    private val rate = 48_000
    private fun tone(strength: Double, seconds: Double, hertz: Double = 997.0) =
        FloatArray((rate * seconds).toInt() * 2) { (strength * sin(2 * PI * hertz * (it / 2) / rate)).toFloat() }

    private fun loudness(sound: FloatArray): Double {
        val meter = LoudnessMeter(rate, 2)
        var last = 0.0
        for (i in 0 until sound.size / 2) meter.add { sound[i * 2 + it] }?.let { last = it }
        return last
    }

    @Test fun theMeterAgreesWithTheBroadcastStandard() {
        // EBU Tech 3341: a stereo tone of 1 kHz at -23 dBFS measures -23 LUFS.
        assertEquals(-23.0, loudness(tone(0.0707946, 2.0)), 0.1)
        assertEquals(LoudnessMeter.SILENT, loudness(FloatArray(rate * 2)), 0.0)
    }

    @Test fun loudAndQuietStationsEndUpAtTheSameLevel() {
        for (strength in listOf(0.9, 0.12)) {
            val sound = tone(strength, 40.0)
            Levelling(rate, 2).apply(sound)
            assertEquals("from $strength", Levelling.TARGET, loudness(sound.copyOfRange(sound.size - rate * 4, sound.size)), 0.6)
        }
    }

    @Test fun aKnownStationHasTheRightLevelFromTheStart() {
        val first = Levelling(rate, 2).also { it.apply(tone(0.9, 10.0)) }
        val again = tone(0.9, 1.0)
        Levelling(rate, 2, first.loudness).apply(again)
        assertEquals(Levelling.TARGET, loudness(again), 1.0)
    }

    @Test fun raisingAQuietStationNeverDistortsItsPeaks() {
        val sound = tone(0.1, 20.0)
        for (i in sound.size / 2 until sound.size / 2 + 4_000) sound[i] = if (i % 100 < 50) 0.95f else -0.95f
        Levelling(rate, 2).apply(sound)
        assertTrue(sound.all { abs(it) <= 1f })
    }

    @Test fun switchedOffItLeavesTheSoundAloneAndSilenceTeachesItNothing() {
        val sound = tone(0.9, 3.0)
        val same = sound.copyOf()
        Levelling(rate, 2).also { it.enable(false) }.apply(sound)
        assertArrayEquals(same, sound, 1e-6f)
        assertNull(Levelling(rate, 2).also { it.apply(FloatArray(rate * 8)) }.loudness)
    }
}
