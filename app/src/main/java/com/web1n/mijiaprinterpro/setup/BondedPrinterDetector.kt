package com.web1n.mijiaprinterpro.setup

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.web1n.mijiaprinterpro.bluetooth.BluetoothSppTransport
import com.web1n.mijiaprinterpro.printer.MijiaPrinter
import com.web1n.mijiaprinterpro.protocol.PrinterClient

class BondedPrinterDetector(private val context: Context) {
    @SuppressLint("MissingPermission")
    fun detectAndProbe(
        onlyAddress: String? = null,
        isCancelled: () -> Boolean = { false },
        onClientCreated: (PrinterClient?) -> Unit = {},
    ): List<MijiaPrinter> {
        if (!hasBluetoothPermission()) {
            Log.w(TAG, "Printer discovery skipped because Bluetooth permission is missing")
            return emptyList()
        }
        val candidates = findPrinterCandidates(onlyAddress)
        if (DEBUG) Log.d(TAG, "Checking ${candidates.size} paired printer candidates")
        Log.i(TAG, "Found ${candidates.size} paired printer candidates")
        val results = mutableListOf<MijiaPrinter>()
        for (device in candidates) {
            if (isCancelled()) {
                break
            }
            val printer = probe(device, isCancelled, onClientCreated)
            if (printer != null) {
                results.add(printer)
            }
        }
        return results
    }

    private fun hasBluetoothPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun findPrinterCandidates(onlyAddress: String?): List<BluetoothDevice> {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            Log.w(TAG, "Bluetooth adapter is unavailable")
            return emptyList()
        }
        return try {
            adapter.bondedDevices
                .filter { device ->
                    isPrinterCandidate(device, onlyAddress)
                }
                .sortedBy { device ->
                    device.address
                }
        } catch (error: SecurityException) {
            Log.e(TAG, "Unable to read paired Bluetooth devices", error)
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    private fun isPrinterCandidate(device: BluetoothDevice, onlyAddress: String?): Boolean {
        if (onlyAddress != null && device.address != onlyAddress) {
            return false
        }
        val name = device.name
        return name != null && name.startsWith(PRINTER_NAME_PREFIX)
    }

    @SuppressLint("MissingPermission")
    private fun probe(
        device: BluetoothDevice,
        isCancelled: () -> Boolean,
        onClientCreated: (PrinterClient?) -> Unit,
    ): MijiaPrinter? {
        val name = readDeviceName(device)
        Log.i(TAG, "Checking printer protocol for $name")
        val client = PrinterClient(BluetoothSppTransport(device))
        onClientCreated(client)
        return try {
            val printer = client.use {
                client.connect()
                val deviceInfo = client.getDeviceInfo()
                MijiaPrinter.Available(
                    name = name,
                    macAddress = device.address,
                    firmware = deviceInfo.firmware,
                    model = deviceInfo.model,
                    sku = deviceInfo.sku,
                    serialNumber = deviceInfo.serialNumber,
                )
            }
            Log.i(TAG, "Printer protocol check succeeded for $name")
            printer
        } catch (error: Exception) {
            if (isCancelled()) {
                if (DEBUG) Log.d(TAG, "Printer protocol probe cancelled for $name")
                null
            } else {
                Log.e(TAG, "Printer protocol check failed for $name", error)
                MijiaPrinter.Unavailable(
                    name = name,
                    macAddress = device.address,
                )
            }
        } finally {
            onClientCreated(null)
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDeviceName(device: BluetoothDevice): String {
        return try {
            device.name ?: PRINTER_NAME_PREFIX
        } catch (error: SecurityException) {
            Log.w(TAG, "Unable to read paired device name", error)
            PRINTER_NAME_PREFIX
        }
    }

    companion object {
        const val PRINTER_NAME_PREFIX = "米家口袋打印机Pro"
        private const val DEBUG = true
        private val TAG = BondedPrinterDetector::class.java.simpleName
    }
}
