package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiModelMetadataCatalog
import com.mygenshin.core.model.AiProviderConfig
import com.mygenshin.core.model.AiProviderPreset
import com.mygenshin.core.model.AiUrlOrigin

@Immutable
data class AiProviderForm(
    val name: String = "",
    val preset: AiProviderPreset = AiProviderPreset.DEEPSEEK,
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
    val originChanged: Boolean = false,
    val showApiKey: Boolean = false,
    val temperature: Float = 0.7f,
    val contextLengthInput: String = "",
    val maxOutputTokensInput: String = "",
    val supportsReasoning: Boolean = false,
    val supportsVision: Boolean = false,
    val enableToolCalling: Boolean = true,
    val customSystemPrompt: String = "",
    val paramsAutoDetected: Boolean = false,
    val paramsFromServer: Boolean = false,
) {
    val parsedContextLength: Int?
        get() = contextLengthInput.trim().toIntOrNull()?.takeIf { it > 0 }

    val parsedMaxOutputTokens: Int?
        get() = maxOutputTokensInput.trim().toIntOrNull()?.takeIf { it > 0 }

    override fun toString(): String =
        "AiProviderForm(name=$name, preset=$preset, baseUrl=$baseUrl, model=$model, apiKey=${if (apiKey.isBlank()) "<empty>" else "<redacted>"}, temperature=$temperature, enableToolCalling=$enableToolCalling)"
}

internal fun AiProviderForm.updateEndpoint(next: AiProviderForm): AiProviderForm {
    if (baseUrl == next.baseUrl) return next
    val origin = AiUrlOrigin.parse(baseUrl)
    if (origin != null && origin == AiUrlOrigin.parse(next.baseUrl)) return next
    return next.copy(apiKey = "", showApiKey = false, originChanged = true)
}

/** 仅同源预设可沿用已输入的 Key。 */
fun AiProviderForm.applyPreset(preset: AiProviderPreset): AiProviderForm {
    val presetForm = copy(
        name = preset.displayName,
        preset = preset,
        baseUrl = preset.defaultBaseUrl,
        model = preset.defaultModel,
        enableToolCalling = preset.supportsToolCallingByDefault,
        paramsAutoDetected = false,
        paramsFromServer = false,
    )
    val base = if (baseUrl.isEmpty()) presetForm else updateEndpoint(presetForm)
    val profile = preset.defaultModel
        .takeIf { it.isNotBlank() }
        ?.let { AiModelMetadataCatalog.resolveProfile(it) }
    return if (profile != null) {
        base.applyDiscoveredModel(profile)
    } else {
        base.copy(
            temperature = 0.7f,
            contextLengthInput = "",
            maxOutputTokensInput = "",
            supportsReasoning = false,
            supportsVision = false,
        )
    }
}

/** 选中自动获取的模型（或手动识别参数）后，自动同步模型名称、上下文长度、最大输出、温度与能力标记。 */
fun AiProviderForm.applyDiscoveredModel(discovered: AiDiscoveredModel): AiProviderForm = copy(
    model = discovered.id,
    contextLengthInput = discovered.contextLength?.toString() ?: contextLengthInput,
    maxOutputTokensInput = discovered.maxOutputTokens?.toString() ?: maxOutputTokensInput,
    temperature = discovered.recommendedTemperature ?: temperature,
    enableToolCalling = discovered.supportsToolCalling ?: enableToolCalling,
    supportsReasoning = discovered.supportsReasoning,
    supportsVision = discovered.supportsVision,
    paramsAutoDetected = discovered.contextLength != null ||
        discovered.maxOutputTokens != null ||
        discovered.recommendedTemperature != null ||
        discovered.supportsToolCalling != null,
    paramsFromServer = discovered.metadataFromServer,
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
    val origin = AiUrlOrigin.parse(baseUrl) ?: return AiUrlOrigin.INVALID_URL
    if (form.model.isBlank()) return "请填写或获取 Model 名称"
    if (form.contextLengthInput.isNotBlank() && form.parsedContextLength == null) {
        return "上下文窗口需为正整数"
    }
    if (form.maxOutputTokensInput.isNotBlank() && form.parsedMaxOutputTokens == null) {
        return "最大输出 Token 需为正整数"
    }
    val ctx = form.parsedContextLength
    val maxOut = form.parsedMaxOutputTokens
    if (ctx != null && maxOut != null && maxOut > ctx) {
        return "最大输出 Token 不能大于上下文窗口"
    }
    val keyReady = form.apiKey.isNotBlank() || (isEditing && hasExistingApiKey && !form.originChanged)
    if (!origin.isLocal && !keyReady) {
        if (form.originChanged) return "服务商地址已变更，请重新输入新地址的 API Key"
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
    temperature = temperature.coerceIn(0f, 2f),
    contextLength = parsedContextLength,
    maxOutputTokens = parsedMaxOutputTokens,
    supportsReasoning = supportsReasoning,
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
    val form: AiProviderForm = AiProviderForm().applyPreset(AiProviderPreset.DEEPSEEK),
    val formError: String? = null,
    val isSaving: Boolean = false,
    val isFetchingModels: Boolean = false,
    val modelsFetchError: String? = null,
    val availableModels: List<AiDiscoveredModel> = emptyList(),
    val modelSearchQuery: String = "",
    val showModelList: Boolean = false,
    val pendingDelete: AiProviderConfig? = null,
) {
    val activeConfig: AiProviderConfig?
        get() = configs.firstOrNull { it.id == activeConfigId } ?: configs.firstOrNull { it.isSelected }

    val isEditing: Boolean
        get() = editingConfigId != null

    override fun toString(): String =
        "AiSettingsUiState(configs=${configs.size}, activeConfigId=$activeConfigId, showEditorSheet=$showEditorSheet, editingConfigId=$editingConfigId, form=$form, isSaving=$isSaving)"
}

sealed interface AiSettingsAction {
    data object OpenCreate : AiSettingsAction
    data class OpenEdit(val config: AiProviderConfig) : AiSettingsAction
    data object DismissEditor : AiSettingsAction
    data class ApplyPreset(val preset: AiProviderPreset) : AiSettingsAction
    data class UpdateForm(val form: AiProviderForm) : AiSettingsAction
    data object ToggleApiKeyVisibility : AiSettingsAction
    data object FetchModels : AiSettingsAction
    data class SelectDiscoveredModel(val model: AiDiscoveredModel) : AiSettingsAction
    data class UpdateModelSearchQuery(val query: String) : AiSettingsAction
    data object ToggleModelList : AiSettingsAction
    data object AutoDetectModelParams : AiSettingsAction
    data object Save : AiSettingsAction
    data class SelectConfig(val configId: String) : AiSettingsAction
    data class RequestDelete(val config: AiProviderConfig) : AiSettingsAction
    data object DismissDelete : AiSettingsAction
    data class ConfirmDelete(val configId: String) : AiSettingsAction
    data object Back : AiSettingsAction
}
