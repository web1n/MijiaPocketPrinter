package com.web1n.mijiaprinterpro.printservice.discovery

import android.content.Context
import android.print.PrinterId
import android.printservice.PrinterDiscoverySession
import android.util.Log
import com.web1n.mijiaprinterpro.printer.MijiaPrinter
import com.web1n.mijiaprinterpro.setup.PrinterProbeOperation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class MijiaDiscoverySession internal constructor(
    private val context: Context,
    serviceScope: CoroutineScope,
    printerOperationMutex: Mutex,
    private val printerIdFactory: (String) -> PrinterId,
) : PrinterDiscoverySession() {
    private val sessionJob = SupervisorJob(serviceScope.coroutineContext[Job])
    private val sessionScope = CoroutineScope(serviceScope.coroutineContext + sessionJob)
    private val discoveryWorker = MijiaDiscoveryWorker(context, printerOperationMutex)
    private val discoveryGeneration = AtomicInteger()
    private val activeOperations = ConcurrentHashMap.newKeySet<PrinterProbeOperation>()
    private val trackedOperations = mutableMapOf<String, PrinterProbeOperation>()
    private var discoveryOperation: PrinterProbeOperation? = null

    override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
        val generation = discoveryGeneration.incrementAndGet()
        discoveryOperation?.cancel()
        if (DEBUG) Log.d(TAG, "Printer discovery started")
        discoveryOperation = launchProbeOperation("Printer discovery") { operation ->
            val results = discoveryWorker.discover(operation)
            withContext(Dispatchers.Main.immediate) {
                if (generation == discoveryGeneration.get() && !isDestroyed) {
                    publish(results)
                }
            }
        }
    }

    override fun onStopPrinterDiscovery() {
        discoveryGeneration.incrementAndGet()
        discoveryOperation?.cancel()
        discoveryOperation = null
        if (DEBUG) Log.d(TAG, "Printer discovery stopped")
    }

    override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
        val requestedPrinters = printerIds.toList()
        if (DEBUG) Log.d(TAG, "Validating ${requestedPrinters.size} printer entries")
        launchProbeOperation("Printer validation") { operation ->
            val results = discoveryWorker.validate(requestedPrinters, operation)
            withContext(Dispatchers.Main.immediate) {
                if (!isDestroyed) {
                    removeMissingPrinters(requestedPrinters, results)
                    publish(results)
                }
            }
        }
    }

    override fun onStartPrinterStateTracking(printerId: PrinterId) {
        val address = printerId.localId
        trackedOperations.remove(address)?.cancel()
        if (DEBUG) Log.d(TAG, "Printer state tracking started")
        trackedOperations[address] = launchProbeOperation("Printer state refresh") { operation ->
            val results = discoveryWorker.refresh(address, operation)
            withContext(Dispatchers.Main.immediate) {
                if (address in trackedOperations && !isDestroyed) {
                    publish(results)
                }
            }
        }
    }

    override fun onStopPrinterStateTracking(printerId: PrinterId) {
        trackedOperations.remove(printerId.localId)?.cancel()
        if (DEBUG) Log.d(TAG, "Printer state tracking stopped")
    }

    override fun onDestroy() {
        discoveryGeneration.incrementAndGet()
        activeOperations.forEach { operation ->
            operation.cancel()
        }
        activeOperations.clear()
        trackedOperations.clear()
        sessionScope.cancel()
        if (DEBUG) Log.d(TAG, "Printer discovery session destroyed")
    }

    private fun launchProbeOperation(
        taskName: String,
        action: suspend (PrinterProbeOperation) -> Unit,
    ): PrinterProbeOperation {
        val operation = PrinterProbeOperation()
        activeOperations.add(operation)
        val job = sessionScope.launch(
            context = Dispatchers.IO,
            start = CoroutineStart.LAZY,
        ) {
            try {
                action(operation)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "$taskName failed", error)
            } finally {
                activeOperations.remove(operation)
            }
        }
        operation.attachCoroutine(job)
        job.start()
        return operation
    }

    private fun removeMissingPrinters(
        requestedPrinters: List<PrinterId>,
        results: List<MijiaPrinter>,
    ) {
        val foundPrinterIds = results.map { result ->
            printerIdFactory(result.macAddress)
        }.toSet()
        val missingPrinters = requestedPrinters.filterNot { printerId ->
            printerId in foundPrinterIds
        }
        if (missingPrinters.isNotEmpty()) {
            removePrinters(missingPrinters)
        }
    }

    private fun publish(results: List<MijiaPrinter>) {
        val printers = results.map { result ->
            val printerId = printerIdFactory(result.macAddress)
            MijiaPrinterCapabilities.printerInfo(context, printerId, result)
        }
        if (printers.isNotEmpty()) {
            addPrinters(printers)
        }
        Log.i(TAG, "Published ${printers.size} printer entries")
    }

    private companion object {
        const val DEBUG = true
        val TAG = MijiaDiscoverySession::class.java.simpleName
    }
}
