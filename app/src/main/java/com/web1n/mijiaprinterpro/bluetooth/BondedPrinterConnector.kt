package com.web1n.mijiaprinterpro.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.web1n.mijiaprinterpro.protocol.PrinterClient
import com.web1n.mijiaprinterpro.setup.BondedPrinterDetector
import java.io.IOException

class BondedPrinterConnector(private val context: Context) {
    @SuppressLint("MissingPermission")
    fun createClient(address: String): PrinterClient {
        requireBluetoothPermission()
        val device = findPairedDevice(address)
        requirePrinterName(device)
        return PrinterClient(BluetoothSppTransport(device))
    }

    private fun requireBluetoothPermission() {
        val permission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
        if (permission != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Bluetooth connection permission is required. Grant it in app settings.")
        }
    }

    @SuppressLint("MissingPermission")
    private fun findPairedDevice(address: String): BluetoothDevice {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IOException("This device has no Bluetooth adapter.")
        return adapter.bondedDevices.firstOrNull { device ->
            device.address == address
        } ?: throw IOException("The selected printer is no longer paired.")
    }

    @SuppressLint("MissingPermission")
    private fun requirePrinterName(device: BluetoothDevice) {
        val name = device.name
        if (name == null || !name.startsWith(BondedPrinterDetector.PRINTER_NAME_PREFIX)) {
            throw IOException("The selected device name does not match the Mijia Photo Printer Pro prefix.")
        }
    }
}
