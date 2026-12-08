package com.web1n.mijiaprinterpro.setup

import com.web1n.mijiaprinterpro.protocol.PrinterClient
import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal class PrinterProbeOperation {
    private val cancelled = AtomicBoolean(false)
    private val activeClient = AtomicReference<PrinterClient?>(null)
    @Volatile
    private var coroutine: Job? = null

    fun attachCoroutine(job: Job) {
        coroutine = job
        if (cancelled.get()) {
            job.cancel()
        }
    }

    fun trackClient(client: PrinterClient?) {
        if (client == null) {
            activeClient.getAndSet(null)?.close()
            return
        }
        if (cancelled.get()) {
            client.close()
            return
        }
        activeClient.getAndSet(client)?.close()
        if (cancelled.get()) {
            activeClient.getAndSet(null)?.close()
        }
    }

    fun isCancelled(): Boolean {
        return cancelled.get()
    }

    fun cancel() {
        cancelled.set(true)
        activeClient.getAndSet(null)?.close()
        coroutine?.cancel()
    }
}
