package dev.sputnik.radio

private const val INVALID = "<invalid address>"
private val address = Regex("""([A-Za-z][A-Za-z0-9+.-]*)://([^/?#\s]*)(/[^?#\s]*)?(\?[^#\s]*)?(#\S*)?""")
private val host = Regex("""([A-Za-z0-9.-]+|\[[0-9A-Fa-f:.]+])(:\d{1,5})?""")
private val token = Regex("[A-Za-z0-9_-]{16,}")
private val signed = Regex("""[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}""")

private fun secret(segment: String) = '=' in segment || token.containsMatchIn(segment) || signed.matches(segment)

/** Drops credentials, query and fragment and masks path segments that look like tokens; never echoes malformed input. */
fun redactUrl(url: String): String {
    val (scheme, authority, path) = address.matchEntire(url)?.destructured ?: return INVALID
    val server = authority.substringAfterLast('@')
    if (!host.matches(server)) return INVALID
    return "${scheme.lowercase()}://$server" + path.split('/').joinToString("/") { if (secret(it)) "…" else it }
}

data class Report(
    val app: String,
    val android: String,
    val locale: String,
    val network: String,
    val failure: Failure?,
    val codec: String?,
    val kbps: Int?,
    val stream: String?,
    val technical: Technical = Technical(),
)

fun Report.text(): String = listOf(
    "app" to app,
    "android" to android,
    "locale" to locale,
    "network" to network,
    "failure" to failure?.name,
    "codec" to codec,
    "kbps" to kbps?.toString(),
    "stream" to stream?.let(::redactUrl),
    "format" to technical.format,
    "channels" to technical.channels?.toString(),
    "sample rate" to technical.sampleRate?.let { "$it Hz" },
    "buffered" to technical.bufferedMs?.let { "${it / 1000}.${it % 1000 / 100} s" },
    "stalls" to technical.stalls?.toString(),
    "last switch" to technical.lastSwitch?.name,
    "buffer profile" to technical.buffer?.name,
).filter { it.second != null }.joinToString("\n") { "${it.first}: ${it.second}" }
