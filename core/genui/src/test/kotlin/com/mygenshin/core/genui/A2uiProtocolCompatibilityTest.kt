package com.mygenshin.core.genui

import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.protocol.A2uiProtocolAdapter
import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiTier
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A2uiProtocolCompatibilityTest {

    @Test
    fun `parses strict A2UI v0_9 JSONL stream and preserves round-trip compatibility`() {
        val jsonl = """
            {"version":"v0.9","createSurface":{"surfaceId":"s1","catalogId":"mygenshin://catalog/v1"}}
            {"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[{"id":"root","component":"Card","children":["t1"]},{"id":"t1","component":"Text","text":{"path":"/headline"}}]}}
            {"version":"v0.9","updateDataModel":{"surfaceId":"s1","path":"/headline","value":"配队对比"}}
            {"version":"v0.9","deleteSurface":{"surfaceId":"s1"}}
        """.trimIndent()

        val result = A2uiProtocolAdapter.parseWirePayload(jsonl, strictA2uiV09 = true)
        assertFalse(result.hasErrors)
        assertEquals(4, result.envelopes.size)
        assertTrue(result.envelopes[0] is GenUiEnvelope.CreateSurface)
        assertTrue(result.envelopes[1] is GenUiEnvelope.UpdateComponents)
        assertTrue(result.envelopes[2] is GenUiEnvelope.UpdateDataModel)
        assertTrue(result.envelopes[3] is GenUiEnvelope.DeleteSurface)

        // Verify strict v0.9 serialization emits zero extra keys
        val serializedCreate = A2uiProtocolAdapter.toStrictA2uiJson(result.envelopes[0])
        assertNotNull(serializedCreate)
        assertEquals("v0.9", (serializedCreate!!["version"] as JsonPrimitive).content)
        val inner = serializedCreate["createSurface"]!!.jsonObject
        assertEquals(setOf("surfaceId", "catalogId"), inner.keys)
    }

    @Test
    fun `separates MyGenshin extension sidecar from strict A2UI v0_9 core messages`() {
        val payload = """
            [
              {"version":"v0.9","createSurface":{"surfaceId":"calc1","catalogId":"mygenshin://catalog/v1","extraBadField":123}},
              {"mygenshinExtension":{"surfaceId":"calc1","tier":"L2","logic":{"entry":"compute","script":"function compute(s){return {};}"}}}
            ]
        """.trimIndent()

        val result = A2uiProtocolAdapter.parseWirePayload(payload, strictA2uiV09 = true)
        assertEquals(2, result.envelopes.size)
        assertTrue(result.issues.any { it.code == "STRICT_SCHEMA_EXTRA_KEYS" })
        val ext = result.envelopes[1] as GenUiEnvelope.ExtensionMetaUpdate
        assertEquals(GenUiTier.L2, ext.extension.tier)
        assertEquals("compute", ext.extension.logic?.entry)
        // Sidecar is never emitted inside strict A2UI core serializer
        assertNull(A2uiProtocolAdapter.toStrictA2uiJson(ext))
    }

    @Test
    fun `RFC 6901 JsonPointer supports absolute, relative template scope, escaping and immutable upsert`() {
        val root = buildJsonObject {
            put("a/b", buildJsonObject { put("m~n", "ok") })
        }
        assertEquals(
            "ok",
            (JsonPointer.get(root, "/a~1b/m~0n") as? JsonPrimitive)?.contentOrNull,
        )
        assertEquals("/items/2/name", JsonPointer.resolvePath("name", "/items/2"))
        assertEquals("/globalTitle", JsonPointer.resolvePath("/globalTitle", "/items/2"))

        val patched = JsonPointer.upsert(root, "/inputs/crit/rate", JsonPrimitive(75.5))
        assertNotNull(patched)
        assertEquals(75.5, (JsonPointer.get(patched!!, "/inputs/crit/rate") as JsonPrimitive).content.toDouble(), 0.001)
        // Original object remains unchanged (immutability)
        assertNull(JsonPointer.get(root, "/inputs/crit/rate"))
    }

    @Test
    fun `dynamic catalog registry lists and describes components cleanly`() {
        val listJson = GenUiCatalogRegistry.listAsJson(GenUiTier.L1)
        assertEquals("mygenshin://catalog/v1", (listJson["catalogId"] as JsonPrimitive).content)
        val sliderDesc = GenUiCatalogRegistry.describeAsJson("Slider")
        assertEquals("true", (sliderDesc["found"] as JsonPrimitive).content)
        assertEquals("true", (sliderDesc["supportsTwoWayBinding"] as JsonPrimitive).content)
        val unknown = GenUiCatalogRegistry.describeAsJson("NonExistentWidget")
        assertEquals("false", (unknown["found"] as JsonPrimitive).content)
    }
}
