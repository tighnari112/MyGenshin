package com.mygenshin.core.genui

import com.mygenshin.core.genui.canvas.expandCanvasScene
import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.genui.state.PatchCommitResult
import com.mygenshin.core.genui.state.SurfaceStateStore
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiDataPatchOp
import com.mygenshin.core.model.GenUiSurfaceRecord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiMalformedInputAndHandlerTest {

    @Test
    fun `JsonPointer rejects overly deep paths and refuses to corrupt arrays on invalid index`() {
        val root = buildJsonObject {
            put("items", buildJsonArray { add(JsonPrimitive("a")); add(JsonPrimitive("b")) })
        }
        val deepPath = (1..20).joinToString(prefix = "/", separator = "/") { "k$it" }
        assertNull(JsonPointer.upsert(root, deepPath, JsonPrimitive(1)))

        // Non-numeric / out-of-bounds array index must reject instead of replacing array with object
        assertNull(JsonPointer.upsert(root, "/items/notAnIndex", JsonPrimitive("x")))
        assertNull(JsonPointer.upsert(root, "/items/99", JsonPrimitive("x")))
        assertNull(JsonPointer.upsert(root, "/items/-1", JsonPrimitive("x")))

        // Valid index succeeds and keeps JsonArray intact
        val valid = JsonPointer.upsert(root, "/items/1", JsonPrimitive("updated"))
        assertNotNull(valid)
        assertTrue(valid!!["items"] is JsonArray)
        assertEquals(JsonPrimitive("updated"), (valid["items"] as JsonArray)[1])
    }

    @Test
    fun `GenUiValidator flags deeply nested JSON data models instead of stack overflowing`() {
        var nested: JsonElement = JsonPrimitive(42)
        repeat(22) {
            nested = buildJsonObject { put("nest", nested) }
        }
        val record = GenUiSurfaceRecord(
            surfaceId = "deep_test",
            messageId = "m1",
            sessionId = "s1",
            components = listOf(GenUiComponentNode(id = "root", component = "Text", props = buildJsonObject { put("text", "hi") })),
            initialDataModel = nested as JsonObject,
        )
        val report = GenUiValidator.validate(record, GenUiWikiIndex(), GenUiBudgetConfig.DEFAULT)
        assertTrue(report.issues.any { it.code == "JSON_DEPTH_EXCEEDED" })
    }

    @Test
    fun `expandCanvasScene stops nested empty group forEach DoS via visitedNodes and forEachIterations budgets`() {
        val bigArr = buildJsonArray { repeat(100) { add(buildJsonObject { put("v", it) }) } }
        val dataModel = buildJsonObject { put("rows", bigArr) }
        // 100 x 100 nested empty groups (0 primitives drawn, 10,000 iterations if unguarded!)
        val innerGroup = buildJsonObject {
            put("type", "group")
            put("forEach", buildJsonObject { put("path", "/rows") })
            put("layers", buildJsonArray {})
        }
        val outerGroup = buildJsonObject {
            put("type", "group")
            put("forEach", buildJsonObject { put("path", "/rows") })
            put("layers", buildJsonArray { add(innerGroup) })
        }
        val props = buildJsonObject {
            put("viewport", buildJsonObject { put("width", 300); put("height", 200) })
            put("layers", buildJsonArray { add(outerGroup) })
        }
        val smallBudget = GenUiBudgetConfig.DEFAULT.copy(maxCanvasPrimitives = 50)
        val scene = expandCanvasScene(props, dataModel, "", smallBudget)
        assertTrue(scene.truncatedPrimitives)
        assertEquals(0, scene.primitiveCount)
    }

    @Test
    fun `SurfaceStateStore commitHandlerPatch enforces atomicity, single revision bump, and latest-wins`() {
        val store = SurfaceStateStore(
            initial = GenUiLiveSurfaceState(
                surfaceId = "s1",
                dataModel = buildJsonObject {
                    put("inputs", buildJsonObject { put("cr", 50); put("cd", 120) })
                },
                stateRevision = 1L,
            ),
        )

        // Stale handler patch (baseRevision = 0 < current 1) must be rejected
        val stale = store.commitHandlerPatch(
            baseRevision = 0L,
            ops = listOf(GenUiDataPatchOp("/inputs/cr", JsonPrimitive(99))),
        )
        assertTrue(stale is PatchCommitResult.RejectedStale)
        assertEquals(JsonPrimitive(50), JsonPointer.get(store.state.value.dataModel, "/inputs/cr"))

        // Atomic multi-op patch at baseRevision = 1 succeeds and bumps stateRevision once (1 -> 2)
        val ok = store.commitHandlerPatch(
            baseRevision = 1L,
            ops = listOf(
                GenUiDataPatchOp("/inputs/cr", JsonPrimitive(75)),
                GenUiDataPatchOp("/inputs/cd", JsonPrimitive(180)),
            ),
        )
        assertEquals(PatchCommitResult.Committed(2L), ok)
        assertEquals(2L, store.state.value.stateRevision)
        assertEquals(JsonPrimitive(75), JsonPointer.get(store.state.value.dataModel, "/inputs/cr"))
        assertEquals(JsonPrimitive(180), JsonPointer.get(store.state.value.dataModel, "/inputs/cd"))

        // Atomic rollback on invalid op: if op 2 has NaN, op 1 must NOT take effect
        val rejected = store.commitHandlerPatch(
            baseRevision = 2L,
            ops = listOf(
                GenUiDataPatchOp("/inputs/cr", JsonPrimitive(10)),
                GenUiDataPatchOp("/inputs/cd", JsonPrimitive(Double.NaN)),
            ),
        )
        assertTrue(rejected is PatchCommitResult.RejectedBudget)
        assertEquals(2L, store.state.value.stateRevision)
        assertEquals(JsonPrimitive(75), JsonPointer.get(store.state.value.dataModel, "/inputs/cr"))

        // Computed patches cannot write outside /computed/, and handler patches cannot replace root
        val badComputed = store.commitComputedPatch(
            baseRevision = 2L,
            ops = listOf(GenUiDataPatchOp("/inputs/cr", JsonPrimitive(100))),
        )
        assertTrue(badComputed is PatchCommitResult.RejectedBudget)
        val badRoot = store.commitHandlerPatch(
            baseRevision = 2L,
            ops = listOf(GenUiDataPatchOp("", JsonPrimitive("wipe"))),
        )
        assertTrue(badRoot is PatchCommitResult.RejectedBudget)
        assertEquals(JsonPrimitive(75), JsonPointer.get(store.state.value.dataModel, "/inputs/cr"))
    }
}
