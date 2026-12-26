package com.mygenshin.app.data

import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.AiKeyStore
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiUrlOrigin
import com.mygenshin.core.network.OpenAiStreamClient
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiConfigRepositoryOriginTest {
    private val saved = AiProviderConfig("id", "test", baseUrl = "https://a.test/v1", model = "m", hasApiKey = true)
    private var reads = 0
    private var saves = 0
    private val repository = AiConfigRepositoryImpl(
        aiDao = stub { name, _ ->
            when (name) {
                "observeConfigs" -> flowOf(listOf(saved.toEntity()))
                "getActiveConfig" -> saved.toEntity()
                "upsertConfig" -> { saves++; Unit }
                else -> error(name)
            }
        },
        credentialStore = object : AiKeyStore {
            override fun bindAiConfigLookup(lookup: suspend (String) -> String?) = Unit
            override suspend fun saveAiApiKey(configId: String, apiKey: String, origin: AiUrlOrigin) = error("Unexpected key write")
            override suspend fun deleteAiApiKey(configId: String) = error("Unexpected key deletion")
            override suspend fun loadAiApiKey(configId: String, baseUrl: String?): String {
                reads++
                assertEquals(saved.baseUrl, baseUrl)
                return "sample"
            }
        },
        streamClient = OpenAiStreamClient(),
    )

    @Test
    fun mismatchRejectedBeforeAnyKeyReadOrConfigWrite() = runBlocking {
        for (url in listOf("https://b.test", "https://a.test:444", "http://a.test", "https://a.test@b.test")) {
            val result = repository.fetchModels(url, null, saved.id)
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            val failure = runCatching { repository.saveConfig(saved.copy(baseUrl = url)) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
        }
        assertEquals(0, reads)
        assertEquals(0, saves)
        repository.saveConfig(saved.copy(baseUrl = "https://A.TEST:443/v2"))
        assertEquals(1, reads)
        assertEquals(1, saves)
    }
}
