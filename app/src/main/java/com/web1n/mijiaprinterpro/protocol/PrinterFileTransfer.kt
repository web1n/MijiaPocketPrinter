package com.web1n.mijiaprinterpro.protocol

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class PrinterFileTransfer(
    private val output: OutputStream,
    private val currentSession: () -> DhAesSession,
    private val nextMessageId: () -> Int,
) {
    suspend fun sendJpeg(
        jobId: Int,
        jpeg: ByteArray,
        onProgress: suspend (Int, Int) -> Unit,
    ) {
        val packetCount = packetCount(jpeg.size)
        if (DEBUG) Log.d(TAG, "Sending JPEG in $packetCount packets")
        val batch = ByteArrayOutputStream()
        for (packetIndex in 0 until packetCount) {
            batch.write(encodePacket(jobId, jpeg, packetIndex, packetCount))
            if (shouldFlushBatch(packetIndex, packetCount)) {
                flushBatch(batch)
                batch.reset()
                onProgress(packetIndex + 1, packetCount)
            }
        }
    }

    private fun packetCount(jpegSize: Int): Int {
        val count = (jpegSize + FILE_CHUNK_SIZE - 1) / FILE_CHUNK_SIZE
        if (count !in 1..MAX_PACKET_COUNT) {
            throw IOException("JPEG requires too many printer packets")
        }
        return count
    }

    private fun encodePacket(
        jobId: Int,
        jpeg: ByteArray,
        packetIndex: Int,
        packetCount: Int,
    ): ByteArray {
        val start = packetIndex * FILE_CHUNK_SIZE
        val end = minOf(start + FILE_CHUNK_SIZE, jpeg.size)
        val payload = ByteBuffer.allocate(JOB_ID_SIZE + end - start)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(jobId)
            .put(jpeg, start, end - start)
            .array()
        val frameId = nextMessageId().toLong()
        return FrameCodec.encode(
            channelId = CHANNEL_FILE_ENCRYPT,
            interactive = FrameCodec.INTERACTIVE_REQUEST,
            encoding = FrameCodec.ENCODING_HEX,
            arcMsgSn = frameId,
            msgSn = frameId,
            body = currentSession().encrypt(payload),
            encryptedAttribute = true,
            packageTotal = packetCount,
            packageNum = packetIndex + 1,
        )
    }

    private fun shouldFlushBatch(packetIndex: Int, packetCount: Int): Boolean {
        val packetNumber = packetIndex + 1
        return packetNumber % FRAMES_PER_WRITE == 0 || packetIndex == packetCount - 1
    }

    private fun flushBatch(batch: ByteArrayOutputStream) {
        output.write(batch.toByteArray())
        output.flush()
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrinterFileTransfer::class.java.simpleName
        const val CHANNEL_FILE_ENCRYPT = 4
        const val FILE_CHUNK_SIZE = 988
        const val FRAMES_PER_WRITE = 3
        const val JOB_ID_SIZE = 4
        const val MAX_PACKET_COUNT = 0xFFFF
    }
}
