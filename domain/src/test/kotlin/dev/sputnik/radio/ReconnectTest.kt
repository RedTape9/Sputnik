package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class ReconnectTest {
    private val low = Stream("https://a.example/low", "AAC", 64)
    private val mid = Stream("https://b.example/mid", "MP3", 128)
    private val high = Stream("https://c.example/high", "MP3", 320)
    private val lossless = Stream("https://d.example/flac", "FLAC", null)
    private val station = Station("one", "One", "DE", "de", listOf(mid, lossless, high, low))
    private val other = Station("two", "Two", "DE", "de", listOf(Stream("https://other.example/live", "MP3", 128)))
    private val only = listOf(mid)

    private fun Recovery.retryAt() = (this as Recovery.Waiting).retryAt

    @Test fun aDropShowsTheWaitingStateAndRetriesWithAGrowingCappedInterval() {
        val reconnect = Reconnect()
        assertEquals(Recovery.Idle, reconnect.state)
        var now = 100L
        for ((index, delay) in listOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L, 60_000L, 60_000L, 60_000L).withIndex()) {
            val recovery = reconnect.failed(now, Failure.OFFLINE, mid, only)
            assertEquals(Recovery.Waiting(now + delay, index + 1, Failure.OFFLINE), recovery)
            assertEquals(recovery, reconnect.state)
            assertFalse(reconnect.due(now + delay - 1))
            assertTrue(reconnect.due(now + delay))
            now += delay + 50
        }
    }

    @Test fun aRetryBecomesDueExactlyOnce() {
        val reconnect = Reconnect()
        reconnect.failed(0, Failure.TIMEOUT, mid, only)
        assertFalse(reconnect.due(999))
        assertTrue(reconnect.due(1_000))
        assertFalse(reconnect.due(1_001))
        assertFalse(reconnect.networkAvailable())
        assertEquals(Recovery.Waiting(1_000, 1, Failure.TIMEOUT), reconnect.state)
    }

    @Test fun aReturningNetworkContinuesImmediatelyInsteadOfWaitingOutTheInterval() {
        val reconnect = Reconnect()
        reconnect.failed(0, Failure.OFFLINE, mid, station.streams)
        reconnect.due(1_000)
        reconnect.failed(1_100, Failure.OFFLINE, mid, station.streams)
        reconnect.due(3_100)
        assertEquals(8_200L, reconnect.failed(3_200, Failure.OFFLINE, mid, station.streams).retryAt())
        assertFalse(reconnect.due(3_300))
        assertTrue(reconnect.networkAvailable())
        assertFalse(reconnect.networkAvailable())
        assertFalse(reconnect.due(8_200))
    }

    @Test fun aManualStopDuringAnOutageMeansNothingHappensWhenTheNetworkReturns() {
        val reconnect = Reconnect()
        reconnect.failed(0, Failure.OFFLINE, mid, station.streams)
        reconnect.cancel()
        assertEquals(Recovery.Idle, reconnect.state)
        assertFalse(reconnect.networkAvailable())
        assertFalse(reconnect.due(1_000_000))
    }

    @Test fun afterAManualStopTheNextOutageStartsFromTheShortestInterval() {
        val reconnect = Reconnect()
        reconnect.failed(0, Failure.OFFLINE, mid, only)
        reconnect.due(1_000)
        reconnect.failed(1_000, Failure.OFFLINE, mid, only)
        reconnect.cancel()
        assertEquals(Recovery.Waiting(51_000, 1, Failure.OFFLINE), reconnect.failed(50_000, Failure.OFFLINE, mid, only))
        assertTrue(reconnect.networkAvailable())
    }

    @Test fun aNetworkThatReturnsWithoutAnOutageTriggersNothing() {
        val reconnect = Reconnect()
        assertFalse(reconnect.networkAvailable())
        assertFalse(reconnect.due(Long.MAX_VALUE))
    }

    @Test fun successfulPlaybackEndsTheOutageAndResetsTheInterval() {
        val reconnect = Reconnect()
        reconnect.failed(0, Failure.TIMEOUT, mid, only)
        reconnect.due(1_000)
        reconnect.failed(1_000, Failure.TIMEOUT, mid, only)
        reconnect.playing()
        assertEquals(Recovery.Idle, reconnect.state)
        assertFalse(reconnect.due(10_000))
        assertFalse(reconnect.networkAvailable())
        assertEquals(Recovery.Waiting(21_000, 1, Failure.TIMEOUT), reconnect.failed(20_000, Failure.TIMEOUT, mid, only))
    }

    @Test fun anUnreachableServerFallsBackToMirrorsAtOrBelowTheCurrentBitrateFirst() {
        val reconnect = Reconnect()
        assertEquals(Recovery.Switch(low), reconnect.failed(0, Failure.TIMEOUT, mid, station.streams))
        assertEquals(Recovery.Switch(low), reconnect.state)
        assertFalse(reconnect.due(100_000))
        assertFalse(reconnect.networkAvailable())
        assertEquals(Recovery.Switch(lossless), reconnect.failed(10, Failure.REFUSED, low, station.streams))
        assertEquals(Recovery.Switch(high), reconnect.failed(20, Failure.TIMEOUT, lossless, station.streams))
    }

    @Test fun noAddressIsTriedTwiceInOneOutageAndThenTheLastOneIsRetriedWithBackoff() {
        val reconnect = Reconnect()
        val pair = listOf(mid, low)
        assertEquals(Recovery.Switch(low), reconnect.failed(0, Failure.TIMEOUT, mid, pair))
        assertEquals(Recovery.Waiting(1_010, 1, Failure.TIMEOUT), reconnect.failed(10, Failure.TIMEOUT, low, pair))
        assertTrue(reconnect.due(1_010))
        assertEquals(Recovery.Waiting(3_020, 2, Failure.TIMEOUT), reconnect.failed(1_020, Failure.TIMEOUT, low, pair))
    }

    @Test fun mirrorsBecomeAvailableAgainAfterPlaybackRecovered() {
        val reconnect = Reconnect()
        val pair = listOf(mid, low)
        reconnect.failed(0, Failure.TIMEOUT, mid, pair)
        reconnect.playing()
        assertEquals(Recovery.Switch(mid), reconnect.failed(5_000, Failure.REFUSED, low, pair))
    }

    @Test fun mirrorsRespectTheNetworkLimitBecauseOnlyPermittedStreamsAreConsidered() {
        val reconnect = Reconnect()
        val allowed = station.streams.filter(Profile(limit = 128)::permits)
        assertEquals(Recovery.Switch(low), reconnect.failed(0, Failure.REFUSED, mid, allowed))
        assertEquals(Recovery.Waiting(1_010, 1, Failure.REFUSED), reconnect.failed(10, Failure.REFUSED, low, allowed))
    }

    @Test fun aPinnedManualStreamIsRetriedButNeverReplaced() {
        val reconnect = Reconnect()
        assertEquals(Recovery.Waiting(1_000, 1, Failure.TIMEOUT), reconnect.failed(0, Failure.TIMEOUT, high, listOf(high)))
        assertEquals(Recovery.GaveUp(Failure.UNSUPPORTED), reconnect.failed(2_000, Failure.UNSUPPORTED, high, listOf(high)))
    }

    @Test fun recoveryNeverLeavesTheStationWithoutPermission() {
        val reconnect = Reconnect()
        val foreign = other.streams.map { it.url }.toSet()
        var current = mid
        var now = 0L
        repeat(20) {
            val failure = Failure.entries[it % Failure.entries.size]
            when (val recovery = reconnect.failed(now, failure, current, station.streams)) {
                is Recovery.Switch -> {
                    assertTrue(recovery.stream in station.streams)
                    assertFalse(recovery.stream.url in foreign)
                    current = recovery.stream
                }
                else -> Unit
            }
            now += 100_000
            reconnect.due(now)
        }
    }

    @Test fun missingInternetNeverBlamesTheStreamOrSwitchesAway() {
        val reconnect = Reconnect()
        assertEquals(Recovery.Waiting(1_000, 1, Failure.OFFLINE), reconnect.failed(0, Failure.OFFLINE, mid, station.streams))
        assertTrue(reconnect.networkAvailable())
        assertEquals(Recovery.Switch(low), reconnect.failed(500, Failure.TIMEOUT, mid, station.streams))
        assertEquals(Recovery.Switch(lossless), reconnect.failed(600, Failure.TIMEOUT, low, station.streams))
    }

    @Test fun certificateAndFormatErrorsTryAMirrorButAreNotRetriedOnTheSameAddress() {
        val pair = listOf(mid, low)
        for (failure in listOf(Failure.CERTIFICATE, Failure.UNSUPPORTED)) {
            val reconnect = Reconnect()
            assertEquals(Recovery.Switch(low), reconnect.failed(0, failure, mid, pair))
            assertEquals(Recovery.GaveUp(failure), reconnect.failed(10, failure, low, pair))
            assertEquals(Recovery.GaveUp(failure), reconnect.state)
            assertFalse(reconnect.due(1_000_000))
            assertFalse(reconnect.networkAvailable())
        }
    }

    @Test fun aRegionalRestrictionStopsImmediatelyWithoutMirrorsOrRetries() {
        val reconnect = Reconnect()
        assertEquals(Recovery.GaveUp(Failure.REGION), reconnect.failed(0, Failure.REGION, mid, station.streams))
        assertFalse(reconnect.due(1_000_000))
    }

    @Test fun streamsWithUnknownBitrateFallBackInCatalogOrder() {
        val reconnect = Reconnect()
        assertEquals(Recovery.Switch(mid), reconnect.failed(0, Failure.TIMEOUT, lossless, station.streams))
        assertEquals(Recovery.Switch(low), reconnect.failed(10, Failure.TIMEOUT, mid, station.streams))
        assertEquals(Recovery.Switch(high), reconnect.failed(20, Failure.TIMEOUT, low, station.streams))
    }

    @Test fun customIntervalsAreUsedAndTheLastOneRepeats() {
        val reconnect = Reconnect(listOf(10, 20))
        assertEquals(10L, reconnect.failed(0, Failure.UNKNOWN, mid, only).retryAt())
        assertEquals(20L, reconnect.failed(0, Failure.UNKNOWN, mid, only).retryAt())
        assertEquals(20L, reconnect.failed(0, Failure.UNKNOWN, mid, only).retryAt())
    }

    @Test(expected = IllegalArgumentException::class) fun intervalsMustNotBeEmpty() {
        Reconnect(emptyList())
    }
}
