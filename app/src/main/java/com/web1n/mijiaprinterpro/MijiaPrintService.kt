package com.web1n.mijiaprinterpro

import android.printservice.PrintJob
import android.printservice.PrintService
import android.util.Log
import com.web1n.mijiaprinterpro.printservice.discovery.MijiaDiscoverySession
import com.web1n.mijiaprinterpro.printservice.job.PrintJobProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex

class MijiaPrintService : PrintService() {
    internal val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val printerOperationMutex = Mutex()
    private lateinit var processor: PrintJobProcessor

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Print service created")
        processor = PrintJobProcessor(
            context = applicationContext,
            serviceScope = serviceScope,
            printerOperationMutex = printerOperationMutex,
        )
    }

    override fun onCreatePrinterDiscoverySession(): MijiaDiscoverySession {
        if (DEBUG) Log.d(TAG, "Creating printer discovery session")
        return MijiaDiscoverySession(
            context = applicationContext,
            serviceScope = serviceScope,
            printerOperationMutex = printerOperationMutex,
            printerIdFactory = { localId ->
                generatePrinterId(localId)
            },
        )
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        Log.i(TAG, "Print job queued by Android")
        processor.enqueue(printJob)
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        Log.i(TAG, "Android requested print job cancellation")
        processor.cancel(printJob)
    }

    override fun onDestroy() {
        Log.i(TAG, "Print service destroyed")
        if (::processor.isInitialized) {
            processor.cancelAll()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val DEBUG = true
        val TAG = MijiaPrintService::class.java.simpleName
    }
}
