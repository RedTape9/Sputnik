package dev.sputnik.radio

/** What a station's own website says about it and the picture it shows of itself; either may be missing. */
data class StationPage(val about: String = "", val picture: String = "")

/** Looks at stations' own websites. */
interface StationPages {
    /** The listener's switch: off, no website is asked and nothing from one is shown. */
    var asking: Boolean

    /** What is known without asking anyone. */
    fun known(station: Station): StationPage?

    /** Asks the website when nothing is known yet; null when it cannot be reached or may not be asked. */
    fun page(station: Station): StationPage?
}

object NoStationPages : StationPages {
    override var asking = false
    override fun known(station: Station): StationPage? = null
    override fun page(station: Station): StationPage? = null
}

private val tag = Regex("<[^>]*>")
private val space = Regex("[\\s\\u00A0\\u200B]+")
private val address = Regex("(?i)\\b(?:https?://|www\\.)\\S+")
private val numbered = Regex("&#(x[0-9a-fA-F]{1,6}|[0-9]{1,7});")
private val named = mapOf(
    "&quot;" to "\"", "&apos;" to "'", "&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&ndash;" to "–", "&mdash;" to "—", "&hellip;" to "…",
    "&auml;" to "ä", "&ouml;" to "ö", "&uuml;" to "ü", "&Auml;" to "Ä", "&Ouml;" to "Ö", "&Uuml;" to "Ü", "&szlig;" to "ß", "&eacute;" to "é",
    "&laquo;" to "«", "&raquo;" to "»", "&bdquo;" to "„", "&ldquo;" to "“", "&rdquo;" to "”", "&rsquo;" to "’", "&amp;" to "&",
)

/** Text as people read it: signs written as codes become the signs. */
fun readable(text: String): String {
    var plain = numbered.replace(text) { found ->
        val code = found.groupValues[1].let { if (it.startsWith("x")) it.drop(1).toInt(16) else it.toInt() }
        if (Character.isValidCodePoint(code) && !Character.isISOControl(code)) String(Character.toChars(code)) else " "
    }
    named.forEach { (code, sign) -> plain = plain.replace(code, sign) }
    return plain
}

private const val LONGEST = 600

/** A description without markup and web addresses, ending with a whole sentence or word where it is too long. */
fun aboutText(raw: String): String {
    val plain = readable(readable(raw).replace(tag, " ")).replace(address, " ").replace(space, " ").trim(' ', '-', '–', '|', '▶', '•', '*')
    if (plain.length <= LONGEST) return plain
    val part = plain.take(LONGEST)
    val sentence = part.lastIndexOfAny(charArrayOf('.', '!', '?'))
    return if (sentence > LONGEST / 2) part.take(sentence + 1) else part.substringBeforeLast(' ') + " …"
}

/** Words that give away a legal notice, a notice of the web server or a page that is not there. */
private val unfit = listOf(
    "datenschutz", "cookie", "impressum", "privacy policy", "javascript", "access denied", "forbidden", "not found", "captcha", "cloudflare",
    "under construction", "wordpress", "персональных данных", "страница не найдена", "доступ запрещ", "lorem ipsum",
)
private const val SHORTEST = 25

private val meta = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
private fun attribute(name: String) = Regex("\\b$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)
private val content = attribute("content")
private val names = listOf(attribute("property"), attribute("name"))

private fun Regex.valueIn(text: String): String? = find(text)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }

/** Reads what a website says about itself to those who link to it. [base] is where it was found. */
fun parseStationPage(html: String, base: String): StationPage {
    val said = meta.findAll(html).mapNotNull { found ->
        val key = names.firstNotNullOfOrNull { it.valueIn(found.value) }?.lowercase() ?: return@mapNotNull null
        content.valueIn(found.value)?.let { key to it }
    }.toList()
    fun first(vararg keys: String, fits: (String) -> Boolean): String =
        keys.firstNotNullOfOrNull { key -> said.firstOrNull { it.first == key && fits(it.second) }?.second }.orEmpty()
    val about = first("og:description", "description", "twitter:description") { text -> aboutText(text).let { it.length >= SHORTEST && unfit.none { word -> it.contains(word, true) } } }
    val picture = first("og:image:secure_url", "og:image", "twitter:image") { it.isNotBlank() }
    val whole = runCatching { java.net.URI(base).resolve(readable(picture.trim()).replace(" ", "%20")).toString() }.getOrNull()
    return StationPage(aboutText(about), whole?.takeIf { picture.isNotBlank() && it.startsWith("https://", true) }.orEmpty())
}

/** The few words shown for a station when its website tells nothing: what it plays and where it comes from. */
fun Station.inShort(): String = listOf(
    tags.take(3).joinToString(", ") { it.replaceFirstChar(Char::uppercase) }, listOf(place, country).firstOrNull(String::isNotBlank).orEmpty(),
).filter(String::isNotBlank).joinToString(", ")
