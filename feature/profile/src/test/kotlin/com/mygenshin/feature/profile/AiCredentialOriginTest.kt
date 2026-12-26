package com.mygenshin.feature.profile

import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.model.AiUrlOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCredentialOriginTest {
    private val form = AiProviderForm().applyPreset(AiProviderPreset.DEEPSEEK)
        .copy(apiKey = "sample", showApiKey = true)

    @Test
    fun onlySchemeHostAndEffectivePortDetermineOrigin() {
        val origin = AiUrlOrigin.parse(form.baseUrl)
        assertNotNull(origin)
        val same = form.copy(baseUrl = "HTTPS://API.DeepSeek.com:443/other")
        assertEquals(origin, AiUrlOrigin.parse(same.baseUrl))
        assertEquals(form.apiKey, form.updateEndpoint(same).apiKey)
        assertNotEquals(origin, AiUrlOrigin.parse("https://api.deepseek.com:444/"))
        assertNotEquals(AiUrlOrigin.parse("http://localhost:80"), AiUrlOrigin.parse("https://localhost:80"))
    }

    @Test
    fun httpOnlyForLoopbackEmulatorAndPrivateOllama() {
        for (host in listOf("localhost", "127.0.0.1", "10.0.2.2", "10.1.2.3:11434", "192.168.1.1:11434", "172.31.0.4:11434")) {
            assertTrue(host, AiUrlOrigin.parse("http://$host/v1")?.isLocal == true)
        }
        for (url in listOf(
            "http://example.org", "http://localhost.evil", "http://10.example.com:11434",
            "http://192.168.1.9:8080", "http://172.32.0.1:11434", "http://0.0.0.0",
            "http://localhost@evil.com", "https://a@b", "https://host:65536", "https://host:0",
            "https://", "https://a#fragment", "https://a?redirect=b", "file:///test",
        )) {
            assertNull(url, AiUrlOrigin.parse(url))
            assertNotNull(url, validateAiProviderForm(form.copy(baseUrl = url)))
        }
    }

    @Test
    fun urlAndPresetChangesClearTypedKeyAndInvalidateSavedKey() {
        for (updated in listOf(
            form.applyPreset(AiProviderPreset.OPENAI),
            form.updateEndpoint(form.copy(baseUrl = "https://api.deepseek.com:444")),
            form.updateEndpoint(form.copy(baseUrl = "https://api.deepseek.com.attacker.test")),
        )) {
            assertEquals("", updated.apiKey)
            assertFalse(updated.showApiKey)
            assertTrue(updated.originChanged)
            assertNotNull(validateAiProviderForm(updated, isEditing = true, hasExistingApiKey = true))
            assertNull(validateAiProviderForm(updated.copy(apiKey = "replacement"), isEditing = true))
        }
    }
}
