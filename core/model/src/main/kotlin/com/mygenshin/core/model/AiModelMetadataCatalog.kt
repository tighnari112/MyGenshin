package com.mygenshin.core.model

import java.util.Locale

/**
 * Pure-Kotlin catalog & heuristic resolver for OpenAI-compatible model parameters.
 *
 * Many official `/v1/models` endpoints (such as DeepSeek and OpenAI) return only `id` and
 * `owned_by` without context window or output token limits. [enrich] preserves any live
 * server-returned metadata first and fills remaining unknown parameters from curated model
 * family profiles.
 */
object AiModelMetadataCatalog {

    private data class FamilyProfile(
        val contextLength: Int,
        val maxOutputTokens: Int,
        val recommendedTemperature: Float,
        val supportsToolCalling: Boolean,
        val supportsReasoning: Boolean = false,
        val supportsVision: Boolean = false,
    )

    private val NON_CHAT_PREFIXES = listOf(
        "text-embedding",
        "embedding",
        "whisper",
        "tts-",
        "dall-e",
        "gpt-image",
        "sora",
        "babbage",
        "davinci",
        "omni-moderation",
        "text-moderation",
        "canary-",
        "codex-embed",
    )

    private val NON_CHAT_CONTAINS = listOf(
        "embedding",
        "rerank",
        "moderation",
        "transcribe",
        "audio-preview",
        "realtime",
        "tts",
        "whisper",
        "speech",
    )

    /** Returns true if [modelId] looks like a text/chat completion model rather than audio/embedding. */
    fun isLikelyChatModel(modelId: String): Boolean {
        val id = normalizeId(modelId)
        if (id.isBlank()) return false
        if (NON_CHAT_PREFIXES.any { id.startsWith(it) }) return false
        if (NON_CHAT_CONTAINS.any { id.contains(it) }) return false
        return true
    }

    /** Returns true for loopback / LAN endpoints where an API key is commonly optional. */
    fun isLocalEndpoint(baseUrl: String): Boolean = AiUrlOrigin.parse(baseUrl)?.isLocal == true

    /**
     * Returns true when the model belongs to the strict OpenAI reasoning family (`o1`/`o3`/`o4`/`gpt-5`)
     * that expects `max_completion_tokens` and rejects non-default `temperature` values.
     */
    fun isStrictOpenAiReasoningModel(modelId: String): Boolean {
        val id = normalizeId(modelId)
        return id.startsWith("o1") ||
            id.startsWith("o3") ||
            id.startsWith("o4") ||
            id.startsWith("gpt-5")
    }

    /**
     * Resolves a curated parameter profile for [modelId], or returns null if unknown.
     */
    fun resolveProfile(modelId: String): AiDiscoveredModel? {
        val profile = matchProfile(modelId) ?: return null
        return AiDiscoveredModel(
            id = modelId.trim(),
            contextLength = profile.contextLength,
            maxOutputTokens = profile.maxOutputTokens,
            recommendedTemperature = profile.recommendedTemperature,
            supportsToolCalling = profile.supportsToolCalling,
            supportsReasoning = profile.supportsReasoning,
            supportsVision = profile.supportsVision,
            metadataFromServer = false,
        )
    }

    /**
     * Enriches a live [AiDiscoveredModel] returned by `/models`: any non-null server fields are
     * preserved as authoritative, while null fields fall back to [matchProfile].
     */
    fun enrich(raw: AiDiscoveredModel): AiDiscoveredModel {
        val fallback = matchProfile(raw.id) ?: return raw
        val hasServerParams = raw.metadataFromServer ||
            raw.contextLength != null ||
            raw.maxOutputTokens != null ||
            raw.recommendedTemperature != null ||
            raw.supportsToolCalling != null
        return raw.copy(
            contextLength = raw.contextLength ?: fallback.contextLength,
            maxOutputTokens = raw.maxOutputTokens ?: fallback.maxOutputTokens,
            recommendedTemperature = raw.recommendedTemperature ?: fallback.recommendedTemperature,
            supportsToolCalling = raw.supportsToolCalling ?: fallback.supportsToolCalling,
            supportsReasoning = raw.supportsReasoning || fallback.supportsReasoning,
            supportsVision = raw.supportsVision || fallback.supportsVision,
            metadataFromServer = hasServerParams,
        )
    }

    /** Formats a token budget like `128000` -> `"128K"`, `1048576` -> `"1M"`, `8192` -> `"8K"`. */
    fun formatTokenCount(tokens: Int): String = when {
        tokens >= 1_000_000 -> {
            val m = tokens / 1_000_000.0
            if (m == m.toInt().toDouble()) "${m.toInt()}M" else String.format(Locale.US, "%.1fM", m)
        }
        tokens >= 1_000 -> {
            val k = (tokens + 512) / 1024
            if (tokens % 1000 == 0) "${tokens / 1000}K" else "${k}K"
        }
        else -> tokens.toString()
    }

    private fun normalizeId(modelId: String): String =
        modelId.trim()
            .lowercase(Locale.ROOT)
            .substringAfterLast('/')

