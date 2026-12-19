package dev.sputnik.radio

import org.junit.Assert.*
import org.junit.Test

class FailureTest {
    private fun http(status: Int?, online: Boolean = true) = classify(Signal(Fault.HTTP_STATUS, status, online))

    @Test fun anyConnectionProblemWithoutInternetIsReportedAsOffline() {
        for (fault in listOf(Fault.NETWORK, Fault.TIMEOUT, Fault.HTTP_STATUS, Fault.OTHER))
            assertEquals(fault.name, Failure.OFFLINE, classify(Signal(fault, 503, online = false)))
    }

    @Test fun certificateAndFormatProblemsAreNotMistakenForMissingInternet() {
        assertEquals(Failure.CERTIFICATE, classify(Signal(Fault.TLS)))
        assertEquals(Failure.CERTIFICATE, classify(Signal(Fault.TLS, online = false)))
        assertEquals(Failure.UNSUPPORTED, classify(Signal(Fault.FORMAT)))
        assertEquals(Failure.UNSUPPORTED, classify(Signal(Fault.FORMAT, online = false)))
    }

    @Test fun silentServersAreTimeoutsWhileTheDeviceIsOnline() {
        assertEquals(Failure.TIMEOUT, classify(Signal(Fault.TIMEOUT)))
        assertEquals(Failure.TIMEOUT, classify(Signal(Fault.NETWORK)))
        assertEquals(Failure.TIMEOUT, http(408))
        assertEquals(Failure.TIMEOUT, http(504))
    }

    @Test fun serverAnswersAreSplitIntoRefusalUnsupportedFormatAndRegionalRestriction() {
        for (status in listOf(400, 401, 403, 404, 410, 429, 500, 502, 503)) assertEquals("$status", Failure.REFUSED, http(status))
        assertEquals(Failure.UNSUPPORTED, http(415))
        assertEquals(Failure.REGION, http(451))
    }

    @Test fun onlyAConfirmedStatusCountsAsARegionalRestriction() {
        assertEquals(Failure.REFUSED, http(403))
        assertEquals(Failure.TIMEOUT, classify(Signal(Fault.NETWORK, 451)))
        assertEquals(Failure.OFFLINE, http(451, online = false))
    }

    @Test fun unexplainedProblemsStayUnknown() {
        assertEquals(Failure.UNKNOWN, classify(Signal(Fault.OTHER)))
        assertEquals(Failure.UNKNOWN, http(null))
        assertEquals(Failure.UNKNOWN, http(302))
    }

    @Test fun onlyTransientFailuresAreRetriedAutomatically() {
        assertEquals(
            setOf(Failure.OFFLINE, Failure.TIMEOUT, Failure.REFUSED, Failure.UNKNOWN),
            Failure.entries.filter { it.retryable }.toSet(),
        )
    }

    @Test fun anotherStreamIsOfferedUnlessTheDeviceIsOfflineOrTheRegionIsRestricted() {
        assertEquals(setOf(Failure.OFFLINE, Failure.REGION), Failure.entries.filterNot { it.canSwitchStream }.toSet())
    }

    @Test fun aRefusedPlainStreamIsNotRetriedButASecureMirrorMayTakeOver() {
        val failure = classify(Signal(Fault.PLAIN_REFUSED, online = false))
        assertEquals(Failure.PLAIN_OFF, failure)
        assertFalse(failure.retryable)
        assertTrue(failure.canSwitchStream)
    }
}
