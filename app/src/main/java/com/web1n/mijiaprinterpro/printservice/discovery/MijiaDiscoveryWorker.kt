package com.web1n.mijiaprinterpro.printservice.discovery

import android.content.Context
import android.print.PrinterId
import com.web1n.mijiaprinterpro.printer.MijiaPrinter
import com.web1n.mijiaprinterpro.setup.BondedPrinterDetector
import com.web1n.mijiaprinterpro.setup.PrinterProbeOperation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class MijiaDiscoveryWorker(
    private val context: Context,
    private val printerOperationMutex: Mutex,
) {
    suspend fun discover(operation: PrinterProbeOperation): List<MijiaPrinter> {
        return withPrinterAccess {
            detector().detectAndProbe(
                isCancelled = operation::isCancelled,
                onClientCreated = operation::trackClient,
            )
        }
    }

    suspend fun validate(
        printerIds: List<PrinterId>,
        operation: PrinterProbeOperation,
    ): List<MijiaPrinter> {
        return withPrinterAccess {
            val detector = detector()
            val results = mutableListOf<MijiaPrinter>()
            for (printerId in printerIds) {
                if (operation.isCancelled()) {
                    break
                }
                results.addAll(
                    detector.detectAndProbe(
                        onlyAddress = printerId.localId,
                        isCancelled = operation::isCancelled,
                        onClientCreated = operation::trackClient,
                    ),
                )
            }
            results
        }
    }

    suspend fun refresh(
        address: String,
        operation: PrinterProbeOperation,
    ): List<MijiaPrinter> {
        return withPrinterAccess {
            detector().detectAndProbe(
                onlyAddress = address,
                isCancelled = operation::isCancelled,
                onClientCreated = operation::trackClient,
            )
        }
    }

    private suspend fun <T> withPrinterAccess(action: () -> T): T {
        return printerOperationMutex.withLock {
            action()
        }
    }

    private fun detector(): BondedPrinterDetector {
        return BondedPrinterDetector(context)
    }
}
