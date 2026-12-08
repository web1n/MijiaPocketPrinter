package com.web1n.mijiaprinterpro.printservice.job

import android.content.Context
import android.util.Log
import com.web1n.mijiaprinterpro.R
import com.web1n.mijiaprinterpro.protocol.PrinterClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class PrintPageSender(
    private val context: Context,
    private val running: RunningPrintJob,
    private val client: PrinterClient,
    private val reporter: PrintJobReporter,
) {
    suspend fun send(
        jpeg: ByteArray,
        taskNumber: Int,
        totalPageCopies: Int,
        completedPageCopies: Int,
    ) {
        if (DEBUG) Log.d(TAG, "Starting page copy $taskNumber/$totalPageCopies")
        reporter.setStatus(
            context.getString(R.string.print_status_sending_page, taskNumber, totalPageCopies),
        )
        Log.i(TAG, "Job ${running.id} sending page copy $taskNumber/$totalPageCopies")
        var lastLoggedProgress = -PROGRESS_LOG_INTERVAL
        var lastPrinterState: String? = null
        client.printJpeg(
            jpeg = jpeg,
            isCancelled = {
                running.cancelled.get()
            },
            onProgress = { sent, total ->
                ensureActive()
                updateProgress(completedPageCopies, sent, total, totalPageCopies)
                val progress = progressPercent(completedPageCopies, sent, total, totalPageCopies)
                if (progress >= lastLoggedProgress + PROGRESS_LOG_INTERVAL || sent == total) {
                    Log.i(TAG, "Job ${running.id} transfer progress $progress% ($sent/$total packets)")
                    lastLoggedProgress = progress
                }
            },
            onPrinterState = { state ->
                if (state != lastPrinterState) {
                    reporter.setStatus(context.getString(R.string.print_status_printer_state, state))
                    Log.i(TAG, "Job ${running.id} printer state: $state")
                    lastPrinterState = state
                }
            },
        )
        Log.i(TAG, "Job ${running.id} printed page copy $taskNumber/$totalPageCopies")
    }

    private suspend fun updateProgress(
        completedPageCopies: Int,
        sentPackets: Int,
        totalPackets: Int,
        totalPageCopies: Int,
    ) {
        reporter.setProgress(
            calculateProgress(completedPageCopies, sentPackets, totalPackets, totalPageCopies),
        )
    }

    private fun progressPercent(
        completedPageCopies: Int,
        sentPackets: Int,
        totalPackets: Int,
        totalPageCopies: Int,
    ): Int {
        val progress = calculateProgress(completedPageCopies, sentPackets, totalPackets, totalPageCopies)
        return (progress * 100).toInt()
    }

    private fun calculateProgress(
        completedPageCopies: Int,
        sentPackets: Int,
        totalPackets: Int,
        totalPageCopies: Int,
    ): Float {
        val currentPageProgress = sentPackets.toFloat() / totalPackets
        val overallProgress = (completedPageCopies + currentPageProgress) / totalPageCopies
        return overallProgress * DATA_TRANSFER_PROGRESS_LIMIT
    }

    private suspend fun ensureActive() {
        currentCoroutineContext().ensureActive()
        if (running.cancelled.get()) {
            throw CancellationException("Print job cancelled")
        }
    }

    companion object {
        const val DEBUG = true
        const val DATA_TRANSFER_PROGRESS_LIMIT = 0.95f
        const val PROGRESS_LOG_INTERVAL = 10
        private val TAG = PrintPageSender::class.java.simpleName
    }
}
