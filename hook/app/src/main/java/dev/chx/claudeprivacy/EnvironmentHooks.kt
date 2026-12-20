package dev.chx.claudeprivacy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.wifi.WifiInfo
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Method
import java.net.NetworkInterface
import java.util.Collections
import java.util.Enumeration
import java.util.concurrent.Executor
import java.util.function.Consumer

internal class EnvironmentHooks(
    private val context: Context, private val loader: ClassLoader,
    private val config: ProtectionConfig, private val values: JSONObject,
    private val reporter: CollectionReporter,
) {
    private val listeners = Collections.synchronizedMap(java.util.WeakHashMap<LocationListener, Long>())
    private val listenerSequence = java.util.concurrent.atomic.AtomicLong()
    private fun replace(type: String, name: String, gate: String, signal: String, body: (XC_MethodHook.MethodHookParam) -> Any?) {
        val hooks = XposedBridge.hookAllMethods(XposedHelpers.findClass(type, loader), name, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (ProtectionScope.internal) return
                try {
                    param.result = ProtectionScope.inside { body(param) }
                    reporter.record(gate, CollectionSignal("$gate.$signal", true),
                        if (config.mode == GuardMode.OFF) CollectionAction.IGNORED else CollectionAction.PROTECTED)
                } catch (error: Throwable) {
                    // Xposed resumes the original call if the callback itself throws.
                    param.throwable = SecurityException("Claude environment protection failed", error)
                    DiagnosticEvents.record("environment_call_failed")
                }
            }
        })
        check(hooks.isNotEmpty()) { "Missing protected API $type.$name" }
    }

    fun install(hideRoot: Boolean): Map<String, String> {
        if (config.locationEnabled) installLocation()
        installWifiReads()
        if (config.nearby) installNearby()
        if (config.sensors) {
            for (method in listOf("getSensorList", "getDynamicSensorList"))
                replace("android.hardware.SensorManager", method, "sensor", "list") { emptyList<Any>() }
            replace("android.hardware.SensorManager", "getDefaultSensor", "sensor", "default") { null }
            replace("android.hardware.SensorManager", "registerListener", "sensor", "sample") { false }
        }
        if (config.vpn) installNetwork()
        if (config.deviceTools) installDeviceTools()
        if (hideRoot) {
            val paths = setOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb", "/data/adb/ksu", "/data/adb/magisk")
            for (name in listOf("exists", "isFile", "isDirectory", "canRead", "canExecute")) {
                XposedBridge.hookAllMethods(File::class.java, name, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!ProtectionScope.internal && (param.thisObject as File).toPath().normalize().toString() in paths) {
                            param.result = false
                            if (config.mode != GuardMode.OFF)
                                reporter.record("root", CollectionSignal("root.file_probe", true), CollectionAction.PROTECTED)
                        }
                    }
                })
            }
        }
        return mapOf("location" to config.locationEnabled, "nearby" to config.nearby, "sensors" to config.sensors,
            "vpn" to config.vpn, "device_tools" to config.deviceTools, "root" to hideRoot)
            .mapValues { if (it.value) "installed" else "off" }
    }

    private fun fix(provider: String = "gps"): Location {
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) throw SecurityException("Claude has no location permission")
        val point = locationFix(config.latitude, config.longitude, fine)
        return Location(provider).apply {
            latitude = point.latitude; longitude = point.longitude; accuracy = point.accuracy
            altitude = 0.0; speed = 0f; bearing = 0f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
    }

    private fun installLocation() {
        val manager = "android.location.LocationManager"
        replace(manager, "getLastKnownLocation", "location", "last") { fix(it.args.firstOrNull() as? String ?: "gps") }
        replace(manager, "getCurrentLocation", "location", "current") { param ->
            val location = fix()
            val cancellation = param.args.filterIsInstance<CancellationSignal>().singleOrNull()
            val executor = param.args.filterIsInstance<Executor>().single()
            val consumer = param.args.filterIsInstance<Consumer<*>>().single()
            // LocationManager's documented consumer parameter is Consumer<Location>.
            @Suppress("UNCHECKED_CAST") val callback = consumer as Consumer<Location>
            executor.execute { if (cancellation?.isCanceled != true) callback.accept(location) }
            null
        }
        for (name in listOf("requestLocationUpdates", "requestSingleUpdate")) replace(manager, name, "location", "updates") { param ->
            val location = fix()
            val listener = param.args.filterIsInstance<LocationListener>().singleOrNull()
                ?: throw SecurityException("PendingIntent location subscriptions are disabled by Claude protection")
            val executor = param.args.filterIsInstance<Executor>().singleOrNull()
            val token = listenerSequence.incrementAndGet()
            listeners[listener] = token
            val task = Runnable {
                if (listeners[listener] != token) return@Runnable
                if (name == "requestSingleUpdate") listeners.remove(listener)
                listener.onLocationChanged(location)
            }
            if (executor != null) executor.execute(task)
            else Handler(param.args.filterIsInstance<Looper>().singleOrNull() ?: Looper.getMainLooper()).post(task)
            null
        }
        replace(manager, "removeUpdates", "location", "remove") { param ->
            param.args.filterIsInstance<LocationListener>().forEach { listeners.remove(it) }
            null
        }
        // Fused providers also expose Location objects through the same public getters.
        for ((method, value) in mapOf("getLatitude" to { fix().latitude }, "getLongitude" to { fix().longitude },
            "getAccuracy" to { fix().accuracy })) replace("android.location.Location", method, "location", "read") { value() }
        for ((method, value) in mapOf("getAltitude" to 0.0, "getSpeed" to 0f, "getBearing" to 0f, "getExtras" to null))
            replace("android.location.Location", method, "location", "read") { value }
        XposedBridge.hookAllMethods(Location::class.java, "writeToParcel", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (ProtectionScope.internal) return
                try { ProtectionScope.inside { (param.thisObject as Location).set(fix()) } }
                catch (error: Throwable) { param.throwable = SecurityException("Claude location serialization blocked", error) }
            }
        })
    }

    private fun installWifiReads() {
        for ((method, read) in wifiReads(config)) {
            val hook = XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (ProtectionScope.internal) return
                    if (read.replacement != null) param.result = read.replacement
                    // Throwing from a before-hook would let Xposed discard the protected result.
                    try { reporter.recordRead(read.signal, read.action) }
                    catch (_: RuntimeException) { DiagnosticEvents.record("wifi_observation_failed") }
                }
            })
            if (config.nearby) checkNotNull(hook) { "Missing protected Wi-Fi API ${method.name}" }
        }
    }

    private fun installNearby() {
        val bssid = wifiIdentity(values.getString("androidId"))
        replace("android.net.wifi.WifiManager", "getScanResults", "nearby", "wifi_scan") { emptyList<Any>() }
        replace("android.net.wifi.WifiManager", "getConnectionInfo", "nearby", "wifi_connection") {
            WifiInfo.Builder().setSsid("Network".toByteArray()).setBssid(bssid).build()
        }
        for ((method, value) in mapOf("getSSID" to "\"Network\"", "getBSSID" to bssid, "getMacAddress" to "02:00:00:00:00:00"))
            replace("android.net.wifi.WifiInfo", method, "nearby", "wifi_identity") { value }
        replace("android.bluetooth.BluetoothAdapter", "getBondedDevices", "nearby", "bluetooth_paired") { emptySet<Any>() }
        for (name in listOf("getConnectedDevices", "getDevicesMatchingConnectionStates"))
            replace("android.bluetooth.BluetoothManager", name, "nearby", "bluetooth_connected") { emptyList<Any>() }
        for (type in listOf("android.bluetooth.BluetoothDevice", "android.bluetooth.BluetoothAdapter")) {
            replace(type, "getAddress", "nearby", "bluetooth_identity") { "02:00:00:00:00:00" }
            replace(type, "getName", "nearby", "bluetooth_identity") { "Android" }
        }
        replace("android.bluetooth.le.BluetoothLeScanner", "startScan", "nearby", "bluetooth_scan") {
            if ((it.method as Method).returnType == Int::class.javaPrimitiveType) 0 else null
        }
        replace("android.telephony.TelephonyManager", "getAllCellInfo", "nearby", "cell_scan") { emptyList<Any>() }
        replace("android.telephony.TelephonyManager", "getCellLocation", "nearby", "cell_location") { null }
    }

    private fun installNetwork() {
        val caps = NetworkCapabilities::class.java
        for (method in listOf("hasTransport", "hasCapability", "getTransportInfo", "getTransportTypes", "getCapabilities")) {
            XposedBridge.hookAllMethods(caps, method, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (ProtectionScope.internal || param.hasThrowable()) return
                    when (method) {
                        "hasTransport" -> if (param.args.firstOrNull() == NetworkCapabilities.TRANSPORT_VPN) param.result = false
                        "hasCapability" -> if (param.args.firstOrNull() == NetworkCapabilities.NET_CAPABILITY_NOT_VPN) param.result = true
                        "getTransportInfo" -> if (param.result?.javaClass?.name == "android.net.VpnTransportInfo") param.result = null
                        "getTransportTypes" -> (param.result as? IntArray)?.let { types ->
                            param.result = types.filter { it != NetworkCapabilities.TRANSPORT_VPN }.toIntArray()
                        }
                        "getCapabilities" -> (param.result as? IntArray)?.let { capabilities ->
                            param.result = (capabilities.toList() + NetworkCapabilities.NET_CAPABILITY_NOT_VPN).distinct().toIntArray()
                        }
                    }
                    if (config.mode != GuardMode.OFF)
                        reporter.record("network", CollectionSignal("network.vpn_view", true), CollectionAction.PROTECTED)
                }
            })
        }
        XposedBridge.hookAllMethods(NetworkInterface::class.java, "getNetworkInterfaces", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (ProtectionScope.internal || param.hasThrowable()) return
                val entries = param.result as? Enumeration<*> ?: return
                val interfaces = entries.toList().filterIsInstance<NetworkInterface>().filterNot {
                    it.name.matches(Regex("(?i)(tun|tap|wg|tailscale|ppp|ipsec)[0-9_-]*"))
                }
                param.result = Collections.enumeration(interfaces)
            }
        })
        XposedBridge.hookAllMethods(NetworkInfo::class.java, "getType", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!ProtectionScope.internal && !param.hasThrowable() && param.result == 17) param.result = 1
            }
        })
    }

    private fun installDeviceTools() {
        for (name in listOf("getInstalledPackages", "getInstalledApplications"))
            replace("android.app.ApplicationPackageManager", name, "device_tool", "installed_apps") { emptyList<Any>() }
        for (name in listOf("queryUsageStats", "queryEventStats", "queryConfigurations"))
            replace("android.app.usage.UsageStatsManager", name, "device_tool", "usage") { emptyList<Any>() }
        val events = android.app.usage.UsageEvents::class.java.getDeclaredConstructor().apply { isAccessible = true }
        replace("android.app.usage.UsageStatsManager", "queryEvents", "device_tool", "usage_events") { events.newInstance() }
        replace("android.os.PowerManager", "getCurrentThermalStatus", "device_tool", "thermal") { 0 }
    }
}
