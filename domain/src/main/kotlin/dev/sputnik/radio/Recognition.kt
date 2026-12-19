package dev.sputnik.radio

private const val KEEP_RECOGNIZED_MS = 4 * 60_000L
private val link = Regex("""https?://\S+""")
private val phrases = listOf(
    Regex("""I used Shazam to discover (.+) by (.+?)\.?$""", RegexOption.IGNORE_CASE),
    Regex("""Ich habe Shazam benutzt, um (.+) von (.+?) zu entdecken\.?$""", RegexOption.IGNORE_CASE),
    Regex("""Я использую Shazam, чтобы открыть для себя (.+) от (.+?)\.?$""", RegexOption.IGNORE_CASE),
)

/**
 * A song named by a recognition app's notification: the song in the first line, the artist in the second.
 * Its own status lines ("Tap to Shazam", "Listening…") carry the app's name or no second line and are not songs.
 */
fun recognizedTrack(title: String?, text: String?, appName: String = "shazam"): Track? {
    val song = title.orEmpty().trim()
    val artist = text.orEmpty().trim()
    if (song.isEmpty() || artist.isEmpty()) return null
    if (appName in song.lowercase() || appName in artist.lowercase()) return null
    if (song.endsWith("…") || song.endsWith("...") || artist.endsWith("…") || artist.endsWith("...")) return null
    return Track(artist, song)
}

/** A song shared from the recognition app as text. Unknown wordings keep the whole sentence as the title. */
fun sharedTrack(shared: String): Track? {
    if ("shazam.com" !in shared.lowercase()) return null
    val sentence = shared.replace(link, "").replace(Regex("\\s+"), " ").trim()
    if (sentence.isEmpty()) return null
    phrases.firstNotNullOfOrNull { it.find(sentence) }?.let { return Track(it.groupValues[2].trim(), it.groupValues[1].trim()) }
    return Track(null, sentence)
}

/** A recognized song is a snapshot: on a station without titles nobody says when it ends, so it is shown for a while only. */
fun recognitionExpired(recognizedAt: Long, now: Long): Boolean = now - recognizedAt >= KEEP_RECOGNIZED_MS
