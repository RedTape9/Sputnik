package dev.sputnik.radio

import java.time.Duration
import java.time.ZonedDateTime

data class Countdown(val remainingMs: Long, val volume: Float, val expired: Boolean)

/** One deadline shared across station changes. The device clock cannot shorten a running timer. */
class SleepTimer {
    private var deadline: Long? = null

    fun start(now: Long, durationMs: Long) {
        require(durationMs > 0)
        deadline = now + durationMs
    }

    fun extend(durationMs: Long) {
        deadline = deadline?.plus(durationMs)
    }

    fun cancel() {
        deadline = null
    }

    fun read(now: Long): Countdown? {
        val remaining = ((deadline ?: return null) - now).coerceAtLeast(0)
        if (remaining == 0L) cancel()
        return Countdown(remaining, (remaining / 15_000f).coerceAtMost(1f), remaining == 0L)
    }
}

fun delayUntil(now: ZonedDateTime, hour: Int, minute: Int): Long {
    val time = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    return Duration.between(now, if (time > now) time else time.plusDays(1)).toMillis()
}
