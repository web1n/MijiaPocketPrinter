package com.web1n.mijiaprinterpro.printservice.job

import android.content.Context
import android.util.Log
import com.web1n.mijiaprinterpro.R
import com.web1n.mijiaprinterpro.bluetooth.BondedPrinterConnector
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class PrintJobRunner(
    private val context: Context,
    private val running: RunningPrintJob,
    private val connector: BondedPrinterConnector,
    private val reporter: PrintJobReporter,
) {
    suspend fun run() {
        if (DEBUG) Log.d(TAG, "Running job ${running.id}")
        try {
            executePrintJob()
        } catch (error: CancellationException) {
            Log.i(TAG, "Job ${running.id} cancelled")
        } catch (error: Exception) {
            reportFailure(error)
        }
    }

    private suspend fun executePrintJob() {
        ensureActive()
        val started = reporter.start()
        if (!started) {
            throw IOException("The Android print framework did not start this job.")
        }
        reporter.setProgress(0f)
        val jobInfo = reporter.info()
        Log.i(TAG, "Job ${running.id} started")
        reporter.setStatus(context.getString(R.string.print_status_connecting))

        val printerAddress = jobInfo.printerId?.localId
            ?: throw IOException("The print job is not associated with a printer.")
        val client = connector.createClient(printerAddress)
        if (!running.client.compareAndSet(null, client)) {
            client.close()
            throw CancellationException("Print job cancelled")
        }
        ensureActive()
        Log.i(TAG, "Job ${running.id} connecting to the paired printer")
        client.connect()
        ensureActive()
        Log.i(TAG, "Job ${running.id} connected to the printer")

        val document = reporter.documentData()
            ?: throw IOException("The print job has no document data.")
        PrintDocumentJob(context, running, client, reporter).print(
            document = document,
            pageRanges = jobInfo.pages,
            requestedCopies = jobInfo.copies,
        )
        ensureActive()
        reporter.setStatus(context.getString(R.string.print_status_completed))
        reporter.setProgress(1f)
        reporter.complete()
        Log.i(TAG, "Job ${running.id} completed")
    }

    private suspend fun reportFailure(error: Exception) {
        if (running.cancelled.get()) {
            Log.i(TAG, "Job ${running.id} cancelled during printer I/O", error)
            return
        }
        val message = errorMessage(error)
        reporter.fail(message)
        Log.e(TAG, "Job ${running.id} failed: $message", error)
    }

    private suspend fun ensureActive() {
        currentCoroutineContext().ensureActive()
        if (running.cancelled.get()) {
            throw CancellationException("Print job cancelled")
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
        if (error is SecurityException) {
            return "Bluetooth connection permission is required."
        }
        if (error is IOException) {
            return "Bluetooth communication or PDF processing failed."
        }
        return "Print failed (${error.javaClass.simpleName})."
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrintJobRunner::class.java.simpleName
    }
}
