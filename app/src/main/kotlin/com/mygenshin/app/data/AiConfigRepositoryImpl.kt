package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.network.OpenAiStreamClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AiConfigRepositoryImpl(
    private val aiDao: AiDao,
    private val credentialStore: SecureCredentialStore,
    private val streamClient: OpenAiStreamClient,
) : AiConfigRepository {

    override fun observeConfigs(): Flow<List<AiProviderConfig>> =
        aiDao.observeConfigs().map { list -> list.map { it.toDomain() } }

    override fun observeActiveConfig(): Flow<AiProviderConfig?> =
        aiDao.observeActiveConfig().map { it?.toDomain() }

    override suspend fun saveConfig(config: AiProviderConfig, apiKey: String?) {
        val hasKey = if (apiKey != null) {
            credentialStore.saveAiApiKey(config.id, apiKey)
            apiKey.isNotBlank()
        } else {
            !credentialStore.loadAiApiKey(config.id).isNullOrBlank()
        }
        val toSave = config.copy(
            hasApiKey = hasKey,
            updatedAtMillis = System.currentTimeMillis(),
        )
        if (toSave.isSelected || aiDao.getActiveConfig() == null) {
            aiDao.upsertAndSelectConfig(toSave.toEntity())
        } else {
            aiDao.upsertConfig(toSave.toEntity())
        }
    }

    override suspend fun selectConfig(configId: String) {
        aiDao.selectConfigOnly(configId)
    }

    override suspend fun deleteConfig(configId: String) {
        aiDao.deleteConfigById(configId)
        credentialStore.deleteAiApiKey(configId)
        if (aiDao.getActiveConfig() == null) {
            aiDao.getAnyConfig()?.let { fallback ->
                aiDao.selectConfigOnly(fallback.id)
            }
        }
    }

    override suspend fun loadApiKey(configId: String): String? =
        credentialStore.loadAiApiKey(configId)

    override suspend fun fetchModels(
        baseUrl: String,
        apiKey: String?,
        existingConfigId: String?,
    ): Result<List<AiDiscoveredModel>> = runCatching {
        val effectiveKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: existingConfigId?.let { credentialStore.loadAiApiKey(it) }.orEmpty()
        streamClient.fetchModels(baseUrl = baseUrl, apiKey = effectiveKey)
    }
}