    private fun matchProfile(modelId: String): FamilyProfile? {
        val id = normalizeId(modelId)
        if (id.isBlank()) return null
        return when {
            // DeepSeek
            id.contains("deepseek-reasoner") || id.contains("deepseek-r1") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 64_000,
                recommendedTemperature = 1.0f,
                supportsToolCalling = true,
                supportsReasoning = true,
            )
            id.contains("deepseek-v4") -> FamilyProfile(
                contextLength = 256_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("pro") || id.contains("think"),
            )
            id.contains("deepseek") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 8_192,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
            )

            // OpenAI GPT-5 / o-series reasoning
            id.startsWith("gpt-5") -> FamilyProfile(
                contextLength = 400_000,
                maxOutputTokens = 128_000,
                recommendedTemperature = 1.0f,
                supportsToolCalling = true,
                supportsReasoning = true,
                supportsVision = true,
            )
            id.startsWith("o3") || id.startsWith("o4") -> FamilyProfile(
                contextLength = 200_000,
                maxOutputTokens = 100_000,
                recommendedTemperature = 1.0f,
                supportsToolCalling = true,
                supportsReasoning = true,
                supportsVision = true,
            )
            id.startsWith("o1") -> FamilyProfile(
                contextLength = 200_000,
                maxOutputTokens = 100_000,
                recommendedTemperature = 1.0f,
                supportsToolCalling = !id.contains("mini"),
                supportsReasoning = true,
                supportsVision = !id.contains("mini"),
            )

            // OpenAI GPT-4.1 / GPT-4o / GPT-4
            id.startsWith("gpt-4.1") -> FamilyProfile(
                contextLength = 1_000_000,
                maxOutputTokens = 32_768,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsVision = true,
            )
            id.startsWith("gpt-4o") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsVision = true,
            )
            id.startsWith("gpt-4") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 4_096,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsVision = id.contains("vision") || id.contains("turbo"),
            )
            id.startsWith("gpt-3.5") -> FamilyProfile(
                contextLength = 16_385,
                maxOutputTokens = 4_096,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
            )

            // OpenCode Go & open-weight frontier models
            id.startsWith("kimi-") || id.contains("moonshot") -> FamilyProfile(
                contextLength = 256_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.6f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("think") || id.contains("k2.5") || id.contains("k2.6") || id.contains("k2.7") || id.contains("k3"),
                supportsVision = id.contains("vision") || id.contains("k2.5") || id.contains("k2.6"),
            )
            id.startsWith("glm-5") -> FamilyProfile(
                contextLength = 200_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = true,
                supportsVision = id.contains("v"),
            )
            id.startsWith("glm-4") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 8_192,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsVision = id.contains("v"),
            )
            id.startsWith("mimo-") -> FamilyProfile(
                contextLength = 256_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("pro") || id.contains("rl"),
                supportsVision = id.contains("omni") || id.contains("vl"),
            )
            id.startsWith("minimax") -> FamilyProfile(
                contextLength = 200_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = true,
            )
            id.startsWith("qwen3.8") || id.contains("qwen3.8") -> FamilyProfile(
                contextLength = 262_144,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = true,
                supportsVision = id.contains("vl") || id.contains("omni") || id.contains("vision"),
            )
            id.startsWith("qwen") || id.startsWith("qwq") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 8_192,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.startsWith("qwq") || id.contains("thinking") || id.startsWith("qwen3"),
                supportsVision = id.contains("vl") || id.contains("omni"),
            )

            // Google Gemini (AI Studio / OpenAI-compatible endpoint)
            id.startsWith("gemini-") -> FamilyProfile(
                contextLength = 1_048_576,
                maxOutputTokens = 65_536,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("2.5") || id.contains("3") || id.contains("4") || id.contains("thinking"),
                supportsVision = true,
            )

            // OpenRouter auto free router
            id == "free" || modelId.trim().equals("openrouter/free", ignoreCase = true) -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 8_192,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
            )

            // Open-weight GPT-OSS (Cerebras / Groq / OpenRouter)
            id.startsWith("gpt-oss") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = true,
            )

            // Meta Llama 3.x / 4.x (Groq / Cerebras / OpenRouter / NVIDIA NIM)
            id.startsWith("llama-4") || id.startsWith("llama-3") || id.contains("llama3") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 8_192,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsVision = id.contains("vision") || id.contains("scout") || id.contains("maverick"),
            )

            // NVIDIA Nemotron
            id.contains("nemotron") -> FamilyProfile(
                contextLength = 128_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("ultra") || id.contains("super") || id.contains("think"),
            )

            // Claude / Gemini via OpenAI-compatible gateways
            id.contains("claude") -> FamilyProfile(
                contextLength = 200_000,
                maxOutputTokens = 16_384,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("3.7") || id.contains("4") || id.contains("5"),
                supportsVision = true,
            )
            id.contains("gemini") -> FamilyProfile(
                contextLength = 1_000_000,
                maxOutputTokens = 65_536,
                recommendedTemperature = 0.7f,
                supportsToolCalling = true,
                supportsReasoning = id.contains("2.5") || id.contains("3") || id.contains("thinking"),
                supportsVision = true,
            )
            else -> null
        }
    }
}
