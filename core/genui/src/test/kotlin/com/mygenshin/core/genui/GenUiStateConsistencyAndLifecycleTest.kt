package com.mygenshin.core.genui

import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.state.DynamicValueEvaluator
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.genui.state.PatchCommitResult
import com.mygenshin.core.genui.state.SurfaceLifecycleManager
import com.mygenshin.core.genui.state.SurfaceLifecyclePhase
import com.mygenshin.core.genui.state.SurfaceStateStore
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiDataPatchOp
import com.mygenshin.core.model.GenUiEnvelope
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiStateConsistencyAndLifecycleTest {

    @Test
    fun `stateRevision and latest-wins reject stale computed patches and commit fresh patches atomically`() {
        val store = SurfaceStateStore(
            initial = GenUiLiveSurfaceState(
                surfaceId = "calc_1",
                phase = SurfaceLifecyclePhase.MOUNTED,
                componentsById = mapOf("root" to GenUiComponentNode("root", "Card")),
                dataModel = buildJsonObject {
                    put("inputs", buildJsonObject { put("critRate", 50.0) })
                },
            ),
        )

        // Rapid slider updates advance revision: 0 -> 1 -> 2 -> 3
        assertTrue(store.applyUserInput("/inputs/critRate", JsonPrimitive(60.0)) is PatchCommitResult.Committed)
        assertTrue(store.applyUserInput("/inputs/critRate", JsonPrimitive(70.0)) is PatchCommitResult.Committed)
        assertTrue(store.applyUserInput("/inputs/critRate", JsonPrimitive(80.0)) is PatchCommitResult.Committed)
        assertEquals(3L, store.state.value.stateRevision)

        // Stale async computation from revision 1 MUST be discarded
        val staleResult = store.commitComputedPatch(
            baseRevision = 1L,
            ops = listOf(GenUiDataPatchOp("/computed/expected", JsonPrimitive(12_345.0))),
        )
        assertTrue(staleResult is PatchCommitResult.RejectedStale)
        assertNull(JsonPointer.get(store.state.value.dataModel, "/computed/expected"))
        assertEquals(0L, store.state.value.computedRevision)

        // Fresh computation for revision 3 commits atomically
        val freshResult = store.commitComputedPatch(
            baseRevision = 3L,
            ops = listOf(
                GenUiDataPatchOp("/computed/expected", JsonPrimitive(45_678.0)),
                GenUiDataPatchOp("/computed/crit", JsonPrimitive(55_000.0)),
            ),
        )
        assertTrue(freshResult is PatchCommitResult.Committed)
        assertEquals(3L, store.state.value.computedRevision)
        assertEquals(
            45_678.0,
            (JsonPointer.get(store.state.value.dataModel, "/computed/expected") as JsonPrimitive).doubleOrNull!!,
            0.01,
        )
    }

    @Test
    fun `atomic patch rejects entire batch when any op has non-finite number`() {
        val store = SurfaceStateStore(
            initial = GenUiLiveSurfaceState(
                surfaceId = "calc_atomic",
                phase = SurfaceLifecyclePhase.MOUNTED,
                componentsById = mapOf("root" to GenUiComponentNode("root", "Card")),
            ),
        )
        val res = store.commitComputedPatch(
            baseRevision = 0L,
            ops = listOf(
                GenUiDataPatchOp("/computed/good", JsonPrimitive(100.0)),
                GenUiDataPatchOp("/computed/bad", JsonPrimitive(Double.NaN)),
            ),
        )
        assertTrue(res is PatchCommitResult.RejectedBudget)
        // Atomic rollback: /computed/good must NOT be written
        assertNull(JsonPointer.get(store.state.value.dataModel, "/computed/good"))
    }

    @Test
    fun `circuit breaker trips after repeated runtime faults`() {
        val store = SurfaceStateStore(
            initial = GenUiLiveSurfaceState(
                surfaceId = "calc_cb",
                phase = SurfaceLifecyclePhase.MOUNTED,
                componentsById = mapOf("root" to GenUiComponentNode("root", "Card")),
            ),
            budget = GenUiBudgetConfig(circuitBreakerFaultThreshold = 3),
        )
        store.recordRuntimeFault("timeout 1")
        store.recordRuntimeFault("timeout 2")
        assertFalse(store.state.value.isCircuitBroken)
        store.recordRuntimeFault("timeout 3")
        assertTrue(store.state.value.isCircuitBroken)

        val blocked = store.commitComputedPatch(0L, listOf(GenUiDataPatchOp("/computed/x", JsonPrimitive(1))))
        assertTrue(blocked is PatchCommitResult.RejectedBudget)
    }

    @Test
    fun `lifecycle manager handles streaming, dehydration, session clear and full release`() {
        val mgr = SurfaceLifecycleManager()
        mgr.applyEnvelope(GenUiEnvelope.CreateSurface("s1"), sessionId = "sess_a")
        assertEquals(SurfaceLifecyclePhase.STREAMING, mgr.get("s1")!!.state.value.phase)
        assertFalse(mgr.get("s1")!!.state.value.isReadyToRender)

        mgr.applyEnvelope(
            GenUiEnvelope.UpdateComponents("s1", listOf(GenUiComponentNode("root", "Text"))),
            sessionId = "sess_a",
        )
        assertEquals(SurfaceLifecyclePhase.MOUNTED, mgr.get("s1")!!.state.value.phase)
        assertTrue(mgr.get("s1")!!.state.value.isReadyToRender)

        mgr.applyEnvelope(GenUiEnvelope.CreateSurface("s2"), sessionId = "sess_b")
        assertEquals(2, mgr.activeSurfaceCount)

        mgr.dehydrateOffscreen(visibleSurfaceIds = setOf("s2"))
        assertEquals(SurfaceLifecyclePhase.DEHYDRATED, mgr.get("s1")!!.state.value.phase)

        mgr.clearSession("sess_a")
        assertEquals(1, mgr.activeSurfaceCount)
        assertNull(mgr.get("s1"))

        mgr.releaseAll()
        assertEquals(0, mgr.activeSurfaceCount)
    }

    @Test
    fun `pure Kotlin DynamicValueEvaluator executes declarative FunctionCalls`() {
        val data = buildJsonObject {
            put("atk", 2150.0)
            put("mult", 2.4)
        }
        val expr = buildJsonObject {
            put("call", "formatNumber")
            put(
                "args",
                buildJsonObject {
                    put(
                        "value",
                        buildJsonObject {
                            put("call", "mul")
                            put(
                                "args",
                                buildJsonObject {
                                    put("a", buildJsonObject { put("path", "/atk") })
                                    put("b", buildJsonObject { put("path", "/mult") })
                                },
                            )
                        },
                    )
                    put("decimals", 0)
                    put("suffix", " 伤害")
                },
            )
        }
        assertEquals("5,160 伤害", DynamicValueEvaluator.resolveString(expr, data))

        val concatExpr = buildJsonObject {
            put("call", "concat")
            put(
                "args",
                buildJsonObject {
                    put(
                        "parts",
                        buildJsonArray {
                            add(JsonPrimitive("ATK="))
                            add(buildJsonObject { put("path", "/atk") })
                        },
                    )
                },
            )
        }
        assertEquals("ATK=2150.0", DynamicValueEvaluator.resolveString(concatExpr, data))
    }
}
