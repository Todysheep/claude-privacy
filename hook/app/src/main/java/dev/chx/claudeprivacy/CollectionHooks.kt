package dev.chx.claudeprivacy

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.provider.Settings
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File

internal class CollectionHooks(
    private val context: Context, private val config: ProtectionConfig,
    private val reporter: CollectionReporter, private val block: (() -> Unit) -> Unit,
) {
    private val settings = setOf("android_id", "adb_enabled", "development_settings_enabled", "install_non_market_apps",
        "accessibility_enabled", "enabled_accessibility_services", "default_input_method", "enabled_input_methods",
        "bluetooth_name", "device_name", "mock_location", "location_mode", "location_providers_allowed",
        "http_proxy", "private_dns_mode", "private_dns_specifier", "airplane_mode_on", "auto_time_zone", "auto_time")
    private val properties = setOf("ro.product.manufacturer", "ro.product.brand", "ro.product.model", "ro.product.device",
        "ro.product.name", "ro.build.fingerprint", "ro.build.tags", "ro.build.type", "ro.build.version.release",
        "ro.build.version.sdk", "ro.build.version.security_patch", "ro.debuggable", "ro.secure", "ro.kernel.qemu",
        "ro.boot.verifiedbootstate", "ro.boot.flash.locked", "persist.sys.timezone", "persist.sys.locale",
        "gsm.sim.operator.numeric", "gsm.sim.operator.iso-country", "gsm.sim.operator.alpha",
        "gsm.operator.numeric", "gsm.operator.iso-country", "gsm.operator.alpha")
    private val metadata = setOf("country", "locale", "mcc_mnc", "tz-offset", "fingerprint", "net-type",
        "mobile-subtype", "os-build", "os-uild", "manufacturer", "model", "device", "product", "hardware",
        "sdk-version", "application_build")

    fun install(loader: ClassLoader): Map<String, String> {
        val enabled = config.mode != GuardMode.OFF
        if (enabled) {
            for (type in listOf(Settings.Secure::class.java, Settings.System::class.java, Settings.Global::class.java)) {
                for (name in listOf("getString", "getStringForUser")) XposedBridge.hookAllMethods(type, name, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val key = param.args.getOrNull(1) as? String ?: return
                        inspect(param, "setting", key, settings)
                    }
                })
            }
            val systemProperties = XposedHelpers.findClass("android.os.SystemProperties", loader)
            for (name in listOf("get", "getInt", "getLong", "getBoolean")) {
                XposedBridge.hookAllMethods(systemProperties, name, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val key = param.args.firstOrNull() as? String ?: return
                        inspect(param, "property", key, properties)
                    }
                })
            }
            val app = context.applicationInfo
            val installed = (listOf(app.sourceDir) + app.splitSourceDirs.orEmpty()).map { File(it).absolutePath }.toSet()
            for (type in listOf("dalvik.system.DexClassLoader", "dalvik.system.InMemoryDexClassLoader")) {
                XposedBridge.hookAllConstructors(XposedHelpers.findClass(type, loader), object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val path = param.args.firstOrNull() as? String
                        val key = if (path != null && path.split(':').all { it in installed }) "installed_apk" else path ?: "memory_dex"
                        inspect(param, "dynamic_code", key, setOf("installed_apk"))
                    }
                })
            }
            for (name in listOf("insert", "insertOrThrow", "insertWithOnConflict")) {
                XposedBridge.hookAllMethods(SQLiteDatabase::class.java, name, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (ProtectionScope.internal || param.args.firstOrNull() != "event_metadata") return
                        val database = param.thisObject as SQLiteDatabase
                        if (!database.path.endsWith("/com.google.android.datatransport.events")) return
                        val values = param.args.filterIsInstance<ContentValues>().singleOrNull() ?: return
                        val key = values.get("name") as? String ?: return
                        val fingerprint = ProtectionScope.inside {
                            if (key in metadata) (values.get("value") as? String)?.takeIf { it.length <= 512 }?.let(::digest).orEmpty() else ""
                        }
                        inspect(param, "telemetry", key, metadata, fingerprint)
                    }
                })
            }
        }
        return listOf("settings", "properties", "telemetry", "dynamic_code").associateWith { if (enabled) "installed" else "off" }
    }

    private fun inspect(param: XC_MethodHook.MethodHookParam, gate: String, key: String, baseline: Set<String>, fingerprint: String = "") {
        if (ProtectionScope.internal) return
        val signal = ProtectionScope.inside { collectionSignal(gate, key, baseline) }
        val action = collectionAction(config.mode, signal, config.trusted)
        if (action == CollectionAction.BLOCKED) {
            param.throwable = SecurityException("Claude collection guard blocked an unknown signal")
            block { reporter.record(gate, signal, action, fingerprint) }
        } else reporter.record(gate, signal, action, fingerprint)
    }
}
