package com.mygenshin.feature.profile

import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiProviderPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSettingsValidationTest {

    @Test
    fun `presets include core providers, free-tier providers, and OpenAI compatible`() {
        val names = AiProviderPreset.entries.map { it.displayName }
        assertTrue(names.containsAll(listOf("DeepSeek", "OpenAI", "OpenCode Go", "OpenAI 兼容")))
        val freePresets = AiProviderPreset.entries.filter { it.isFreeTier }
        assertTrue(freePresets.isNotEmpty())
        assertTrue(freePresets.contains(AiProviderPreset.SILICONFLOW))
        assertTrue(freePresets.contains(AiProviderPreset.ZHIPU_BIGMODEL))
        assertTrue(freePresets.contains(AiProviderPreset.MODELSCOPE))
        assertTrue(freePresets.contains(AiProviderPreset.GEMINI))
        assertTrue(freePresets.contains(AiProviderPreset.OPENROUTER))
        assertTrue(freePresets.contains(AiProviderPreset.GROQ))
        assertTrue(freePresets.contains(AiProviderPreset.CEREBRAS))
        assertTrue(freePresets.contains(AiProviderPreset.NVIDIA_NIM))
        assertTrue(freePresets.contains(AiProviderPreset.AMD_TOKEN_FACTORY))
        freePresets.forEach { preset ->
            assertTrue("${preset.name} must have https baseUrl", preset.defaultBaseUrl.startsWith("https://"))
            assertTrue("${preset.name} must have defaultModel", preset.defaultModel.isNotBlank())
            assertTrue("${preset.name} must have freeTierHint", preset.freeTierHint.isNotBlank())
            assertTrue("${preset.name} must have apiKeyPortalUrl", preset.apiKeyPortalUrl.startsWith("https://"))
        }
    }

    @Test
    fun `applyPreset populates free-tier presets with auto-detected model parameters`() {
        val base = AiProviderForm()

        val siliconFlow = base.applyPreset(AiProviderPreset.SILICONFLOW)
        assertEquals("https://api.siliconflow.cn/v1", siliconFlow.baseUrl)
        assertEquals("Qwen/Qwen3-8B", siliconFlow.model)
        assertTrue(siliconFlow.paramsAutoDetected)
        assertTrue(siliconFlow.enableToolCalling)

        val gemini = base.applyPreset(AiProviderPreset.GEMINI)
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai", gemini.baseUrl)
        assertEquals("gemini-2.5-flash", gemini.model)
        assertEquals(1_048_576, gemini.parsedContextLength)
        assertTrue(gemini.supportsReasoning)

        val openRouter = base.applyPreset(AiProviderPreset.OPENROUTER)
        assertEquals("https://openrouter.ai/api/v1", openRouter.baseUrl)
        assertEquals("openrouter/free", openRouter.model)
        assertTrue(openRouter.paramsAutoDetected)

        val groq = base.applyPreset(AiProviderPreset.GROQ)
        assertEquals("https://api.groq.com/openai/v1", groq.baseUrl)
        assertEquals("llama-3.3-70b-versatile", groq.model)
        assertTrue(groq.paramsAutoDetected)

        val amd = base.applyPreset(AiProviderPreset.AMD_TOKEN_FACTORY)
        assertEquals("https://developer.amd.com.cn/radeon/api/v1", amd.baseUrl)
        assertEquals("DeepSeek-V4-Flash", amd.model)
        assertEquals(256_000, amd.parsedContextLength)
        assertTrue(amd.paramsAutoDetected)
        assertTrue(amd.enableToolCalling)
    }

    @Test
    fun `applyPreset fills baseUrl model and auto-detected model parameters`() {
        val base = AiProviderForm(
            apiKey = "sk-existing",
            customSystemPrompt = "自定义提示词",
            showApiKey = true,
        )

        val deepseek = base.applyPreset(AiProviderPreset.DEEPSEEK)
        assertEquals("DeepSeek", deepseek.name)
        assertEquals(AiProviderPreset.DEEPSEEK, deepseek.preset)
        assertEquals("https://api.deepseek.com/v1", deepseek.baseUrl)
        assertEquals("deepseek-chat", deepseek.model)
        assertEquals(128_000, deepseek.parsedContextLength)
        assertEquals(8_192, deepseek.parsedMaxOutputTokens)
        assertEquals(true, deepseek.enableToolCalling)
        assertTrue(deepseek.paramsAutoDetected)
        assertEquals("sk-existing", deepseek.apiKey)
        assertEquals("自定义提示词", deepseek.customSystemPrompt)
        assertEquals(true, deepseek.showApiKey)

        val opencode = base.applyPreset(AiProviderPreset.OPENCODE_GO)
        assertEquals("OpenCode Go", opencode.name)
        assertEquals("https://opencode.ai/inference/go/openai/v1", opencode.baseUrl)
        assertEquals("deepseek-v4.1-flash", opencode.model)
        assertEquals(256_000, opencode.parsedContextLength)
        assertEquals(16_384, opencode.parsedMaxOutputTokens)

        val custom = base.applyPreset(AiProviderPreset.CUSTOM)
        assertEquals("OpenAI 兼容", custom.name)
        assertEquals("", custom.baseUrl)
        assertEquals("", custom.model)
        assertFalse(custom.paramsAutoDetected)
    }

    @Test
    fun `applyDiscoveredModel populates server parameters and capabilities`() {
        val discovered = AiDiscoveredModel(
            id = "o3-mini",
            contextLength = 200_000,
            maxOutputTokens = 100_000,
            recommendedTemperature = 1.0f,
            supportsToolCalling = true,
            supportsReasoning = true,
            supportsVision = false,
            metadataFromServer = true,
        )
        val updated = AiProviderForm().applyDiscoveredModel(discovered)
        assertEquals("o3-mini", updated.model)
        assertEquals(200_000, updated.parsedContextLength)
        assertEquals(100_000, updated.parsedMaxOutputTokens)
        assertEquals(1.0f, updated.temperature)
        assertTrue(updated.supportsReasoning)
        assertTrue(updated.paramsFromServer)
        assertTrue(updated.paramsAutoDetected)
    }

    @Test
    fun `validate rejects blank baseUrl`() {
        val form = AiProviderForm(
            name = "DeepSeek",
            preset = AiProviderPreset.DEEPSEEK,
            baseUrl = "   ",
            model = "deepseek-chat",
            apiKey = "sk-test",
        )
        assertNotNull(validateAiProviderForm(form))
    }

    @Test
    fun `validate rejects blank model`() {
        val form = AiProviderForm(
            name = "DeepSeek",
            preset = AiProviderPreset.DEEPSEEK,
            baseUrl = "https://api.deepseek.com/v1",
            model = "",
            apiKey = "sk-test",
        )
        assertNotNull(validateAiProviderForm(form))
    }

    @Test
    fun `validate rejects blank name`() {
        val form = AiProviderForm(
            name = " ",
            preset = AiProviderPreset.DEEPSEEK,
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-chat",
            apiKey = "sk-test",
        )
        assertNotNull(validateAiProviderForm(form))
    }

    @Test
    fun `validate allows local OpenAI compatible endpoint without api key`() {
        val form = AiProviderForm(
            name = "本地模型",
            preset = AiProviderPreset.CUSTOM,
            baseUrl = "http://127.0.0.1:11434/v1",
            model = "qwen2.5:14b",
            apiKey = "",
        )
        assertNull(validateAiProviderForm(form))
    }

    @Test
    fun `validate requires api key for remote new config`() {
        val form = AiProviderForm(
            name = "DeepSeek",
            preset = AiProviderPreset.DEEPSEEK,
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-chat",
            apiKey = "",
        )
        assertNotNull(validateAiProviderForm(form, isEditing = false))
        assertNull(validateAiProviderForm(form.copy(apiKey = "sk-test"), isEditing = false))
    }

    @Test
    fun `validate allows editing with existing key and blank api key`() {
        val form = AiProviderForm(
            name = "DeepSeek",
            preset = AiProviderPreset.DEEPSEEK,
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-chat",
            apiKey = "",
        )
        assertNull(
            validateAiProviderForm(
                form = form,
                isEditing = true,
                hasExistingApiKey = true,
            ),
        )
        assertNotNull(
            validateAiProviderForm(
                form = form,
                isEditing = true,
                hasExistingApiKey = false,
            ),
        )
    }
}
