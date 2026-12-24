package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset

@Immutable
data class AiProviderForm(
    val name: String = "",
    val preset: AiProviderPreset = AiProviderPreset.DEEPSEEK,
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
    val showApiKey: Boolean = false,
    val enableToolCalling: Boolean = true,
    val customSystemPrompt: String = "",
)

/** 点击预设芯片时一键填充名称、Base URL、Model 与推荐 Tool Calling 开关，保留已输入的 Key 与提示词。 */
fun AiProviderForm.applyPreset(preset: AiProviderPreset): AiProviderForm = copy(
    name = preset.displayName,
    preset = preset,
    baseUrl = preset.defaultBaseUrl,
    model = preset.defaultModel,
    enableToolCalling = preset.supportsToolCallingByDefault,
)

/**
 * 校验新增/编辑表单。
 * 返回错误提示；校验通过返回 null。
 */
fun validateAiProviderForm(
    form: AiProviderForm,
    isEditing: Boolean = false,
    hasExistingApiKey: Boolean = false,
): String? {
    if (form.name.isBlank()) return "请填写配置名称"
    if (form.baseUrl.isBlank()) return "请填写 Base URL"
    val baseUrl = form.baseUrl.trim()
    if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
        return "Base URL 需以 http:// 或 https:// 开头"
    }
    if (form.model.isBlank()) return "请填写 Model 名称"
    val keyReady = form.apiKey.isNotBlank() || (isEditing && hasExistingApiKey)
    if (form.preset != AiProviderPreset.OLLAMA && !keyReady) {
        return if (isEditing) {
            "请填写新的 API Key（当前配置尚未保存 Key）"
        } else {
            "请填写 API Key"
        }
    }
    return null
}

fun AiProviderForm.toConfig(
    existing: AiProviderConfig?,
    fallbackId: String,
    updatedAtMillis: Long,
): AiProviderConfig = AiProviderConfig(
    id = existing?.id ?: fallbackId,
    name = name.trim(),
    preset = preset,
    baseUrl = baseUrl.trim(),
    model = model.trim(),
    temperature = existing?.temperature ?: 0.7f,
    enableToolCalling = enableToolCalling,
    customSystemPrompt = customSystemPrompt.trim(),
    hasApiKey = existing?.hasApiKey ?: false,
    isSelected = existing?.isSelected ?: true,
    updatedAtMillis = updatedAtMillis,
)

@Immutable
data class AiSettingsUiState(
    val configs: List<AiProviderConfig> = emptyList(),
    val activeConfigId: String? = null,
    val showEditorSheet: Boolean = false,
    val editingConfigId: String? = null,
    val editingHasExistingApiKey: Boolean = false,
    val form: AiProviderForm = AiProviderForm(),
    val formError: String? = null,
    val isSaving: Boolean = false,
    val pendingDelete: AiProviderConfig? = null,
) {
    val activeConfig: AiProviderConfig?
        get() = configs.firstOrNull { it.id == activeConfigId } ?: configs.firstOrNull { it.isSelected }

    val isEditing: Boolean
        get() = editingConfigId != null
}

sealed interface AiSettingsAction {
    data object OpenCreate : AiSettingsAction
    data class OpenEdit(val config: AiProviderConfig) : AiSettingsAction
    data object DismissEditor : AiSettingsAction
    data class ApplyPreset(val preset: AiProviderPreset) : AiSettingsAction
    data class UpdateForm(val form: AiProviderForm) : AiSettingsAction
    data object ToggleApiKeyVisibility : AiSettingsAction
    data object Save : AiSettingsAction
    data class SelectConfig(val configId: String) : AiSettingsAction
    data class RequestDelete(val config: AiProviderConfig) : AiSettingsAction
    data object DismissDelete : AiSettingsAction
    data class ConfirmDelete(val configId: String) : AiSettingsAction
    data object Back : AiSettingsAction
}
