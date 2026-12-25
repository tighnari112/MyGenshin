package com.mygenshin.core.network

import com.mygenshin.core.model.AiModelMetadataCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiModelsParserTest {

    @Test
    fun `normalizeModelsEndpoint handles base urls with or without suffixes`() {
        assertEquals(
            "https://api.deepseek.com/v1/models",
            OpenAiStreamClient.normalizeModelsEndpoint("https://api.deepseek.com/v1"),
        )
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1/models",
            OpenAiStreamClient.normalizeModelsEndpoint("https://opencode.ai/inference/go/openai/v1/"),
        )
        assertEquals(
            "https://api.openai.com/v1/models",
            OpenAiStreamClient.normalizeModelsEndpoint("https://api.openai.com/v1/chat/completions"),
        )
        assertEquals(
            "https://api.openai.com/v1/models",
            OpenAiStreamClient.normalizeModelsEndpoint("https://api.openai.com/v1/models"),
        )
    }

    @Test
    fun `parseModelsResponse extracts server metadata and enriches standard OpenAI responses`() {
        val json = """
            {
              "object": "list",
              "data": [
                {
                  "id": "deepseek-chat",
                  "owned_by": "deepseek"
                },
                {
                  "id": "custom-pro-model",
                  "owned_by": "gateway",
                  "context_length": 131072,
                  "max_output_tokens": 32768,
                  "default_parameters": { "temperature": 0.5 },
                  "capabilities": { "tools": true, "reasoning": true, "vision": true }
                },
                {
                  "id": "text-embedding-3-large",
                  "owned_by": "openai"
                }
              ]
            }
        """.trimIndent()

        val models = OpenAiStreamClient.parseModelsResponse(json)
        assertEquals(2, models.size)

        val custom = models.first { it.id == "custom-pro-model" }
        assertEquals(131072, custom.contextLength)
        assertEquals(32768, custom.maxOutputTokens)
        assertEquals(0.5f, custom.recommendedTemperature)
        assertEquals(true, custom.supportsToolCalling)
        assertTrue(custom.supportsReasoning)
        assertTrue(custom.supportsVision)
        assertTrue(custom.metadataFromServer)

        val deepseek = models.first { it.id == "deepseek-chat" }
        assertEquals(128_000, deepseek.contextLength)
        assertEquals(8_192, deepseek.maxOutputTokens)
        assertEquals(true, deepseek.supportsToolCalling)
        assertFalse(deepseek.metadataFromServer)
    }

    @Test
    fun `buildRequestHeaders includes User-Agent and x-opencode-session for OpenCode Go`() {
        val opencodeHeaders = OpenAiStreamClient.buildRequestHeaders(
            baseUrl = "https://opencode.ai/inference/go/openai/v1",
            apiKey = "oc_sk_test",
            sessionId = "conv-123",
        )
        assertEquals(OpenAiStreamClient.CLIENT_USER_AGENT, opencodeHeaders["User-Agent"])
        assertEquals("Bearer oc_sk_test", opencodeHeaders["Authorization"])
        assertEquals("conv-123", opencodeHeaders["x-opencode-session"])

        val deepseekHeaders = OpenAiStreamClient.buildRequestHeaders(
            baseUrl = "https://api.deepseek.com/v1",
            apiKey = "sk-ds",
            sessionId = "conv-123",
        )
        assertEquals(OpenAiStreamClient.CLIENT_USER_AGENT, deepseekHeaders["User-Agent"])
        assertEquals("Bearer sk-ds", deepseekHeaders["Authorization"])
        assertFalse(deepseekHeaders.containsKey("x-opencode-session"))
    }

    @Test
    fun `formatTokenCount formats K and M cleanly`() {
        assertEquals("8K", AiModelMetadataCatalog.formatTokenCount(8_192))
        assertEquals("128K", AiModelMetadataCatalog.formatTokenCount(128_000))
        assertEquals("1M", AiModelMetadataCatalog.formatTokenCount(1_000_000))
    }

    @Test
    fun `isTransientStreamError classifies retryable network and HTTP errors accurately`() {
        assertTrue(OpenAiStreamClient.isTransientStreamError(java.io.EOFException("unexpected end of stream")))
        assertTrue(OpenAiStreamClient.isTransientStreamError(java.net.SocketTimeoutException("timeout")))
        assertTrue(OpenAiStreamClient.isTransientStreamError(java.net.SocketException("Connection reset")))
        assertTrue(OpenAiStreamClient.isTransientStreamError(OpenAiHttpException(429, "rate limited")))
        assertTrue(OpenAiStreamClient.isTransientStreamError(OpenAiHttpException(502, "bad gateway")))
        assertTrue(OpenAiStreamClient.isTransientStreamError(OpenAiHttpException(524, "cloudflare timeout")))

        assertFalse(OpenAiStreamClient.isTransientStreamError(OpenAiHttpException(400, "bad request")))
        assertFalse(OpenAiStreamClient.isTransientStreamError(OpenAiHttpException(401, "unauthorized")))
        assertFalse(OpenAiStreamClient.isTransientStreamError(kotlinx.coroutines.CancellationException("user stopped")))
    }
}
