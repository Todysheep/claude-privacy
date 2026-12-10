package dev.chx.claudeprivacy

import java.security.MessageDigest
import kotlin.math.cos
import kotlin.math.round

internal enum class GuardMode { OFF, OBSERVE, BLOCK }
internal enum class CollectionAction { IGNORED, OBSERVED, TRUSTED, BLOCKED, PROTECTED }
internal data class CollectionSignal(val id: String, val known: Boolean)

internal fun enforceCollectionBlock(revoke: () -> Unit, record: () -> Unit, exit: () -> Unit, onFailure: () -> Unit) {
    try { revoke(); record() }
    catch (_: Throwable) { onFailure() }
    finally { exit() }
}

internal fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal fun collectionSignal(gate: String, key: String, knownKeys: Set<String>): CollectionSignal {
    require(gate.matches(Regex("[a-z_]{1,24}")))
    val known = key in knownKeys && key.matches(Regex("[a-zA-Z0-9_.-]{1,60}"))
    return CollectionSignal(if (known) "$gate.${key.lowercase(java.util.Locale.ROOT)}" else "$gate.unknown.${digest(key).take(16)}", known)
}

internal fun collectionAction(mode: GuardMode, signal: CollectionSignal, trusted: Set<String>): CollectionAction = when {
    mode == GuardMode.OFF -> CollectionAction.IGNORED
    signal.id in trusted -> CollectionAction.TRUSTED
    mode == GuardMode.BLOCK && !signal.known -> CollectionAction.BLOCKED
    else -> CollectionAction.OBSERVED
}

internal data class LocationFix(val latitude: Double, val longitude: Double, val accuracy: Float)

internal fun locationFix(latitude: Double, longitude: Double, fine: Boolean): LocationFix {
    require(latitude.isFinite() && latitude in -90.0..90.0 && longitude.isFinite() && longitude in -180.0..180.0)
    if (fine) return LocationFix(latitude, longitude, 100f)
    val latStep = 3000.0 / 111320.0
    val lat = (round(latitude / latStep) * latStep).coerceIn(-90.0, 90.0)
    val lonStep = 3000.0 / (111320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
    val lon = (round(longitude / lonStep) * lonStep).coerceIn(-180.0, 180.0)
    return LocationFix(lat, lon, 3000f)
}

internal fun wifiIdentity(androidId: String): String = "02:" + digest(androidId).take(10).chunked(2).joinToString(":")
