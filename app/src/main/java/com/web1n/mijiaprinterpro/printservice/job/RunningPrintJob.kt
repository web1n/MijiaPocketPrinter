package com.web1n.mijiaprinterpro.printservice.job

import com.web1n.mijiaprinterpro.protocol.PrinterClient
import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal class RunningPrintJob(val id: Int) {
    val cancelled = AtomicBoolean(false)
    val client = AtomicReference<PrinterClient?>(null)
    @Volatile
    var coroutine: Job? = null

    fun cancel() {
        cancelled.set(true)
        closeClient()
        coroutine?.cancel()
    }

    fun closeClient() {
        client.getAndSet(null)?.close()
    }
}
