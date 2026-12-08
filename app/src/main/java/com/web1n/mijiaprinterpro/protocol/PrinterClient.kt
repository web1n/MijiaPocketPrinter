package com.web1n.mijiaprinterpro.protocol

import android.util.Log
import com.web1n.mijiaprinterpro.bluetooth.BluetoothSppTransport
import com.web1n.mijiaprinterpro.printer.PrinterDeviceInfo
import org.json.JSONObject
import java.io.Closeable
import kotlinx.coroutines.CancellationException

class PrinterClient(private val transport: BluetoothSppTransport) : Closeable {
    @Volatile
    private var protocol: PrinterProtocol? = null

    fun connect() {
        check(protocol == null) {
            "Printer client is already connected"
        }
        val streams = transport.connect()
        val connectedProtocol = PrinterProtocol(streams.first, streams.second)
        try {
            connectedProtocol.handshake()
            protocol = connectedProtocol
            Log.i(TAG, "Printer client connected")
        } catch (error: Exception) {
            connectedProtocol.close()
            transport.close()
            Log.e(TAG, "Printer client connection failed", error)
            throw error
        }
    }

    fun getDeviceInfo(): PrinterDeviceInfo {
        return requireProtocol().getDeviceInfo()
    }

    fun getProperties(vararg propertyNames: String): JSONObject {
        return requireProtocol().getProperties(*propertyNames)
    }

    suspend fun printJpeg(
        jpeg: ByteArray,
        isCancelled: () -> Boolean = { false },
        onProgress: suspend (Int, Int) -> Unit = { _, _ -> },
        onPrinterState: suspend (String) -> Unit = {},
    ): Int {
        val activeProtocol = requireProtocol()
        ensureNotCancelled(isCancelled)
        if (DEBUG) Log.d(TAG, "Starting photo print job")
        val jobId = activeProtocol.startPhotoJob(jpeg.size)
        activeProtocol.sendJpeg(jobId, jpeg, onProgress)
        activeProtocol.waitForJob(jobId, isCancelled, onPrinterState)
        return jobId
    }

    override fun close() {
        val activeProtocol = protocol
        protocol = null
        activeProtocol?.close()
        transport.close()
    }

    private fun requireProtocol(): PrinterProtocol {
        return protocol ?: throw IllegalStateException("Printer connection is not ready")
    }

    private fun ensureNotCancelled(isCancelled: () -> Boolean) {
        if (isCancelled()) {
            throw CancellationException("Print job cancelled")
        }
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrinterClient::class.java.simpleName
    }
}
