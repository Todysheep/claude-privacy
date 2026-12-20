package dev.chx.claudeprivacy

import org.json.JSONArray
import org.json.JSONObject

internal data class ProtectionConfig(
    val mode: GuardMode, val trusted: Set<String>, val locationEnabled: Boolean,
    val latitude: Double, val longitude: Double, val nearby: Boolean,
    val sensors: Boolean, val vpn: Boolean, val deviceTools: Boolean,
    val isolateLan: Boolean = true, val lanExceptions: List<String> = emptyList(),
    val backgroundCalendar: Boolean = true, val backgroundClipboard: Boolean = true,
    val backgroundLocation: Boolean = true, val lockedAudio: Boolean = true,
) {
    fun lanPolicy() = if (!isolateLan) "open" else (listOf("deny") + lanExceptions).joinToString(",")

    fun toJson(): JSONObject = JSONObject().put("mode", mode.name.lowercase(java.util.Locale.ROOT))
        .put("trustedSignals", JSONArray(trusted.toList()))
        .put("location", JSONObject().put("enabled", locationEnabled).put("latitude", latitude).put("longitude", longitude))
        .put("nearby", nearby).put("sensors", sensors).put("vpn", vpn).put("deviceTools", deviceTools)
        .put("isolateLan", isolateLan).put("lanExceptions", JSONArray(lanExceptions))
        .put("backgroundCalendar", backgroundCalendar).put("backgroundClipboard", backgroundClipboard)
        .put("backgroundLocation", backgroundLocation).put("lockedAudio", lockedAudio)

    companion object {
        val DEFAULT = ProtectionConfig(GuardMode.OBSERVE, emptySet(), false, 37.7749, -122.4194, false, false, false, true)

        fun fromConfig(config: JSONObject): ProtectionConfig {
            // Persisted configurations from published 0.1.x releases have no protection section.
            if (!config.has("claudeProtection")) return DEFAULT
            val value = config.opt("claudeProtection") as? JSONObject ?: error("Claude 保护设置无效")
            fun boolean(obj: JSONObject, key: String) = obj.opt(key) as? Boolean ?: error("Claude $key 开关无效")
            val mode = when (value.opt("mode")) {
                "off" -> GuardMode.OFF
                "observe" -> GuardMode.OBSERVE
                "block" -> GuardMode.BLOCK
                else -> error("采集保镖模式无效")
            }
            val trusted = value.opt("trustedSignals") as? JSONArray ?: error("信任信号列表无效")
            require(trusted.length() <= 128) { "信任信号超过 128 条" }
            val signals = (0 until trusted.length()).map {
                (trusted.opt(it) as? String)?.takeIf { signal -> signal.matches(Regex("[a-z][a-z0-9_.-]{0,95}")) }
                    ?: error("信任信号无效")
            }.toSet()
            val location = value.opt("location") as? JSONObject ?: error("模拟定位无效")
            val latitude = (location.opt("latitude") as? Number)?.toDouble() ?: error("纬度无效")
            val longitude = (location.opt("longitude") as? Number)?.toDouble() ?: error("经度无效")
            locationFix(latitude, longitude, true)
            // Published backups through v0.2.5 lack these keys. Explicit nulls must fail validation.
            fun restriction(key: String) = !value.has(key) || boolean(value, key)
            val hosts = if (value.has("lanExceptions")) value.getJSONArray("lanExceptions") else JSONArray()
            require(hosts.length() <= 16) { "最多允许 16 个内网 IPv4" }
            val exceptions = (0 until hosts.length()).map {
                val host = hosts.opt(it) as? String ?: error("内网 IPv4 无效")
                require(isPrivateLanHost(host)) { "内网 IPv4 无效" }
                host
            }.distinct()
            return ProtectionConfig(mode, signals, boolean(location, "enabled"), latitude, longitude,
                boolean(value, "nearby"), boolean(value, "sensors"), boolean(value, "vpn"), boolean(value, "deviceTools"),
                restriction("isolateLan"), exceptions, restriction("backgroundCalendar"),
                restriction("backgroundClipboard"), restriction("backgroundLocation"), restriction("lockedAudio"))
        }
    }
}

internal object ProtectionScope {
    private val depth = ThreadLocal.withInitial { 0 }
    private val hookOwners = listOf("ProtectionScope", "CollectionHooks", "EnvironmentHooks", "CollectionReporter", "SensitiveReadHooks")
        .map { "dev.chx.claudeprivacy.$it" }
    // Controller code shares the target process; its probes and readbacks must use the real route.
    val internal get() = (depth.get() ?: 0) > 0 || Thread.currentThread().stackTrace.any { frame ->
        frame.className.startsWith("dev.chx.claudeprivacy.") &&
            hookOwners.none {
                frame.className == it || frame.className.startsWith("$it\$")
            }
    }
    fun <T> inside(action: () -> T): T {
        depth.set((depth.get() ?: 0) + 1)
        return try { action() } finally { depth.set((depth.get() ?: 1) - 1) }
    }
}
