package dev.chx.claudeprivacy

import android.os.Process
import android.util.Log
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal object DiagnosticEvents {
    fun record(event: String, vararg fields: String) {
        val tokens = listOf(event) + fields
        if (tokens.size > 8 || tokens.any { !it.matches(Regex("[A-Za-z0-9_=-]{1,64}")) }) return
        val message = tokens.joinToString(" ")
        if (message.length > 160) return
        Log.i("ClaudePrivacyDiag", "cpdiag t=${System.currentTimeMillis()} pid=${Process.myPid()} $message")
    }

    fun failureCode(error: Throwable): String = when {
        error is ExitDenied -> error.rejection.status
        error is WireContractException -> "privacy_contract_changed"
        error.message == "Unknown authority dev.chx.claudeprivacy.bridge" -> "bridge_not_visible"
        error.message == "Root command timed out" -> "root_timeout"
        error.message == "WATCHDOG_UNAVAILABLE" -> "watchdog_unavailable"
        error.message == "Network changed during probe" -> "network_changed"
        error is InterruptedException -> "cancelled"
        error is UnknownHostException -> "dns_failed"
        error is SocketTimeoutException -> "network_timeout"
        error is SSLException -> "tls_failed"
        error is ConnectException -> "connect_failed"
        error is IOException -> "connection_failed"
        else -> "operation_failed"
    }
}
