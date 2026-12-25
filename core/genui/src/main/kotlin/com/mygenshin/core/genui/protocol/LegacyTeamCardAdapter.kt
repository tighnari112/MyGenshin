package com.mygenshin.core.genui.protocol

import com.mygenshin.core.genui.state.SurfaceLifecycleManager
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiTeamCardParser
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiProvenanceSource
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.GenUiTier
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class MarkdownExtractionResult(
    val blocks: List<AiContentBlock>,
    val surfaces: List<GenUiSurfaceRecord>,
    val hasPendingStreamingSurface: Boolean = false,
)

/**
 * Unified adapter that:
 * 1. Compiles legacy `gs-team` blocks into standard A2UI v0.9 `GenUiSurfaceRecord`s
 * 2. Parses fallback Markdown `gs-ui` / `a2ui` fenced blocks into `GenUiSurfaceRecord`s
 * 3. Migrates historical `AiChatMessage` rows with empty `blocks` into ordered `AiContentBlock`s
 */
object LegacyTeamCardAdapter {

    fun toSurfaceRecord(
        suggestion: AiTeamSuggestion,
        surfaceId: String,
        messageId: String = "",
        sessionId: String = "",
        provenance: GenUiProvenanceRecord = GenUiProvenanceRecord(
            sources = setOf(GenUiProvenanceSource.MODEL_ASSUMED),
            verifiedEntities = suggestion.members.filter { it.isVerified }.map { it.name },
            unverifiedEntities = suggestion.members.filter { !it.isVerified }.map { it.name },
            recordedByHost = true,
        ),
        orderIndex: Int = 0,
    ): GenUiSurfaceRecord {
        val dataModel = buildJsonObject {
            put("title", suggestion.title)
            put("subtitle", suggestion.subtitle)
            put("rotation", suggestion.rotation)
            put("substitutes", suggestion.substitutes)
            put(
                "tags",
                buildJsonArray { suggestion.tags.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } },
            )
            put(
                "members",
                buildJsonArray {
                    suggestion.members.forEach { m ->
                        add(
                            buildJsonObject {
                                put("name", m.name)
                                put("role", m.roleLabel)
                                put("weapon", m.weaponName)
                                put("artifact", m.artifactSet)
                                m.verifiedCharacterId?.let { put("characterId", it) }
                            },
                        )
                    }
                },
            )
        }

