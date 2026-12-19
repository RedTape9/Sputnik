package dev.sputnik.radio

enum class Mode { AUTO, ECONOMY, BEST }
enum class Block { OFFLINE, WIFI_ONLY, ROAMING, LIMIT, MANUAL, DATA_LIMIT }

data class Profile(val mode: Mode = Mode.AUTO, val limit: Int? = null) {
    fun permits(stream: Stream): Boolean {
        // An adaptive playlist can switch to a higher bitrate without a new URL.
        if (limit == null) return true
        return !stream.hls && stream.kbps != null && stream.kbps in 1..limit
    }
}

data class Connection(val wifi: Boolean, val metered: Boolean = false, val roaming: Boolean = false)
data class Selection(val stream: Stream? = null, val blocked: Block? = null)

data class Profiles(
    val wifi: Profile = Profile(),
    val mobile: Profile = Profile(),
    val wifiOnly: Boolean = false,
    val blockRoaming: Boolean = false,
) {
    fun forNetwork(connection: Connection): Profile =
        if (connection.wifi && !connection.metered) wifi else mobile

    fun select(streams: List<Stream>, connection: Connection?, pinned: String? = null): Selection {
        if (connection == null) return Selection(blocked = Block.OFFLINE)
        if (wifiOnly && !connection.wifi) return Selection(blocked = Block.WIFI_ONLY)
        if (blockRoaming && connection.roaming) return Selection(blocked = Block.ROAMING)

        val profile = forNetwork(connection)
        val allowed = streams.filter(profile::permits)
        if (pinned != null) {
            val stream = allowed.find { it.url == pinned } ?: return Selection(blocked = Block.MANUAL)
            return Selection(stream)
        }
        if (allowed.isEmpty()) return Selection(blocked = Block.LIMIT)
        val bestKnown = allowed.maxBy { it.kbps ?: 0 }
        val stream = when (profile.mode) {
            Mode.AUTO -> bestKnown
            Mode.BEST -> allowed.find { it.codec.equals("FLAC", true) } ?: bestKnown
            Mode.ECONOMY -> allowed.minBy { it.kbps ?: Int.MAX_VALUE }
        }
        return Selection(stream)
    }
}

/** Times are monotonic milliseconds. The caller counts only stalls after playback has started. */
class Adaptation {
    private var lastStall: Long? = null
    private var lowered = false
    private var stableSince = 0L

    fun stall(now: Long, allowed: List<Stream>, current: Stream): Stream? {
        stableSince = now
        val previous = lastStall
        lastStall = now
        if (previous == null || now - previous > 30_000) return null
        val rate = current.kbps ?: return null
        val next = allowed.filter { it.kbps != null && it.kbps < rate }.maxByOrNull { it.kbps!! }
        if (next != null) {
            lowered = true
            lastStall = null
        }
        return next
    }

    fun playingSince(now: Long) {
        stableSince = now
    }

    fun recover(now: Long, allowed: List<Stream>, current: Stream): Stream? {
        if (!lowered || now - stableSince < 90_000) return null
        stableSince = now
        val rate = current.kbps ?: return null
        val next = allowed.filter { it.kbps != null && it.kbps > rate }.minByOrNull { it.kbps!! }
        lowered = next != null && allowed.any { (it.kbps ?: 0) > next.kbps!! }
        return next
    }
}

fun adjacent(list: List<Station>, id: String, delta: Int): Station? {
    val index = list.indexOfFirst { it.id == id }
    return if (index < 0) null else list[Math.floorMod(index + delta, list.size)]
}
