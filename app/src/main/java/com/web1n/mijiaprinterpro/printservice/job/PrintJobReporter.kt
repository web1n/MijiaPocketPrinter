package com.web1n.mijiaprinterpro.printservice.job

import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PrintJobInfo
import android.printservice.PrintJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class PrintJobReporter(private val printJob: PrintJob) {
    suspend fun start(): Boolean {
        return withContext(Dispatchers.Main.immediate) {
            printJob.start()
        }
    }

    suspend fun info(): PrintJobInfo {
        return withContext(Dispatchers.Main.immediate) {
            printJob.info
        }
    }

    suspend fun documentData(): ParcelFileDescriptor? {
        return withContext(Dispatchers.Main.immediate) {
            printJob.document.data
        }
    }

    suspend fun setStatus(status: String) {
        withContext(Dispatchers.Main.immediate) {
            printJob.setStatus(status)
        }
    }

    suspend fun setProgress(progress: Float) {
        withContext(Dispatchers.Main.immediate) {
            printJob.setProgress(progress.coerceIn(0f, 1f))
        }
    }

    suspend fun complete() {
        withContext(Dispatchers.Main.immediate) {
            printJob.complete()
        }
    }

    suspend fun fail(error: String) {
        withContext(Dispatchers.Main.immediate) {
            printJob.fail(error)
        }
    }

    suspend fun cancel() {
        withContext(Dispatchers.Main.immediate) {
            printJob.cancel()
        }
    }

    fun cancelFromFrameworkCallback() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw IllegalStateException("Print job cancellation must run on the main thread.")
        }
        printJob.cancel()
    }
}
