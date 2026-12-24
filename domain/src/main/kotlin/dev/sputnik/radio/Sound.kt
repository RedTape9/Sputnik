package dev.sputnik.radio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Brings sound of any rate to [SPEECH_RATE], piece by piece as it is decoded. Everything too high for the new rate
 * is filtered out first; otherwise it would come back as noise in the middle of the voice.
 */
class Resampler(from: Int) {
    private val divisor = gcd(from, SPEECH_RATE)
    private val step = from / divisor
    private val phases = SPEECH_RATE / divisor
    private val scale = min(1.0, SPEECH_RATE.toDouble() / from)
    private val reach = ceil(ZEROS / scale).toInt()
    private val taps = Array(phases) { phase -> kernel(phase.toDouble() / phases) }
    private var held = FloatArray(reach)
    private var index = reach
    private var phase = 0

    private fun kernel(offset: Double) = FloatArray(2 * reach + 1).also { row ->
        var sum = 0.0
        for (i in row.indices) {
            val x = i - reach - offset
            val window = if (abs(x) > reach) 0.0 else 0.5 + 0.5 * cos(PI * x / reach)
            val y = x * scale * PASS
            val value = window * if (abs(y) < 1e-9) 1.0 else sin(PI * y) / (PI * y)
            row[i] = value.toFloat()
            sum += value
        }
        for (i in row.indices) row[i] = (row[i] / sum).toFloat()
    }

    fun feed(sound: FloatArray): FloatArray {
        if (step == phases) return sound
        val all = held + sound
        val out = FloatArray(((all.size - index).coerceAtLeast(0).toLong() * phases / step + 2).toInt())
        var count = 0
        while (index + reach < all.size) {
            val row = taps[phase]
            var sum = 0f
            val first = index - reach
            for (i in row.indices) sum += row[i] * all[first + i]
            out[count++] = sum
            phase += step
            index += phase / phases
            phase %= phases
        }
        val keep = (index - reach).coerceIn(0, all.size)
        held = all.copyOfRange(keep, all.size)
        index -= keep
        return out.copyOf(count)
    }

    private companion object {
        const val ZEROS = 12
        const val PASS = 0.94
        tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}

/** The usual fast transform for a power of two, reused for every stretch of sound. */
private class Fourier(private val size: Int) {
    val real = FloatArray(size)
    val imaginary = FloatArray(size)
    private val bits = size.countTrailingZeroBits()
    private val cosine = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sine = FloatArray(size / 2) { -sin(2 * PI * it / size).toFloat() }

    inline fun load(value: (Int) -> Float) {
        for (i in 0 until size) {
            real[turned(i)] = value(i)
            imaginary[i] = 0f
        }
    }

    fun turned(i: Int): Int = Integer.reverse(i) ushr (32 - bits)

    fun run() {
        var length = 2
        while (length <= size) {
            val half = length / 2
            val stride = size / length
            for (start in 0 until size step length) for (k in 0 until half) {
                val c = cosine[k * stride]
                val s = sine[k * stride]
                val a = start + k
                val b = a + half
                val x = real[b] * c - imaginary[b] * s
                val y = real[b] * s + imaginary[b] * c
                real[b] = real[a] - x
                imaginary[b] = imaginary[a] - y
                real[a] += x
                imaginary[a] += y
            }
            length *= 2
        }
    }
}

/** How much each frequency of a spectrum adds to each pitch band: one triangle per band. */
private class Triangles(private val rows: Array<FloatArray>) {
    private val first = IntArray(rows.size) { band -> rows[band].indexOfFirst { it > 0 }.coerceAtLeast(0) }
    private val last = IntArray(rows.size) { band -> rows[band].indexOfLast { it > 0 } }

    fun sum(band: Int, power: FloatArray): Float {
        val row = rows[band]
        var sum = 0f
        for (bin in first[band]..last[band]) sum += row[bin] * power[bin]
        return sum
    }

    companion object {
        fun of(edges: DoubleArray, bins: Int, height: (Double, Double) -> Double) = Triangles(
            Array(edges.size - 2) { band ->
                FloatArray(bins) { bin ->
                    val hertz = SPEECH_RATE / 2.0 * bin / (bins - 1)
                    val rising = (hertz - edges[band]) / (edges[band + 1] - edges[band])
                    val falling = (edges[band + 2] - hertz) / (edges[band + 2] - edges[band + 1])
                    (min(rising, falling).coerceAtLeast(0.0) * height(edges[band], edges[band + 2])).toFloat()
                }
            },
        )
    }
}

/**
 * What a model listens to instead of raw sound: the strength of a number of pitch bands, a hundred times a second.
 * The numbers must match the ones the model was trained with, so nothing here is a matter of taste.
 */
interface PitchBands {
    val bands: Int

    /** How many moments there are in so many samples. */
    fun frames(samples: Int): Int

