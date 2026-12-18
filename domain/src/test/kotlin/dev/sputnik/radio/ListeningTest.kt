package dev.sputnik.radio

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ListeningTest {
    private val low = Stream("low", "AAC", 64)
    private val mid = Stream("normal", "MP3", 128)
    private val high = Stream("high", "MP3", 320)
    private val lossless = Stream("lossless", "FLAC", null)
    private val audio = listOf(mid, lossless, high, low)
    private val wifi = Connection(wifi = true)
    private val mobile = Connection(wifi = false)
    private val policy = Profiles(wifi = Profile(limit = 320), mobile = Profile(limit = 128))

    @Test fun changingNetworksUsesTheApplicableCap() {
        assertEquals(high, policy.select(audio, wifi).stream)
        assertEquals(mid, policy.select(audio, mobile).stream)
        assertEquals(mid, policy.select(audio, wifi.copy(metered = true)).stream)
    }

    @Test fun strictLimitsDisallowUnknownAndAdaptiveVariants() {
        val uncertain = listOf(high, lossless, mid.copy(hls = true))
        assertEquals(Block.LIMIT, policy.select(uncertain, mobile).blocked)
        assertNull(policy.select(uncertain, mobile).stream)
        assertEquals(lossless, Profiles().select(listOf(lossless), wifi).stream)
    }

    @Test fun manualChoiceIsNeverSilentlyReplaced() {
        assertEquals(high, policy.select(audio, wifi, "high").stream)
        assertEquals(Block.MANUAL, policy.select(audio, mobile, "high").blocked)
        assertEquals(Block.MANUAL, policy.select(listOf(low), wifi, "missing").blocked)
        assertNull(policy.select(audio, mobile, "high").stream)
    }

    @Test fun wifiOnlyAndRoamingOverrideAllQualityModes() {
        val strict = policy.copy(wifiOnly = true, blockRoaming = true)
        assertEquals(Block.WIFI_ONLY, strict.select(audio, mobile, "low").blocked)
        assertEquals(Block.ROAMING, strict.select(audio, wifi.copy(roaming = true)).blocked)
        assertEquals(Block.OFFLINE, strict.select(audio, null).blocked)
    }

    @Test fun economyUsesLowestKnownRateAndBestAllowsLosslessWithoutACap() {
        val profiles = Profiles(Profile(Mode.BEST), Profile(Mode.ECONOMY))
        assertEquals(low, profiles.select(audio, mobile).stream)
        assertEquals(lossless, profiles.select(audio, wifi).stream)
        assertEquals(high, Profiles().select(audio, wifi).stream)
    }

    @Test fun autoStepsDownAfterTwoStallsThenRecoversOnlyAfterStablePlayback() {
        val auto = Adaptation()
        assertNull(auto.stall(1_000, audio, high))
        assertEquals(mid, auto.stall(20_000, audio, high))
        assertNull(auto.stall(23_000, audio, mid))
        assertNull(auto.recover(105_000, audio, mid))
        assertEquals(high, auto.recover(114_000, audio, mid))
        assertNull(auto.recover(115_000, audio, mid))
    }

    @Test fun isolatedStallsDoNotAccumulateAndRecoveryRespectsTheCap() {
        val auto = Adaptation()
        auto.stall(0, audio, mid)
        assertNull(auto.stall(42_000, audio, mid))
        assertEquals(low, auto.stall(44_000, audio, mid))
        assertEquals(mid, auto.recover(140_000, listOf(low, mid), low))
    }

    @Test fun nextAndPreviousWrapWithinTheListThatStartedPlayback() {
        val list = listOf("FIRST", "SECOND", "THIRD").map { Station(it, it, "", "", audio) }
        assertEquals("THIRD", adjacent(list, "FIRST", -1)?.id)
        assertEquals("FIRST", adjacent(list, "THIRD", 1)?.id)
        assertEquals("SECOND", adjacent(list, "FIRST", 1)?.id)
        assertNull(adjacent(emptyList(), "FIRST", 1))
    }

    @Test fun timerUsesElapsedTimeAndFadesOverTheFinalFifteenSeconds() {
        val timer = SleepTimer()
        timer.start(10_000, 60_000)
        assertEquals(30_000L, timer.read(40_000)?.remainingMs)
        assertEquals(1f, timer.read(54_000)!!.volume, .001f)
        assertEquals(.5f, timer.read(62_500)!!.volume, .001f)
        assertTrue(timer.read(70_500)!!.expired)
        assertNull(timer.read(71_000))
    }

    @Test fun timerCanBeExtendedOrCancelledDuringFade() {
        val timer = SleepTimer()
        timer.start(0, 60_000)
        timer.extend(600_000)
        assertEquals(605_000L, timer.read(55_000)?.remainingMs)
        timer.cancel()
        assertNull(timer.read(999_999))
    }

    @Test fun clockTimeRollsOverToTomorrow() {
        val now = ZonedDateTime.parse("2026-03-04T23:55:00+01:00[Europe/Berlin]")
        assertEquals(900_000L, delayUntil(now, 0, 10))
        assertEquals(60_000L, delayUntil(now, 23, 56))
    }
}
