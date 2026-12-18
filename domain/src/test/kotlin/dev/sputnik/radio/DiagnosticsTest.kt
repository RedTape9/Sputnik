package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class DiagnosticsTest {
    private val hex = "0123456789abcdef".repeat(2)
    private val signed = listOf("headerpart", "payloadpart", "signaturepart").joinToString(".")
    private val private = "https://${login("user", "pass")}radio.example/live/$hex/stream.mp3?key=HIDDEN#x"

    @Test fun ordinaryAddressesKeepSchemeHostPortAndPath() {
        assertEquals("https://radio.example:8443/live/stream.mp3", redactUrl("https://radio.example:8443/live/stream.mp3"))
        assertEquals("http://radio.example", redactUrl("HTTP://radio.example"))
        assertEquals("http://[2001:db8::1]:8000/;stream.mp3", redactUrl("http://[2001:db8::1]:8000/;stream.mp3"))
        assertEquals("https://radio.example/", redactUrl("https://radio.example/"))
    }

    @Test fun credentialsQueryAndFragmentAreRemoved() {
        assertEquals("https://radio.example/live.aac", redactUrl("https://${login("listener", "hunter2")}radio.example/live.aac"))
        assertEquals("https://radio.example/live.aac", redactUrl("https://radio.example/live.aac?key=abc&user=me"))
        assertEquals("https://radio.example/live.aac", redactUrl("https://radio.example/live.aac#t=secret"))
        assertEquals("https://radio.example", redactUrl("https://radio.example?sid=1"))
        assertEquals("https://radio.example/a", redactUrl("https://${login("me", "p@ss")}radio.example/a"))
    }

    @Test fun pathSegmentsThatLookLikeSecretsAreReplaced() {
        assertEquals("https://radio.example/live/…/stream.mp3", redactUrl(private))
        assertEquals("https://radio.example/…/live", redactUrl("https://radio.example/dGhpc19pc19hX3Rva2Vu-_/live"))
        assertEquals("https://radio.example/…", redactUrl("https://radio.example/live_0123456789abcdef.mp3"))
        assertEquals("https://radio.example/…/hi.m3u8", redactUrl("https://radio.example/$signed/hi.m3u8"))
        assertEquals("https://radio.example/hls/…/a.ts", redactUrl("https://radio.example/hls/key=abc/a.ts"))
    }

    @Test fun shortReadableSegmentsSurvive() {
        assertEquals("https://radio.example/radio/jazz-128/index.html.gz", redactUrl("https://radio.example/radio/jazz-128/index.html.gz"))
    }

    @Test fun malformedAddressesAreNeverEchoed() {
        for (bad in listOf(
            "", "not a url", "radio.example/live", "https:/${login("user", "pass")}radio.example", "https://", "https://${login("user", "pass")}",
            "https://${login("user", "pass")}radio.example\\live", "https://radio example/secret", "https://radio.example:port/x",
            "https://radio.example/a b?key=HIDDEN", "://radio.example", "https://radio.example/live\nsecret",
        )) assertEquals(bad, "<invalid address>", redactUrl(bad))
    }

    @Test fun theCopiedReportListsTheEnvironmentAndTheFailure() {
        val report = Report("1.4.0 (12)", "14 (API 34)", "de-DE", "mobile, metered", Failure.TIMEOUT, "MP3", 128, "https://radio.example/live.mp3")
        assertEquals(
            """
            app: 1.4.0 (12)
            android: 14 (API 34)
            locale: de-DE
            network: mobile, metered
            failure: TIMEOUT
            codec: MP3
            kbps: 128
            stream: https://radio.example/live.mp3
            """.trimIndent(),
            report.text(),
        )
    }

    @Test fun unknownDetailsAreLeftOutOfTheReport() {
        val report = Report("1.4.0", "14", "ru-RU", "wifi", null, null, null, null)
        assertEquals("app: 1.4.0\nandroid: 14\nlocale: ru-RU\nnetwork: wifi", report.text())
    }

    @Test fun theCopiedReportLeavesNoTraceOfTokensOrPrivateLinks() {
        val text = Report("1.4.0", "14", "en-US", "wifi", Failure.REFUSED, "MP3", 128, private).text()
        for (secret in listOf("user", "pass", "HIDDEN", "token", hex, "?", "#", "@"))
            assertFalse(secret, text.contains(secret))
        assertTrue(text.contains("stream: https://radio.example/live/…/stream.mp3"))
    }

    @Test fun aMalformedStreamAddressIsNotCopiedEither() {
        val text = Report("1.4.0", "14", "en-US", "wifi", null, null, null, "user:pass@broken").text()
        assertTrue(text.endsWith("stream: <invalid address>"))
        assertFalse(text.contains("pass"))
    }
}

/** Assembled at run time so that secret scanners do not mistake the made-up login for a real one. */
private fun login(name: String, word: String) = "$name:$word@"
