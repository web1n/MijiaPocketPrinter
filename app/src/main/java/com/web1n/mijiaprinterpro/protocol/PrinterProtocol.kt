package com.web1n.mijiaprinterpro.protocol

import android.util.Log
import com.web1n.mijiaprinterpro.printer.PrinterDeviceInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger

class PrinterProtocol(private val input: InputStream, private val output: OutputStream) {
    private val reader = FrameReader(input)
    private val sequence = AtomicInteger(1)
    private var session: DhAesSession? = null
    private val commandChannel = PrinterCommandChannel(reader, output, ::requireSession, ::nextId)
    private val fileTransfer = PrinterFileTransfer(output, ::requireSession, ::nextId)
    private val jobMonitor = PrinterJobMonitor(commandChannel::execute)

    fun handshake() {
        if (DEBUG) Log.d(TAG, "Starting printer protocol handshake")
        sendClientHello()
        val serverHello = readUntil { frame ->
            frame.channelId == CHANNEL_AUTH &&
                frame.interactive == FrameCodec.INTERACTIVE_SERVER_HELLO_DH
        }
        val (sessionKey, confirmBody) = DhAesSession.fromServerHello(serverHello.body)
        session = sessionKey
        sendClientConfirmation(confirmBody)
        verifyServerConfirmation()
        Log.i(TAG, "Printer protocol handshake succeeded")
    }

    fun startPhotoJob(jpegSize: Int): Int {
        val result = commandChannel.execute(
            "print_job",
            JSONObject()
                .put("file_size", jpegSize)
                .put("copies", 1)
                .put("job_type", 0)
                .put("channel", 576),
        ).optJSONObject("result")
            ?: throw IOException("Printer returned no print job id")
        val jobId = result.optInt("job_id", -1)
        if (jobId < 0) {
            throw IOException("Printer returned an invalid print job id")
        }
        return jobId
    }

    fun getProperties(vararg propertyNames: String): JSONObject {
        require(propertyNames.isNotEmpty()) {
            "At least one printer property is required"
        }
        val properties = JSONArray()
        propertyNames.forEach { propertyName ->
            properties.put(propertyName)
        }
        val response = commandChannel.execute("get_prop", properties)
        if (DEBUG) Log.d(TAG, "get_prop response: $response")
        return response
    }

    fun getDeviceInfo(): PrinterDeviceInfo {
        val response = getProperties("device_info")
        return PrinterDeviceInfo.fromGetPropResponse(response)
    }

    suspend fun sendJpeg(
        jobId: Int,
        jpeg: ByteArray,
        onProgress: suspend (Int, Int) -> Unit,
    ) {
        fileTransfer.sendJpeg(jobId, jpeg, onProgress)
    }

    suspend fun waitForJob(
        jobId: Int,
        isCancelled: () -> Boolean,
        onState: suspend (String) -> Unit,
    ): String {
        return jobMonitor.waitForJob(jobId, isCancelled, onState)
    }

    fun close() {
        session?.clear()
        session = null
    }

    private fun sendClientHello() {
        val helloId = nextId().toLong()
        writeFrame(
            interactive = FrameCodec.INTERACTIVE_CLIENT_HELLO_DH,
            messageId = helloId,
            body = "hello".toByteArray(Charsets.UTF_8),
        )
    }

    private fun sendClientConfirmation(body: ByteArray) {
        val confirmationId = nextId().toLong()
        writeFrame(
            interactive = FrameCodec.INTERACTIVE_CLIENT_CONFIRM_DH,
            messageId = confirmationId,
            body = body,
        )
    }

    private fun verifyServerConfirmation() {
        val confirmation = readUntil { frame ->
            frame.channelId == CHANNEL_AUTH &&
                frame.interactive == FrameCodec.INTERACTIVE_SERVER_CONFIRM_DH
        }
        val response = String(confirmation.body, Charsets.ISO_8859_1)
            .trimEnd('\u0000')
            .lowercase()
        if (!response.startsWith("ok")) {
            throw IOException("Printer rejected the protocol handshake")
        }
    }

    private fun readUntil(predicate: (Frame) -> Boolean): Frame {
        repeat(MAX_IGNORED_FRAMES) {
            val frame = reader.readFrame()
            if (predicate(frame)) {
                return frame
            }
        }
        throw IOException("Printer did not return the expected protocol response")
    }

    private fun writeFrame(interactive: Int, messageId: Long, body: ByteArray) {
        val frame = FrameCodec.encode(
            channelId = CHANNEL_AUTH,
            interactive = interactive,
            encoding = FrameCodec.ENCODING_JSON,
            arcMsgSn = messageId,
            msgSn = messageId,
            body = body,
            encryptedAttribute = true,
        )
        output.write(frame)
        output.flush()
    }

    private fun requireSession(): DhAesSession {
        return session ?: throw IllegalStateException("Printer handshake has not completed")
    }

    private fun nextId(): Int {
        return sequence.getAndIncrement()
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrinterProtocol::class.java.simpleName
        const val CHANNEL_AUTH = 0xFF
        const val MAX_IGNORED_FRAMES = 16
    }
}
