package dev.chx.claudeprivacy

import org.junit.Assert.*
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.FutureTask
import javax.net.ssl.SSLHandshakeException

class ExitAssessmentTest {
    @Test fun cancellingAnAttemptAlsoCancelsWorkRegisteredAfterCancellation() {
        for (cancelFirst in listOf(false, true)) {
            val attempt = ExitAttempt(7)
            val queued = FutureTask { "unused" }
            if (cancelFirst) attempt.cancel()
            attempt.track(queued)
            if (!cancelFirst) attempt.cancel()
            assertTrue(queued.isCancelled)
            assertThrows(InterruptedException::class.java) { attempt.checkActive() }
        }
    }

    @Test fun retriesTemporaryConnectionsWhilePreservingPolicyAndCertificateFailures() {
        for (error in listOf(UnknownHostException(), SocketTimeoutException(), ConnectException())) {
            assertTrue(retryableExitFailure(error))
        }
        for (error in listOf(SSLHandshakeException("certificate"),
            ExitDenied(ExitRejection.NOT_LISTED, "8.8.4.4"),
            WireContractException("schema"), IllegalStateException("Root command timed out"), InterruptedException())) {
            assertFalse(retryableExitFailure(error))
        }
    }
}
