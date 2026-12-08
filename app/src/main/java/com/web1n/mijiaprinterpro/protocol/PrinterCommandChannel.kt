package com.web1n.mijiaprinterpro.protocol

import android.util.Log
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream

internal class PrinterCommandChannel(
    private val reader: FrameReader,
    private val output: OutputStream,
    private val currentSession: () -> DhAesSession,
    private val nextMessageId: () -> Int,
) {
    fun execute(method: String, params: Any): JSONObject {
        if (DEBUG) Log.d(TAG, "Sending printer command $method")
        val requestId = nextMessageId()
        writeRequest(method, params, requestId)
        return readResponse(method, requestId)
    }

    private fun writeRequest(method: String, params: Any, requestId: Int) {
        val request = JSONObject()
            .put("method", method)
            .put("id", requestId)
            .put("params", params)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val encryptedBody = currentSession().encrypt(request)
        val frame = FrameCodec.encode(
            channelId = CHANNEL_DATA_ENCRYPT,
            interactive = FrameCodec.INTERACTIVE_REQUEST,
            encoding = FrameCodec.ENCODING_JSON,
            arcMsgSn = requestId.toLong(),
            msgSn = requestId.toLong(),
            body = encryptedBody,
            encryptedAttribute = true,
        )
        output.write(frame)
        output.flush()
    }

    private fun readResponse(method: String, requestId: Int): JSONObject {
        repeat(MAX_IGNORED_FRAMES) {
            val reply = reader.readFrame()
            if (!isCommandResponse(reply)) {
                return@repeat
            }
            val json = decodeResponse(reply) ?: return@repeat
            if (hasDifferentRequestId(json, requestId)) {
                return@repeat
            }
            throwIfRejected(method, json)
            return json
        }
        throw IOException("Printer did not return a response for $method")
    }

    private fun isCommandResponse(frame: Frame): Boolean {
        return frame.channelId == CHANNEL_DATA_ENCRYPT &&
            frame.interactive == FrameCodec.INTERACTIVE_RESPONSE
    }

    private fun decodeResponse(frame: Frame): JSONObject? {
        return runCatching {
            val plaintext = currentSession().decrypt(frame.body)
            JSONObject(String(plaintext, Charsets.UTF_8).trimEnd('\u0000'))
        }.getOrNull()
    }

    private fun hasDifferentRequestId(response: JSONObject, requestId: Int): Boolean {
        return !response.isNull("id") && response.optInt("id", -1) != requestId
    }

    private fun throwIfRejected(method: String, response: JSONObject) {
        val error = response.opt("error")
        if (error != null) {
            val message = if (error is JSONObject) {
                error.optString("message", "unknown error")
            } else {
                error.toString()
            }
            throw IOException("Printer rejected $method: $message")
        }
        if (!response.has("result")) {
            throw IOException("Printer returned no result for $method")
        }
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrinterCommandChannel::class.java.simpleName
        const val CHANNEL_DATA_ENCRYPT = 3
        const val MAX_IGNORED_FRAMES = 16
    }
}
