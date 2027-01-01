package dev.sputnik.radio

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.IOException
import java.io.StringReader
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

private const val APPLE = "https://itunes.apple.com"
private const val RESULTS = 40
private const val CHART = 30
private const val LONG_CHART = 100
private const val BREATHER_MS = 800L
private const val ATTEMPTS = 3
private const val EPISODES = 300
private const val SUMMARY = 600

/**
 * Shows come from Apple's public podcast catalog, which needs no key and no account: a search, the chart of a
 * country, and for each show the address of its feed. Episodes are then read from the show's own feed.
 * [plain] says whether the listener allows unencrypted addresses; without it only https feeds and audio are used.
 */
class PodcastDirectory(
    private val plain: () -> Boolean = { false },
    private val pause: () -> Unit = { Thread.sleep(BREATHER_MS) },
    private val load: (String) -> String = ::fetch,
) : PodcastCatalog {
    override fun search(term: String, country: String): List<Podcast> {
        val wanted = term.trim()
        if (wanted.isEmpty()) return emptyList()
        val query = "media=podcast&entity=podcast&limit=$RESULTS&country=${region(country)}&term=${URLEncoder.encode(wanted, "UTF-8")}"
        return shows(json(ask("$APPLE/search?$query")))
    }

    /** The chart names the shows; their feeds are asked for in one second request. */
    override fun top(country: String): List<Podcast> = ranked(entries(country, "limit=$CHART"))

    /** Asked quickly one after the other, Apple now and then hands out an empty chart; a moment later it is there. */
    override fun top(country: String, genre: Genre?): List<Podcast> {
        val wanted = "limit=$LONG_CHART" + genre?.let { "/genre=${it.id}" }.orEmpty()
        return ranked(entries(country, wanted).ifEmpty { pause(); entries(country, wanted) })
    }

    /** Apple refuses a request now and then for no reason and answers the same one a second later. Without a connection asking again is no use. */
    private fun ask(url: String): String {
        repeat(ATTEMPTS - 1) {
            try {
                return load(url)
            } catch (e: UnknownHostException) {
                throw e
            } catch (_: IOException) {
                pause()
            }
        }
        return load(url)
    }

    private fun entries(country: String, wanted: String): List<JsonElement> =
        json(ask("$APPLE/${region(country).lowercase()}/rss/toppodcasts/$wanted/json")).obj("feed")?.get("entry")?.let { if (it.isJsonArray) it.asJsonArray.toList() else listOf(it) }.orEmpty()

    private fun ranked(entries: List<JsonElement>): List<Podcast> {
        val ids = entries.mapNotNull { it.asObject()?.obj("id")?.obj("attributes")?.text("im:id")?.takeIf { id -> id.all(Char::isDigit) } }
        if (ids.isEmpty()) return emptyList()
        val known = shows(json(ask("$APPLE/lookup?id=${ids.joinToString(",")}"))).associateBy { it.id }
        // The chart itself tells what each show is about, so nobody else has to be asked for it.
        val about = entries.mapNotNull { it.asObject() }.associate { it.obj("id")?.obj("attributes")?.text("im:id").orEmpty() to aboutText(it.obj("summary")?.text("label").orEmpty()) }
        return ids.mapNotNull(known::get).map { it.copy(about = about[it.id].orEmpty()) }
    }

    override fun episodes(podcast: Podcast): List<Episode> = feed(podcast).episodes

    override fun feed(podcast: Podcast): ShowFeed {
        val open = plain()
        if (!isWebStream(podcast.feed) || (!open && !isSecureStream(podcast.feed))) throw IOException("Feed address is not allowed")
        val xml = load(podcast.feed)
        return ShowFeed(parseShowAbout(xml).ifEmpty { podcast.about }, parsePodcastFeed(xml, open))
    }

    override fun transcript(episode: Episode): Transcript {
        val open = plain()
        val source = bestTranscript(episode.transcripts.filter { isSecureStream(it.url) || (open && isWebStream(it.url)) }) ?: return Transcript()
        val text = load(source.url)
        return when (source.format) {
            TranscriptFormat.VTT, TranscriptFormat.SRT -> parseCues(text)
            TranscriptFormat.JSON -> parseJsonTranscript(text)
            TranscriptFormat.HTML -> parseHtmlTranscript(text)
            TranscriptFormat.TEXT -> parsePlainTranscript(text)
        }
    }

    private fun shows(answer: JsonObject): List<Podcast> {
        val open = plain()
        return answer.get("results")?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty().mapNotNull { it.asObject()?.toPodcast(open) }.distinctBy { it.id }
    }
}

private fun region(country: String) = country.trim().uppercase().takeIf { it.length == 2 && it.all(Char::isLetter) } ?: "US"

