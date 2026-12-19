package dev.sputnik.radio

/**
 * How much sound must be loaded before it plays, and how far ahead loading may run.
 * A larger buffer bridges gaps in a weak network, but the broadcast starts later and more is downloaded ahead.
 */
enum class BufferProfile(val startMs: Long, val resumeMs: Long, val keepMs: Long) {
    FastStart(500, 1_500, 30_000),
    Normal(1_000, 2_000, 50_000),
    Unstable(5_000, 10_000, 120_000);

    fun readyToPlay(bufferedMs: Long, afterStall: Boolean): Boolean = bufferedMs >= if (afterStall) resumeMs else startMs

    fun keepLoading(bufferedMs: Long): Boolean = bufferedMs < keepMs
}

/** Why the app last changed to another stream of the same station on its own. */
enum class SwitchReason { Stalls, Recovered, Failure, Network }

/** What the decoder reports about the running stream; any part may be unknown. */
data class Technical(
    val format: String? = null,
    val channels: Int? = null,
    val sampleRate: Int? = null,
    val bufferedMs: Long? = null,
    val stalls: Int? = null,
    val lastSwitch: SwitchReason? = null,
    val buffer: BufferProfile? = null,
)
