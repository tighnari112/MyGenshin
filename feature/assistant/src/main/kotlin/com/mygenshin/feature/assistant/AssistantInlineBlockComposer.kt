package com.mygenshin.feature.assistant

import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.GenUiSurfaceRecord

internal sealed interface InterleavedAssistantBlock {
    data class Markdown(val text: String) : InterleavedAssistantBlock
    data class Surface(val surface: GenUiSurfaceRecord) : InterleavedAssistantBlock
    data class Artifact(val title: String) : InterleavedAssistantBlock
}

/**
 * Composes an assistant message's Markdown prose and emitted GenUI surfaces into a seamless
 * Intelligence UI interleaved flow.
 *
 * Models may embed any emitted surface anywhere inside Markdown using `[[ui:surfaceId]]`
 * (tolerant of whitespace, escaped brackets, and raw vs. message-namespaced IDs).
 * Embedded surfaces render strictly at their chosen prose anchor without duplicating at the top;
 * unreferenced surfaces remain visible in their original order for full backward compatibility.
 */
internal object AssistantInlineBlockComposer {
    private val INLINE_ANCHOR_REGEX = Regex(
        """\\?\[\\?\[\s*ui\s*:\s*([A-Za-z0-9_.:-]+)\s*\\?\]\\?\]""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_PARTIAL_ANCHOR_REGEX = Regex(
        """\\?\[\\?\[(?:\s*u(?:i(?:\s*:[A-Za-z0-9_.:-]*)?)?)?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    fun resolveSurface(
        rawId: String,
        surfacesById: Map<String, GenUiSurfaceRecord>,
        messageId: String?,
    ): GenUiSurfaceRecord? {
        val clean = rawId.trim()
        if (clean.isEmpty()) return null
        surfacesById[clean]?.let { rec ->
            if (messageId.isNullOrBlank() || rec.messageId == messageId || rec.surfaceId.startsWith("${messageId}_")) {
                return rec
            }
        }
        if (!messageId.isNullOrBlank()) {
            surfacesById["${messageId}_$clean"]?.let { return it }
            return surfacesById.values.firstOrNull { record ->
                (record.messageId == messageId || record.surfaceId.startsWith("${messageId}_")) &&
                    (record.surfaceId == clean || record.surfaceId.endsWith("_$clean"))
            }
        }
        return surfacesById.values.firstOrNull { record ->
            record.surfaceId == clean || record.surfaceId.endsWith("_$clean")
        }
    }

    fun compose(
        blocks: List<AiContentBlock>,
        surfacesById: Map<String, GenUiSurfaceRecord>,
        messageId: String? = null,
        isStreaming: Boolean = false,
        extraSurfaces: List<GenUiSurfaceRecord> = emptyList(),
    ): List<InterleavedAssistantBlock> {
        val mergedSurfaces = LinkedHashMap<String, GenUiSurfaceRecord>(surfacesById)
        extraSurfaces.forEach { record -> mergedSurfaces.putIfAbsent(record.surfaceId, record) }

        // Pass 1: Identify which surfaces are explicitly anchored inline inside Markdown prose.
        val inlineAnchoredIds = LinkedHashSet<String>()
        for (block in blocks) {
            if (block is AiContentBlock.Markdown) {
                INLINE_ANCHOR_REGEX.findAll(block.text).forEach { match ->
                    val rawId = match.groupValues.getOrNull(1).orEmpty()
                    resolveSurface(rawId, mergedSurfaces, messageId)?.let { rec ->
                        inlineAnchoredIds += rec.surfaceId
                    }
                }
            }
        }

        val renderedSurfaceIds = LinkedHashSet<String>()
        val result = mutableListOf<InterleavedAssistantBlock>()

        fun appendMarkdown(raw: String) {
            val cleaned = if (isStreaming) {
                TRAILING_PARTIAL_ANCHOR_REGEX.replace(raw, "")
            } else {
                raw
            }
            val trimmed = cleaned.trim()
            if (trimmed.isNotEmpty()) {
                result += InterleavedAssistantBlock.Markdown(trimmed)
            }
        }

        // Pass 2: Build interleaved blocks in natural reading order.
        for (block in blocks) {
            when (block) {
                is AiContentBlock.Markdown -> {
                    val text = block.text
                    val matches = INLINE_ANCHOR_REGEX.findAll(text).toList()
                    if (matches.isEmpty()) {
                        appendMarkdown(text)
                    } else {
                        var cursor = 0
                        for (match in matches) {
                            if (match.range.first > cursor) {
                                appendMarkdown(text.substring(cursor, match.range.first))
                            }
                            val rawId = match.groupValues.getOrNull(1).orEmpty()
                            val surface = resolveSurface(rawId, mergedSurfaces, messageId)
                            if (surface != null && renderedSurfaceIds.add(surface.surfaceId)) {
                                result += InterleavedAssistantBlock.Surface(surface)
                            }
                            cursor = match.range.last + 1
                        }
                        if (cursor < text.length) {
                            appendMarkdown(text.substring(cursor))
                        }
                    }
                }
                is AiContentBlock.SurfaceRef -> {
                    val surface = resolveSurface(block.surfaceId, mergedSurfaces, messageId)
                    if (surface != null &&
                        surface.surfaceId !in inlineAnchoredIds &&
                        renderedSurfaceIds.add(surface.surfaceId)
                    ) {
                        result += InterleavedAssistantBlock.Surface(surface)
                    }
                }
                is AiContentBlock.ArtifactRef -> {
                    result += InterleavedAssistantBlock.Artifact(block.title)
                }
                is AiContentBlock.Reasoning,
                is AiContentBlock.ToolCall,
                is AiContentBlock.ToolResult -> Unit
            }
        }

        // Fallback: any unanchored extra surfaces (e.g., streaming PTC surfaces emitted without inline anchor yet)
        for (surface in extraSurfaces) {
            if (surface.surfaceId !in inlineAnchoredIds && renderedSurfaceIds.add(surface.surfaceId)) {
                result += InterleavedAssistantBlock.Surface(surface)
            }
        }

        return result
    }
}
