package com.mygenshin.core.genui

import com.mygenshin.core.genui.action.ActionVerificationResult
import com.mygenshin.core.genui.action.GenUiActionValidator
import com.mygenshin.core.genui.action.UserInteractionToken
import com.mygenshin.core.genui.protocol.AiMessageBlockMigrator
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiClientAction
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiCharacter
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiMigrationAndSecurityTest {

    private val sampleWiki = GenUiWikiIndex(
        characters = listOf(
            WikiCharacter(
                id = "10000052",
                name = "雷电将军",
                element = ElementType.ELECTRO,
                weaponType = WeaponType.POLEARM,
                rarity = Rarity.FIVE,
                region = "INAZUMA",
                regionDisplayName = "稻妻",
                specialProp = "ER",
                specialPropName = "元素充能效率",
                icon = "https://example.com/raiden.png",
                route = "Raiden Shogun",
            ),
        ),
    )

    @Test
    fun `legacy message with empty blocks and gs-team migrates into ordered ContentBlocks and verified Surface`() {
        val legacyMsg = AiChatMessage(
            id = "msg_legacy_1",
            sessionId = "sess_1",
            role = AiMessageRole.ASSISTANT,
            content = """
                推荐如下配队：
                ```gs-team
                {
                  "title": "雷国",
                  "subtitle": "经典循环队",
                  "members": [
                    {"name": "雷电将军", "role": "主C"},
                    {"name": "不存在的幻觉角色", "role": "副C"}
                  ],
                  "rotation": "雷神E->Q"
                }
                ```
                如有需要可进一步调整。
            """.trimIndent(),
            blocks = emptyList(),
            toolTraces = listOf(AiToolCallTrace(id = "tc1", toolName = "run_script", displayTitle = "PTC")),
        )

        val (blocks, surfaces) = AiMessageBlockMigrator.resolveBlocksAndSurfaces(
            message = legacyMsg,
            persistedSurfacesById = emptyMap(),
            wikiIndex = sampleWiki,
        )

        assertTrue(blocks[0] is AiContentBlock.ToolCall)
        assertTrue(blocks[1] is AiContentBlock.Markdown)
        assertTrue(blocks[2] is AiContentBlock.SurfaceRef)
        assertTrue(blocks[3] is AiContentBlock.Markdown)

        val surfaceId = (blocks[2] as AiContentBlock.SurfaceRef).surfaceId
        val surface = surfaces[surfaceId]!!
        assertTrue(surface.provenance.verifiedEntities.contains("雷电将军"))
        assertTrue(surface.provenance.unverifiedEntities.contains("不存在的幻觉角色"))
    }

    @Test
    fun `malicious cycle tree is caught by GenUiValidator`() {
        val cyclicSurface = GenUiSurfaceRecord(
            surfaceId = "s_cycle",
            messageId = "m1",
            sessionId = "s1",
            components = listOf(
                GenUiComponentNode("root", "Column", buildJsonObject { put("children", buildJsonArray { add(JsonPrimitive("a")) }) }),
                GenUiComponentNode("a", "Column", buildJsonObject { put("children", buildJsonArray { add(JsonPrimitive("b")) }) }),
                GenUiComponentNode("b", "Column", buildJsonObject { put("children", buildJsonArray { add(JsonPrimitive("a")) }) }),
            ),
        )
        val report = GenUiValidator.validate(cyclicSurface)
        assertTrue(report.hasErrors)
        assertTrue(report.issues.any { it.code == "COMPONENT_CYCLE_DETECTED" })
    }

    @Test
    fun `malicious depth bomb is caught by GenUiValidator`() {
        val budget = GenUiBudgetConfig(maxTreeDepth = 4)
        val nodes = (0..6).map { i ->
            val id = if (i == 0) "root" else "n$i"
            val props = if (i < 6) {
                buildJsonObject { put("children", buildJsonArray { add(JsonPrimitive("n${i + 1}")) }) }
            } else {
                buildJsonObject {}
            }
            GenUiComponentNode(id, "Column", props)
        }
        val report = GenUiValidator.validate(
            GenUiSurfaceRecord(surfaceId = "s_depth", messageId = "m", sessionId = "s", components = nodes),
            budget = budget,
        )
        assertTrue(report.hasErrors)
        assertTrue(report.issues.any { it.code == "TREE_DEPTH_EXCEEDED" })
    }

    @Test
    fun `template expansion bomb exceeds maxExpandedNodes even with only 2 raw components`() {
        val budget = GenUiBudgetConfig(maxRawComponents = 100, maxExpandedNodes = 20)
        val hugeItems = buildJsonArray {
            repeat(50) { i -> add(buildJsonObject { put("name", "item_$i") }) }
        }
        val surface = GenUiSurfaceRecord(
            surfaceId = "s_bomb",
            messageId = "m",
            sessionId = "s",
            components = listOf(
                GenUiComponentNode(
                    id = "root",
                    component = "List",
                    props = buildJsonObject {
                        put(
                            "children",
                            buildJsonObject {
                                put("componentId", "row_tpl")
                                put("path", "/items")
                            },
                        )
                    },
                ),
                GenUiComponentNode(
                    id = "row_tpl",
                    component = "Text",
                    props = buildJsonObject { put("text", buildJsonObject { put("path", "name") }) },
                ),
            ),
            initialDataModel = buildJsonObject { put("items", hugeItems) },
        )

        val report = GenUiValidator.validate(surface, budget = budget)
        assertTrue(report.hasErrors)
        assertTrue(report.issues.any { it.code == "EXPANDED_NODE_BUDGET_EXCEEDED" })
    }

    @Test
    fun `oversized data model and NaN values are rejected`() {
        val tinyBudget = GenUiBudgetConfig(maxDataModelBytes = 64)
        val surface = GenUiSurfaceRecord(
            surfaceId = "s_big",
            messageId = "m",
            sessionId = "s",
            components = listOf(GenUiComponentNode("root", "Text", buildJsonObject { put("text", "hi") })),
            initialDataModel = buildJsonObject {
                put("blob", "x".repeat(200))
                put("badNum", "NaN")
            },
        )
        val report = GenUiValidator.validate(surface, budget = tinyBudget)
        assertTrue(report.issues.any { it.code == "DATA_MODEL_TOO_LARGE" })
        assertTrue(report.issues.any { it.code == "INVALID_NUMBER" })
    }

    @Test
    fun `action validator enforces 5 checks including one-time user interaction token`() {
        val surface = GenUiLiveSurfaceState.fromRecord(
            GenUiSurfaceRecord(
                surfaceId = "surf_act",
                messageId = "m",
                sessionId = "s",
                components = listOf(
                    GenUiComponentNode(
                        id = "root",
                        component = "Button",
                        props = buildJsonObject {
                            put("label", "收藏")
                            put(
                                "action",
                                buildJsonObject {
                                    put("event", buildJsonObject { put("name", "write.save_team") })
                                },
                            )
                        },
                    ),
                ),
            ),
        )
        val action = GenUiClientAction(
            name = "write.save_team",
            surfaceId = "surf_act",
            sourceComponentId = "root",
            timestampIso = "2026-12-25T00:00:00Z",
            context = buildJsonObject { put("title", "雷国") },
        )

        // 1. Missing token -> rejected
        assertTrue(GenUiActionValidator.verify(surface, action, token = null) is ActionVerificationResult.Rejected)

        // 2. Valid one-time token -> accepted once, replay rejected
        val token = UserInteractionToken.mintFromUiGesture("surf_act", "root")
        assertEquals(ActionVerificationResult.Valid, GenUiActionValidator.verify(surface, action, token))
        assertTrue(GenUiActionValidator.verify(surface, action, token) is ActionVerificationResult.Rejected)

        // 3. Undeclared action name -> rejected
        val forgedToken = UserInteractionToken.mintFromUiGesture("surf_act", "root")
        val wrongAction = action.copy(name = "write.add_character_plan")
        assertTrue(GenUiActionValidator.verify(surface, wrongAction, forgedToken) is ActionVerificationResult.Rejected)
    }
}
