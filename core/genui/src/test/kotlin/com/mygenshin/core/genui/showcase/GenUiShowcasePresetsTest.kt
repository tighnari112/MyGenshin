package com.mygenshin.core.genui.showcase

import com.mygenshin.core.genui.artifact.GenUiArtifactValidator
import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.protocol.A2uiProtocolAdapter
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiTier
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiShowcasePresetsTest {

    @Test
    fun `all six presets validate cleanly against sample wiki`() {
        val presets = GenUiShowcasePresets.all()
        assertEquals(6, presets.size)
        assertEquals(6, presets.map { it.id }.toSet().size)
        assertEquals(
            setOf(
                "team_compare",
                "material_plan",
                "artifact_checkup",
                "dynamic_damage_calculator",
                "substat_roi_simulator",
                "artifact_sandbox",
            ),
            presets.map { it.id }.toSet(),
        )
        assertEquals(
            listOf(
                GenUiTier.L1,
                GenUiTier.L1,
                GenUiTier.L3,
                GenUiTier.L3,
                GenUiTier.L3,
                GenUiTier.L4,
            ),
            presets.map { it.surface.tier },
        )

        val wiki = GenUiShowcasePresets.sampleWikiIndex()
        assertNotNull(wiki.matchCharacter("雷电将军"))
        assertNotNull(wiki.matchCharacter("行秋"))
        assertNotNull(wiki.matchCharacter("香菱"))
        assertNotNull(wiki.matchCharacter("班尼特"))
        assertNotNull(wiki.matchCharacter("芙宁娜"))
        assertNotNull(wiki.matchCharacter("万叶"))
        assertNotNull(wiki.matchWeapon("薙草之稻光"))

        presets.forEach { preset ->
            val surface = preset.surface
            assertEquals(
                "surface tier should match extension tier for ${preset.id}",
                surface.tier,
                surface.extensionMeta?.tier ?: surface.tier,
            )
            val report = GenUiValidator.validate(surface, wiki)
            assertFalse("Preset ${preset.id} has errors: ${report.issues}", report.hasErrors)
            assertTrue("Preset ${preset.id} has validator issues: ${report.issues}", report.issues.isEmpty())
            assertTrue(
                "Preset ${preset.id} has unverified entities: ${report.unverifiedEntities}",
                report.unverifiedEntities.isEmpty(),
            )
            assertNotNull("Preset ${preset.id} has no root component", surface.components.firstOrNull { it.id == "root" })
        }

        val verifiedNames = presets.take(3).flatMap { preset ->
            GenUiValidator.validate(preset.surface, wiki).verifiedEntities
        }.toSet()
        assertTrue("雷电将军" in verifiedNames)
        assertTrue("香菱" in verifiedNames)
        assertTrue("薙草之稻光" in verifiedNames)
    }

    @Test
    fun `every preset serializes into strict A2UI v0_9 envelopes and extension sidecar stays separated`() {
        GenUiShowcasePresets.all().forEach { preset ->
            val surface = preset.surface
            val envelopes = buildList {
                add(
                    GenUiEnvelope.CreateSurface(
                        surfaceId = surface.surfaceId,
                        catalogId = surface.catalogId,
                    ),
                )
                add(
                    GenUiEnvelope.UpdateComponents(
                        surfaceId = surface.surfaceId,
                        components = surface.components,
                    ),
                )
                add(
                    GenUiEnvelope.UpdateDataModel(
                        surfaceId = surface.surfaceId,
                        path = "",
                        value = surface.initialDataModel,
                    ),
                )
                surface.extensionMeta?.let { add(GenUiEnvelope.ExtensionMetaUpdate(surface.surfaceId, it)) }
            }

            val coreEnvelopes = envelopes.filterNot { it is GenUiEnvelope.ExtensionMetaUpdate }
            val strictJsonObjects = coreEnvelopes.map { env ->
                val obj = A2uiProtocolAdapter.toStrictA2uiJson(env)
                assertNotNull("Expected strict A2UI JSON for ${env::class.simpleName} in ${preset.id}", obj)
                obj!!
            }
            assertEquals(3, strictJsonObjects.size)

            strictJsonObjects.forEach { obj ->
                assertEquals("v0.9", (obj["version"] as JsonPrimitive).content)
                val messageKeys = obj.keys.filter { it != "version" }
                assertEquals("Each A2UI envelope carries exactly one message key", 1, messageKeys.size)
                val messageKey = messageKeys.single()
                val body = obj[messageKey] as JsonObject
                val allowed = when (messageKey) {
                    "createSurface" -> setOf("surfaceId", "catalogId", "theme", "sendDataModel")
                    "updateComponents" -> setOf("surfaceId", "components")
                    "updateDataModel" -> setOf("surfaceId", "path", "value")
                    "deleteSurface" -> setOf("surfaceId")
                    else -> error("Unexpected A2UI message key $messageKey")
                }
                assertTrue(
                    "Unexpected keys in $messageKey for ${preset.id}: ${body.keys - allowed}",
                    allowed.containsAll(body.keys),
                )
                assertEquals(surface.surfaceId, (body["surfaceId"] as JsonPrimitive).content)
            }

            val payload = buildJsonArray { strictJsonObjects.forEach { add(it) } }.toString()
            val parsed = A2uiProtocolAdapter.parseWirePayload(payload, strictA2uiV09 = true)
            assertFalse("Strict parse should succeed for ${preset.id}: ${parsed.issues}", parsed.hasErrors)
            assertTrue("Strict parse warnings for ${preset.id}: ${parsed.issues}", parsed.issues.isEmpty())
            assertEquals(3, parsed.envelopes.size)

            val extension = surface.extensionMeta
            if (extension != null) {
                val sidecar = GenUiEnvelope.ExtensionMetaUpdate(surface.surfaceId, extension)
                assertNull(
                    "Extension sidecar must not emit into strict A2UI core",
                    A2uiProtocolAdapter.toStrictA2uiJson(sidecar),
                )
            }
        }
    }

    @Test
    fun `dynamic damage calculator uses only generic components and ships working L2 logic`() {
        val preset = GenUiShowcasePresets.all().first { it.id == "dynamic_damage_calculator" }
        val names = preset.surface.components.map { it.component }.toSet()
        val allowedGeneric = setOf(
            "Card",
            "Column",
            "Row",
            "Text",
            "Heading",
            "Divider",
            "Spacer",
            "Slider",
            "Switch",
            "ChoicePicker",
            "MetricGrid",
            "CanvasView",
            "Button",
        )
        assertTrue(
            "Unexpected non-generic component(s): ${names - allowedGeneric}",
            allowedGeneric.containsAll(names),
        )
        assertTrue(
            names.containsAll(
                setOf("Card", "Column", "Slider", "Switch", "ChoicePicker", "MetricGrid", "CanvasView", "Button"),
            ),
        )
        names.forEach { name ->
            assertTrue("Every component must be in catalog: $name", GenUiCatalogRegistry.isKnownComponent(name))
            assertFalse(
                "No hardcoded calculator component name: $name",
                name.contains("Damage") || name.contains("Calc") || name.startsWith("Gs"),
            )
        }

        val logic = preset.surface.extensionMeta?.logic
        assertNotNull(logic)
        assertEquals("compute", logic?.entry)
        assertTrue(logic?.script.orEmpty().contains("function compute(state)"))
        assertFalse(logic?.script.orEmpty().contains("gs."))
        assertNotNull("Missing resetDefaults handler", logic?.handlers?.get("resetDefaults"))
        assertTrue(logic?.computedDependencies?.get("/computed")?.contains("/inputs") == true)

        val serializedProps = preset.surface.components.joinToString("\n") { it.props.toString() }
        listOf(
            "/computed/nonCritText",
            "/computed/critText",
            "/computed/expectedText",
            "/computed/barAtk",
            "/computed/barDmg",
            "/computed/barCrit",
        ).forEach { path ->
            assertTrue("Missing computed binding $path", serializedProps.contains(path))
        }

        val resetButton = preset.surface.components.firstOrNull { node ->
            node.component == "Button" &&
                node.props["action"]?.toString()?.contains("resetDefaults") == true
        }
        assertNotNull("Missing resetDefaults Button", resetButton)

        val sliderPaths = preset.surface.components
            .filter { it.component == "Slider" }
            .mapNotNull { (it.props["valuePath"] as? JsonPrimitive)?.contentOrNull }
            .toSet()
        assertEquals(
            setOf("/inputs/atk", "/inputs/critRate", "/inputs/critDmg", "/inputs/dmgBonus", "/inputs/multPct"),
            sliderPaths,
        )

        val reactionPicker = preset.surface.components.single { it.component == "ChoicePicker" }
        assertEquals("/inputs/reaction", (reactionPicker.props["valuePath"] as JsonPrimitive).content)
        val switchPaths = preset.surface.components
            .filter { it.component == "Switch" }
            .mapNotNull { (it.props["valuePath"] as? JsonPrimitive)?.contentOrNull }
            .toSet()
        assertEquals(setOf("/inputs/bennettQ", "/inputs/kazuhaBuff"), switchPaths)

        // Precomputed initial values keep the UI informative before the first async L2 tick.
        val initialComputed = preset.surface.initialDataModel["computed"] as? JsonObject
        assertNotNull(initialComputed)
        assertTrue(initialComputed!!.containsKey("expectedText"))
        assertTrue(initialComputed.containsKey("barCrit"))
    }

    @Test
    fun `substat ROI simulator binds Canvas forEach coordinateMapping panZoom tooltip and computed metrics`() {
        val preset = GenUiShowcasePresets.all().first { it.id == "substat_roi_simulator" }
        val canvas = preset.surface.components.single { it.component == "CanvasView" }
        val canvasProps = canvas.props
        val canvasStr = canvasProps.toString()
        assertTrue(canvasStr.contains("/computed/roiPoints"))
        assertTrue(canvasStr.contains("forEach"))
        assertTrue(canvasStr.contains("tooltip"))
        assertTrue(canvasProps.containsKey("coordinateMapping"))
        assertTrue(canvasProps.containsKey("panZoom"))
        val panZoom = canvasProps["panZoom"] as? JsonObject
        assertNotNull(panZoom)
        assertEquals("true", (panZoom!!["enabled"] as JsonPrimitive).content)

        val stepper = preset.surface.components.single { it.component == "Stepper" }
        assertEquals("/inputs/extraRolls", (stepper.props["valuePath"] as JsonPrimitive).content)
        assertEquals(0, (stepper.props["min"] as JsonPrimitive).content.toInt())
        assertEquals(20, (stepper.props["max"] as JsonPrimitive).content.toInt())

        val sliderPaths = preset.surface.components
            .filter { it.component == "Slider" }
            .mapNotNull { (it.props["valuePath"] as? JsonPrimitive)?.contentOrNull }
            .toSet()
        assertEquals(setOf("/inputs/baseCr", "/inputs/baseCd"), sliderPaths)

        val metricStr = preset.surface.components.single { it.component == "MetricGrid" }.props.toString()
        listOf("/computed/bestStat", "/computed/deltaCritPct", "/computed/deltaAtkPct").forEach { path ->
            assertTrue("Missing metric binding $path", metricStr.contains(path))
        }

        val logic = preset.surface.extensionMeta?.logic
        assertNotNull(logic)
        assertTrue(logic?.script.orEmpty().contains("function compute(state)"))
        assertTrue(logic?.script.orEmpty().contains("roiPoints"))
        assertTrue(logic?.computedDependencies?.get("/computed")?.contains("/inputs") == true)

        val computed = preset.surface.initialDataModel["computed"] as? JsonObject
        assertNotNull(computed)
        assertTrue(((computed!!["roiPoints"] as? JsonArray)?.size ?: 0) > 0)
    }

    @Test
    fun `isolated artifact sandbox passes artifact validator and uses theme variables and readonly snapshot`() {
        val preset = GenUiShowcasePresets.all().first { it.id == "artifact_sandbox" }
        assertEquals(GenUiTier.L4, preset.surface.tier)
        val artifact = preset.surface.extensionMeta?.artifact
        assertNotNull("Missing L4 artifact spec", artifact)
        val spec = artifact!!
        assertEquals("demo_artifact", spec.artifactId)

        val validation = GenUiArtifactValidator.validate(spec)
        assertTrue("Artifact validation failed: ${validation.blockingError}", validation.ok)
        assertTrue("Artifact should have zero static warnings: ${validation.warnings}", validation.warnings.isEmpty())
        assertTrue(spec.html.contains("--gs-surface"))
        assertTrue(spec.html.contains("--gs-primary"))
        assertTrue(spec.html.contains("--gs-on-surface"))
        assertTrue(spec.html.contains("window.__GS_DATA__"))
        assertFalse(spec.html.contains("http://"))
        assertFalse(spec.html.contains("https://"))

        val artifactCard = preset.surface.components.single { it.component == "ArtifactCard" }
        assertEquals("demo_artifact", (artifactCard.props["artifactId"] as JsonPrimitive).content)
    }
}
