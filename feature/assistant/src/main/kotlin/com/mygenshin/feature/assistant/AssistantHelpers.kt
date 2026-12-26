package com.mygenshin.feature.assistant

import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.AiToolCallTrace

/** Always-visible context chips available in the input bar. */
val BaseContextChips: List<AiContextChip> = listOf(
    AiContextChip.MyBox,
    AiContextChip.CurrentAbyss,
    AiContextChip.BuildPlans,
    AiContextChip.GachaStats,
    AiContextChip.EnkaShowcase,
)

/**
 * Stable identity for a context chip.
 * Sealed objects use their unique label; character chips are identified by character id so that
 * the same character can never be attached twice with slightly different display names.
 */
fun contextChipKey(chip: AiContextChip): String = when (chip) {
    is AiContextChip.Character -> "character:${chip.characterId}"
    else -> "chip:${chip.label}"
}

fun removeContextChip(current: List<AiContextChip>, chip: AiContextChip): List<AiContextChip> {
    val key = contextChipKey(chip)
    return current.filterNot { contextChipKey(it) == key }
}

fun toggleContextChip(current: List<AiContextChip>, chip: AiContextChip): List<AiContextChip> {
    val key = contextChipKey(chip)
    return if (current.any { contextChipKey(it) == key }) {
        removeContextChip(current, chip)
    } else {
        current + chip
    }
}

fun addCharacterContextChip(
    current: List<AiContextChip>,
    chip: AiContextChip.Character,
): List<AiContextChip> = removeContextChip(current, chip) + chip

/**
 * Applies a quick scenario's preset context selection while keeping any character chips that
 * were staged from a character detail page.
 */
fun applyScenarioContextChips(
    current: List<AiContextChip>,
    scenario: AssistantScenario,
): List<AiContextChip> {
    val characters = current.filterIsInstance<AiContextChip.Character>()
    return scenario.contextChips + characters
}

/** Key used to tell whether an AI team suggestion has already been saved to the collection. */
fun teamPlanKey(title: String, memberNames: List<String>): String =
    title.trim() + "|" + memberNames.joinToString(",") { it.trim() }

/** One-line member build summary used under team cards and saved plans. */
fun memberSummaryLine(member: AiTeamMemberSuggestion): String? {
    val parts = buildList {
        if (member.roleLabel.isNotBlank()) add(member.roleLabel.trim())
        if (member.weaponName.isNotBlank()) add("武器：${member.weaponName.trim()}")
        if (member.artifactSet.isNotBlank()) add("圣遗物：${member.artifactSet.trim()}")
    }
    return if (parts.isEmpty()) null else "${member.name} · ${parts.joinToString(" · ")}"
}

/** Summary line for the collapsible tool-call section. */
fun toolStepsSummary(traces: List<AiToolCallTrace>): String {
    if (traces.isEmpty()) return ""
    return if (traces.any { it.isRunning }) {
        "正在调用…"
    } else {
        "已调用 ${traces.size} 项本地工具（点击展开）"
    }
}

private val HeadingMarker = Regex("^\\s{0,3}#+\\s*")
private val BulletMarker = Regex("^\\s*[*•-]\\s+")
private val ExcessiveBlankLines = Regex("\\n{3,}")

/**
 * Cleans common Markdown markers emitted by models so assistant prose reads comfortably in a
 * compact chat card: strips bold `**` markers, heading `#` prefixes and normalizes blank lines.
 */
fun cleanAssistantMarkdown(text: String): String {
    if (text.isBlank()) return ""
    val withoutBold = text.replace("**", "")
    val lines = withoutBold.lines().map { rawLine ->
        val trimmedEnd = rawLine.trimEnd()
        val withoutHeading = HeadingMarker.replace(trimmedEnd, "")
        BulletMarker.replace(withoutHeading, "• ")
    }
    return lines.joinToString("\n")
        .replace(ExcessiveBlankLines, "\n\n")
        .trim()
}

// Regeneration always reuses the latest user prompt. Never attach it to an earlier turn.
internal fun AssistantUiState.regeneratableReplyId(): String? {
    if (isStreaming || isLoadingMessages) return null
    val prompt = messages.indexOfLast { it.role == AiMessageRole.USER }
    if (prompt < 0 || messages[prompt].content.isBlank()) return null
    return messages.subList(prompt + 1, messages.size).lastOrNull { message ->
        if (message.role != AiMessageRole.ASSISTANT) return@lastOrNull false
        if (message.blocks.isEmpty()) return@lastOrNull message.content.isNotBlank()
        message.blocks.any { block ->
            when (block) {
                is AiContentBlock.Markdown -> block.text.isNotBlank()
                is AiContentBlock.SurfaceRef -> block.surfaceId in surfacesById
                is AiContentBlock.ArtifactRef -> true
                else -> false
            }
        }
    }?.id
}
