package dev.sputnik.radio

private val directoryId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

private val sharedLink = Regex("""radio-browser\.info/history/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})""")

/** The directory id inside a shared text or link, as [shareText] writes it. Anything else is not a station link. */
fun sharedStationId(text: String): String? = sharedLink.find(text.lowercase())?.groupValues?.get(1)

/**
 * Text for sharing a station, or null when it must stay private. Stations the listener added by address are
 * never shared, and a stream address is passed on only when it carries no query, credentials or key-like part.
 */
fun shareText(station: Station): String? {
    if (station.isCustom) return null
    val link = when {
        directoryId.matches(station.id) -> "https://www.radio-browser.info/history/${station.id}"
        else -> station.streams.map { it.url }.firstOrNull { redactUrl(it) == it }
    }
    return listOfNotNull(station.name, link).joinToString("\n")
}
