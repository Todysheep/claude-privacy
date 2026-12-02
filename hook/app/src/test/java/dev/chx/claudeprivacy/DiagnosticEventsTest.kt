package dev.chx.claudeprivacy

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class DiagnosticEventsTest {
    @Test fun exportsFixedFailureCodesWithoutExceptionMessagesOrAddresses() {
        assertEquals("watchdog_unavailable", DiagnosticEvents.failureCode(ExitDenied(ExitRejection.WATCHDOG_UNAVAILABLE)))
        assertEquals("bridge_not_visible", DiagnosticEvents.failureCode(IllegalArgumentException("Unknown authority dev.chx.claudeprivacy.bridge")))
        assertEquals("root_timeout", DiagnosticEvents.failureCode(IllegalStateException("Root command timed out")))
        assertEquals("operation_failed", DiagnosticEvents.failureCode(IllegalStateException("Cookie=private; IP=8.8.4.4")))
        assertEquals("privacy_contract_changed", DiagnosticEvents.failureCode(WireContractException("Privacy field schema changed")))
        assertEquals("ip_denied", DiagnosticEvents.failureCode(ExitDenied(ExitRejection.NOT_LISTED, "8.8.4.4")))
        assertEquals("dns_failed", DiagnosticEvents.failureCode(UnknownHostException("private host")))
        assertEquals("network_timeout", DiagnosticEvents.failureCode(SocketTimeoutException("private address")))
        assertEquals("connect_failed", DiagnosticEvents.failureCode(ConnectException("private address")))
        assertEquals("tls_failed", DiagnosticEvents.failureCode(SSLHandshakeException("private certificate")))
    }
}
