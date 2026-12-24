package dev.sputnik.radio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/** Measures loudness the way broadcasters do (ITU-R BS.1770): the ear hears low notes less and high ones more. */
class LoudnessMeter(rate: Int, private val channels: Int) {
    private class Filter(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private val shelf = tan(PI * 1681.974450955533 / rate).let { k ->
        val high = 10.0.pow(3.999843853973347 / 20)
        val band = high.pow(0.4996667741545416)
        val q = 0.7071752369554196
        val a0 = 1 + k / q + k * k
        Filter((high + band * k / q + k * k) / a0, 2 * (k * k - high) / a0, (high - band * k / q + k * k) / a0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
    }
    private val pass = tan(PI * 38.13547087602444 / rate).let { k ->
        val q = 0.5003270373238773
        val a0 = 1 + k / q + k * k
        Filter(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
    }
    private val memory = Array(channels) { DoubleArray(4) }
    private val block = rate * 2 / 5
    private var frames = 0
    private var sum = 0.0

    /** One moment of all channels; the loudness of the last 0.4 seconds in LUFS whenever such a stretch is complete. */
    fun add(moment: (Int) -> Float): Double? {
        for (channel in 0 until channels) {
            val z = memory[channel]
            val x = moment(channel).toDouble()
            val y = shelf.b0 * x + z[0]
            z[0] = shelf.b1 * x - shelf.a1 * y + z[1]
            z[1] = shelf.b2 * x - shelf.a2 * y
            val w = pass.b0 * y + z[2]
            z[2] = pass.b1 * y - pass.a1 * w + z[3]
            z[3] = pass.b2 * y - pass.a2 * w
            sum += w * w
        }
        if (++frames < block) return null
        // One channel comes out of both speakers, so it counts twice.
        val power = sum / frames * if (channels == 1) 2 else 1
        frames = 0
        sum = 0.0
        return if (power <= 1e-10) SILENT else -0.691 + 10 * log10(power)
    }

    companion object { const val SILENT = -100.0 }
}

/**
 * Brings every station to about the same loudness. The gain follows the average of the last minute or so and moves
 * slowly, so that music keeps its quiet and loud parts. [known] is the average of an earlier visit: with it the
 * station has the right level from the first moment.
 */
class Levelling(rate: Int, private val channels: Int, known: Double? = null) {
    private val meter = LoudnessMeter(rate, channels)
    private val step = rate / 200
    private var power = known?.let(::powerOf) ?: 0.0
    private var blocks = if (known == null) 0 else SETTLED
    private var gain = known?.let(::gainFor) ?: 0.0
    private var applied = 1f
    private var on = true

    /** The average so far, once it can be trusted. */
    val loudness: Double? get() = if (blocks >= TRUSTED) 10 * log10(power) else null

    fun enable(on: Boolean) { this.on = on }

    /** Changes [sound] in place: whole moments of all channels, between -1 and 1. */
    fun apply(sound: FloatArray, count: Int = sound.size) {
        var at = 0
        while (at < count) {
            val frames = min(step, (count - at) / channels)
            if (frames == 0) return
            var peak = 0f
            for (frame in 0 until frames) {
                val from = at + frame * channels
                for (channel in 0 until channels) peak = max(peak, abs(sound[from + channel]))
                meter.add { sound[from + it] }?.let(::heard)
            }
            val wanted = if (on) 10.0.pow(gain / 20).toFloat() else 1f
            // A louder station must never be driven into distortion: peaks hold the gain down for a moment.
            val allowed = if (peak * wanted > CEILING && wanted > 1f) max(1f, CEILING / peak) else wanted
            val from = if (allowed < applied) allowed else applied
            val to = if (allowed < applied) allowed else min(allowed, applied * RELEASE)
            for (frame in 0 until frames) {
                val factor = from + (to - from) * (frame + 1) / frames
                for (channel in 0 until channels) sound[at + frame * channels + channel] *= factor
            }
            applied = to
            at += frames * channels
        }
    }

    private fun heard(loudness: Double) {
        // Pauses say nothing about how loud a station is.
        if (loudness < -50 || blocks >= TRUSTED && loudness < 10 * log10(power) - 10) return
        blocks++
        power += (powerOf(loudness) - power) / min(blocks, SETTLED)
        val pace = if (blocks < TRUSTED * 3) FAST else SLOW
        gain += (gainFor(10 * log10(power)) - gain).coerceIn(-pace, pace)
    }

    private fun powerOf(loudness: Double) = 10.0.pow(loudness / 10)
    private fun gainFor(loudness: Double) = (TARGET - loudness).coerceIn(-18.0, 8.0)

    companion object {
        /** A level between loud pop stations and quiet talk; most stations are turned down a little. */
        const val TARGET = -16.0
        private const val CEILING = 0.97f
        private const val RELEASE = 1.01f
        private const val TRUSTED = 5
        private const val SETTLED = 150
        private const val FAST = 1.5
        private const val SLOW = 0.2
    }
}
