package com.crowdmeasure.sdk.internal.measurement.collectors

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.util.concurrent.TimeUnit

class PerformanceCollectorTest {

    private fun ms(value: Long) = TimeUnit.MILLISECONDS.toNanos(value)

    @Test
    fun connectStopsWhereTlsStarts() {
        // connectEnd fires after TLS; TCP time ends at the TLS start.
        assertEquals(40L, PerformanceCollector.tcpConnectMs(ms(1_000), ms(1_040), ms(1_100)))
    }

    @Test
    fun connectWithoutTlsEndsAtConnectEnd() {
        assertEquals(60L, PerformanceCollector.tcpConnectMs(ms(1_000), 0L, ms(1_060)))
    }

    @Test
    fun tlsStartBeforeThisAttemptIsIgnored() {
        // A TLS start from an earlier, failed attempt must not end this attempt's TCP time.
        assertEquals(50L, PerformanceCollector.tcpConnectMs(ms(2_000), ms(1_500), ms(2_050)))
    }

    @Test
    fun connectWithoutStartIsNull() {
        assertNull(PerformanceCollector.tcpConnectMs(0L, ms(1_000), ms(1_100)))
    }

    @Test
    fun rateLimitAndServerErrorsAreFailedProbes() {
        assertFalse(PerformanceCollector.isAcceptedStatus(429))
        assertFalse(PerformanceCollector.isAcceptedStatus(500))
        assertFalse(PerformanceCollector.isAcceptedStatus(503))
        assertFalse(PerformanceCollector.isAcceptedStatus(599))
    }

    @Test
    fun otherStatusesAreValidRoundTrips() {
        listOf(200, 204, 206, 301, 302, 304, 403, 404, 416).forEach {
            assertTrue("status $it", PerformanceCollector.isAcceptedStatus(it))
        }
    }

    @Test
    fun cancelClosesTrackedSocketAndLaterOnes() {
        val canceller = BlockingCallCanceller()
        var first = false
        var second = false
        canceller.track(Closeable { first = true })

        canceller.cancel()
        assertTrue(first)
        assertThrows(CancellationException::class.java) { canceller.checkActive() }

        canceller.track(Closeable { second = true })
        assertTrue(second)
    }

    @Test
    fun untrackedSocketIsNotClosed() {
        val canceller = BlockingCallCanceller()
        var closed = false
        val socket = Closeable { closed = true }
        canceller.track(socket)
        canceller.untrack(socket)

        canceller.cancel()
        assertFalse(closed)
    }
}
