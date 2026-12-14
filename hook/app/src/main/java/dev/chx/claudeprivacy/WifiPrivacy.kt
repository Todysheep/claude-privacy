package dev.chx.claudeprivacy

import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import java.lang.reflect.Method
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

internal data class WifiRead(val signal: CollectionSignal, val replacement: Any?, val action: CollectionAction)

internal fun wifiReads(config: ProtectionConfig): Map<Method, WifiRead> = buildMap {
    if (!config.nearby && config.mode == GuardMode.OFF) return@buildMap
    val action = when {
        config.mode == GuardMode.OFF -> CollectionAction.IGNORED
        config.nearby -> CollectionAction.PROTECTED
        else -> CollectionAction.OBSERVED
    }
    val manager = WifiManager::class.java
    val info = WifiInfo::class.java
    fun add(owner: Class<*>, name: String, group: String, unavailable: Any, vararg parameters: Class<*>) {
        val method = try { owner.getDeclaredMethod(name, *parameters) }
        catch (missing: NoSuchMethodException) {
            // An incomplete OEM API must not prevent startup just to observe reads.
            if (config.nearby) throw missing
            return
        }
        check(method.returnType == unavailable.javaClass.kotlin.javaPrimitiveType)
        put(method, WifiRead(CollectionSignal("nearby.wifi_$group", true), unavailable.takeIf { config.nearby }, action))
    }
    add(manager, "isWifiEnabled", "state", false)
    add(manager, "getWifiState", "state", WifiManager.WIFI_STATE_UNKNOWN)
    for (name in listOf("is5GHzBandSupported", "is6GHzBandSupported", "is60GHzBandSupported"))
        add(manager, name, "band", false)
    add(manager, "isWifiStandardSupported", "standard", false, Integer.TYPE)
    for (name in listOf("isWpa3SaeSupported", "isWpa3SuiteBSupported", "isWapiSupported", "isEnhancedOpenSupported"))
        add(manager, name, "security", false)
    for (name in listOf("isEasyConnectSupported", "isEnhancedPowerReportingSupported", "isP2pSupported",
        "isPreferredNetworkOffloadSupported", "isStaApConcurrencySupported", "isTdlsSupported"))
        add(manager, name, "capability", false)
    add(info, "getWifiStandard", "standard", ScanResult.WIFI_STANDARD_UNKNOWN)
    add(info, "getLinkSpeed", "link", WifiInfo.LINK_SPEED_UNKNOWN)
    // Android WifiInfo uses these initial values before a link is available.
    add(info, "getFrequency", "link", -1)
    add(info, "getRssi", "link", -127)
}

internal class WifiReadCounter(private val executor: Executor, private val write: (Int) -> Unit) {
    private val pending = AtomicInteger()

    fun record() {
        // A burst of capability checks needs one queued ledger write per category.
        if (pending.incrementAndGet() != 1) return
        try { executor.execute { write(pending.getAndSet(0)) } }
        catch (busy: RejectedExecutionException) {
            pending.set(0)
            throw busy
        }
    }
}
