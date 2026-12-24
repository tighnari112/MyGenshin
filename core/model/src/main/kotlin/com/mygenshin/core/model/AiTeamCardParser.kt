package com.mygenshin.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Parses assistant responses into interleaved text segments and structured `gs-team` cards,
 * validating character names against local wiki metadata to flag AI hallucinations.
 */
object AiTeamCardParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private const val FENCE_START = "```gs-team"
    private const val FENCE_END = "```"

    fun parseSegments(
        content: String,
        wikiCharacters: List<WikiCharacter>,
        isStreaming: Boolean = false,
    ): List<AiMessageSegment> {
        if (content.isBlank()) return emptyList()
        val segments = mutableListOf<AiMessageSegment>()
        var cursor = 0

        while (cursor < content.length) {
            val startIdx = content.indexOf(FENCE_START, startIndex = cursor)
            if (startIdx < 0) {
                val tail = content.substring(cursor).trim()
                if (tail.isNotEmpty()) segments += AiMessageSegment.Text(tail)
                break
            }

            if (startIdx > cursor) {
                val before = content.substring(cursor, startIdx).trim()
                if (before.isNotEmpty()) segments += AiMessageSegment.Text(before)
            }

            val bodyStart = content.indexOf('\n', startIndex = startIdx).let { nl ->
                if (nl < 0) content.length else nl + 1
            }
            val endIdx = content.indexOf(FENCE_END, startIndex = bodyStart)
            if (endIdx < 0) {
                if (isStreaming) {
                    segments += AiMessageSegment.TeamCardLoading
                } else {
                    // Unclosed fence after completion -> try parsing or degrade to text
                    val rawBody = content.substring(bodyStart).trim()
                    val parsed = parseTeamJson(rawBody, wikiCharacters)
                    if (parsed != null) {
                        segments += AiMessageSegment.TeamCard(parsed)
                    } else if (rawBody.isNotEmpty()) {
                        segments += AiMessageSegment.Text(rawBody)
                    }
                }
                break
            }

            val rawBody = content.substring(bodyStart, endIdx).trim()
            val parsed = parseTeamJson(rawBody, wikiCharacters)
            if (parsed != null) {
                segments += AiMessageSegment.TeamCard(parsed)
            } else if (rawBody.isNotEmpty()) {
                segments += AiMessageSegment.Text(rawBody)
            }
            cursor = endIdx + FENCE_END.length
        }

        return segments
    }

    fun parseTeamJson(
        rawJson: String,
        wikiCharacters: List<WikiCharacter>,
    ): AiTeamSuggestion? {
        if (rawJson.isBlank()) return null
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val title = obj.str("title").ifBlank { obj.str("name") }
        if (title.isBlank()) return null

        val membersArr = obj["members"] as? JsonArray ?: return null
        val members = membersArr.take(4).mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> buildValidatedMember(
                    rawName = el.content.trim(),
                    role = "",
                    weapon = "",
                    artifact = "",
                    wikiCharacters = wikiCharacters,
                )
                is JsonObject -> {
                    val name = el.str("name").ifBlank { el.str("character") }.trim()
                    if (name.isBlank()) return@mapNotNull null
                    buildValidatedMember(
                        rawName = name,
                        role = el.str("role").ifBlank { el.str("position") },
                        weapon = el.str("weapon"),
                        artifact = el.str("artifact").ifBlank { el.str("artifacts") },
                        wikiCharacters = wikiCharacters,
                    )
                }
                else -> null
            }
        }
        if (members.isEmpty()) return null

        val tags = (obj["tags"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.take(3)
            .orEmpty()

        return AiTeamSuggestion(
            title = title,
            subtitle = obj.str("subtitle").ifBlank { obj.str("summary") },
            members = members,
            rotation = obj.str("rotation"),
            substitutes = obj.str("substitutes"),
            tags = tags,
        )
    }

    private fun buildValidatedMember(
        rawName: String,
        role: String,
        weapon: String,
        artifact: String,
        wikiCharacters: List<WikiCharacter>,
    ): AiTeamMemberSuggestion {
        val matched = matchCharacter(rawName, wikiCharacters)
        return if (matched != null) {
            AiTeamMemberSuggestion(
                name = matched.name,
                roleLabel = role,
                weaponName = weapon,
                artifactSet = artifact,
                element = matched.element,
                rarity = matched.rarity,
                icon = matched.icon,
                verifiedCharacterId = matched.id,
                isVerified = true,
            )
        } else {
            AiTeamMemberSuggestion(
                name = rawName,
                roleLabel = role,
                weaponName = weapon,
                artifactSet = artifact,
                element = null,
                rarity = Rarity.FOUR,
                icon = "",
                verifiedCharacterId = null,
                isVerified = false,
            )
        }
    }

    private fun matchCharacter(
        rawName: String,
        wikiCharacters: List<WikiCharacter>,
    ): WikiCharacter? {
        if (rawName.isBlank() || wikiCharacters.isEmpty()) return null
        val exact = wikiCharacters.firstOrNull { it.name.equals(rawName, ignoreCase = true) }
        if (exact != null) return exact
        return wikiCharacters.firstOrNull {
            GenshinTextFormatter.matchesSearch(rawName, it.name, it.route)
        }
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.trim().orEmpty()
}
