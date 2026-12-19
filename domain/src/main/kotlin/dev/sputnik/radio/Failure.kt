package dev.sputnik.radio

enum class Failure(val retryable: Boolean, val canSwitchStream: Boolean) {
    OFFLINE(true, false),
    TIMEOUT(true, true),
    CERTIFICATE(false, true),
    UNSUPPORTED(false, true),
    REFUSED(true, true),
    REGION(false, false),
    /** An unencrypted stream while the listener has such streams switched off; a secure mirror may still play. */
    PLAIN_OFF(false, true),
    UNKNOWN(true, true),
}

enum class Fault { NETWORK, TIMEOUT, TLS, HTTP_STATUS, FORMAT, PLAIN_REFUSED, OTHER }

data class Signal(val fault: Fault, val httpStatus: Int? = null, val online: Boolean = true)

/** A status only counts when the server actually answered; without internet every remaining fault is OFFLINE. */
fun classify(signal: Signal): Failure = when {
    signal.fault == Fault.PLAIN_REFUSED -> Failure.PLAIN_OFF
    signal.fault == Fault.TLS -> Failure.CERTIFICATE
    signal.fault == Fault.FORMAT -> Failure.UNSUPPORTED
    !signal.online -> Failure.OFFLINE
    signal.fault == Fault.HTTP_STATUS -> when (signal.httpStatus) {
        415 -> Failure.UNSUPPORTED
        451 -> Failure.REGION
        408, 504 -> Failure.TIMEOUT
        in 400..599 -> Failure.REFUSED
        else -> Failure.UNKNOWN
    }
    signal.fault == Fault.OTHER -> Failure.UNKNOWN
    else -> Failure.TIMEOUT
}
