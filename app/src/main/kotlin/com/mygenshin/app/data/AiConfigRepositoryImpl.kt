package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.AiKeyStore
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiUrlOrigin
import com.mygenshin.core.network.OpenAiStreamClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AiConfigRepositoryImpl(
    private val aiDao: AiDao,
    private val credentialStore: AiKeyStore,
    private val streamClient: OpenAiStreamClient,
) : AiConfigRepository {

    private val configLock = Mutex()

    init {
        credentialStore.bindAiConfigLookup(::persistedUrl)
    }

    private suspend fun persistedUrl(id: String): String? =
        aiDao.observeConfigs().first().firstOrNull { it.id == id }?.baseUrl

    private suspend fun reusableKey(id: String, requested: AiUrlOrigin): String? {
        val saved = persistedUrl(id) ?: return null
        if (AiUrlOrigin.parse(saved) != requested) return null
        return credentialStore.loadAiApiKey(id, saved)
    }

    override fun observeConfigs(): Flow<List<AiProviderConfig>> =
        aiDao.observeConfigs().map { list -> list.map { it.toDomain() } }

    override fun observeActiveConfig(): Flow<AiProviderConfig?> =
        aiDao.observeActiveConfig().map { it?.toDomain() }

    override suspend fun saveConfig(config: AiProviderConfig, apiKey: String?) = configLock.withLock {
        val origin = requireNotNull(AiUrlOrigin.parse(config.baseUrl)) { AiUrlOrigin.INVALID_URL }
        val freshKey = apiKey?.trim().orEmpty()
        val reuse = apiKey == null && !reusableKey(config.id, origin).isNullOrBlank()
        require(freshKey.isNotEmpty() || reuse || origin.isLocal) {
            "未保存此地址的 API Key，请重新输入"
        }
        if (!reuse) credentialStore.saveAiApiKey(config.id, freshKey, origin)
        val toSave = config.copy(
            baseUrl = config.baseUrl.trim(),
            hasApiKey = reuse || freshKey.isNotEmpty(),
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

    override suspend fun deleteConfig(configId: String) = configLock.withLock {
        aiDao.deleteConfigById(configId)
        credentialStore.deleteAiApiKey(configId)
        if (aiDao.getActiveConfig() == null) {
            aiDao.getAnyConfig()?.let { fallback ->
                aiDao.selectConfigOnly(fallback.id)
            }
        }
    }

    override suspend fun loadApiKey(configId: String): String? =
        persistedUrl(configId)?.let { credentialStore.loadAiApiKey(configId, it) }

    override suspend fun fetchModels(
        baseUrl: String,
        apiKey: String?,
        existingConfigId: String?,
    ): Result<List<AiDiscoveredModel>> = runCatching {
        val origin = requireNotNull(AiUrlOrigin.parse(baseUrl)) { AiUrlOrigin.INVALID_URL }
        val effectiveKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: existingConfigId?.let { reusableKey(it, origin) }.orEmpty()
        require(effectiveKey.isNotBlank() || origin.isLocal) { "未保存此地址的 API Key，请重新输入" }
        streamClient.fetchModels(baseUrl = baseUrl.trim(), apiKey = effectiveKey)
    }
}
