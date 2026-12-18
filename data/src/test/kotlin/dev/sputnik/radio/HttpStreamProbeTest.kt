package dev.sputnik.radio

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class HttpStreamProbeTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val probe = HttpStreamProbe(connectTimeout = 2000, readTimeout = 2000)

    @After fun stop() = server.stop(0)

    private fun serve(path: String, handler: (HttpExchange) -> Unit) {
        server.createContext(path) { exchange -> exchange.use(handler) }
    }

    private fun HttpExchange.reply(status: Int, body: ByteArray, vararg headers: Pair<String, String>) {
        headers.forEach { (name, value) -> responseHeaders.add(name, value) }
        sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) responseBody.write(body)
    }

    @Test(timeout = 10_000) fun endlessIcecastStreamIsDescribedByItsHeadersWithoutReadingAudio() {
        serve("/live") { exchange ->
            exchange.responseHeaders.apply {
                add("Content-Type", "audio/mpeg")
                add("icy-name", "Radio One")
                add("icy-br", "128,128")
            }
            exchange.sendResponseHeaders(200, 0)
            val chunk = ByteArray(8192)
            try { while (true) exchange.responseBody.write(chunk) } catch (_: IOException) {}
        }
        assertEquals(Probe(200, "audio/mpeg", icy = true, kbps = 128, name = "Radio One"), probe.probe("$base/live"))
    }

    @Test fun requestAsksForIcyMetadataWithTheAppUserAgent() {
        val seen = mutableMapOf<String, String?>()
        serve("/h") { exchange ->
            seen["method"] = exchange.requestMethod
            seen["icy"] = exchange.requestHeaders.getFirst("Icy-MetaData")
            seen["agent"] = exchange.requestHeaders.getFirst("User-Agent")
            exchange.reply(200, ByteArray(0), "Content-Type" to "audio/aac")
        }
        assertEquals(Probe(200, "audio/aac"), probe.probe("$base/h"))
        val expected = mapOf("method" to "GET", "icy" to "1", "agent" to "SputnikAndroid/0.1 (https://github.com/RedTape9/Sputnik)")
        assertEquals(expected, seen)
    }

    @Test fun playlistBodyIsReturnedAsText() {
        val body = "[playlist]\nFile1=https://example.org/ö\n"
        serve("/list.pls") { it.reply(200, body.toByteArray(), "Content-Type" to "audio/x-scpls") }
        serve("/latin.m3u") { it.reply(200, "#EXTM3U\n#EXTINF:-1,Köln\n".toByteArray(Charsets.ISO_8859_1), "Content-Type" to "audio/x-mpegurl; charset=ISO-8859-1") }
        assertEquals(Probe(200, "audio/x-scpls", body = body), probe.probe("$base/list.pls"))
        assertEquals("#EXTM3U\n#EXTINF:-1,Köln\n", probe.probe("$base/latin.m3u").body)
    }

    @Test(timeout = 10_000) fun hugePlaylistBodyIsCapped() {
        serve("/huge.m3u8") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
            exchange.sendResponseHeaders(200, 0)
            val line = "#EXTINF:-1,x\n".toByteArray()
            try { while (true) exchange.responseBody.write(line) } catch (_: IOException) {}
        }
        assertEquals(64 * 1024, probe.probe("$base/huge.m3u8").body!!.length)
        assertEquals(100, HttpStreamProbe(maxBody = 100).probe("$base/huge.m3u8").body!!.length)
    }

    @Test fun untypedBodyIsReadOnlyForPlaylistPaths() {
        val list = "#EXTM3U\nhttps://example.org/a\n".toByteArray()
        serve("/dumb.m3u") { it.reply(200, list, "Content-Type" to "application/octet-stream") }
        serve("/dumb.bin") { it.reply(200, list, "Content-Type" to "application/octet-stream") }
        serve("/icy.m3u") { it.reply(200, list, "icy-br" to "64") }
        assertEquals(String(list), probe.probe("$base/dumb.m3u?session=1").body)
        assertNull(probe.probe("$base/dumb.bin").body)
        assertEquals(Probe(200, icy = true, kbps = 64), probe.probe("$base/icy.m3u"))
    }

    @Test fun redirectIsReportedWithoutBeingFollowed() {
        var followed = false
        serve("/go") { it.reply(302, ByteArray(0), "Location" to "/target") }
        serve("/target") { followed = true; it.reply(200, ByteArray(0)) }
        assertEquals(Probe(302, location = "/target"), probe.probe("$base/go"))
        assertFalse(followed)
    }

    @Test fun errorPagesAreReportedByStatusWithoutABody() {
        serve("/missing") { it.reply(404, "<html>gone</html>".toByteArray(), "Content-Type" to "text/html") }
        assertEquals(Probe(404, "text/html"), probe.probe("$base/missing"))
    }

    @Test fun webPageBodyIsAvailableForClassification() {
        serve("/page") { it.reply(200, "<html></html>".toByteArray(), "Content-Type" to "text/html; charset=utf-8") }
        assertEquals(Probe(200, "text/html; charset=utf-8", body = "<html></html>"), probe.probe("$base/page"))
    }

    @Test fun transportAndNonHttpAddressesFailWithIoException() {
        val closed = "http://127.0.0.1:${server.address.port}".also { server.stop(0) }
        for (url in listOf("$closed/live", "file:///etc/passwd", "not a url")) {
            assertThrows(IOException::class.java) { probe.probe(url) }
        }
    }
}
