package dev.sputnik.radio

sealed interface Recovery {
    data object Idle : Recovery
    data class Waiting(val retryAt: Long, val attempt: Int, val failure: Failure) : Recovery
    data class Switch(val stream: Stream) : Recovery
    data class GaveUp(val failure: Failure) : Recovery
}

/** Times are monotonic milliseconds. An outage lasts from the first failure until playback or a user stop. */
class Reconnect(private val delays: List<Long> = listOf(1_000, 2_000, 5_000, 10_000, 30_000, 60_000)) {
    init {
        require(delays.isNotEmpty())
    }

    private val failedUrls = mutableSetOf<String>()
    private var attempts = 0
    private var pending = false

    var state: Recovery = Recovery.Idle
        private set

    /** [allowed] holds only streams of the current station that the network profile permits. */
    fun failed(now: Long, failure: Failure, current: Stream, allowed: List<Stream>): Recovery {
        val mirror = if (failure.canSwitchStream) {
            failedUrls += current.url
            mirror(current, allowed)
        } else null
        pending = mirror == null && failure.retryable
        state = when {
            mirror != null -> Recovery.Switch(mirror)
            pending -> Recovery.Waiting(now + delays[minOf(attempts, delays.lastIndex)], ++attempts, failure)
            else -> Recovery.GaveUp(failure)
        }
        return state
    }

    fun due(now: Long): Boolean {
        val waiting = state as? Recovery.Waiting ?: return false
        return now >= waiting.retryAt && takePending()
    }

    fun networkAvailable(): Boolean = takePending()

    fun playing() = reset()

    fun cancel() = reset()

    private fun takePending() = pending.also { pending = false }

    private fun reset() {
        failedUrls.clear()
        attempts = 0
        pending = false
        state = Recovery.Idle
    }

    private fun mirror(current: Stream, allowed: List<Stream>): Stream? {
        val untried = allowed.filter { it.url !in failedUrls }
        val rate = current.kbps ?: return untried.firstOrNull()
        return untried.filter { it.kbps != null && it.kbps <= rate }.maxByOrNull { it.kbps!! } ?: untried.firstOrNull()
    }
}
