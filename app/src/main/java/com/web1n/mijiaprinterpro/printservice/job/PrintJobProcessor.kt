package com.web1n.mijiaprinterpro.printservice.job

import android.content.Context
import android.printservice.PrintJob
import android.util.Log
import com.web1n.mijiaprinterpro.bluetooth.BondedPrinterConnector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

internal class PrintJobProcessor(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val printerOperationMutex: Mutex,
) {
    private val runningJobs = ConcurrentHashMap<PrintJob, RunningPrintJob>()
    private val nextJobId = AtomicInteger(1)

    fun enqueue(printJob: PrintJob) {
        val running = RunningPrintJob(nextJobId.getAndIncrement())
        val existing = runningJobs.putIfAbsent(printJob, running)
        if (existing != null) {
            Log.w(TAG, "Ignoring duplicate print job callback")
            return
        }
        Log.i(TAG, "Job ${running.id} queued")
        running.coroutine = serviceScope.launch(Dispatchers.IO) {
            executeJob(printJob, running)
        }
    }

    fun cancel(printJob: PrintJob) {
        val running = runningJobs.remove(printJob)
        if (running != null) {
            running.cancel()
            Log.i(TAG, "Job ${running.id} cancellation requested")
        }
        PrintJobReporter(printJob).cancelFromFrameworkCallback()
    }

    fun cancelAll() {
        val jobs = runningJobs.keys.toList()
        for (printJob in jobs) {
            cancel(printJob)
        }
    }

    private suspend fun executeJob(printJob: PrintJob, running: RunningPrintJob) {
        try {
            printerOperationMutex.withLock {
                PrintJobRunner(
                    context = context,
                    running = running,
                    connector = BondedPrinterConnector(context),
                    reporter = PrintJobReporter(printJob),
                ).run()
            }
        } catch (error: CancellationException) {
            if (DEBUG) Log.d(TAG, "Job ${running.id} coroutine cancelled")
        } catch (error: Exception) {
            Log.e(TAG, "Job ${running.id} processor failed", error)
            PrintJobReporter(printJob).fail(errorMessage(error))
        } finally {
            running.closeClient()
            runningJobs.remove(printJob, running)
            if (DEBUG) Log.d(TAG, "Job ${running.id} worker finished")
        }
    }

    private fun errorMessage(error: Exception): String {
        val message = error.message
        if (!message.isNullOrBlank() && message.all { character ->
                character.code in 0x20..0x7E
            }
        ) {
            return message
        }
        return "Print failed (${error.javaClass.simpleName})."
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrintJobProcessor::class.java.simpleName
    }
}