    /** All values of the first band over time, then those of the second, and so on. */
    fun of(sound: FloatArray): FloatArray
}

/** The 64 bands of the GigaAM models. */
class GigaBands : PitchBands {
    override val bands = 64
    private val window = FloatArray(FRAME) { (0.5 - 0.5 * cos(2 * PI * it / FRAME)).toFloat() }
    private val cosine = FloatArray(FRAME) { cos(2 * PI * it / FRAME).toFloat() }
    private val sine = FloatArray(FRAME) { -sin(2 * PI * it / FRAME).toFloat() }
    private val parts = Array(ODD) { Fourier(EVEN) }
    private val power = FloatArray(BINS)
    private val triangles = run {
        val top = 2595 * log10(1 + SPEECH_RATE / 2.0 / 700)
        Triangles.of(DoubleArray(bands + 2) { 700 * (10.0.pow(top * it / (bands + 1) / 2595) - 1) }, BINS) { _, _ -> 1.0 }
    }

    override fun frames(samples: Int): Int = if (samples < FRAME) 0 else (samples - FRAME) / HOP + 1

    override fun of(sound: FloatArray): FloatArray {
        val frames = frames(sound.size)
        val out = FloatArray(bands * frames)
        for (frame in 0 until frames) {
            spectrum(sound, frame * HOP)
            for (band in 0 until bands) out[band * frames + frame] = ln(triangles.sum(band, power).coerceIn(1e-9f, 1e9f))
        }
        return out
    }

    /** 320 = 5 × 64: five short transforms, put together at the end. */
    private fun spectrum(sound: FloatArray, at: Int) {
        parts.forEachIndexed { part, fourier ->
            fourier.load { val source = it * ODD + part; sound[at + source] * window[source] }
            fourier.run()
        }
        for (bin in 0 until BINS) {
            var x = 0f
            var y = 0f
            parts.forEachIndexed { part, fourier ->
                val turn = bin * part % FRAME
                val re = fourier.real[bin % EVEN]
                val im = fourier.imaginary[bin % EVEN]
                x += re * cosine[turn] - im * sine[turn]
                y += re * sine[turn] + im * cosine[turn]
            }
            power[bin] = x * x + y * y
        }
    }

    private companion object {
        const val FRAME = 320
        const val HOP = 160
        const val BINS = FRAME / 2 + 1
        const val ODD = 5
        const val EVEN = 64
    }
}

/** The 128 bands of the Cohere models: high notes lifted first, and every band brought to the same average and spread. */
class CohereBands : PitchBands {
    override val bands = 128
    private val window = FloatArray(FRAME) { i -> (i - EDGE).let { if (it in 0 until HEARD) (0.5 - 0.5 * cos(2 * PI * it / (HEARD - 1))).toFloat() else 0f } }
    private val fourier = Fourier(FRAME)
    private val power = FloatArray(BINS)
    private val triangles = run {
        val top = mel(SPEECH_RATE / 2.0)
        Triangles.of(DoubleArray(bands + 2) { hertz(top * it / (bands + 1)) }, BINS) { low, high -> 2 / (high - low) }
    }

    // Even steps up to 1000 Hz, then ever wider ones.
    private fun mel(hertz: Double) = if (hertz < 1000) hertz * 3 / 200 else 15 + ln(hertz / 1000) * 27 / ln(6.4)
    private fun hertz(mel: Double) = if (mel < 15) mel * 200 / 3 else 1000 * exp((mel - 15) * ln(6.4) / 27)

    override fun frames(samples: Int): Int = samples / HOP

    override fun of(sound: FloatArray): FloatArray {
        val frames = frames(sound.size)
        val out = FloatArray(bands * frames)
        for (frame in 0 until frames) {
            val from = frame * HOP - FRAME / 2
            fourier.load { i ->
                val at = from + i
                if (at !in sound.indices) 0f else (sound[at] - if (at > 0) LIFT * sound[at - 1] else 0f) * window[i]
            }
            fourier.run()
            for (bin in 0 until BINS) power[bin] = fourier.real[bin] * fourier.real[bin] + fourier.imaginary[bin] * fourier.imaginary[bin]
            for (band in 0 until bands) out[band * frames + frame] = ln(triangles.sum(band, power) + SILENCE)
        }
        if (frames > 1) for (band in 0 until bands) level(out, band * frames, frames)
        return out
    }

    private fun level(values: FloatArray, from: Int, count: Int) {
        var sum = 0.0
        for (i in from until from + count) sum += values[i]
        val mean = sum / count
        var squares = 0.0
        for (i in from until from + count) squares += (values[i] - mean) * (values[i] - mean)
        val spread = sqrt(squares / (count - 1)) + 1e-5
        for (i in from until from + count) values[i] = ((values[i] - mean) / spread).toFloat()
    }

    private companion object {
        const val FRAME = 512
        const val HEARD = 400
        const val EDGE = (FRAME - HEARD) / 2
        const val HOP = 160
        const val BINS = FRAME / 2 + 1
        const val LIFT = 0.97f
        val SILENCE = 2.0.pow(-24).toFloat()
    }
}
