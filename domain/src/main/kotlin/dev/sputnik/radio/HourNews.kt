package dev.sputnik.radio

/** The listener's wish to hear the news on the hour: on which station and for how long. */
data class NewsWish(val on: Boolean = false, val station: Station? = null, val minutes: Int = 5) {
    val ready: Boolean get() = on && station != null
}

/**
 * Decides when to go to the news and when to come back. [home] is the station the listener was with; while it is
 * set, the news are on. Every change of station by the listener ends it without coming back.
 */
class HourNews {
    var home: Station? = null
        private set
    var untilMs: Long? = null
        private set
    private var lastHour = -1L

    /** The station to go to now, or null. [localMs] is the time on the wall clock, [playing] the station that is on. */
    fun due(localMs: Long, wish: NewsWish, playing: Station?): Station? {
        val news = wish.station
        val hour = localMs.floorDiv(HOUR_MS)
        if (!wish.ready || news == null || playing == null || home != null || playing.id == news.id) return null
        if (localMs.mod(HOUR_MS) >= LATEST_MS || hour == lastHour) return null
        lastHour = hour
        home = playing
        untilMs = hour * HOUR_MS + wish.minutes * 60_000L
        return news
    }

    /** The station to come back to when the news are over, or null. */
    fun over(localMs: Long, failed: Boolean): Station? {
        val back = home ?: return null
        if (!failed && localMs < (untilMs ?: 0)) return null
        end()
        return back
    }

    fun longer(minutes: Int) { untilMs = untilMs?.plus(minutes * 60_000L) }

    fun end() {
        home = null
        untilMs = null
    }

    private companion object {
        const val HOUR_MS = 3_600_000L

        /** Someone who starts listening a little after the hour has missed the beginning and is left alone. */
        const val LATEST_MS = 30_000L
    }
}
