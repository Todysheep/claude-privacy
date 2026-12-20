package dev.chx.claudeprivacy

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.database.MatrixCursor
import android.location.Location
import android.media.AudioRecord
import android.net.Uri
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

internal class SensitiveReadHooks(
    context: Context, private val config: ProtectionConfig, private val reporter: CollectionReporter,
    private val foreground: () -> Boolean,
) {
    private val keyguard by lazy { context.getSystemService(KeyguardManager::class.java) }

    private fun locked(): Boolean = try {
        keyguard?.isKeyguardLocked != false
    } catch (_: RuntimeException) { true }

    fun install(): Map<String, String> {
        for (kind in SensitiveRead.entries) {
            if (!kind.enabled(config) && config.mode == GuardMode.OFF) continue
            when (kind) {
                SensitiveRead.CALENDAR -> for (owner in listOf(ContentResolver::class.java, ContentProviderClient::class.java))
                    intercept(owner, "query", kind) { param ->
                        val projection = param.args.getOrNull(1) as? Array<*>
                        MatrixCursor(projection?.filterIsInstance<String>()?.toTypedArray() ?: emptyArray(), 0)
                    }
                SensitiveRead.CLIPBOARD -> {
                    for (name in listOf("getPrimaryClip", "getPrimaryClipDescription", "getText"))
                        intercept(ClipboardManager::class.java, name, kind) { null }
                    for (name in listOf("hasPrimaryClip", "hasText"))
                        intercept(ClipboardManager::class.java, name, kind) { false }
                }
                SensitiveRead.LOCATION -> for (name in listOf("getLatitude", "getLongitude"))
                    intercept(Location::class.java, name, kind) { 0.0 }
                SensitiveRead.AUDIO -> installAudio()
            }
        }
        return SensitiveRead.entries.associate { it.check to if (it.enabled(config)) "installed" else "off" }
    }

    private fun intercept(owner: Class<*>, name: String, kind: SensitiveRead,
                          replacement: (XC_MethodHook.MethodHookParam) -> Any?) {
        // Run before the optional fixed-location provider, including when both protections are on.
        val hooks = XposedBridge.hookAllMethods(owner, name, object : XC_MethodHook(100) {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (kind == SensitiveRead.CALENDAR) {
                    val uri = param.args.firstOrNull() as? Uri ?: return
                    if (!isCalendarProvider(uri.scheme, uri.authority)) return
                }
                val visible = foreground()
                val decision = kind.decide(config, visible, visible && locked())
                if (decision.restrict) {
                    try { param.result = replacement(param) }
                    catch (error: RuntimeException) {
                        param.throwable = SecurityException("Sensitive read unavailable", error)
                    }
                }
                record(kind, decision.action)
            }
        })
        if (kind.enabled(config)) check(hooks.isNotEmpty()) { "Missing protected API $name" }
    }

    private fun record(kind: SensitiveRead, action: CollectionAction) {
        // A failed ledger submission must not make Xposed discard a protected result.
        try { reporter.recordRead(kind.signal, action) }
        catch (_: RuntimeException) { DiagnosticEvents.record("sensitive_observation_failed") }
    }

    private fun installAudio() {
        val inLockedRead = AtomicBoolean()
        val hooks = XposedBridge.hookAllMethods(AudioRecord::class.java, "read", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (locked()) param.setObjectExtra("cp.audio.locked", true)
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val count = param.result as? Int ?: return
                if (count <= 0) return
                // A blocking read may straddle either edge of the lock screen.
                val restrictedTime = param.getObjectExtra("cp.audio.locked") == true || locked()
                val decision = SensitiveRead.AUDIO.decide(config, foreground(), restrictedTime)
                if (decision.restrict) {
                    try {
                        val buffer = param.args[0]
                        silencePcm(buffer, if (buffer is ByteBuffer) 0 else param.args[1] as Int, count)
                    } catch (_: RuntimeException) {
                        param.result = AudioRecord.ERROR_INVALID_OPERATION
                    }
                }
                // Count lock episodes, not a Binder transaction per audio frame.
                if (!inLockedRead.getAndSet(restrictedTime) && restrictedTime) record(SensitiveRead.AUDIO, decision.action)
            }
        })
        if (config.lockedAudio) check(hooks.isNotEmpty()) { "Missing AudioRecord.read" }
    }
}
