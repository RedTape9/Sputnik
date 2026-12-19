package dev.sputnik.radio

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.net.URL
import java.time.Instant

private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
private const val MOST_LISTENED = "hidebroken=true&order=clickcount&reverse=true"

/** [plain] says whether the listener currently allows unencrypted http streams; without it only https is asked for. */
class RadioBrowser(
    private val plain: () -> Boolean = { false },
    private val load: (String) -> String = ::fetch,
) : StationDirectory, StationLookup {
    private val hosts = listOf("de1", "de2", "fi1").shuffled()

    override fun search(query: String): List<Station> =
        stations("name=${URLEncoder.encode(query.trim(), "UTF-8")}&${mostListened()}&limit=100")

    override fun popular(country: String?): List<Station> {
        val code = country?.trim()?.uppercase().orEmpty()
        val place = if (code.isEmpty()) "" else "countrycode=${URLEncoder.encode(code, "UTF-8")}&"
        return stations("$place${mostListened()}&limit=300")
    }

    /** Only well-formed ids reach the address, so a shared text cannot steer the request anywhere else. */
    override fun byId(id: String): Station? =
        if (uuid.matches(id)) rows("byuuid/$id").firstOrNull() else null

    private fun mostListened() = if (plain()) MOST_LISTENED else "$MOST_LISTENED&is_https=true"

    private fun stations(params: String): List<Station> = rows("search?$params")

    /** Asks the mirrors in turn; only when all of them fail is the directory reported as unavailable. */
    private fun rows(path: String): List<Station> {
        var failure: IOException? = null
        val open = plain()
        for (host in hosts) {
            try {
                val json = load("https://$host.api.radio-browser.info/json/stations/$path")
                val rows = JsonParser.parseString(json)
                if (!rows.isJsonArray) throw IOException("Invalid station list")
                return rows.asJsonArray.mapNotNull { row ->
                    if (row.isJsonObject) row.asJsonObject.toStation(open) else null
                }.distinctBy { it.id }
            } catch (e: JsonParseException) {
                failure = IOException(e)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw IOException("No available directory mirror", failure)
    }
}

private fun JsonObject.text(key: String) =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

private fun JsonObject.toStation(plain: Boolean): Station? {
    val id = text("stationuuid")
    val name = text("name")
    if (id.isEmpty() || name.isEmpty()) return null
    // A secure address wins; an unencrypted one is taken only for a listener who allows it.
    val addresses = listOf(text("url_resolved"), text("url"))
    val url = addresses.firstOrNull(::isSecureStream)
        ?: addresses.firstOrNull { plain && isWebStream(it) } ?: return null
    val rate = text("bitrate").toIntOrNull()?.takeIf { it > 0 }
    val codec = text("codec").uppercase().takeUnless { it == "UNKNOWN" }.orEmpty()
    val stream = Stream(url, codec, rate, hls = text("hls") == "1")
    return Station(
        id, name, text("countrycode").uppercase(), text("languagecodes"), listOf(stream),
        tags = text("tags").split(',').map { it.trim().lowercase() }.filter(String::isNotEmpty).distinct(),
        place = text("state"),
        popularity = text("clickcount").toIntOrNull()?.takeIf { it > 0 },
        checkedAt = runCatching { Instant.parse(text("lastcheckoktime_iso8601")).toEpochMilli() }.getOrNull(),
        logo = text("favicon").takeIf(::isSecureStream).orEmpty(),
        homepage = text("homepage").takeIf(::isSecureStream).orEmpty(),
        changedAt = runCatching { Instant.parse(text("lastchangetime_iso8601")).toEpochMilli() }.getOrNull(),
    )
}

internal fun isSecureStream(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    return uri.scheme.equals("https", true) && uri.host != null && uri.userInfo == null
}

/** A stream address a stored or listed station may carry: http or https, with a host and without credentials. */
internal fun isWebStream(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val web = uri.scheme.equals("https", true) || uri.scheme.equals("http", true)
    return web && uri.host != null && uri.userInfo == null
}

internal fun fetch(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    return try {
        connection.connectTimeout = 4000
        connection.readTimeout = 6000
        connection.setRequestProperty("User-Agent", "SputnikAndroid/0.1 (https://github.com/RedTape9/Sputnik)")
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
