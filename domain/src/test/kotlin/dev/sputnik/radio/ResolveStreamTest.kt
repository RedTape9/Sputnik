package dev.sputnik.radio

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class ResolveStreamTest {
    private val probed = mutableListOf<String>()
    private val web = mutableMapOf<String, Probe>()
    private val resolver = ResolveStream({ url -> probed += url; web[url] ?: throw IOException("down") })

    private fun rejected(reason: Rejection) = Resolution.Rejected(reason)
    private fun audio(url: String, codec: String = "MP3", kbps: Int? = null, name: String? = null, hls: Boolean = false) =
        Resolution.Audio(Stream(url, codec, kbps, hls), name)
    private fun mp3() = Probe(200, "audio/mpeg")
    private fun redirect(to: String, status: Int = 302) = Probe(status, location = to)
    private fun m3u(vararg urls: String) = Probe(200, "audio/x-mpegurl", body = "#EXTM3U\n" + urls.joinToString("\n"))

    @Test fun directIcecastStreamBecomesAudioWithCodecRateAndName() {
        web["https://example.org/live"] = Probe(200, "audio/aacp; charset=utf-8", icy = true, kbps = 64, name = " Radio One ")
        assertEquals(audio("https://example.org/live", "AAC+", 64, "Radio One"), resolver.resolve(" https://example.org/live "))
    }

    @Test fun audioContentTypesMapToCatalogCodecs() {
        val types = listOf("audio/mpeg", "audio/aac", "audio/aacp", "audio/ogg", "application/ogg", "audio/opus", "audio/flac", "audio/x-flac", "Audio/MPEG")
        val codecs = types.map { type ->
            web["https://example.org/s"] = Probe(200, type, kbps = 0)
            (resolver.resolve("https://example.org/s") as Resolution.Audio).stream.also { assertNull(it.kbps) }.codec
        }
        assertEquals(listOf("MP3", "AAC", "AAC+", "OGG", "OGG", "OPUS", "FLAC", "FLAC", "MP3"), codecs)
    }

    @Test fun icyResponseWithoutKnownTypeStillCountsAsAudio() {
        web["https://example.org/a"] = Probe(200, icy = true, kbps = 128)
        web["https://example.org/b"] = Probe(200, "application/octet-stream", icy = true)
        assertEquals(audio("https://example.org/a", "", 128), resolver.resolve("https://example.org/a"))
        assertEquals(audio("https://example.org/b", ""), resolver.resolve("https://example.org/b"))
    }

    @Test fun invalidAddressesAreRejectedWithoutProbing() {
        val inputs = listOf("", "example.org/live", "file:///sdcard/a.m3u", "https://${login("u", "p")}example.org/a", "http://example.org/a", "https://example.org/" + "a".repeat(2048))
        val reasons = listOf(Rejection.ADDRESS_EMPTY, Rejection.ADDRESS_MALFORMED, Rejection.ADDRESS_SCHEME, Rejection.ADDRESS_CREDENTIALS, Rejection.INSECURE, Rejection.ADDRESS_TOO_LONG)
        assertEquals(reasons.map(::rejected), inputs.map(resolver::resolve))
        assertTrue(probed.isEmpty())
    }

    @Test fun websitePageIsToldApartFromAStream() {
        web["https://example.org/"] = Probe(200, "text/html; charset=utf-8", body = "<html></html>")
        web["https://example.org/untyped"] = Probe(200, "text/plain", body = "\n<!DOCTYPE HTML><html></html>")
        assertEquals(rejected(Rejection.WEB_PAGE), resolver.resolve("https://example.org/"))
        assertEquals(rejected(Rejection.WEB_PAGE), resolver.resolve("https://example.org/untyped"))
    }

    @Test fun otherContentIsUnsupported() {
        web["https://example.org/v"] = Probe(200, "video/mp4")
        web["https://example.org/t"] = Probe(200, "text/plain", body = "hello")
        web["https://example.org/h"] = Probe(200, "application/vnd.apple.mpegurl", body = "not a playlist")
        val results = listOf("v", "t", "h").map { resolver.resolve("https://example.org/$it") }
        assertEquals(results.map { rejected(Rejection.UNSUPPORTED) }, results)
    }

    @Test fun serverErrorsAreSplitIntoMissingAndRefused() {
        val reasons = listOf(404, 410, 401, 403, 500, 503, 429, 304).map { status ->
            web["https://example.org/s"] = Probe(status, "text/html")
            (resolver.resolve("https://example.org/s") as Resolution.Rejected).reason
        }
        val missing = Rejection.NOT_FOUND
        val refused = Rejection.SERVER_REFUSED
        assertEquals(listOf(missing, missing, refused, refused, refused, refused, refused, refused), reasons)
    }

    @Test fun transportFailureIsUnreachable() {
        assertEquals(rejected(Rejection.UNREACHABLE), resolver.resolve("https://example.org/down"))
    }

    @Test fun hlsPlaylistBecomesAnHlsStreamWithoutProbingItsVariants() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=96000\nhttp://example.org/low.m3u8\n"
        val media = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg1.ts\n"
        web["https://example.org/master.m3u8"] = Probe(200, "application/vnd.apple.mpegurl", body = master, kbps = 96)
        web["https://example.org/media.m3u8"] = Probe(200, "application/x-mpegURL", body = media)
        web["https://example.org/legacy.m3u8"] = Probe(200, "audio/mpegurl", body = media)
        for (name in listOf("master", "media", "legacy")) {
            val url = "https://example.org/$name.m3u8"
            assertEquals(audio(url, "", hls = true), resolver.resolve(url))
        }
        assertEquals(3, probed.size)
    }

    @Test fun redirectsAreFollowedToTheFinalStreamIncludingRelativeLocations() {
        web["https://example.org/go"] = redirect("https://cdn.example.net/hop", 301)
        web["https://cdn.example.net/hop"] = redirect("/live.mp3", 307)
        web["https://cdn.example.net/live.mp3"] = mp3()
        assertEquals(audio("https://cdn.example.net/live.mp3"), resolver.resolve("https://example.org/go"))
    }

    @Test fun redirectChainIsLimited() {
        for (i in 0..5) web["https://example.org/$i"] = redirect("https://example.org/${i + 1}")
        web["https://example.org/6"] = mp3()
        assertEquals(audio("https://example.org/6"), resolver.resolve("https://example.org/1"))
        probed.clear()
        assertEquals(rejected(Rejection.TOO_MANY_REDIRECTS), resolver.resolve("https://example.org/0"))
        assertEquals(6, probed.size)
    }

    @Test fun redirectLoopStopsAtTheFirstRepeatedAddress() {
        web["https://example.org/a"] = redirect("https://example.org/b")
        web["https://example.org/b"] = redirect("https://example.org/a")
        assertEquals(rejected(Rejection.TOO_MANY_REDIRECTS), resolver.resolve("https://example.org/a"))
        assertEquals(listOf("https://example.org/a", "https://example.org/b"), probed)
    }

    @Test fun redirectNeverDowngradesToHttpOrLeavesTheWeb() {
        web["https://example.org/down"] = redirect("http://example.org/live")
        web["http://example.org/live"] = mp3()
        web["https://example.org/file"] = redirect("file:///etc/passwd")
        web["https://example.org/creds"] = redirect("https://${login("u", "p")}example.org/live")
        assertEquals(rejected(Rejection.INSECURE), resolver.resolve("https://example.org/down"))
        assertEquals(rejected(Rejection.UNSAFE_REFERENCE), resolver.resolve("https://example.org/file"))
        assertEquals(rejected(Rejection.UNSAFE_REFERENCE), resolver.resolve("https://example.org/creds"))
        assertEquals(3, probed.size)
    }

    @Test fun stationListResolvesToItsFirstPlayableEntryAndKeepsItsTitle() {
        val pls = "[playlist]\nFile1=https://example.org/dead\nTitle1=Dead\nFile2=live.mp3\nTitle2=Second\nFile3=https://example.org/never\n"
        web["https://example.org/list.pls"] = Probe(200, "audio/x-scpls", body = pls)
        web["https://example.org/live.mp3"] = Probe(200, "audio/mpeg", kbps = 192)
        assertEquals(audio("https://example.org/live.mp3", "MP3", 192, "Second"), resolver.resolve("https://example.org/list.pls"))
        assertFalse("https://example.org/never" in probed)
    }

    @Test fun playlistServedAsPlainTextOrBinaryIsRecognizedByItsBody() {
        web["https://example.org/a.m3u"] = Probe(200, "text/plain", body = "https://example.org/live")
        web["https://example.org/b.m3u"] = Probe(200, "application/octet-stream", body = "#EXTM3U\nlive")
        web["https://example.org/live"] = Probe(200, "audio/mpeg", name = "Icy")
        assertEquals(audio("https://example.org/live", name = "Icy"), resolver.resolve("https://example.org/a.m3u"))
        assertEquals(audio("https://example.org/live", name = "Icy"), resolver.resolve("https://example.org/b.m3u"))
    }

    @Test fun playlistEntriesNeverLoadLocalFilesOrPlainHttp() {
        web["https://example.org/local.m3u"] = m3u("file:///sdcard/a.mp3", "content://media/1", "C:\\a.mp3")
        web["https://example.org/http.m3u"] = m3u("http://example.org/live")
        web["https://example.org/mixed.m3u"] = m3u("http://example.org/live", "/sdcard/a.mp3", "https://example.org/live")
        web["http://example.org/live"] = mp3()
        web["https://example.org/live"] = mp3()
        assertEquals(rejected(Rejection.UNSAFE_REFERENCE), resolver.resolve("https://example.org/local.m3u"))
        assertEquals(rejected(Rejection.INSECURE), resolver.resolve("https://example.org/http.m3u"))
        assertEquals(audio("https://example.org/live"), resolver.resolve("https://example.org/mixed.m3u"))
        assertTrue(probed.all { it.startsWith("https://example.org/") })
        assertFalse("http://example.org/live" in probed)
    }

    @Test fun cyclicPlaylistsAreDetected() {
        web["https://example.org/self.m3u"] = m3u("https://example.org/self.m3u")
        web["https://example.org/a.m3u"] = m3u("https://example.org/b.m3u")
        web["https://example.org/b.m3u"] = redirect("https://example.org/c.m3u")
        web["https://example.org/c.m3u"] = m3u("https://example.org/a.m3u")
        assertEquals(rejected(Rejection.PLAYLIST_LOOP), resolver.resolve("https://example.org/self.m3u"))
        assertEquals(rejected(Rejection.PLAYLIST_LOOP), resolver.resolve("https://example.org/a.m3u"))
        assertEquals(4, probed.size)
    }

    @Test fun playlistNestingIsLimited() {
        for (i in 0..3) web["https://example.org/$i.m3u"] = m3u("https://example.org/${i + 1}.m3u")
        web["https://example.org/4.m3u"] = mp3()
        assertEquals(audio("https://example.org/4.m3u"), resolver.resolve("https://example.org/1.m3u"))
        assertEquals(rejected(Rejection.PLAYLIST_TOO_DEEP), resolver.resolve("https://example.org/0.m3u"))
    }

    @Test fun emptyPlaylistIsItsOwnOutcome() {
        web["https://example.org/empty.m3u"] = m3u()
        assertEquals(rejected(Rejection.EMPTY_PLAYLIST), resolver.resolve("https://example.org/empty.m3u"))
    }

    @Test fun deadPlaylistReportsItsFirstFailureAndStopsProbingAtTheBudget() {
        web["https://example.org/big.m3u"] = m3u(*Array(100) { "https://example.org/dead$it" })
        web["https://example.org/dead0"] = Probe(404)
        assertEquals(rejected(Rejection.NOT_FOUND), resolver.resolve("https://example.org/big.m3u"))
        assertEquals(16, probed.size)
    }

    @Test fun aListenerWhoAllowsPlainStreamsCanAddAnHttpAddress() {
        val open = ResolveStream({ url -> web[url] ?: throw IOException("down") }, plain = { true })
        web["http://example.org/live"] = mp3()
        assertEquals(audio("http://example.org/live"), open.resolve("http://example.org/live"))
    }

    @Test fun aSecureAddressMayLeadToAPlainStreamOnlyWhenPlainStreamsAreAllowed() {
        var allowed = true
        val open = ResolveStream({ url -> web[url] ?: throw IOException("down") }, plain = { allowed })
        web["https://example.org/down"] = redirect("http://example.org:30628/stream")
        web["http://example.org:30628/stream"] = mp3()
        web["https://example.org/list.m3u"] = m3u("http://example.org:30628/stream")
        assertEquals(audio("http://example.org:30628/stream"), open.resolve("https://example.org/down"))
        assertEquals(audio("http://example.org:30628/stream"), open.resolve("https://example.org/list.m3u"))
        allowed = false
        assertEquals(rejected(Rejection.INSECURE), open.resolve("https://example.org/down"))
    }

    @Test fun allowingPlainStreamsOpensNoOtherDoor() {
        val open = ResolveStream({ url -> web[url] ?: throw IOException("down") }, plain = { true })
        assertEquals(rejected(Rejection.ADDRESS_SCHEME), open.resolve("file:///sdcard/a.m3u"))
        assertEquals(rejected(Rejection.ADDRESS_CREDENTIALS), open.resolve("http://${login("u", "p")}example.org/a"))
    }
}

/** Assembled at run time so that secret scanners do not mistake the made-up login for a real one. */
private fun login(name: String, word: String) = "$name:$word@"