        val components = listOf(
            GenUiComponentNode(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put(
                        "children",
                        buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive("roster"))
                            add(kotlinx.serialization.json.JsonPrimitive("save_btn"))
                        },
                    )
                },
            ),
            GenUiComponentNode(
                id = "roster",
                component = "GsTeamRoster",
                props = buildJsonObject {
                    put("title", buildJsonObject { put("path", "/title") })
                    put("subtitle", buildJsonObject { put("path", "/subtitle") })
                    put("members", buildJsonObject { put("path", "/members") })
                    put("rotation", buildJsonObject { put("path", "/rotation") })
                    put("substitutes", buildJsonObject { put("path", "/substitutes") })
                    put("tags", buildJsonObject { put("path", "/tags") })
                },
            ),
            GenUiComponentNode(
                id = "save_btn",
                component = "Button",
                props = buildJsonObject {
                    put("label", "收藏配队")
                    put("variant", "primary")
                    put(
                        "action",
                        buildJsonObject {
                            put(
                                "event",
                                buildJsonObject {
                                    put("name", "write.save_team")
                                    put(
                                        "context",
                                        buildJsonObject {
                                            put("title", buildJsonObject { put("path", "/title") })
                                            put("subtitle", buildJsonObject { put("path", "/subtitle") })
                                            put("members", buildJsonObject { put("path", "/members") })
                                            put("rotation", buildJsonObject { put("path", "/rotation") })
                                            put("substitutes", buildJsonObject { put("path", "/substitutes") })
                                            put("tags", buildJsonObject { put("path", "/tags") })
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            ),
        )

        return GenUiSurfaceRecord(
            surfaceId = surfaceId,
            messageId = messageId,
            sessionId = sessionId,
            catalogId = GenUiEnvelope.DEFAULT_CATALOG_ID,
            tier = GenUiTier.L1,
            components = components,
            initialDataModel = dataModel,
            userDataModel = dataModel,
            provenance = provenance,
            orderIndex = orderIndex,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }
}

object GenUiMarkdownExtractor {

    private val FENCE_REGEX = Regex("```(gs-ui|a2ui|gs-team)\\s*\\n", RegexOption.IGNORE_CASE)

    fun extract(
        content: String,
        messageId: String,
        sessionId: String = "",
        wikiIndex: GenUiWikiIndex = GenUiWikiIndex(),
        isStreaming: Boolean = false,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    ): MarkdownExtractionResult {
        if (content.isBlank()) return MarkdownExtractionResult(emptyList(), emptyList(), false)

        val blocks = mutableListOf<AiContentBlock>()
        val surfaces = mutableListOf<GenUiSurfaceRecord>()
        var hasPending = false
        var cursor = 0
        var fenceIndex = 0

        while (cursor < content.length) {
            val match = FENCE_REGEX.find(content, startIndex = cursor)
            if (match == null) {
                val tail = content.substring(cursor).trim()
                if (tail.isNotEmpty()) blocks += AiContentBlock.Markdown(tail)
                break
            }

            if (match.range.first > cursor) {
                val before = content.substring(cursor, match.range.first).trim()
                if (before.isNotEmpty()) blocks += AiContentBlock.Markdown(before)
            }

            val tag = match.groupValues[1].lowercase()
            val bodyStart = match.range.last + 1
            val endIdx = content.indexOf("```", startIndex = bodyStart)
            if (endIdx < 0) {
                if (isStreaming) {
                    hasPending = true
                } else {
                    val rawBody = content.substring(bodyStart).trim()
                    if (rawBody.isNotEmpty()) {
                        processFenceBody(
                            tag = tag,
                            rawBody = rawBody,
                            messageId = messageId,
                            sessionId = sessionId,
                            fenceIndex = fenceIndex++,
                            wikiIndex = wikiIndex,
                            budget = budget,
                            blocks = blocks,
                            surfaces = surfaces,
                        )
                    }
                }
                break
            }

            val rawBody = content.substring(bodyStart, endIdx).trim()
            if (rawBody.isNotEmpty()) {
                processFenceBody(
                    tag = tag,
                    rawBody = rawBody,
                    messageId = messageId,
                    sessionId = sessionId,
                    fenceIndex = fenceIndex++,
                    wikiIndex = wikiIndex,
                    budget = budget,
                    blocks = blocks,
                    surfaces = surfaces,
                )
            }
            cursor = endIdx + 3
        }

        return MarkdownExtractionResult(
            blocks = blocks,
            surfaces = surfaces,
            hasPendingStreamingSurface = hasPending,
        )
    }

    private fun processFenceBody(
        tag: String,
        rawBody: String,
        messageId: String,
        sessionId: String,
        fenceIndex: Int,
        wikiIndex: GenUiWikiIndex,
        budget: GenUiBudgetConfig,
        blocks: MutableList<AiContentBlock>,
        surfaces: MutableList<GenUiSurfaceRecord>,
    ) {
        if (surfaces.size >= budget.maxSurfacesPerMessage) {
            blocks += AiContentBlock.Markdown("```json\n$rawBody\n```")
            return
        }

        if (tag == "gs-team") {
            val parsed = AiTeamCardParser.parseTeamJson(rawBody, wikiIndex.characters)
            if (parsed != null) {
                val sid = "legacy_team_${messageId}_$fenceIndex"
                val record = LegacyTeamCardAdapter.toSurfaceRecord(
                    suggestion = parsed,
                    surfaceId = sid,
                    messageId = messageId,
                    sessionId = sessionId,
                    orderIndex = surfaces.size,
                )
                surfaces += record
                blocks += AiContentBlock.SurfaceRef(sid)
            } else {
                blocks += AiContentBlock.Markdown("```json\n$rawBody\n```")
            }
            return
        }

        // gs-ui / a2ui fallback path -> strictly tagged MODEL_ASSUMED by host
        val parsed = A2uiProtocolAdapter.parseWirePayload(rawBody, strictA2uiV09 = true)
        if (parsed.envelopes.isEmpty()) {
            blocks += AiContentBlock.Markdown("```json\n$rawBody\n```")
            return
        }

        val lifecycle = SurfaceLifecycleManager(budget)
        val emittedOrder = mutableListOf<String>()
        val baseProv = GenUiProvenanceRecord(
            sources = setOf(GenUiProvenanceSource.MODEL_ASSUMED),
            recordedByHost = true,
        )

        for (env in parsed.envelopes) {
            val namespacedId = "${messageId}_${env.surfaceId}"
            val remapped = remapSurfaceId(env, namespacedId)
            lifecycle.applyEnvelope(remapped, messageId = messageId, sessionId = sessionId, provenance = baseProv)
            if (remapped !is GenUiEnvelope.DeleteSurface && namespacedId !in emittedOrder) {
                emittedOrder += namespacedId
            } else if (remapped is GenUiEnvelope.DeleteSurface) {
                emittedOrder.remove(namespacedId)
            }
        }

        for (sid in emittedOrder) {
            if (surfaces.size >= budget.maxSurfacesPerMessage) break
            val store = lifecycle.get(sid) ?: continue
            val rawRecord = store.state.value.toPersistableRecord(orderIndex = surfaces.size)
            val report = GenUiValidator.validate(rawRecord, wikiIndex, budget)
            val finalRecord = rawRecord.copy(
                provenance = rawRecord.provenance.copy(
                    verifiedEntities = report.verifiedEntities,
                    unverifiedEntities = report.unverifiedEntities,
                ),
                validationIssues = (parsed.issues + rawRecord.validationIssues + report.issues).distinct(),
            )
            surfaces += finalRecord
            blocks += AiContentBlock.SurfaceRef(sid)
        }
    }

    private fun remapSurfaceId(env: GenUiEnvelope, newId: String): GenUiEnvelope = when (env) {
        is GenUiEnvelope.CreateSurface -> env.copy(surfaceId = newId)
        is GenUiEnvelope.UpdateComponents -> env.copy(surfaceId = newId)
        is GenUiEnvelope.UpdateDataModel -> env.copy(surfaceId = newId)
        is GenUiEnvelope.DeleteSurface -> env.copy(surfaceId = newId)
        is GenUiEnvelope.ExtensionMetaUpdate -> env.copy(surfaceId = newId)
    }
}

/**
 * Migrates historical [AiChatMessage] rows (where `blocks` is empty) into ordered [AiContentBlock]s
 * plus synthesized [GenUiSurfaceRecord]s for legacy `gs-team` / `gs-ui` fences.
 */
object AiMessageBlockMigrator {

    fun resolveBlocksAndSurfaces(
        message: AiChatMessage,
        persistedSurfacesById: Map<String, GenUiSurfaceRecord>,
        wikiIndex: GenUiWikiIndex = GenUiWikiIndex(),
    ): Pair<List<AiContentBlock>, Map<String, GenUiSurfaceRecord>> {
        if (message.blocks.isNotEmpty()) {
            return message.blocks to persistedSurfacesById
        }
        val resultBlocks = mutableListOf<AiContentBlock>()
        message.toolTraces.forEach { trace ->
            resultBlocks += AiContentBlock.ToolCall(trace.id)
        }
        val extracted = GenUiMarkdownExtractor.extract(
            content = message.content,
            messageId = message.id,
            sessionId = message.sessionId,
            wikiIndex = wikiIndex,
            isStreaming = false,
        )
        resultBlocks += extracted.blocks
        val mergedSurfaces = LinkedHashMap(persistedSurfacesById)
        extracted.surfaces.forEach { s -> mergedSurfaces.putIfAbsent(s.surfaceId, s) }
        return resultBlocks to mergedSurfaces
    }
}
