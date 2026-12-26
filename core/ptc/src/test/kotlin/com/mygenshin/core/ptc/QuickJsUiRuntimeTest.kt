package com.mygenshin.core.ptc

import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiReactiveLogic
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickJsUiRuntimeTest {
    private class FakeNative : UiNative {
        var onCreate: () -> Unit = {}
        var created = 0L
        val destroyed = mutableListOf<Long>()

        override fun nativeCreateSession(
            script: String,
            initTimeoutMs: Long,
            memoryLimitBytes: Long,
            stackLimitBytes: Long,
        ): String {
            onCreate()
            return """{"ok":true,"handle":${++created}}"""
        }

        override fun nativeCallFunction(
            handle: Long,
            fnName: String,
            stateJson: String,
            payloadJson: String,
            timeoutMs: Long,
        ): String = """{"ok":true,"value":$handle}"""

        override fun nativeDestroySession(handle: Long) {
            destroyed += handle
        }
    }

    private val native = FakeNative()
    private val one = GenUiBudgetConfig(maxLiveUiVms = 1)
    private val logic = GenUiReactiveLogic(script = "x")

    @Test
    fun staleCloseCannotRemoveSameScriptRemountEvenAfterRehydration() = runBlocking {
        val runtime = QuickJsUiRuntime(3, 100) { native }
        val old = runtime.ensureSession("a", logic, one)
        val remount = runtime.ensureSession("a", logic, one)
        assertTrue(remount.generation > old.generation)
        assertEquals(1L, native.created)
        runtime.ensureSession("b", logic, one)
        assertTrue(runtime.compute("a", "", "{}", one).ok)
        runtime.closeSession("a", old.generation).join()
        assertEquals("3", runtime.compute("a", "", "{}", one).valueJson)
        runtime.closeSession("a", remount.generation).join()
        assertFalse(runtime.compute("a", "", "{}", one).ok)
        assertEquals(listOf(1L, 2L, 3L), native.destroyed)
    }

    @Test
    fun rehydrationRefreshesLruAndEvictsLeastRecentlyUsedInactiveScript() = runBlocking {
        val runtime = QuickJsUiRuntime(3, 100) { native }
        for (id in listOf("a", "b", "c")) runtime.ensureSession(id, logic, one)
        assertTrue(runtime.compute("a", "", "{}", one).ok)
        runtime.ensureSession("d", logic, one)
        assertFalse(runtime.compute("b", "", "{}", one).ok)
        assertTrue(runtime.compute("c", "", "{}", one).ok)
        assertTrue(runtime.compute("a", "", "{}", one).ok)
        assertEquals(1, runtime.liveVmCount)
        runtime.releaseAll()
        assertEquals(native.created.toInt(), native.destroyed.distinct().size)
    }

    @Test
    fun byteLimitCountsUtf8AndPreservesActiveSessions() = runBlocking {
        val runtime = QuickJsUiRuntime(10, 8) { native }
        val script = GenUiReactiveLogic(script = "中") // four bytes with the trailing newline
        runtime.ensureSession("a", script, one)
        runtime.ensureSession("b", script, one)
        assertTrue(runtime.ensureSession("c", script, one).ok)
        assertFalse(runtime.compute("a", "", "{}", one).ok)
        val two = one.copy(maxLiveUiVms = 2)
        assertTrue(runtime.compute("b", "", "{}", two).ok)
        assertFalse(runtime.ensureSession("d", script, two.copy(maxLiveUiVms = 3)).ok)
        assertFalse(runtime.ensureSession("c", logic.copy(handlers = mapOf("h" to "()=>1")), two).ok)
        assertEquals(2, runtime.liveVmCount)
        assertEquals("3", runtime.compute("c", "", "{}", two).valueJson)
        runtime.releaseAll()
    }

    @Test
    fun cleanupSurvivesCancelledCallerAndReleaseDoesNotResetGeneration() = runBlocking {
        val runtime = QuickJsUiRuntime(3, 100) { native }
        val first = runtime.ensureSession("a", logic)
        lateinit var cleanup: Job
        launch {
            cancel()
            cleanup = runtime.closeSession("a", first.generation)
        }.join()
        cleanup.join()
        assertEquals(listOf(1L), native.destroyed)
        runtime.ensureSession("b", logic)
        launch {
            cancel()
            runtime.releaseAll()
        }.join()
        val next = runtime.ensureSession("a", logic)
        assertTrue(next.generation > first.generation)
        assertEquals(listOf(1L, 2L), native.destroyed)
        runtime.releaseAll()
        assertEquals(0, runtime.liveVmCount)
    }

    @Test
    fun cancellationDuringNativeCreationCleansUpUndeliveredHandle() = runBlocking {
        val runtime = QuickJsUiRuntime(3, 100) { native }
        val mount = launch {
            val caller = coroutineContext.job
            native.onCreate = { caller.cancel() }
            runtime.ensureSession("cancelled", logic)
        }
        mount.join()
        assertTrue(mount.isCancelled)
        assertFalse(runtime.compute("cancelled", "", "{}").ok)
        assertEquals(listOf(1L), native.destroyed)
    }

    @Test
    fun collidingScriptHashesCannotReuseOldVm() = runBlocking {
        val runtime = QuickJsUiRuntime(3, 100) { native }
        runtime.ensureSession("a", logic.copy(script = "Aa"))
        runtime.ensureSession("a", logic.copy(script = "BB"))
        assertEquals(listOf(1L), native.destroyed)
        assertEquals("2", runtime.compute("a", "", "{}").valueJson)
        runtime.releaseAll()
    }
}
