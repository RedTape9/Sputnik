package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamTypeTest {
    private fun type(codec: String, hls: Boolean = false) = Stream("https://a.example/live", codec, 128, hls).mediaType()

    @Test fun theCodecDecidesTheMediaTypeAReceiverIsTold() {
        assertEquals("audio/mpeg", type("MP3"))
        assertEquals("audio/aac", type("AAC"))
        assertEquals("audio/aac", type("aac+"))
        assertEquals("audio/ogg", type("OGG"))
        assertEquals("audio/ogg", type("Opus"))
        assertEquals("audio/flac", type("FLAC"))
    }

    @Test fun hlsWinsOverTheCodecAndAnUnknownCodecIsTreatedAsMp3() {
        assertEquals("application/x-mpegURL", type("AAC", hls = true))
        assertEquals("audio/mpeg", type(""))
    }
}
