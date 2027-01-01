package dev.sputnik.radio

import android.content.Context

/** One line that says what the player is doing, as a string resource and its optional number. */
data class Status(val text: Int, val argument: Int? = null)

private val Failure.explanation get() = when (this) {
    Failure.OFFLINE -> R.string.offline
    Failure.TIMEOUT -> R.string.failure_timeout
    Failure.CERTIFICATE -> R.string.failure_certificate
    Failure.UNSUPPORTED -> R.string.failure_unsupported
    Failure.REFUSED -> R.string.failure_refused
    Failure.REGION -> R.string.failure_region
    Failure.PLAIN_OFF -> R.string.failure_plain_off
    Failure.UNKNOWN -> R.string.error
}

/** Sound is really coming out: playing, not still connecting, and nothing went wrong. */
internal val Playback.onAir get() = active && !buffering && !failed

internal val Playback.failed get() = blocked != null || failure != null || error

/** Paused or loading: worth a word, but nothing the listener has to do anything about. */
internal val Playback.resting get() = !onAir && !failed && retry == null

internal val Playback.status: Status
    get() = when (blocked) {
        Block.OFFLINE -> Status(R.string.offline)
        Block.WIFI_ONLY -> Status(R.string.blocked_wifi)
        Block.ROAMING -> Status(R.string.blocked_roaming)
        Block.LIMIT -> Status(R.string.blocked_limit)
        Block.MANUAL -> Status(R.string.blocked_manual)
        Block.DATA_LIMIT -> Status(R.string.blocked_data)
        null -> when {
            retry != null -> Status(R.string.reconnecting, retry)
            failure != null -> Status(failure.explanation)
            error -> Status(R.string.error)
            !active -> Status(R.string.paused)
            buffering -> Status(R.string.buffering)
            dataWarning -> Status(R.string.data_limit_passed)
            else -> Status(R.string.live)
        }
    }

internal fun Status.text(context: Context): String =
    if (argument == null) context.getString(text) else context.getString(text, argument)
