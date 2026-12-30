package dev.sputnik.radio

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset

private const val HEAD = 256 * 1024
private const val KEPT = 400
private const val DAY = 24 * 60 * 60_000L
private const val FRESH = 14 * DAY
private const val EMPTY_AGAIN = 3 * DAY

/** The beginning of a page: enough for what it says about itself, however large the rest is. */
class PageHead(val text: String, val address: String)

/**
 * What stations' websites say about them, remembered in [file] for two weeks so that a site is not asked again and again.
 * [allowed] is the listener's switch, [plain] says whether unencrypted sites may be asked.
 */
class StationSites(
    private val file: File,
    private val allowed: () -> Boolean = { true },
    private val allow: (Boolean) -> Unit = {},
    private val plain: () -> Boolean = { false },
    private val now: () -> Long = System::currentTimeMillis,
    private val load: (String) -> PageHead = ::fetchHead,
) : StationPages {
    override var asking: Boolean
        get() = allowed()
        set(value) {
            allow(value)
            if (!value) forget()
        }

    private class Kept(val about: String?, val picture: String?, val at: Long)

    private val gson = Gson()
    private val pages: MutableMap<String, Kept> by lazy {
        runCatching { gson.fromJson<Map<String, Kept?>>(file.readText(), object : TypeToken<Map<String, Kept?>>() {}.type) }.getOrNull().orEmpty()
            .mapNotNull { (key, kept) -> kept?.let { key to it } }.toMap(LinkedHashMap())
    }
    private val unreachable = mutableSetOf<String>()

    @Synchronized override fun known(station: Station): StationPage? {
        if (!allowed()) return null
        val kept = pages[station.homepage.trim()] ?: return null
        val page = StationPage(kept.about.orEmpty(), kept.picture.orEmpty())
        return page.takeIf { now() - kept.at < if (it == StationPage()) EMPTY_AGAIN else FRESH }
    }

    override fun page(station: Station): StationPage? {
        known(station)?.let { return it }
        val address = station.homepage.trim()
        if (!allowed() || !(isSecureStream(address) || plain() && isWebStream(address)) || synchronized(this) { address in unreachable }) return null
        val page = try {
            load(address).let { parseStationPage(it.text, it.address) }
        } catch (_: IOException) {
            // Not asked again until the app starts anew.
            synchronized(this) { unreachable += address }
            return null
        }
        keep(address, page)
        return page
    }

    @Synchronized private fun keep(address: String, page: StationPage) {
        pages[address] = Kept(page.about, page.picture, now())
        while (pages.size > KEPT) pages.remove(pages.keys.first())
        runCatching { file.writeText(gson.toJson(pages)) }
    }

    @Synchronized fun forget() {
        pages.clear()
        file.delete()
    }
}

private val named = Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)

internal fun fetchHead(address: String): PageHead {
    val connection = URL(address).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 5_000
        connection.readTimeout = 6_000
        connection.setRequestProperty("User-Agent", "SputnikAndroid/0.1 (https://github.com/RedTape9/Sputnik)")
        val type = connection.contentType.orEmpty()
        if (connection.responseCode !in 200..299 || !type.contains("html", true)) throw IOException("No page there")
        val bytes = ByteArrayOutputStream()
        connection.inputStream.use { source ->
            val piece = ByteArray(16 * 1024)
            while (bytes.size() < HEAD) {
                val read = source.read(piece)
                if (read < 0) break
                bytes.write(piece, 0, read)
                if (bytes.toString("ISO-8859-1").contains("</head>", true)) break
            }
        }
        val raw = bytes.toByteArray()
        // Older Russian sites name their alphabet only inside the page.
        val alphabet = (named.find(type) ?: named.find(String(raw, 0, minOf(raw.size, 4096), Charsets.ISO_8859_1)))?.groupValues?.get(1)
        val charset = alphabet?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        return PageHead(String(raw, charset), connection.url.toString())
    } catch (e: RuntimeException) {
        throw IOException(e)
    } finally {
        connection.disconnect()
    }
}
