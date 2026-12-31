package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiModelMetadataCatalog
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.model.AiUrlOrigin
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private data class AiSettingsLocalState(
    val showEditorSheet: Boolean = false,
    val editingConfigId: String? = null,
    val editingConfig: AiProviderConfig? = null,
    val editingHasExistingApiKey: Boolean = false,
    val form: AiProviderForm = AiProviderForm().applyPreset(AiProviderPreset.DEEPSEEK),
    val formError: String? = null,
    val isSaving: Boolean = false,
    val isFetchingModels: Boolean = false,
    val modelsFetchError: String? = null,
    val availableModels: List<AiDiscoveredModel> = emptyList(),
    val modelSearchQuery: String = "",
    val showModelList: Boolean = false,
    val pendingDelete: AiProviderConfig? = null,
)

class AiSettingsViewModel(
    private val aiConfigRepository: AiConfigRepository,
) : ViewModel() {

    private val localState = MutableStateFlow(AiSettingsLocalState())
    private var fetchModelsJob: Job? = null

    private val configsFlow = aiConfigRepository.observeConfigs()
    private val activeConfigFlow = aiConfigRepository.observeActiveConfig()

    val uiState: StateFlow<AiSettingsUiState> = combine(
        configsFlow,
        activeConfigFlow,
        localState,
    ) { configs, active, local ->
        AiSettingsUiState(
            configs = configs,
            activeConfigId = active?.id ?: configs.firstOrNull { it.isSelected }?.id,
            showEditorSheet = local.showEditorSheet,
            editingConfigId = local.editingConfigId,
            editingHasExistingApiKey = local.editingHasExistingApiKey && !local.form.originChanged,
            form = local.form,
            formError = local.formError,
            isSaving = local.isSaving,
            isFetchingModels = local.isFetchingModels,
            modelsFetchError = local.modelsFetchError,
            availableModels = local.availableModels,
            modelSearchQuery = local.modelSearchQuery,
            showModelList = local.showModelList,
            pendingDelete = local.pendingDelete,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AiSettingsUiState(),
    )

    fun onAction(action: AiSettingsAction) {
        when (action) {
            AiSettingsAction.OpenCreate -> {
                fetchModelsJob?.cancel()
                localState.update {
                    it.copy(
                        showEditorSheet = true,
                        editingConfigId = null,
                        editingConfig = null,
                        editingHasExistingApiKey = false,
                        form = AiProviderForm().applyPreset(AiProviderPreset.DEEPSEEK),
                        formError = null,
                        isFetchingModels = false,
                        modelsFetchError = null,
                        availableModels = emptyList(),
                        modelSearchQuery = "",
                        showModelList = false,
                    )
                }
            }

            is AiSettingsAction.OpenEdit -> {
                fetchModelsJob?.cancel()
                val matched = AiModelMetadataCatalog.resolveProfile(action.config.model)
                localState.update {
                    it.copy(
                        showEditorSheet = true,
                        editingConfigId = action.config.id,
                        editingConfig = action.config,
                        editingHasExistingApiKey = action.config.hasApiKey,
                        form = AiProviderForm(
                            name = action.config.name,
                            preset = action.config.preset,
                            baseUrl = action.config.baseUrl,
                            model = action.config.model,
                            apiKey = "",
                            showApiKey = false,
                            temperature = action.config.temperature,
                            contextLengthInput = action.config.contextLength?.toString().orEmpty(),
                            maxOutputTokensInput = action.config.maxOutputTokens?.toString().orEmpty(),
                            supportsReasoning = action.config.supportsReasoning,
                            supportsVision = matched?.supportsVision ?: false,
                            enableToolCalling = action.config.enableToolCalling,
                            customSystemPrompt = action.config.customSystemPrompt,
                            paramsAutoDetected = action.config.contextLength != null ||
                                action.config.maxOutputTokens != null,
                            paramsFromServer = false,
                        ),
                        formError = null,
                        isFetchingModels = false,
                        modelsFetchError = null,
                        availableModels = emptyList(),
                        modelSearchQuery = "",
                        showModelList = false,
                    )
                }
            }

            AiSettingsAction.DismissEditor -> {
                fetchModelsJob?.cancel()
                localState.update {
                    it.copy(
                        form = AiProviderForm(),
                        showEditorSheet = false,
                        editingConfigId = null,
                        editingConfig = null,
                        editingHasExistingApiKey = false,
                        formError = null,
                        isSaving = false,
                        isFetchingModels = false,
                        modelsFetchError = null,
                        availableModels = emptyList(),
                        modelSearchQuery = "",
                        showModelList = false,
                    )
                }
            }

            is AiSettingsAction.ApplyPreset -> {
                fetchModelsJob?.cancel()
                localState.update {
                    it.copy(
                        form = it.form.updateEndpoint(it.form.applyPreset(action.preset)),
                        isFetchingModels = false,
                        formError = null,
                        modelsFetchError = null,
                        availableModels = emptyList(),
                        modelSearchQuery = "",
                        showModelList = false,
                    )
                }
            }

            is AiSettingsAction.UpdateForm -> {
                val baseUrlChanged = localState.value.form.baseUrl != action.form.baseUrl
                if (baseUrlChanged) {
                    fetchModelsJob?.cancel()
                }
                localState.update {
                    val next = it.form.updateEndpoint(action.form)
                    if (it.form.baseUrl == next.baseUrl) {
                        it.copy(form = next, formError = null)
                    } else {
                        it.copy(
                            form = next, formError = null, availableModels = emptyList(),
                            modelsFetchError = null, showModelList = false, isFetchingModels = false,
                        )
                    }
                }
            }

            AiSettingsAction.ToggleApiKeyVisibility -> localState.update {
                it.copy(form = it.form.copy(showApiKey = !it.form.showApiKey))
            }

            AiSettingsAction.FetchModels -> fetchModels()

            is AiSettingsAction.SelectDiscoveredModel -> localState.update {
                it.copy(
                    form = it.form.applyDiscoveredModel(action.model),
                    formError = null,
                    showModelList = false,
                )
            }

            is AiSettingsAction.UpdateModelSearchQuery -> localState.update {
                it.copy(modelSearchQuery = action.query)
            }

            AiSettingsAction.ToggleModelList -> localState.update {
                it.copy(showModelList = !it.showModelList)
            }

            AiSettingsAction.AutoDetectModelParams -> {
                val modelId = localState.value.form.model.trim()
                if (modelId.isBlank()) {
                    localState.update { it.copy(modelsFetchError = "请先填写模型名称或点击「获取模型」") }
                    return
                }
                val fromFetched = localState.value.availableModels.firstOrNull {
                    it.id.equals(modelId, ignoreCase = true)
                }
                val resolved = fromFetched ?: AiModelMetadataCatalog.resolveProfile(modelId)
                if (resolved != null) {
                    localState.update {
                        it.copy(
                            form = it.form.applyDiscoveredModel(resolved),
                            modelsFetchError = null,
                        )
                    }
                } else {
                    localState.update {
                        it.copy(modelsFetchError = "未识别到「$modelId」的内置参数，可点击「获取模型」或手动调整")
                    }
                }
            }

            AiSettingsAction.Save -> saveConfig()

            is AiSettingsAction.SelectConfig -> viewModelScope.launch {
                try {
                    aiConfigRepository.selectConfig(action.configId)
                } catch (_: Exception) {
                    // 启用失败时保留原状态，由后续列表刷新体现真实配置
                }
            }

            is AiSettingsAction.RequestDelete -> localState.update {
                it.copy(pendingDelete = action.config)
            }

            AiSettingsAction.DismissDelete -> localState.update {
                it.copy(pendingDelete = null)
            }

            is AiSettingsAction.ConfirmDelete -> {
                localState.update { it.copy(pendingDelete = null) }
                fetchModelsJob?.cancel()
        fetchModelsJob = viewModelScope.launch {
                    try {
                        aiConfigRepository.deleteConfig(action.configId)
                    } catch (_: Exception) {
                        // 删除失败时由 repository 流刷新保持真实配置
                    }
                }
            }

            AiSettingsAction.Back -> Unit
        }
    }

    private fun fetchModels() {
        val local = localState.value
        if (local.isFetchingModels) return
        val baseUrl = local.form.baseUrl.trim()
        val origin = AiUrlOrigin.parse(baseUrl)
        if (origin == null) {
            localState.update { it.copy(modelsFetchError = AiUrlOrigin.INVALID_URL) }
            return
        }
        val reusableId = local.editingConfigId?.takeIf { local.editingHasExistingApiKey && !local.form.originChanged }
        if (!origin.isLocal && local.form.apiKey.isBlank() && reusableId == null) {
            localState.update { it.copy(modelsFetchError = "请先填写 API Key 再获取模型列表") }
            return
        }

        localState.update {
            it.copy(
                isFetchingModels = true,
                modelsFetchError = null,
                modelSearchQuery = "",
            )
        }
        fetchModelsJob?.cancel()
        fetchModelsJob = viewModelScope.launch {
            val result = aiConfigRepository.fetchModels(
                baseUrl = baseUrl,
                apiKey = local.form.apiKey.trim().takeIf { it.isNotEmpty() },
                existingConfigId = reusableId,
            )
            if (localState.value.form.baseUrl != local.form.baseUrl || !localState.value.isFetchingModels) return@launch
            result.onSuccess { models ->
                if (models.isEmpty()) {
                    localState.update {
                        it.copy(
                            isFetchingModels = false,
                            availableModels = emptyList(),
                            showModelList = false,
                            modelsFetchError = "接口返回了空的模型列表，请手动输入模型名",
                        )
                    }
                } else {
                    localState.update { state ->
                        val currentModel = state.form.model.trim()
                        val matchedCurrent = models.firstOrNull {
                            it.id.equals(currentModel, ignoreCase = true)
                        }
                        val nextForm = when {
                            matchedCurrent != null -> state.form.applyDiscoveredModel(matchedCurrent)
                            currentModel.isBlank() -> state.form.applyDiscoveredModel(models.first())
                            else -> state.form
                        }
                        state.copy(
                            isFetchingModels = false,
                            modelsFetchError = null,
                            availableModels = models,
                            form = nextForm,
                            showModelList = true,
                        )
                    }
                }
            }.onFailure { error ->
                localState.update {
                    it.copy(
                        isFetchingModels = false,
                        modelsFetchError = error.message ?: "获取模型列表失败，请检查 Base URL 与 API Key",
                    )
                }
            }
        }
    }

    private fun saveConfig() {
        val local = localState.value
        if (local.isSaving) return
        val existing = local.editingConfig ?: local.editingConfigId?.let { id ->
            uiState.value.configs.firstOrNull { it.id == id }
        }
        val validationError = validateAiProviderForm(
            form = local.form,
            isEditing = local.editingConfigId != null,
            hasExistingApiKey = local.editingHasExistingApiKey,
        )
        if (validationError != null) {
            localState.update { it.copy(formError = validationError) }
            return
        }
        val config = local.form.toConfig(
            existing = existing,
            fallbackId = "ai-${UUID.randomUUID()}",
            updatedAtMillis = System.currentTimeMillis(),
        )
        val apiKeyOrNull = local.form.apiKey.trim().takeIf { it.isNotEmpty() }
        localState.update { it.copy(isSaving = true, formError = null) }
        fetchModelsJob?.cancel()
        fetchModelsJob = viewModelScope.launch {
            runCatching {
                aiConfigRepository.saveConfig(config, apiKeyOrNull)
            }.onSuccess {
                localState.update {
                    it.copy(
                        showEditorSheet = false,
                        editingConfigId = null,
                        editingConfig = null,
                        editingHasExistingApiKey = false,
                        form = AiProviderForm().applyPreset(AiProviderPreset.DEEPSEEK),
                        formError = null,
                        isSaving = false,
                        availableModels = emptyList(),
                        showModelList = false,
                        modelsFetchError = null,
                    )
                }
            }.onFailure { error ->
                localState.update {
                    it.copy(
                        isSaving = false,
                        formError = error.message ?: "保存失败，请重试",
                    )
                }
            }
        }
    }

    companion object {
        fun factory(aiConfigRepository: AiConfigRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiSettingsViewModel(aiConfigRepository) as T
            }
    }
}
