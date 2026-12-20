package dev.chx.claudeprivacy

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

private val legacyChecks = setOf("location", "nearby", "sensors", "vpn", "device_tools", "settings", "properties", "telemetry", "dynamic_code", "root")
internal val protectionChecks = legacyChecks + SensitiveRead.entries.map { it.check }
internal val collectionGates = setOf("sensitive", "setting", "property", "telemetry", "dynamic_code", "location", "nearby", "sensor", "network", "device_tool", "root")
private fun JSONObject.strictString(key: String): String = opt(key) as? String ?: error("Invalid collection field $key")
private fun JSONObject.positiveLong(key: String): Long {
    val value = (opt(key) as? Number)?.toDouble() ?: error("Invalid collection field $key")
    require(value.isFinite() && value >= 1.0 && value < Long.MAX_VALUE.toDouble() && value == kotlin.math.floor(value))
    return value.toLong()
}

internal class CollectionLedger(context: Context) : SQLiteOpenHelper(context, "collection-ledger.db", null, 1) {
    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sessions(id INTEGER PRIMARY KEY, pid INTEGER NOT NULL, version TEXT NOT NULL, mode TEXT NOT NULL, checks TEXT NOT NULL, started INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE events(id INTEGER PRIMARY KEY, session INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE, gate TEXT NOT NULL, signal TEXT NOT NULL, known INTEGER NOT NULL, action TEXT NOT NULL, first_seen INTEGER NOT NULL, last_seen INTEGER NOT NULL, observations INTEGER NOT NULL, fingerprint TEXT NOT NULL, drift INTEGER NOT NULL, UNIQUE(session, signal, action))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unsupported ledger schema")

    @Synchronized fun start(pid: Int, payload: String): String {
        require(payload.length <= 2048)
        val data = JSONObject(payload)
        val mode = data.strictString("mode")
        require(mode in setOf("off", "observe", "block"))
        val version = data.strictString("version")
        require(version.matches(Regex("[0-9.]{1,32}")))
        val checks = data.getJSONObject("checks")
        val names = checks.keys().asSequence().toSet()
        // Existing Hook processes may still use the previous session schema until restart.
        require(names == protectionChecks || names == legacyChecks)
        for (key in checks.keys()) require(checks.strictString(key) in setOf("installed", "off"))
        val db = writableDatabase
        db.beginTransaction()
        return try {
            val id = db.insertOrThrow("sessions", null, ContentValues().apply {
                put("pid", pid); put("version", version); put("mode", mode)
                put("checks", checks.toString()); put("started", System.currentTimeMillis())
            })
            db.execSQL("DELETE FROM sessions WHERE id NOT IN (SELECT id FROM sessions ORDER BY id DESC LIMIT 20)")
            db.setTransactionSuccessful()
            id.toString()
        } finally { db.endTransaction() }
    }

    @Synchronized fun record(pid: Int, payload: String) {
        require(payload.length <= 1024)
        val data = JSONObject(payload)
        val session = data.positiveLong("session")
        val gate = data.strictString("gate")
        val signal = data.strictString("signal")
        val known = data.get("known") as? Boolean ?: error("Invalid known flag")
        val action = data.strictString("action")
        val countable = known && action in setOf("observed", "protected") &&
            (signal.startsWith("nearby.wifi_") || SensitiveRead.entries.any { it.signal.id == signal })
        // Single observations from already-running older Hooks omit the batch size.
        val observations = if (data.has("observations")) {
            require(countable)
            data.positiveLong("observations").also { require(it <= Int.MAX_VALUE) }
        } else 1L
        val fingerprint = if (data.has("fingerprint")) data.strictString("fingerprint") else ""
        require(gate in collectionGates && signal.startsWith("$gate.") && signal.matches(Regex("[a-z][a-z0-9_.-]{0,95}")))
        if (gate == "sensitive") require(countable)
        require(if (known) !signal.contains(".unknown.") else signal.matches(Regex("$gate\\.unknown\\.[0-9a-f]{16}")))
        require(action in setOf("observed", "trusted", "blocked", "protected"))
        require(fingerprint.isEmpty() || (gate == "telemetry" && known && fingerprint.matches(Regex("[0-9a-f]{64}"))))
        val db = writableDatabase
        db.rawQuery("SELECT id FROM sessions WHERE id=? AND pid=?", arrayOf(session.toString(), pid.toString())).use {
            require(it.moveToFirst()) { "Unknown collection session" }
        }
        db.beginTransaction()
        try {
            val prior = if (fingerprint.isEmpty()) "" else db.rawQuery(
                "SELECT fingerprint FROM events WHERE signal=? AND fingerprint<>'' ORDER BY last_seen DESC, id DESC LIMIT 1",
                arrayOf(signal),
            ).use { if (it.moveToFirst()) it.getString(0) else "" }
            val now = System.currentTimeMillis()
            val drift = fingerprint.isNotEmpty() && prior.isNotEmpty() && prior != fingerprint
            val existing = db.rawQuery("SELECT id FROM events WHERE session=? AND signal=? AND action=?",
                arrayOf(session.toString(), signal, action)).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (existing == null) db.insertOrThrow("events", null, ContentValues().apply {
                put("session", session); put("gate", gate); put("signal", signal); put("known", if (known) 1 else 0)
                put("action", action); put("first_seen", now); put("last_seen", now); put("observations", observations)
                put("fingerprint", fingerprint); put("drift", if (drift) 1 else 0)
            }) else db.execSQL(
                "UPDATE events SET last_seen=?, observations=MIN(observations+?, 2147483647), fingerprint=?, drift=MAX(drift,?) WHERE id=?",
                arrayOf<Any>(now, observations, fingerprint, if (drift) 1 else 0, existing),
            )
            db.execSQL("DELETE FROM events WHERE id NOT IN (SELECT id FROM events ORDER BY last_seen DESC, id DESC LIMIT 512)")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    @Synchronized fun report(): JSONObject {
        val db = readableDatabase
        db.beginTransaction()
        return try {
            val sessions = JSONArray()
            db.rawQuery("SELECT id, version, mode, checks, started FROM sessions ORDER BY id DESC LIMIT 20", null).use { rows ->
                while (rows.moveToNext()) sessions.put(JSONObject().put("id", rows.getLong(0)).put("version", rows.getString(1))
                    .put("mode", rows.getString(2)).put("checks", JSONObject(rows.getString(3))).put("startedAt", rows.getLong(4)))
            }
            val events = JSONArray()
            db.rawQuery("SELECT session, gate, signal, known, action, first_seen, last_seen, observations, drift FROM events ORDER BY last_seen DESC, id DESC LIMIT 512", null).use { rows ->
                while (rows.moveToNext()) events.put(JSONObject().put("session", rows.getLong(0)).put("gate", rows.getString(1))
                    .put("signal", rows.getString(2)).put("known", rows.getInt(3) == 1).put("action", rows.getString(4))
                    .put("firstSeen", rows.getLong(5)).put("lastSeen", rows.getLong(6)).put("observations", rows.getInt(7))
                    .put("drift", rows.getInt(8) == 1))
            }
            JSONObject().put("schemaVersion", 1).put("sessions", sessions).put("events", events).also {
                db.setTransactionSuccessful()
            }
        } finally { db.endTransaction() }
    }

    @Synchronized fun clear() {
        // Keep active session identities so running Claude processes can continue reporting.
        writableDatabase.delete("events", null, null)
    }
}