private fun json(text: String): JsonObject = try {
    JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject ?: throw IOException("Unexpected answer")
} catch (e: JsonParseException) {
    throw IOException(e)
}

private fun JsonElement.asObject(): JsonObject? = takeIf { it.isJsonObject }?.asJsonObject
private fun JsonObject.obj(key: String): JsonObject? = get(key)?.asObject()
private fun JsonObject.text(key: String): String = get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

private fun JsonObject.toPodcast(plain: Boolean): Podcast? {
    val id = text("collectionId").takeIf { it.isNotEmpty() } ?: return null
    val title = text("collectionName").takeIf { it.isNotEmpty() } ?: return null
    // A show without a feed cannot be listened to here; neither can one whose feed the listener's rules exclude.
    val feed = text("feedUrl").takeIf { isSecureStream(it) || (plain && isWebStream(it)) } ?: return null
    val artwork = listOf("artworkUrl600", "artworkUrl100").map(::text).firstOrNull(::isSecureStream).orEmpty()
    val genres = get("genreIds")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { runCatching { it.asInt }.getOrNull() }.orEmpty().toSet()
    return Podcast(id, title, text("artistName"), feed, artwork, genres = genres)
}

/** Reads the episodes of an RSS feed, newest first as feeds list them. Anything that is not such a feed yields none. */
fun parsePodcastFeed(xml: String, plain: Boolean = false): List<Episode> = runCatching {
    val root = feedRoot(xml)
    val items = root.getElementsByTagName("item")
    (0 until minOf(items.length, EPISODES)).mapNotNull { (items.item(it) as? Element)?.toEpisode(plain) }.distinctBy { it.id }
}.getOrDefault(emptyList())

/** What a show says about itself, cut to a readable length; empty when the feed says nothing. */
fun parseShowAbout(xml: String): String = runCatching {
    // Only the part before the episodes counts, and it is a fraction of a large feed.
    val head = xml.trim().substringBefore("<item>").substringBefore("<item ")
    val channel = feedRoot(if (head.length == xml.trim().length) head else "$head</channel></rss>").child("channel")
    listOf("summary", "description").map { channel?.childText(it).orEmpty() }.maxByOrNull(String::length).orEmpty().let(::aboutText)
}.getOrDefault("")

private fun feedRoot(xml: String): Element {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        // No outside entities: a feed is somebody else's file and must not make the app read others.
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
    }
    return factory.newDocumentBuilder().apply { setErrorHandler(null) }.parse(InputSource(StringReader(xml.trim()))).documentElement
}

private fun Element.child(name: String): Element? {
    var node = firstChild
    while (node != null) {
        if (node is Element && (node.localName ?: node.nodeName) == name) return node
        node = node.nextSibling
    }
    return null
}

/**
 * JSON texts come in two shapes: the podcast namespace's "segments" with startTime, body and speaker,
 * and a bare list with start and text, as large hosts publish it. Times are seconds in both.
 */
fun parseJsonTranscript(json: String): Transcript = runCatching {
    val root = JsonParser.parseString(json.removePrefix("\uFEFF"))
    val pieces = (if (root.isJsonArray) root.asJsonArray else root.asJsonObject.getAsJsonArray("segments")).mapNotNull { entry ->
        val piece = entry.asObject() ?: return@mapNotNull null
        val said = piece.text("body").ifEmpty { piece.text("text") }.replace(Regex("\\s+"), " ")
        val start = piece.text("startTime").ifEmpty { piece.text("start") }.toDoubleOrNull()
        if (said.isEmpty()) null else TranscriptLine(start?.let { (it * 1000).toLong() }, said, piece.text("speaker"))
    }
    Transcript(joined(pieces))
}.getOrDefault(Transcript())

private fun Element.transcripts(plain: Boolean): List<TranscriptSource> {
    val found = mutableListOf<TranscriptSource>()
    var node = firstChild
    while (node != null) {
        if (node is Element && (node.localName ?: node.nodeName) == "transcript") {
            val url = node.getAttribute("url").trim()
            if (isSecureStream(url) || (plain && isWebStream(url))) found += TranscriptSource(url, node.getAttribute("type").trim().lowercase(), node.getAttribute("language").trim())
        }
        node = node.nextSibling
    }
    return found
}

private fun Element.childText(name: String): String = child(name)?.textContent?.trim().orEmpty()

