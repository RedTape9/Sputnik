package dev.sputnik.radio

/** A German district or independent town; [key] is the first five digits of its official regional key. */
data class District(val key: String, val name: String)

/** One district per line: key, semicolon, name. Anything else is skipped. */
fun parseDistricts(text: String): List<District> = text.lineSequence().mapNotNull { line ->
    val (key, name) = line.trim().split(';', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
    if (key.length == 5 && key.all(Char::isDigit) && name.isNotBlank()) District(key, name) else null
}.toList()

/** Districts whose name contains [words]; names that begin with them come first. */
fun List<District>.named(words: String): List<District> {
    val wanted = words.trim()
    if (wanted.isEmpty()) return this
    return filter { it.name.contains(wanted, ignoreCase = true) }.sortedBy { !it.name.startsWith(wanted, ignoreCase = true) }
}

enum class Severity { EXTREME, SEVERE, MODERATE, MINOR, UNKNOWN }

/** A warning as the authorities publish it. [headlines] holds their own wording by language. */
data class OfficialWarning(
    val id: String,
    val headlines: Map<String, String>,
    val severity: Severity = Severity.UNKNOWN,
    /** The system it came through, such as MOWAS for civil protection or DWD for the weather. */
    val provider: String = "",
    val allClear: Boolean = false,
    val sentAt: Long? = null,
    val expiresAt: Long? = null,
) {
    /** The wording for [language], or the German original when the authorities have none. */
    fun headline(language: String): String = headlines[language] ?: headlines["de"] ?: headlines.values.firstOrNull().orEmpty()

    /**
     * Whether it is worth interrupting someone: everything from civil protection and police, but weather and
     * high water only from "severe" on. There are too many mild ones, and who is disturbed too often stops looking.
     */
    val pressing: Boolean
        get() = !allClear && (severity <= Severity.SEVERE || provider.uppercase() !in setOf("DWD", "LHP"))
}

/** What the authorities say in full, unchanged except for the markup of their web pages. */
data class WarningText(val headline: String, val description: String, val instruction: String = "", val sender: String = "")

/** The ones in force, the gravest first; an all-clear stands last. */
fun List<OfficialWarning>.inForce(now: Long): List<OfficialWarning> =
    filter { it.expiresAt == null || it.expiresAt > now }.sortedWith(compareBy({ it.allClear }, { it.severity }, { -(it.sentAt ?: 0) }))

interface WarningSource {
    fun current(district: District): List<OfficialWarning>
    fun text(id: String, language: String): WarningText
}
