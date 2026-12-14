package dev.chx.claudeprivacy

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal class CollectionReporter(private val context: Context) {
    @Volatile private var session = 0L
    private val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val wifiCounts = ConcurrentHashMap<CollectionSignal, WifiReadCounter>()
    private val executor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(128),
        { task -> Thread(task, "ClaudePrivacyLedger").apply { isDaemon = true } })

    fun start(config: ProtectionConfig, checks: Map<String, String>) = ProtectionScope.inside {
        val info = context.packageManager.getPackageInfo(TargetApp.CLAUDE.packageName, 0)
        val payload = JSONObject().put("version", info.versionName ?: info.longVersionCode.toString())
            .put("mode", config.mode.name.lowercase(java.util.Locale.ROOT)).put("checks", JSONObject(checks))
        session = call("collection-start", payload.toString()).toLong().also { require(it > 0) }
    }

    fun recordWifi(read: WifiRead) {
        if (read.action == CollectionAction.IGNORED || session == 0L) return
        val counter = wifiCounts.computeIfAbsent(read.signal) { signal ->
            WifiReadCounter(executor) { count -> write("nearby", signal, read.action, "", count) }
        }
        try { counter.record() }
        catch (_: RejectedExecutionException) { DiagnosticEvents.record("collection_queue_full") }
    }

    fun record(gate: String, signal: CollectionSignal, action: CollectionAction, fingerprint: String = "") {
        // Block records arrive through the controller after it has revoked access.
        if (action == CollectionAction.IGNORED || (action != CollectionAction.BLOCKED && ProtectionScope.internal)) return
        // A changed telemetry digest must still reach the drift detector in the same process.
        val deduplication = "${signal.id}:$action:$fingerprint"
        if (action != CollectionAction.BLOCKED && (seen.size >= 1024 || !seen.add(deduplication))) return
        if (action == CollectionAction.BLOCKED) return write(gate, signal, action, fingerprint, 1)
        try { executor.execute { write(gate, signal, action, fingerprint, 1) } }
        catch (_: RejectedExecutionException) { DiagnosticEvents.record("collection_queue_full") }
    }

    private fun write(gate: String, signal: CollectionSignal, action: CollectionAction, fingerprint: String, count: Int) {
        try {
            val payload = JSONObject().put("session", session).put("gate", gate).put("signal", signal.id)
                .put("known", signal.known).put("action", action.name.lowercase(java.util.Locale.ROOT))
                .put("fingerprint", fingerprint)
            if (count > 1) payload.put("observations", count)
            ProtectionScope.inside { call("collection-event", payload.toString()) }
        } catch (_: RuntimeException) { DiagnosticEvents.record("collection_write_failed") }
    }

    private fun call(method: String, payload: String): String = context.contentResolver.call(
        Uri.parse("content://dev.chx.claudeprivacy.bridge"), method, payload, null,
    )?.getString("result") ?: error("Collection ledger unavailable")
}
