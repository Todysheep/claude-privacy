package dev.chx.claudeprivacy

import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

class WifiPrivacyTest {
    private val manager = WifiManager::class.java
    private val info = WifiInfo::class.java

    @Test fun limitsOnlyTheReadSignaturesUsedForWifiStateCapabilitiesAndLinkDetails() {
        val reads = wifiReads(ProtectionConfig.DEFAULT.copy(nearby = true))
        val booleans = listOf(
            "isWifiEnabled", "is5GHzBandSupported", "is6GHzBandSupported", "is60GHzBandSupported",
            "isEasyConnectSupported", "isEnhancedOpenSupported", "isEnhancedPowerReportingSupported",
            "isP2pSupported", "isPreferredNetworkOffloadSupported", "isStaApConcurrencySupported",
            "isTdlsSupported", "isWapiSupported", "isWpa3SaeSupported", "isWpa3SuiteBSupported",
        ).map { manager.getDeclaredMethod(it) } +
            manager.getDeclaredMethod("isWifiStandardSupported", Integer.TYPE)
        for (method in booleans) assertEquals(method.name, false, reads[method]?.replacement)
        assertEquals(4, reads[manager.getDeclaredMethod("getWifiState")]?.replacement)
        assertEquals(0, reads[info.getDeclaredMethod("getWifiStandard")]?.replacement)
        assertEquals(-1, reads[info.getDeclaredMethod("getFrequency")]?.replacement)
        assertEquals(-1, reads[info.getDeclaredMethod("getLinkSpeed")]?.replacement)
        assertEquals(-127, reads[info.getDeclaredMethod("getRssi")]?.replacement)
        assertEquals(20, reads.size)
        assertFalse(reads.containsKey(manager.getDeclaredMethod("setWifiEnabled", java.lang.Boolean.TYPE)))
        assertFalse(reads.containsKey(manager.getDeclaredMethod("createWifiLock", String::class.java)))
    }

    @Test fun recordingIsIndependentOfProtectionAndKnownWifiReadsNeverTripTheGuard() {
        for (mode in GuardMode.entries) for (protect in listOf(false, true)) {
            val reads = wifiReads(ProtectionConfig.DEFAULT.copy(mode = mode, nearby = protect))
            if (!protect && mode == GuardMode.OFF) {
                assertTrue(reads.isEmpty())
                continue
            }
            assertEquals(20, reads.size)
            for (read in reads.values) {
                assertEquals(protect, read.replacement != null)
                assertTrue(read.signal.known)
                assertTrue(read.signal.id.matches(Regex("nearby\\.wifi_[a-z_]+")))
                assertEquals(when {
                    mode == GuardMode.OFF -> CollectionAction.IGNORED
                    protect -> CollectionAction.PROTECTED
                    else -> CollectionAction.OBSERVED
                }, read.action)
            }
        }
    }

    @Test fun repeatedCallsAreCountedAcrossBurstsAndQueueRejectionDoesNotSilenceFutureReads() {
        val queue = ArrayDeque<Runnable>()
        val written = mutableListOf<Int>()
        var busy = true
        val counter = WifiReadCounter(Executor { task ->
            if (busy) throw RejectedExecutionException()
            queue.add(task)
        }) { count -> written.add(count) }
        assertThrows(RejectedExecutionException::class.java) { counter.record() }
        busy = false
        repeat(200) { counter.record() }
        assertEquals(1, queue.size)
        queue.removeFirst().run()
        counter.record()
        queue.removeFirst().run()
        assertEquals(listOf(200, 1), written)
    }
}
