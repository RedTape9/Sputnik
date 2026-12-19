package dev.sputnik.radio

import java.io.IOException

/** What a server answered for one URL: [body] is the capped text of a textual response and null for audio. */
data class Probe(
    val status: Int,
    val contentType: String? = null,
    val location: String? = null,
    val icy: Boolean = false,
    val body: String? = null,
    val kbps: Int? = null,
    val name: String? = null,
)

fun interface StreamProbe {
    @Throws(IOException::class)
    fun probe(url: String): Probe
}

sealed interface Resolution {
    data class Audio(val stream: Stream, val name: String?) : Resolution
    data class Rejected(val reason: Rejection) : Resolution
}

enum class Rejection {
    ADDRESS_EMPTY, ADDRESS_MALFORMED, ADDRESS_SCHEME, ADDRESS_CREDENTIALS, ADDRESS_TOO_LONG,
    INSECURE, UNSAFE_REFERENCE, WEB_PAGE, NOT_FOUND, SERVER_REFUSED, UNSUPPORTED,
    TOO_MANY_REDIRECTS, PLAYLIST_LOOP, PLAYLIST_TOO_DEEP, EMPTY_PLAYLIST, UNREACHABLE,
}

private val codecs = mapOf(
    "audio/mpeg" to "MP3", "audio/mp3" to "MP3",
    "audio/aac" to "AAC", "audio/x-aac" to "AAC", "audio/aacp" to "AAC+",
    "audio/ogg" to "OGG", "application/ogg" to "OGG", "audio/opus" to "OPUS",
    "audio/flac" to "FLAC", "audio/x-flac" to "FLAC",
)
private val pages = setOf("text/html", "application/xhtml+xml")

class ResolveStream(
    private val probe: StreamProbe,
    private val maxRedirects: Int = 5,
    private val maxDepth: Int = 3,
    private val maxProbes: Int = 16,
    private val plain: () -> Boolean = { false },
) {
    fun resolve(input: String): Resolution {
        val url = input.trim()
        val open = plain()
        return checkAddress(url, open)?.let { rejected(it.asRejection()) } ?: Walk(open).follow(url, null, emptySet(), 0)
    }

    /** One resolution; [probes] is shared by all redirects and playlist entries so a hostile list stays cheap. */
    private inner class Walk(private val open: Boolean) {
        private var probes = 0

        fun follow(start: String, title: String?, trail: Set<String>, depth: Int): Resolution {
            val chain = mutableSetOf<String>()
            var url = start
            while (true) {
                if (url in chain || chain.size > maxRedirects) return rejected(Rejection.TOO_MANY_REDIRECTS)
                if (url in trail) return rejected(Rejection.PLAYLIST_LOOP)
                if (probes++ >= maxProbes) return rejected(Rejection.PLAYLIST_TOO_DEEP)
                chain += url
                val answer = try {
                    probe.probe(url)
                } catch (e: IOException) {
                    return rejected(Rejection.UNREACHABLE)
                }
                val location = answer.location?.takeIf { answer.status in 300..399 }
                    ?: return settle(url, answer, title, trail + chain, depth)
                val next = resolveReference(url, location)
                referenceProblem(next, open)?.let { return rejected(it) }
                url = next!!
            }
        }

        private fun settle(url: String, answer: Probe, title: String?, trail: Set<String>, depth: Int): Resolution {
            val type = answer.contentType?.substringBefore(';')?.trim()?.lowercase()
            val name = answer.name?.trim()?.takeIf { it.isNotEmpty() } ?: title
            val rate = answer.kbps?.takeIf { it > 0 }
            return when {
                answer.status == 404 || answer.status == 410 -> rejected(Rejection.NOT_FOUND)
                answer.status !in 200..299 -> rejected(Rejection.SERVER_REFUSED)
                type in codecs -> Resolution.Audio(Stream(url, codecs.getValue(type!!), rate), name)
                type in pages -> rejected(Rejection.WEB_PAGE)
                else -> when (val list = answer.body?.let(::parsePlaylist)) {
                    Playlist.Hls -> Resolution.Audio(Stream(url, "", null, hls = true), name)
                    is Playlist.Entries -> firstPlayable(url, list.items, trail, depth)
                    null -> when {
                        answer.icy -> Resolution.Audio(Stream(url, "", rate), name)
                        answer.body.isHtml() -> rejected(Rejection.WEB_PAGE)
                        else -> rejected(Rejection.UNSUPPORTED)
                    }
                }
            }
        }

        /** The first entry that plays wins; if none does, the first failure explains the playlist. */
        private fun firstPlayable(base: String, items: List<Entry>, trail: Set<String>, depth: Int): Resolution {
            if (items.isEmpty()) return rejected(Rejection.EMPTY_PLAYLIST)
            if (depth >= maxDepth) return rejected(Rejection.PLAYLIST_TOO_DEEP)
            var failure: Resolution? = null
            for (item in items) {
                val url = resolveReference(base, item.url)
                val result = referenceProblem(url, open)?.let(::rejected) ?: follow(url!!, item.title, trail, depth + 1)
                if (result is Resolution.Audio) return result
                failure = failure ?: result
                if (probes >= maxProbes) break
            }
            return failure!!
        }
    }
}

private fun rejected(reason: Rejection) = Resolution.Rejected(reason)

private fun AddressProblem.asRejection() = when (this) {
    AddressProblem.EMPTY -> Rejection.ADDRESS_EMPTY
    AddressProblem.MALFORMED -> Rejection.ADDRESS_MALFORMED
    AddressProblem.SCHEME -> Rejection.ADDRESS_SCHEME
    AddressProblem.CREDENTIALS -> Rejection.ADDRESS_CREDENTIALS
    AddressProblem.INSECURE -> Rejection.INSECURE
    AddressProblem.TOO_LONG -> Rejection.ADDRESS_TOO_LONG
}

/**
 * Redirect targets and playlist entries obey the same rules as a typed address:
 * https becomes http only for a listener who allows unencrypted streams.
 */
private fun referenceProblem(url: String?, open: Boolean) = when (if (url == null) AddressProblem.SCHEME else checkAddress(url, open)) {
    null -> null
    AddressProblem.INSECURE -> Rejection.INSECURE
    else -> Rejection.UNSAFE_REFERENCE
}

private fun String?.isHtml() = orEmpty().trimStart().let {
    it.startsWith("<!doctype html", ignoreCase = true) || it.startsWith("<html", ignoreCase = true)
}
