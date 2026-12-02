package dev.chx.claudeprivacy

import android.os.CancellationSignal
import okhttp3.Call
import java.io.IOException
import java.util.concurrent.Future
import javax.net.ssl.SSLException

internal class ExitAttempt(val generation: Int) {
    @Volatile private var cancelled = false
    @Volatile private var pending: Future<*>? = null
    @Volatile private var dns: CancellationSignal? = null
    @Volatile private var request: Call? = null
    @Volatile var stage = "queued"
    val isDone get() = pending?.isDone == true

    fun track(task: Future<*>) {
        pending = task
        if (cancelled) task.cancel(true)
    }

    fun track(signal: CancellationSignal) {
        dns = signal
        if (cancelled) signal.cancel()
    }

    fun track(call: Call) {
        request = call
        if (cancelled) call.cancel()
    }

    fun checkActive() {
        if (cancelled || Thread.currentThread().isInterrupted) throw InterruptedException("Exit assessment cancelled")
    }

    fun cancel() {
        cancelled = true
        request?.cancel()
        dns?.cancel()
        pending?.cancel(true)
    }
}

internal fun retryableExitFailure(error: Throwable) = error is IOException && error !is SSLException
