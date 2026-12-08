package com.web1n.mijiaprinterpro.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import java.io.IOException
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothSppTransport(
    private val device: BluetoothDevice,
) : Closeable {
    private var socket: BluetoothSocket? = null
    private var closed = false

    @SuppressLint("MissingPermission")
    fun connect(): Pair<InputStream, OutputStream> {
        if (DEBUG) Log.d(TAG, "Connecting with Bluetooth SPP")
        val connected = device.createRfcommSocketToServiceRecord(SPP_UUID)
        synchronized(this) {
            if (closed) {
                runCatching { connected.close() }
                throw IOException("Bluetooth transport is closed.")
            }
            check(socket == null) {
                "Transport is already connected"
            }
            socket = connected
        }
        try {
            connected.connect()
            Log.i(TAG, "Bluetooth SPP connection established")
            return connected.inputStream to connected.outputStream
        } catch (error: Exception) {
            synchronized(this) {
                if (socket === connected) {
                    socket = null
                }
            }
            runCatching { connected.close() }
            Log.e(TAG, "Bluetooth SPP connection failed", error)
            throw error
        }
    }

    override fun close() {
        val current = synchronized(this) {
            closed = true
            val activeSocket = socket
            socket = null
            activeSocket
        }
        runCatching { current?.close() }
        if (current != null) {
            Log.i(TAG, "Bluetooth SPP connection closed")
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val DEBUG = true
        val TAG = BluetoothSppTransport::class.java.simpleName
    }
}
