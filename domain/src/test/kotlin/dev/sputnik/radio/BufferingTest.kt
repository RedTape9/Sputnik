package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferingTest {
    @Test fun fastStartPlaysSoonerThanNormalAndUnstableWaitsLongest() {
        assertTrue(BufferProfile.FastStart.readyToPlay(500, afterStall = false))
        assertFalse(BufferProfile.Normal.readyToPlay(500, afterStall = false))
        assertTrue(BufferProfile.Normal.readyToPlay(1_000, afterStall = false))
        assertFalse(BufferProfile.Unstable.readyToPlay(4_999, afterStall = false))
    }

    @Test fun afterAStallEveryProfileWaitsForMoreThanAtTheStart() {
        for (profile in BufferProfile.entries) {
            assertFalse(profile.name, profile.readyToPlay(profile.startMs, afterStall = true))
            assertTrue(profile.name, profile.readyToPlay(profile.resumeMs, afterStall = true))
        }
    }

    @Test fun loadingAheadStopsAtTheProfileLimitSoDataUseStaysBounded() {
        assertTrue(BufferProfile.FastStart.keepLoading(29_999))
        assertFalse(BufferProfile.FastStart.keepLoading(30_000))
        assertTrue(BufferProfile.Unstable.keepLoading(119_000))
        assertEquals(listOf(30_000L, 50_000L, 120_000L), BufferProfile.entries.map { it.keepMs })
    }

    @Test fun theReportListsWhatTheDecoderKnowsAndSkipsTheRest() {
        val known = Technical("audio/mpeg", 2, 44_100, 12_300, 3, SwitchReason.Stalls, BufferProfile.Unstable)
        val text = Report("1.0", "14", "en-US", "wifi", null, "MP3", 128, null, known).text()
        assertTrue(
            text,
            text.endsWith("format: audio/mpeg\nchannels: 2\nsample rate: 44100 Hz\nbuffered: 12.3 s\nstalls: 3\nlast switch: Stalls\nbuffer profile: Unstable"),
        )
        val partial = Report("1.0", "14", "en-US", "wifi", null, null, null, null, Technical(stalls = 0)).text()
        assertTrue(partial, partial.endsWith("network: wifi\nstalls: 0"))
    }
}
