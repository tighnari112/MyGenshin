package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiProviderPreset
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
    val editingHasExistingApiKey: Boolean = false,
    val form: AiProviderForm = AiProviderForm(),
    val formError: String? = null,
    val isSaving: Boolean = false,
    val pendingDelete: com.mygenshin.core.model.AiProviderConfig? = null,
)

class AiSettingsViewModel(
    private val aiConfigRepository: AiConfigRepository,
) : ViewModel() {

    private val localState = MutableStateFlow(AiSettingsLocalState())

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
            editingHasExistingApiKey = local.editingHasExistingApiKey,
            form = local.form,
            formError = local.formError,
            isSaving = local.isSaving,
            pendingDelete = local.pendingDelete,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AiSettingsUiState(),
    )

    fun onAction(action: AiSettingsAction) {
        when (action) {
            AiSettingsAction.OpenCreate -> localState.update {
                it.copy(
                    showEditorSheet = true,
                    editingConfigId = null,
                    editingHasExistingApiKey = false,
                    form = AiProviderForm(),
                    formError = null,
                )
            }

            is AiSettingsAction.OpenEdit -> localState.update {
                it.copy(
                    showEditorSheet = true,
                    editingConfigId = action.config.id,
                    editingHasExistingApiKey = action.config.hasApiKey,
                    form = AiProviderForm(
                        name = action.config.name,
                        preset = action.config.preset,
                        baseUrl = action.config.baseUrl,
                        model = action.config.model,
                        apiKey = "",
                        showApiKey = false,
                        enableToolCalling = action.config.enableToolCalling,
                        customSystemPrompt = action.config.customSystemPrompt,
                    ),
                    formError = null,
                )
            }

            AiSettingsAction.DismissEditor -> localState.update {
                it.copy(
                    showEditorSheet = false,
                    editingConfigId = null,
                    editingHasExistingApiKey = false,
                    formError = null,
                    isSaving = false,
                )
            }

            is AiSettingsAction.ApplyPreset -> localState.update {
                it.copy(
                    form = it.form.applyPreset(action.preset),
                    formError = null,
                )
            }

            is AiSettingsAction.UpdateForm -> localState.update {
                it.copy(form = action.form, formError = null)
            }

            AiSettingsAction.ToggleApiKeyVisibility -> localState.update {
                it.copy(form = it.form.copy(showApiKey = !it.form.showApiKey))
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
                viewModelScope.launch {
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

    private fun saveConfig() {
        val local = localState.value
        if (local.isSaving) return
        val existing = local.editingConfigId?.let { id ->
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
        viewModelScope.launch {
            runCatching {
                aiConfigRepository.saveConfig(config, apiKeyOrNull)
            }.onSuccess {
                localState.update {
                    it.copy(
                        showEditorSheet = false,
                        editingConfigId = null,
                        editingHasExistingApiKey = false,
                        form = AiProviderForm(),
                        formError = null,
                        isSaving = false,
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
