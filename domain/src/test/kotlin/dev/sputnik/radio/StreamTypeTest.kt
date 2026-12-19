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

    @Test fun anAddressEndingInM3u8IsHlsEvenWhenTheDirectoryDoesNotSaySo() {
        assertEquals("application/x-mpegURL", Stream("https://a.example/live/master.M3U8?token=1", "MP3", 128).mediaType())
        assertEquals("audio/mpeg", Stream("https://a.example/m3u8/live.mp3", "MP3", 128).mediaType())
    }
}
