package com.web1n.mijiaprinterpro.protocol

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

object FrameCodec {
    const val INTERACTIVE_REQUEST = 6
    const val INTERACTIVE_RESPONSE = 7
    const val INTERACTIVE_CLIENT_HELLO_DH = 16
    const val INTERACTIVE_SERVER_HELLO_DH = 17
    const val INTERACTIVE_CLIENT_CONFIRM_DH = 18
    const val INTERACTIVE_SERVER_CONFIRM_DH = 19
    const val ENCODING_JSON = 3
    const val ENCODING_HEX = 2

    fun encode(
        channelId: Int,
        interactive: Int,
        encoding: Int,
        arcMsgSn: Long,
        msgSn: Long,
        body: ByteArray,
        encryptedAttribute: Boolean = false,
        packageTotal: Int = 0,
        packageNum: Int = 0,
    ): ByteArray {
        require(body.size <= 0xFFFF - 5120) { "Frame body is too large" }
        val frame = ByteArray(22 + body.size)
        frame[0] = HEAD.toByte()
        frame[1] = VERSION.toByte()
        frame[2] = 0
        frame[3] = channelId.toByte()
        frame[4] = interactive.toByte()
        frame[5] = encoding.toByte()
        putIntLe(frame, 6, arcMsgSn)
        putIntLe(frame, 10, msgSn)
        putShortLe(frame, 14, packageTotal)
        putShortLe(frame, 16, packageNum)
        var attribute = body.size
        if (encryptedAttribute) {
            attribute += AES_ATTRIBUTE_OFFSET
        }
        if (packageTotal > 1) {
            attribute += MULTI_PACKET_ATTRIBUTE_OFFSET
        }
        putShortLe(frame, 18, attribute)
        body.copyInto(frame, 20)
        frame[frame.lastIndex - 1] = checksum(frame, frame.lastIndex - 1).toByte()
        frame[frame.lastIndex] = TAIL.toByte()
        return frame
    }

    fun decode(frameBytes: ByteArray): Frame {
        if (frameBytes.size < 22 || (frameBytes[0].toInt() and 0xFF) != HEAD ||
            (frameBytes.last().toInt() and 0xFF) != TAIL
        ) {
            throw IOException("Invalid printer frame boundaries")
        }
        val bodyLength = bodyLength(frameBytes)
        if (frameBytes.size != 22 + bodyLength) {
            throw IOException("Invalid printer frame length")
        }
        val expected = checksum(frameBytes, frameBytes.lastIndex - 1)
        if ((frameBytes[frameBytes.lastIndex - 1].toInt() and 0xFF) != expected) {
            throw IOException("Printer frame checksum mismatch")
        }
        return Frame(
            channelId = frameBytes[3].toInt() and 0xFF,
            interactive = frameBytes[4].toInt() and 0xFF,
            encoding = frameBytes[5].toInt() and 0xFF,
            arcMsgSn = getIntLe(frameBytes, 6),
            msgSn = getIntLe(frameBytes, 10),
            packageTotal = getShortLe(frameBytes, 14),
            packageNum = getShortLe(frameBytes, 16),
            body = frameBytes.copyOfRange(20, 20 + bodyLength),
        )
    }

    fun bodyLength(header: ByteArray): Int {
        return getShortLe(header, 18) % 1024
    }

    private fun checksum(bytes: ByteArray, checksumIndex: Int): Int {
        var sum = 0
        for (i in bytes.indices) {
            if (i != checksumIndex && i != bytes.lastIndex) {
                sum += bytes[i].toInt() and 0xFF
            }
        }
        return (sum - HEAD) and 0xFF
    }

    private fun putIntLe(target: ByteArray, offset: Int, value: Long) {
        for (i in 0..3) target[offset + i] = (value ushr (i * 8)).toByte()
    }

    private fun putShortLe(target: ByteArray, offset: Int, value: Int) {
        target[offset] = value.toByte()
        target[offset + 1] = (value ushr 8).toByte()
    }

    private fun getIntLe(bytes: ByteArray, offset: Int): Long {
        return ByteBuffer.wrap(bytes, offset, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .int
            .toLong() and 0xFFFF_FFFFL
    }

    private fun getShortLe(bytes: ByteArray, offset: Int): Int {
        val lowerByte = bytes[offset].toInt() and 0xFF
        val upperByte = (bytes[offset + 1].toInt() and 0xFF) shl 8
        return lowerByte or upperByte
    }

    private const val HEAD = 0x7E
    private const val TAIL = 0x7E
    private const val VERSION = 0x64
    private const val AES_ATTRIBUTE_OFFSET = 5120
    private const val MULTI_PACKET_ATTRIBUTE_OFFSET = 8192
}
