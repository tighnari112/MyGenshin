package com.mygenshin.feature.profile

import com.mygenshin.core.model.AiProviderPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AiSettingsValidationTest {

    @Test
    fun `applyPreset fills name baseUrl model and recommended tool calling`() {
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
        assertEquals(true, deepseek.enableToolCalling)
        assertEquals("sk-existing", deepseek.apiKey)
        assertEquals("自定义提示词", deepseek.customSystemPrompt)
        assertEquals(true, deepseek.showApiKey)

        val ollama = base.applyPreset(AiProviderPreset.OLLAMA)
        assertEquals("Ollama (局域网/本地)", ollama.name)
        assertEquals("http://127.0.0.1:11434/v1", ollama.baseUrl)
        assertEquals("qwen2.5:14b", ollama.model)
        assertEquals(false, ollama.enableToolCalling)

        val gemini = base.applyPreset(AiProviderPreset.GEMINI_COMPAT)
        assertEquals("Gemini (OpenAI 兼容)", gemini.name)
        assertEquals("gemini-2.5-flash", gemini.model)
        assertEquals(true, gemini.enableToolCalling)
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
    fun `validate allows ollama without api key`() {
        val form = AiProviderForm(
            name = "Ollama",
            preset = AiProviderPreset.OLLAMA,
            baseUrl = "http://127.0.0.1:11434/v1",
            model = "qwen2.5:14b",
            apiKey = "",
        )
        assertNull(validateAiProviderForm(form))
    }

    @Test
    fun `validate requires api key for non-ollama new config`() {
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
