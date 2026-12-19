package dev.sputnik.radio

import java.io.StringReader
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Address of a broadcaster's RadioDNS service information file and the country it serves. */
data class Feed(val url: String, val country: String)

private val codecs = mapOf(
    "audio/mpeg" to "MP3", "audio/mp3" to "MP3", "audio/aac" to "AAC", "audio/aacp" to "AAC+",
    "audio/ogg" to "OGG", "application/ogg" to "OGG", "audio/opus" to "OPUS", "audio/flac" to "FLAC",
)
private val playlists = setOf("audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl")

/**
 * Reads ETSI TS 102 818 service information. Anything that is not such a file yields no stations.
 * Unencrypted streams are listed only when [plain] says the listener allows them.
 */
fun parseServiceInformation(xml: String, feed: Feed, plain: Boolean = false): List<Station> = runCatching {
    val root = parser().parse(InputSource(StringReader(xml.trim()))).documentElement
    if (root.localName != "serviceInformation") return emptyList()
    val language = root.getAttribute("xml:lang").substringBefore('-').lowercase()
    root.descendants("service").mapNotNull { it.toStation(feed, language) }.distinctBy { it.id }.permitted(plain)
}.getOrDefault(emptyList())

/** Doctype declarations are refused so that a file cannot pull in local or remote entities. */
private fun parser() = DocumentBuilderFactory.newInstance().apply {
    isNamespaceAware = true
    isExpandEntityReferences = false
    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
}.newDocumentBuilder().apply { setErrorHandler(null) }

private fun Element.descendants(name: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", name)
    return (0 until nodes.length).map { nodes.item(it) as Element }
}

private fun Element.text(name: String) = descendants(name).firstOrNull()?.textContent?.trim().orEmpty()

private fun Element.toStation(feed: Feed, language: String): Station? {
    val name = listOf("longName", "mediumName", "shortName").map(::text).firstOrNull(String::isNotEmpty) ?: return null
    val streams = descendants("bearer").mapNotNull { it.toStream() }
    if (streams.isEmpty()) return null
    val tags = descendants("genre").map { it.textContent.trim().lowercase() }.filter(String::isNotEmpty).distinct()
    return Station(OFFICIAL + key(feed, name), name, feed.country.uppercase(), language, streams, tags, logo = logo())
}

private const val LIST_LOGO = 128

/** The square picture closest to the size shown in lists, from a secure address. */
private fun Element.logo(): String =
    descendants("multimedia")
        .filter { isSecureStream(it.getAttribute("url")) && it.getAttribute("width") == it.getAttribute("height") }
        .minByOrNull { kotlin.math.abs((it.getAttribute("width").toIntOrNull() ?: 0) - LIST_LOGO) }
        ?.getAttribute("url").orEmpty()

/** The RadioDNS identifier is stable across renames; without one the feed host and name identify the service. */
private fun Element.key(feed: Feed, name: String): String {
    val identity = descendants("radiodns").firstOrNull()
    val domain = identity?.getAttribute("fqdn").orEmpty()
    val service = identity?.getAttribute("serviceIdentifier").orEmpty()
    return if (domain.isNotEmpty() && service.isNotEmpty()) "$domain/$service".lowercase()
    else "${URI(feed.url).host}/$name".lowercase()
}

private fun Element.toStream(): Stream? {
    val url = getAttribute("id").takeIf(::isWebStream) ?: return null
    val type = getAttribute("mimeValue").lowercase()
    return Stream(url, codecs[type].orEmpty(), getAttribute("bitrate").toIntOrNull()?.takeIf { it > 0 }, type in playlists)
}
