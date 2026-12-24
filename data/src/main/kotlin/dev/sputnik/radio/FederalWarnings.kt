package dev.sputnik.radio

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.IOException
import java.time.OffsetDateTime

private const val PORTAL = "https://warnung.bund.de/api31"

/**
 * The federal warning portal, the same source the NINA app reads: civil protection (MoWaS), weather service, high water
 * and police in one list per district. It needs no key. The interface is public but not promised to stay as it is,
 * so anything unexpected counts as "not reachable" and never as "no warnings".
 */
class FederalWarnings(private val load: (String) -> String = ::fetch) : WarningSource {
    override fun current(district: District): List<OfficialWarning> {
        val list = parsed(load("$PORTAL/dashboard/${district.key}0000000.json")) { it.asJsonArray }
        return list.map { entry -> parsed(entry.toString()) { it.asJsonObject }.toWarning() ?: throw IOException("Unexpected warning") }
    }

    override fun text(id: String, language: String): WarningText {
        if (!Regex("[A-Za-z0-9._-]+").matches(id)) throw IOException("Unexpected warning id")
        val infos = parsed(load("$PORTAL/warnings/$id.json")) { it.asJsonObject.get("info") as JsonArray }.map { it.asJsonObject }
        // "de-LS" is easy language and a separate text; the plain language tags are what the reader expects.
        fun of(wanted: String) = infos.firstOrNull { it.word("language") == wanted } ?: infos.firstOrNull { it.word("language").startsWith("$wanted-") && it.word("language") != "de-LS" }
        val info = of(language) ?: of("de") ?: infos.firstOrNull() ?: throw IOException("Warning without text")
        val sender = info.word("senderName").ifEmpty {
            (info.get("parameter") as? JsonArray)?.map { it.asJsonObject }?.firstOrNull { it.word("valueName") == "sender_langname" }?.word("value").orEmpty()
        }
        return WarningText(plainText(info.word("headline")), plainText(info.word("description")), plainText(info.word("instruction")), sender)
    }

    private fun JsonObject.toWarning(): OfficialWarning? {
        val data = (get("payload") as? JsonObject)?.get("data") as? JsonObject ?: return null
        val titles = (get("i18nTitle") as? JsonObject)?.entrySet().orEmpty().filter { it.value.isJsonPrimitive }.associate { it.key to it.value.asString.trim() }
        return OfficialWarning(
            id = word("id").ifEmpty { return null },
            headlines = titles.filterValues(String::isNotEmpty).ifEmpty { mapOf("de" to data.word("headline").ifEmpty { return null }) },
            severity = Severity.entries.firstOrNull { it.name.equals(data.word("severity"), ignoreCase = true) } ?: Severity.UNKNOWN,
            provider = data.word("provider"),
            allClear = data.word("msgType").equals("Cancel", ignoreCase = true),
            sentAt = moment(word("sent")), expiresAt = moment(word("expires")),
        )
    }
}

private fun JsonObject.word(key: String): String = get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

private fun moment(text: String): Long? = runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()

private fun <T> parsed(text: String, read: (com.google.gson.JsonElement) -> T): T = try {
    read(JsonParser.parseString(text))
} catch (e: JsonParseException) {
    throw IOException(e)
} catch (e: IllegalStateException) {
    throw IOException(e)
} catch (e: ClassCastException) {
    throw IOException(e)
} catch (e: NullPointerException) {
    throw IOException(e)
}

private fun plainText(html: String): String = html.replace(Regex("(?i)<br\\s*/?>|</p>"), "\n").replace(Regex("<[^>]*>"), "")
    .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
    .replace(Regex("\n{3,}"), "\n\n").trim()
