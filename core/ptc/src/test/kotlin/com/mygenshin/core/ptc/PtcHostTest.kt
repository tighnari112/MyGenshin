package com.mygenshin.core.ptc

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PtcHostTest {
    private val success = PtcHostToolOutcome("{}", "ok")

    private fun bridge(block: suspend () -> PtcHostToolOutcome) = object : PtcToolBridge {
        override suspend fun invoke(toolName: String, argsJson: String) = block()
    }

    private fun host(block: suspend () -> PtcHostToolOutcome) =
        PtcHost(bridge(block), Job(), System.nanoTime() + 60_000_000_000L)

    @Test
    fun wallTimeoutCancelsSuspendedToolAndStopsFurtherCalls() {
        var cancelled = false
        val host = PtcHost(
            bridge {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            },
            Job(),
            wallDeadlineNanos = 50_000_000,
            now = { 0L },
        )
        assertTrue(host.callTool("tool", "{}").contains("__ptc_error"))
        assertTrue(cancelled)
        assertTrue(host.shouldInterrupt())
        host.callTool("tool", "{}")
        assertEquals(1, host.subCalls.size)
    }

    @Test
    fun cancellationReachesInFlightHostBeforeParentCompletion() = runBlocking {
        val parent = Job()
        val entered = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val host = PtcHost(
            bridge {
                entered.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    stopped.complete(Unit)
                }
            },
            parent,
            System.nanoTime() + 60_000_000_000L,
        )
        val result = async(Dispatchers.IO) { host.callTool("tool", "{}") }
        withTimeout(3_000) {
            entered.await()
            parent.cancel()
            stopped.await()
            assertTrue(result.await().contains("__ptc_error"))
            assertTrue(host.shouldInterrupt())
        }
    }

    @Test
    fun lateReturnIsDiscardedAndExpiredHostCannotReenterBridge() {
        var now = 1L
        var calls = 0
        val host = PtcHost(
            bridge { calls++; now = 1_000_000_000; success },
            Job(),
            wallDeadlineNanos = 1_000_000_000,
            now = { now },
        )
        repeat(2) { assertTrue(host.callTool("tool", "{}").contains("__ptc_error")) }
        assertEquals(1, calls)
        assertTrue(host.subCalls.single().isError)
    }

    @Test
    fun rejectionStormRetainsOnlyBoundedTraceAndCount() {
        var calls = 0
        val host = host { calls++; success }
        repeat(PtcRuntime.MAX_SUB_CALLS + 100_000) { host.callTool("tool", "{}") }
        assertEquals(PtcRuntime.MAX_SUB_CALLS, host.subCalls.size)
        assertEquals(PtcRuntime.MAX_SUB_CALLS, calls)
        assertEquals(100_000, host.rejectedSubCallCount)
        val result = PtcExecutionResult(true, "{}", emptyList(), null, false, 1, host.subCalls, host.rejectedSubCallCount)
        for (limit in listOf(512, 28_000)) {
            val payload = Json.parseToJsonElement(result.toLlmToolPayload(limit)).jsonObject
            assertEquals("100000", payload["rejected_sub_call_count"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun scriptByteLimitRejectsBeforeNativeLoading() = runBlocking {
        val result = QuickJsPtcRuntime().execute("文".repeat(PtcHost.MAX_SCRIPT_BYTES / 3 + 1), bridge { success })
        assertFalse(result.ok)
        assertTrue(result.error.orEmpty().contains("脚本超过"))
    }

    @Test
    fun toolByteBudgetsAlsoApplyToMultibyteStrings() {
        var calls = 0
        val host = host {
            calls++
            success.copy(jsonResult = "文".repeat(PtcHost.MAX_RESULT_BYTES / 3 + 1), isWrite = true)
        }
        assertTrue(host.callTool("文".repeat(43), "{}").contains("__ptc_error"))
        assertTrue(host.callTool("tool", "文".repeat(PtcHost.MAX_ARGS_BYTES / 3 + 1)).contains("__ptc_error"))
        assertEquals(0, calls)
        assertTrue(host.callTool("tool", "{}").contains("__ptc_error"))
        assertTrue(host.subCalls.last().isWrite)
        assertTrue(host.subCalls.all { it.isError })
    }

    @Test
    fun logsHaveIndependentLineCountAndByteLimits() {
        val host = host { success }
        repeat(200) { host.onLog("文😀".repeat(500)) }
        assertTrue(host.logs.all { it.encodeToByteArray().size <= PtcHost.MAX_LOG_BYTES && '�' !in it })
        assertTrue(host.logs.sumOf { it.encodeToByteArray().size } <= PtcHost.MAX_TOTAL_LOG_BYTES)
        val short = host { success }
        repeat(200) { short.onLog("") }
        assertEquals(PtcHost.MAX_LOG_LINES, short.logs.size)
    }

    @Test
    fun previewRespectsEscapingSurrogatePairsAndTinyBudgets() {
        val source = "😀\u0000\n\\\"文".repeat(100)
        val result = PtcExecutionResult(true, source, emptyList(), null, false, 3, emptyList())
        for (budget in 2..400) {
            val payload = result.toLlmToolPayload(budget)
            assertTrue(payload.length <= budget)
            val preview = Json.parseToJsonElement(payload).jsonObject["preview"]?.jsonPrimitive?.content ?: continue
            assertTrue(source.startsWith(preview))
            assertFalse(preview.lastOrNull()?.isHighSurrogate() == true)
        }
        assertThrows(IllegalArgumentException::class.java) { result.toLlmToolPayload(1) }
        val error = result.copy(ok = false, error = source, timedOut = true)
        val truncated = Json.parseToJsonElement(error.toLlmToolPayload(300)).jsonObject
        assertEquals("true", truncated["timed_out"]?.jsonPrimitive?.content)
    }
}
