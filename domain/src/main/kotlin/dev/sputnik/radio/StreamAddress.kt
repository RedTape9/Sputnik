package dev.sputnik.radio

import java.net.URI

enum class AddressProblem { EMPTY, MALFORMED, SCHEME, CREDENTIALS, INSECURE, TOO_LONG }

private const val MAX_ADDRESS_LENGTH = 2048

/**
 * Null only for an absolute web URL with a host and without credentials.
 * Unencrypted http passes only when the listener allows it with [plain].
 */
fun checkAddress(input: String, plain: Boolean = false): AddressProblem? {
    val address = input.trim()
    if (address.isEmpty()) return AddressProblem.EMPTY
    if (address.length > MAX_ADDRESS_LENGTH) return AddressProblem.TOO_LONG
    val uri = parse(address) ?: return AddressProblem.MALFORMED
    val scheme = uri.scheme?.lowercase() ?: return AddressProblem.MALFORMED
    return when {
        scheme != "http" && scheme != "https" -> AddressProblem.SCHEME
        uri.rawAuthority?.contains('@') == true -> AddressProblem.CREDENTIALS
        uri.host.isNullOrEmpty() -> AddressProblem.MALFORMED
        scheme == "http" && !plain -> AddressProblem.INSECURE
        else -> null
    }
}

/** Absolute http(s) URL of a redirect target or playlist entry, or null when it leaves the web. */
fun resolveReference(base: String, reference: String): String? {
    val target = reference.trim().takeIf { it.isNotEmpty() }?.let(::parse) ?: return null
    val resolved = runCatching { parse(base)?.resolve(target)?.normalize() }.getOrNull() ?: return null
    val web = resolved.scheme.equals("http", true) || resolved.scheme.equals("https", true)
    return resolved.toString().takeIf { web && !resolved.host.isNullOrEmpty() }
}

/** True for an address that travels unencrypted: anyone on the same network can see and alter it. */
fun isPlainAddress(address: String): Boolean = address.trim().startsWith("http://", ignoreCase = true)

/** The stations a listener may play: with plain streams switched off, only what is left of each station's secure streams. */
fun List<Station>.permitted(plain: Boolean): List<Station> = if (plain) this else mapNotNull { station ->
    val secure = station.streams.filterNot { isPlainAddress(it.url) }
    when {
        secure.isEmpty() -> null
        secure.size == station.streams.size -> station
        else -> station.copy(streams = secure)
    }
}

private fun parse(address: String): URI? = runCatching { URI(address) }.getOrNull()
