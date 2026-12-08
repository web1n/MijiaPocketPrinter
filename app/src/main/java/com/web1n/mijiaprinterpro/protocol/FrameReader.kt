package com.web1n.mijiaprinterpro.protocol

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** Reads exactly one framed packet while tolerating arbitrary RFCOMM read boundaries. */
class FrameReader(private val input: InputStream) {
    fun readFrame(): Frame {
        var byte: Int
        do {
            byte = input.read()
            if (byte < 0) {
                throw EOFException("Printer closed the Bluetooth connection")
            }
        } while (byte != HEAD)

        val header = ByteArray(20)
        header[0] = HEAD.toByte()
        readFully(header, 1, header.size - 1)
        if ((header[1].toInt() and 0xFF) != VERSION) {
            throw IOException("Unsupported printer frame version")
        }
        val bodySize = FrameCodec.bodyLength(header)
        if (bodySize > MAX_BODY_SIZE) {
            throw IOException("Printer frame body exceeds the supported limit")
        }
        val packet = ByteArray(22 + bodySize)
        header.copyInto(packet)
        readFully(packet, 20, bodySize + 2)
        return FrameCodec.decode(packet)
    }

    private fun readFully(buffer: ByteArray, offset: Int, length: Int) {
        var read = 0
        while (read < length) {
            val count = input.read(buffer, offset + read, length - read)
            if (count < 0) {
                throw EOFException("Printer closed the Bluetooth connection")
            }
            if (count == 0) {
                continue
            }
            read += count
        }
    }

    private companion object {
        const val HEAD = 0x7E
        const val VERSION = 0x64
        const val MAX_BODY_SIZE = 1023
    }
}
