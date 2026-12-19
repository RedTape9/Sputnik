package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class StreamAddressTest {
    @Test fun secureAddressIsAcceptedAfterTrimming() {
        assertNull(checkAddress("  https://example.org:8443/live?mount=1 \n"))
        assertNull(checkAddress("HTTPS://Example.org"))
    }

    @Test fun blankInputIsEmpty() {
        assertEquals(AddressProblem.EMPTY, checkAddress("   "))
    }

    @Test fun plainHttpIsReportedAsInsecureInsteadOfAccepted() {
        assertEquals(AddressProblem.INSECURE, checkAddress("http://example.org/live"))
    }

    @Test fun onlyWebSchemesAreAllowed() {
        val inputs = listOf("file:///sdcard/a.mp3", "content://media/1", "javascript:alert(1)", "ftp://example.org/a", "localhost:8000/live")
        assertEquals(inputs.map { AddressProblem.SCHEME }, inputs.map(::checkAddress))
    }

    @Test fun localPathsBareHostsAndBrokenUrlsAreMalformed() {
        val inputs = listOf("example.org/live", "/sdcard/a.m3u", "../a.pls", "https://", "https:///live", "https://exa mple.org", "C:\\music\\a.m3u")
        assertEquals(inputs.map { AddressProblem.MALFORMED }, inputs.map(::checkAddress))
    }

    @Test fun embeddedCredentialsAreRejectedBeforeTheInsecureScheme() {
        assertEquals(AddressProblem.CREDENTIALS, checkAddress("https://${login("user", "pass")}example.org/live"))
        assertEquals(AddressProblem.CREDENTIALS, checkAddress("http://user@example.org/live"))
    }

    @Test fun addressLengthIsLimitedTo2048Characters() {
        val prefix = "https://example.org/"
        assertNull(checkAddress(prefix + "a".repeat(2048 - prefix.length)))
        assertEquals(AddressProblem.TOO_LONG, checkAddress(prefix + "a".repeat(2049 - prefix.length)))
    }

    @Test fun referencesResolveAgainstTheirPlaylistOrRedirectSource() {
        val base = "https://example.org/radio/list.m3u?x=1"
        assertEquals("https://example.org/radio/live.aac", resolveReference(base, " live.aac "))
        assertEquals("https://example.org/live", resolveReference(base, "/live"))
        assertEquals("https://example.org/live", resolveReference(base, "../live"))
        assertEquals("https://cdn.example.net/live", resolveReference(base, "//cdn.example.net/live"))
        assertEquals("http://other.example/a", resolveReference(base, "http://other.example/a"))
    }

    @Test fun localAndScriptReferencesNeverResolve() {
        val base = "https://example.org/list.m3u"
        val references = listOf("file:///etc/passwd", "content://media/1", "javascript:alert(1)", "C:\\music\\a.mp3", "C:/music/a.mp3", "data:audio/mpeg;base64,AAAA", "", "https:///a")
        assertEquals(references.map { null }, references.map { resolveReference(base, it) })
        assertNull(resolveReference("file:///sdcard/list.m3u", "a.mp3"))
    }

    @Test fun plainHttpPassesOnlyWhenTheListenerAllowsIt() {
        assertNull(checkAddress("http://example.org/live", plain = true))
        assertEquals(AddressProblem.INSECURE, checkAddress("http://example.org/live", plain = false))
        assertEquals(AddressProblem.SCHEME, checkAddress("ftp://example.org/live", plain = true))
    }

    @Test fun anAddressIsPlainWhenItTravelsUnencrypted() {
        assertTrue(isPlainAddress(" HTTP://example.org/live"))
        assertFalse(isPlainAddress("https://example.org/http://x"))
    }
}

/** Assembled at run time so that secret scanners do not mistake the made-up login for a real one. */
private fun login(name: String, word: String) = "$name:$word@"
