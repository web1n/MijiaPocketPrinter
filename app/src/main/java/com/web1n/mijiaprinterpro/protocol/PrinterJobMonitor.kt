package com.web1n.mijiaprinterpro.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.IOException

internal class PrinterJobMonitor(
    private val command: (String, JSONObject) -> JSONObject,
) {
    suspend fun waitForJob(
        jobId: Int,
        isCancelled: () -> Boolean,
        onState: suspend (String) -> Unit,
    ): String {
        val deadline = System.currentTimeMillis() + JOB_TIMEOUT_MS
        var lastState = ""
        while (System.currentTimeMillis() < deadline) {
            ensureActive(isCancelled)
            val response = command("job_info", JSONObject().put("job_id", jobId))
            val state = findJobState(response, jobId)
            if (!state.isNullOrBlank()) {
                lastState = state
                onState(state)
                val terminalState = terminalState(state)
                if (terminalState != null) {
                    return terminalState
                }
            }
            delay(JOB_POLL_INTERVAL_MS)
        }
        throw timeoutError(lastState)
    }

    private suspend fun ensureActive(isCancelled: () -> Boolean) {
        currentCoroutineContext().ensureActive()
        if (isCancelled()) {
            throw CancellationException("Print job cancelled")
        }
    }

    private fun findJobState(response: JSONObject, jobId: Int): String? {
        val jobs = response.optJSONArray("result") ?: return null
        for (index in 0 until jobs.length()) {
            val job = jobs.optJSONObject(index) ?: continue
            if (job.optInt("job_id", -1) == jobId) {
                return job.optString("job_state").lowercase()
            }
        }
        return null
    }

    private fun terminalState(state: String): String? {
        if (state in ACTIVE_JOB_STATES) {
            return null
        }
        if (state in SUCCESS_JOB_STATES) {
            return state
        }
        if (isFailureState(state)) {
            throw IOException("Printer reported a failed job state: $state")
        }
        throw IOException("Printer returned an unknown terminal job state: $state")
    }

    private fun isFailureState(state: String): Boolean {
        return state.contains("error") ||
            state.contains("fail") ||
            state.contains("paper") ||
            state.contains("ribbon") ||
            state.contains("cancel")
    }

    private fun timeoutError(lastState: String): IOException {
        if (lastState.isEmpty()) {
            return IOException("Timed out waiting for the printer job status.")
        }
        return IOException("Timed out waiting for the printer job to finish. Last state: $lastState")
    }

    private companion object {
        const val JOB_TIMEOUT_MS = 180_000L
        const val JOB_POLL_INTERVAL_MS = 2_000L
        val ACTIVE_JOB_STATES = setOf("downloading", "printing", "queued", "waiting")
        val SUCCESS_JOB_STATES = setOf(
            "completed",
            "complete",
            "finished",
            "finish",
            "success",
            "succeeded",
            "printed",
            "done",
        )
    }
}