private fun Element.toEpisode(plain: Boolean): Episode? {
    val enclosure = child("enclosure") ?: return null
    val audio = enclosure.getAttribute("url").trim().takeIf { isSecureStream(it) || (plain && isWebStream(it)) } ?: return null
    val title = childText("title").ifEmpty { return null }
    val summary = listOf("summary", "subtitle", "description").map(::childText).firstOrNull(String::isNotEmpty).orEmpty()
    return Episode(
        id = childText("guid").ifEmpty { audio },
        title = title,
        audio = audio,
        publishedAt = published(childText("pubDate")),
        durationMs = parseDuration(childText("duration")),
        summary = summary.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(SUMMARY),
        type = enclosure.getAttribute("type").trim().lowercase(),
        link = childText("link").takeIf(::isSecureStream).orEmpty(),
        transcripts = transcripts(plain),
    )
}

private fun published(text: String): Long? {
    if (text.isEmpty()) return null
    runCatching { return ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
    return runCatching { SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss zzz", Locale.US).parse(text)?.time }.getOrNull()
}

/** What is remembered about podcasts, as text for the device's storage. Damaged or foreign text reads as nothing. */
object PodcastStorage {
    private val gson = Gson()

    fun encode(library: PodcastLibrary): String = gson.toJson(
        Stored(
            library.subscriptions.map { StoredFollow(it.podcast.stored(), it.seenAt) },
            library.progress.map { (key, value) -> StoredProgress(key, value.positionMs, value.durationMs, value.done, value.at) },
            library.started.map { StoredStarted(it.podcast.stored(), it.episode.stored()) },
            library.queue.map { StoredStarted(it.podcast.stored(), it.episode.stored()) },
        ),
    )

    fun decode(text: String): PodcastLibrary = runCatching {
        val stored = gson.fromJson(text, Stored::class.java)
        PodcastLibrary(
            stored.follows.orEmpty().mapNotNull { follow -> follow?.podcast?.podcast()?.let { Subscription(it, follow.seenAt ?: 0) } },
            stored.progress.orEmpty().mapNotNull { p -> p?.key?.takeIf(String::isNotBlank)?.let { it to Progress(p.positionMs ?: 0, p.durationMs, p.done == true, p.at ?: 0) } }.toMap(),
            stored.started.orEmpty().mapNotNull { it?.started() },
            stored.queue.orEmpty().mapNotNull { it?.started() },
        )
    }.getOrDefault(PodcastLibrary())

    /** A plain list of episodes with their shows, for what is kept on the device. */
    fun encodeEpisodes(episodes: List<Started>): String = encode(PodcastLibrary(started = episodes))

    fun decodeEpisodes(text: String): List<Started> = decode(text).started

    private fun Podcast.stored() = StoredPodcast(id, title, author, feed, artwork)
    private fun Episode.stored() = StoredEpisode(id, title, audio, publishedAt, durationMs, summary, type, link, transcripts.map { StoredText(it.url, it.type, it.language) })

    /** Gson bypasses Kotlin null-safety, so stored shapes are nullable and validated before reaching the domain. */
    private class Stored(val follows: List<StoredFollow?>?, val progress: List<StoredProgress?>?, val started: List<StoredStarted?>?, val queue: List<StoredStarted?>?)
    private class StoredFollow(val podcast: StoredPodcast?, val seenAt: Long?)
    private class StoredProgress(val key: String?, val positionMs: Long?, val durationMs: Long?, val done: Boolean?, val at: Long?)
    private class StoredStarted(val podcast: StoredPodcast?, val episode: StoredEpisode?) {
        fun started(): Started? = podcast?.podcast()?.let { show -> episode?.episode()?.let { Started(show, it) } }
    }
    private class StoredPodcast(val id: String?, val title: String?, val author: String?, val feed: String?, val artwork: String?) {
        fun podcast(): Podcast? {
            val address = feed?.takeIf(::isWebStream) ?: return null
            return Podcast(id?.takeIf(String::isNotBlank) ?: return null, title?.takeIf(String::isNotBlank) ?: return null, author.orEmpty(), address, artwork?.takeIf(::isSecureStream).orEmpty())
        }
    }
    private class StoredEpisode(val id: String?, val title: String?, val audio: String?, val publishedAt: Long?, val durationMs: Long?, val summary: String?, val type: String?, val link: String?, val texts: List<StoredText?>?) {
        fun episode(): Episode? {
            val address = audio?.takeIf(::isWebStream) ?: return null
            return Episode(id?.takeIf(String::isNotBlank) ?: return null, title?.takeIf(String::isNotBlank) ?: return null, address, publishedAt, durationMs, summary.orEmpty(), type.orEmpty(), link?.takeIf(::isSecureStream).orEmpty(), texts.orEmpty().mapNotNull { it?.source() })
        }
    }
    private class StoredText(val url: String?, val type: String?, val language: String?) {
        fun source(): TranscriptSource? = url?.takeIf(::isWebStream)?.let { TranscriptSource(it, type.orEmpty(), language.orEmpty()) }
    }
}
