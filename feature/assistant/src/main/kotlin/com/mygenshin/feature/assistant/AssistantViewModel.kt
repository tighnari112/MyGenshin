package com.mygenshin.feature.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.genui.state.SurfaceLifecycleManager
import com.mygenshin.core.model.AiChatGenerationOptions
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatRepository
import com.mygenshin.core.model.AiConfigRepository
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiDiscoveredModel
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiReasoningEffort
import com.mygenshin.core.model.AiStreamEvent
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.PinnedGenUiToolRepository
import com.mygenshin.core.model.WikiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModel(
    private val aiConfigRepository: AiConfigRepository,
    private val aiChatRepository: AiChatRepository,
    private val wikiRepository: WikiRepository,
    private val pinnedToolRepository: PinnedGenUiToolRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AssistantUiState(isLoadingMessages = true))
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private var streamJob: Job? = null
    private var streamFlushJob: Job? = null
    private var historySearchJob: Job? = null
    private var streamToken: Int = 0
    private val streamTextBuffer = StringBuilder()
    private val streamReasoningBuffer = StringBuilder()
    private var streamBufferDirty = false
    private var lastStreamFlushMs = 0L
    private val streamingSurfaceLifecycle = SurfaceLifecycleManager()
    private val streamingSurfaceOrder = mutableListOf<String>()

    init {
        observeActiveConfig()
        observeAllConfigs()
        observeSessions()
        observeCurrentMessages()
        observeCurrentSurfaces()
        observeSavedTeams()
        observePinnedTools()
        observeWikiCharacters()
        observeWikiWeapons()
    }

    private fun observePinnedTools() {
        val repo = pinnedToolRepository ?: return
        viewModelScope.launch {
            repo.observeTools().collect { tools ->
                _uiState.update { state ->
                    val activeStillExists = state.activePinnedToolId != null &&
                        tools.any { it.id == state.activePinnedToolId }
                    state.copy(
                        pinnedTools = tools,
                        activePinnedToolId = if (activeStillExists) state.activePinnedToolId else null,
                    )
                }
            }
        }
    }

    private fun observeActiveConfig() {
        viewModelScope.launch {
            aiConfigRepository.observeActiveConfig().collect { config ->
                _uiState.update { state ->
                    val providerChanged = state.activeConfig?.id != config?.id
                    state.copy(
                        activeConfig = config,
                        discoveredModels = if (providerChanged) emptyList() else state.discoveredModels,
                        quickParamsError = if (providerChanged) null else state.quickParamsError,
                    )
                }
            }
        }
    }

    private fun observeAllConfigs() {
        viewModelScope.launch {
            aiConfigRepository.observeConfigs().collect { configs ->
                _uiState.update { it.copy(allConfigs = configs) }
            }
        }
    }

    fun syncExternalGenerationOptions(options: AiChatGenerationOptions) {
        _uiState.update { state ->
            if (state.generationOptions == options) state else state.copy(generationOptions = options)
        }
    }

    private fun observeSessions() {
        viewModelScope.launch {
            aiChatRepository.observeSessions().collect { sessions ->
                _uiState.update { state ->
                    val currentStillExists = state.currentSessionId != null &&
                        sessions.any { it.id == state.currentSessionId }
                    val nextSessionId = if (currentStillExists) {
                        state.currentSessionId
                    } else {
                        sessions.firstOrNull()?.id
                    }
                    val switched = nextSessionId != state.currentSessionId
                    state.copy(
                        sessions = sessions,
                        currentSessionId = nextSessionId,
                        messages = if (switched) emptyList() else state.messages,
                        isLoadingMessages = when {
                            nextSessionId == null -> false
                            switched -> true
                            else -> state.isLoadingMessages
                        },
                    )
                }
            }
        }
    }

    private fun observeCurrentMessages() {
        viewModelScope.launch {
            _uiState
                .map { it.currentSessionId }
                .distinctUntilChanged()
                .flatMapLatest { sessionId ->
                    if (sessionId == null) {
                        flowOf(emptyList())
                    } else {
                        aiChatRepository.observeMessages(sessionId)
                    }
                }
                .collect { messages ->
                    _uiState.update { it.copy(messages = messages, isLoadingMessages = false) }
                }
        }
    }

    private fun observeCurrentSurfaces() {
        viewModelScope.launch {
            _uiState
                .map { it.currentSessionId }
                .distinctUntilChanged()
                .flatMapLatest { sessionId ->
                    if (sessionId == null) {
                        flowOf(emptyList())
                    } else {
                        aiChatRepository.observeSurfaces(sessionId)
                    }
                }
                .collect { surfaces ->
                    _uiState.update { it.copy(surfacesById = surfaces.associateBy { s -> s.surfaceId }) }
                }
        }
    }

    private fun observeWikiWeapons() {
        viewModelScope.launch {
            wikiRepository.observeWeapons().collect { weapons ->
                _uiState.update { it.copy(wikiWeapons = weapons) }
            }
        }
    }

    private fun observeSavedTeams() {
        viewModelScope.launch {
            aiChatRepository.observeSavedTeams().collect { teams ->
                _uiState.update { state ->
                    state.copy(
                        savedTeams = teams,
                        savedTeamKeys = teams
                            .map { teamPlanKey(it.title, it.members.map { member -> member.name }) }
                            .toSet(),
                    )
                }
            }
        }
    }

    private fun observeWikiCharacters() {
        viewModelScope.launch {
            wikiRepository.observeCharacters().collect { characters ->
                _uiState.update { it.copy(wikiCharacters = characters) }
            }
        }
    }

    fun onAction(action: AssistantAction) {
        when (action) {
            is AssistantAction.UpdateInput -> {
                val prev = _uiState.value.input
                val shouldOpenPicker = action.value.endsWith("@") &&
                    !prev.endsWith("@") &&
                    (action.value.length == 1 || action.value[action.value.length - 2].isWhitespace())
                _uiState.update {
                    it.copy(
                        input = if (shouldOpenPicker) action.value.dropLast(1) else action.value,
                        showContextPickerSheet = if (shouldOpenPicker) true else it.showContextPickerSheet,
                    )
                }
            }

            AssistantAction.Send -> {
                val state = _uiState.value
                val editId = state.editingMessageId
                sendMessage(state.input, state.selectedContextChips, truncateFromMessageId = editId)
            }

            AssistantAction.Stop -> stopStreaming()

            is AssistantAction.Regenerate -> regenerateLastUserMessage(action.replyId)

            is AssistantAction.ToggleContextChip -> _uiState.update { state ->
                state.copy(
                    selectedContextChips = toggleContextChip(state.selectedContextChips, action.chip),
                )
            }

            is AssistantAction.RemoveContextChip -> _uiState.update { state ->
                state.copy(
                    selectedContextChips = removeContextChip(state.selectedContextChips, action.chip),
                )
            }

            is AssistantAction.AddCharacterContext -> _uiState.update { state ->
                state.copy(
                    selectedContextChips = addCharacterContextChip(
                        current = state.selectedContextChips,
                        chip = AiContextChip.Character(action.characterId, action.characterName),
                    ),
                )
            }

            is AssistantAction.ApplyScenario -> applyScenario(action.scenario)

            AssistantAction.OpenHistorySheet -> _uiState.update {
                it.copy(showHistorySheet = true, historySearchQuery = "", historySearchResults = null)
            }
            AssistantAction.DismissHistorySheet -> _uiState.update {
                it.copy(showHistorySheet = false, historySearchQuery = "", historySearchResults = null)
            }

            AssistantAction.NewConversation -> createNewConversation()

            is AssistantAction.SelectSession -> selectSession(action.sessionId)

            is AssistantAction.RenameSession -> {
                val trimmed = action.newTitle.trim()
                if (trimmed.isNotEmpty()) {
                    viewModelScope.launch {
                        runCatching { aiChatRepository.renameSession(action.sessionId, trimmed) }
                            .onFailure { err ->
                                _uiState.update { it.copy(errorMessage = err.message ?: "重命名会话失败") }
                            }
                    }
                }
            }

            is AssistantAction.UpdateHistorySearch -> {
                historySearchJob?.cancel()
                val trimmed = action.query.trim()
                _uiState.update { it.copy(historySearchQuery = action.query) }
                if (trimmed.isEmpty()) {
                    _uiState.update { it.copy(historySearchResults = null) }
                } else {
                    historySearchJob = viewModelScope.launch {
                        delay(150L)
                        val results = runCatching {
                            aiChatRepository.searchSessions(trimmed)
                        }.getOrElse {
                            _uiState.value.sessions.filter {
                                it.title.contains(trimmed, ignoreCase = true) ||
                                    it.lastMessagePreview.contains(trimmed, ignoreCase = true)
                            }
                        }
                        _uiState.update { state ->
                            if (state.historySearchQuery.trim() == trimmed) {
                                state.copy(historySearchResults = results)
                            } else {
                                state
                            }
                        }
                    }
                }
            }

            is AssistantAction.DeleteSession -> deleteSession(action.sessionId)

            is AssistantAction.BeginEditMessage -> {
                if (_uiState.value.isStreaming) return
                val restoredChips = deriveChipsFromLabels(action.message.contextLabels)
                _uiState.update { state ->
                    state.copy(
                        editingMessageId = action.message.id,
                        input = action.message.content,
                        selectedContextChips = restoredChips,
                    )
                }
            }

            AssistantAction.CancelEditMessage -> _uiState.update {
                it.copy(editingMessageId = null, input = "")
            }

            is AssistantAction.DeleteMessage -> {
                if (_uiState.value.isStreaming) return
                viewModelScope.launch {
                    runCatching { aiChatRepository.deleteMessage(action.messageId) }
                        .onSuccess {
                            _uiState.update { state ->
                                state.copy(
                                    editingMessageId = if (state.editingMessageId == action.messageId) {
                                        null
                                    } else {
                                        state.editingMessageId
                                    },
                                )
                            }
                        }
                        .onFailure { err ->
                            _uiState.update { it.copy(errorMessage = err.message ?: "删除消息失败") }
                        }
                }
            }

            AssistantAction.ContinueLastResponse -> continueLastResponse()

            AssistantAction.OpenContextPickerSheet -> _uiState.update { it.copy(showContextPickerSheet = true) }
            AssistantAction.DismissContextPickerSheet -> _uiState.update { it.copy(showContextPickerSheet = false) }

            AssistantAction.OpenSavedTeamsSheet -> _uiState.update { it.copy(showSavedTeamsSheet = true) }
            AssistantAction.DismissSavedTeamsSheet -> _uiState.update { it.copy(showSavedTeamsSheet = false) }

            is AssistantAction.SaveTeamPlan -> saveTeamPlan(action.suggestion)

            is AssistantAction.DeleteSavedTeam -> deleteSavedTeam(action.id)

            is AssistantAction.PersistSurfaceState -> viewModelScope.launch {
                try {
                    aiChatRepository.updateSurfaceUserState(
                        surfaceId = action.surfaceId,
                        userDataModel = action.userDataModel,
                        stateRevision = action.stateRevision,
                        computedRevision = action.computedRevision,
                    )
                } catch (_: Throwable) {
                    // Persistence failure is non-fatal; in-memory store retains state.
                }
            }

            is AssistantAction.SendFollowUpPrompt -> {
                val state = _uiState.value
                sendMessage(action.prompt, state.selectedContextChips)
            }

            AssistantAction.ToggleDetailedOutput -> _uiState.update { state ->
                state.copy(
                    generationOptions = state.generationOptions.copy(
                        detailedOutput = !state.generationOptions.detailedOutput,
                    ),
                )
            }

            is AssistantAction.SetDetailedOutput -> _uiState.update { state ->
                state.copy(
                    generationOptions = state.generationOptions.copy(detailedOutput = action.enabled),
                )
            }

            is AssistantAction.SetReasoningEffort -> _uiState.update { state ->
                state.copy(
                    generationOptions = state.generationOptions.copy(reasoningEffort = action.effort),
                )
            }

            AssistantAction.OpenQuickParamsSheet -> _uiState.update {
                it.copy(showQuickParamsSheet = true, quickParamsError = null)
            }

            AssistantAction.DismissQuickParamsSheet -> _uiState.update {
                it.copy(showQuickParamsSheet = false)
            }

            is AssistantAction.SelectProvider -> viewModelScope.launch {
                try {
                    aiConfigRepository.selectConfig(action.configId)
                } catch (err: Throwable) {
                    _uiState.update { it.copy(quickParamsError = err.message ?: "切换服务商失败") }
                }
            }

            is AssistantAction.SelectQuickModel -> updateActiveConfig { cfg ->
                cfg.copy(
                    model = action.model.id,
                    contextLength = action.model.contextLength ?: cfg.contextLength,
                    maxOutputTokens = action.model.maxOutputTokens ?: cfg.maxOutputTokens,
                    supportsReasoning = action.model.supportsReasoning,
                    enableToolCalling = action.model.supportsToolCalling ?: cfg.enableToolCalling,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            }

            AssistantAction.FetchQuickModels -> fetchQuickModels()

            is AssistantAction.SetTemperature -> updateActiveConfig { cfg ->
                cfg.copy(
                    temperature = action.temperature.coerceIn(0f, 1.5f),
                    updatedAtMillis = System.currentTimeMillis(),
                )
            }

            is AssistantAction.SetMaxOutputTokens -> updateActiveConfig { cfg ->
                cfg.copy(
                    maxOutputTokens = action.maxTokens,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            }

            is AssistantAction.SetEnableToolCalling -> updateActiveConfig { cfg ->
                cfg.copy(
                    enableToolCalling = action.enabled,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            }

            AssistantAction.OpenPinnedToolsSheet -> _uiState.update {
                it.copy(showPinnedToolsSheet = true)
            }

            AssistantAction.DismissPinnedToolsSheet -> _uiState.update {
                it.copy(showPinnedToolsSheet = false, activePinnedToolId = null)
            }

            is AssistantAction.SelectPinnedTool -> _uiState.update {
                it.copy(activePinnedToolId = action.toolId)
            }

            is AssistantAction.PinSurface -> {
                val repo = pinnedToolRepository ?: return
                viewModelScope.launch {
                    try {
                        repo.pinSurface(
                            title = action.title,
                            category = action.category,
                            surface = action.surface,
                        )
                    } catch (err: Throwable) {
                        _uiState.update { it.copy(errorMessage = err.message ?: "钉选工具失败") }
                    }
                }
            }

            is AssistantAction.UpdatePinnedToolState -> {
                val repo = pinnedToolRepository ?: return
                viewModelScope.launch {
                    try {
                        repo.updateToolState(
                            id = action.toolId,
                            userDataModel = action.userDataModel,
                            stateRevision = action.stateRevision,
                            computedRevision = action.computedRevision,
                        )
                    } catch (_: Throwable) {
                        // Non-fatal state persist failure; in-memory state stays intact.
                    }
                }
            }

            is AssistantAction.RenamePinnedTool -> {
                val repo = pinnedToolRepository ?: return
                viewModelScope.launch {
                    try {
                        repo.renameTool(action.toolId, action.newTitle)
                    } catch (err: Throwable) {
                        _uiState.update { it.copy(errorMessage = err.message ?: "重命名工具失败") }
                    }
                }
            }

            is AssistantAction.DeletePinnedTool -> {
                val repo = pinnedToolRepository ?: return
                viewModelScope.launch {
                    try {
                        repo.deleteTool(action.toolId)
                    } catch (err: Throwable) {
                        _uiState.update { it.copy(errorMessage = err.message ?: "删除工具失败") }
                    }
                }
            }

            AssistantAction.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun updateActiveConfig(transform: (com.mygenshin.core.model.AiProviderConfig) -> com.mygenshin.core.model.AiProviderConfig) {
        val current = _uiState.value.activeConfig ?: return
        val updated = transform(current)
        _uiState.update { it.copy(activeConfig = updated) }
        viewModelScope.launch {
            try {
                aiConfigRepository.saveConfig(updated, apiKey = null)
            } catch (err: Throwable) {
                _uiState.update { it.copy(quickParamsError = err.message ?: "保存模型参数失败") }
            }
        }
    }

    private fun fetchQuickModels() {
        val active = _uiState.value.activeConfig ?: return
        if (_uiState.value.isFetchingModels) return
        _uiState.update { it.copy(isFetchingModels = true, quickParamsError = null) }
        viewModelScope.launch {
            aiConfigRepository.fetchModels(
                baseUrl = active.baseUrl,
                apiKey = null,
                existingConfigId = active.id,
            ).onSuccess { models ->
                _uiState.update {
                    it.copy(
                        discoveredModels = models,
                        isFetchingModels = false,
                        quickParamsError = if (models.isEmpty()) "服务商未返回可用模型列表" else null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFetchingModels = false,
                        quickParamsError = err.message ?: "拉取模型列表失败",
                    )
                }
            }
        }
    }

    private fun applyScenario(scenario: AssistantScenario) {
        val state = _uiState.value
        val chips = applyScenarioContextChips(state.selectedContextChips, scenario)
        val canSend = state.activeConfig != null
        _uiState.update { current ->
            current.copy(
                selectedContextChips = chips,
                input = if (canSend) current.input else scenario.prompt,
            )
        }
        if (canSend) {
            sendMessage(scenario.prompt, chips)
        }
    }

    private fun sendMessage(
        text: String,
        chips: List<AiContextChip>,
        reuseExistingUserMessage: Boolean = false,
        truncateFromMessageId: String? = null,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _uiState.value.isStreaming) return

        if (_uiState.value.activeConfig == null) {
            _uiState.update { state ->
                state.copy(
                    errorMessage = "尚未启用 AI 服务商，请先前往「我的 → AI 服务商配置」完成配置",
                    input = trimmed,
                )
            }
            return
        }

        val token = ++streamToken
        streamFlushJob?.cancel()
        streamFlushJob = null
        streamTextBuffer.setLength(0)
        streamReasoningBuffer.setLength(0)
        streamBufferDirty = false
        lastStreamFlushMs = 0L
        streamingSurfaceLifecycle.releaseAll()
        streamingSurfaceOrder.clear()
        _uiState.update { state ->
            state.copy(
                input = "",
                editingMessageId = null,
                lastFinishReason = null,
                isStreaming = true,
                streamingText = "",
                streamingReasoning = "",
                streamingTraces = emptyList(),
                streamingSurfaces = emptyList(),
                streamingCompletionTokens = 0,
                streamingTokensPerSecond = null,
                errorMessage = null,
            )
        }

        val snapshotChips = chips.toList()
        val snapshotOptions = _uiState.value.generationOptions
        streamJob = viewModelScope.launch {
            try {
                val sessionId = ensureSession()
                if (!truncateFromMessageId.isNullOrBlank()) {
                    aiChatRepository.truncateSessionFrom(sessionId, truncateFromMessageId)
                }
                aiChatRepository.sendMessageStreaming(
                    sessionId = sessionId,
                    userText = trimmed,
                    contextChips = snapshotChips,
                    reuseExistingUserMessage = reuseExistingUserMessage,
                    generationOptions = snapshotOptions,
                ).collect { event ->
                    if (streamToken == token) {
                        handleStreamEvent(event)
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (streamToken == token) {
                    _uiState.update { state ->
                        state.copy(
                            errorMessage = error.message ?: "AI 请求失败，请检查网络与服务商配置",
                        )
                    }
                }
            } finally {
                if (streamToken == token) {
                    streamFlushJob?.cancel()
                    streamFlushJob = null
                    streamTextBuffer.setLength(0)
                    streamReasoningBuffer.setLength(0)
                    streamBufferDirty = false
                    streamingSurfaceLifecycle.releaseAll()
                    streamingSurfaceOrder.clear()
                    _uiState.update { state ->
                        state.copy(
                            isStreaming = false,
                            streamingText = "",
                            streamingReasoning = "",
                            streamingTraces = emptyList(),
                            streamingSurfaces = emptyList(),
                            streamingCompletionTokens = 0,
                            streamingTokensPerSecond = null,
                        )
                    }
                    streamJob = null
                }
            }
        }
    }

    private fun continueLastResponse() {
        val state = _uiState.value
        val sessionId = state.currentSessionId ?: return
        if (state.isStreaming || state.activeConfig == null) return

        val token = ++streamToken
        streamFlushJob?.cancel()
        streamFlushJob = null
        streamTextBuffer.setLength(0)
        streamReasoningBuffer.setLength(0)
        streamBufferDirty = false
        lastStreamFlushMs = 0L
        streamingSurfaceLifecycle.releaseAll()
        streamingSurfaceOrder.clear()
        _uiState.update { current ->
            current.copy(
                lastFinishReason = null,
                isStreaming = true,
                streamingText = "",
                streamingReasoning = "",
                streamingTraces = emptyList(),
                streamingSurfaces = emptyList(),
                streamingCompletionTokens = 0,
                streamingTokensPerSecond = null,
                errorMessage = null,
            )
        }
        val snapshotOptions = state.generationOptions
        streamJob = viewModelScope.launch {
            try {
                aiChatRepository.continueLastResponse(
                    sessionId = sessionId,
                    generationOptions = snapshotOptions,
                ).collect { event ->
                    if (streamToken == token) {
                        handleStreamEvent(event)
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (streamToken == token) {
                    _uiState.update { current ->
                        current.copy(errorMessage = error.message ?: "续写失败，请重试")
                    }
                }
            } finally {
                if (streamToken == token) {
                    streamFlushJob?.cancel()
                    streamFlushJob = null
                    streamTextBuffer.setLength(0)
                    streamReasoningBuffer.setLength(0)
                    streamBufferDirty = false
                    streamingSurfaceLifecycle.releaseAll()
                    streamingSurfaceOrder.clear()
                    _uiState.update { current ->
                        current.copy(
                            isStreaming = false,
                            streamingText = "",
                            streamingReasoning = "",
                            streamingTraces = emptyList(),
                            streamingSurfaces = emptyList(),
                            streamingCompletionTokens = 0,
                            streamingTokensPerSecond = null,
                        )
                    }
                    streamJob = null
                }
            }
        }
    }

    private suspend fun ensureSession(): String {
        val existing = _uiState.value.currentSessionId
        if (existing != null) return existing
        val created = aiChatRepository.createSession("新对话")
        _uiState.update { state ->
            state.copy(
                currentSessionId = created.id,
                messages = emptyList(),
                isLoadingMessages = true,
            )
        }
        return created.id
    }

    private fun scheduleStreamTextFlush(token: Int, immediate: Boolean = false) {
        val now = System.currentTimeMillis()
        if (immediate || lastStreamFlushMs == 0L || (now - lastStreamFlushMs) >= STREAM_UI_FLUSH_INTERVAL_MS) {
            flushStreamBuffersNow(token)
            return
        }
        if (streamFlushJob?.isActive == true) return
        val remaining = (STREAM_UI_FLUSH_INTERVAL_MS - (now - lastStreamFlushMs)).coerceAtLeast(16L)
        streamFlushJob = viewModelScope.launch {
            delay(remaining)
            flushStreamBuffersNow(token)
        }
    }

    private fun flushStreamBuffersNow(token: Int) {
        if (streamToken != token || !streamBufferDirty) return
        streamBufferDirty = false
        lastStreamFlushMs = System.currentTimeMillis()
        val textSnap = streamTextBuffer.toString()
        val reasoningSnap = streamReasoningBuffer.toString()
        _uiState.update { state ->
            state.copy(
                streamingText = textSnap,
                streamingReasoning = reasoningSnap,
            )
        }
    }

    private fun handleStreamEvent(event: AiStreamEvent) {
        val activeToken = streamToken
        when (event) {
            is AiStreamEvent.TextDelta -> {
                val isFirst = streamTextBuffer.isEmpty()
                streamTextBuffer.append(event.delta)
                streamBufferDirty = true
                scheduleStreamTextFlush(activeToken, immediate = isFirst)
            }

            is AiStreamEvent.ReasoningDelta -> {
                val isFirst = streamReasoningBuffer.isEmpty()
                streamReasoningBuffer.append(event.delta)
                streamBufferDirty = true
                scheduleStreamTextFlush(activeToken, immediate = isFirst)
            }

            is AiStreamEvent.UiEnvelope -> {
                flushStreamBuffersNow(activeToken)
                val env = event.envelope
                val alreadyTracked = env.surfaceId in streamingSurfaceOrder
                if (env !is GenUiEnvelope.DeleteSurface &&
                    !alreadyTracked &&
                    streamingSurfaceOrder.size >= GenUiBudgetConfig.DEFAULT.maxSurfacesPerMessage
                ) {
                    return
                }
                streamingSurfaceLifecycle.applyEnvelope(
                    envelope = env,
                    sessionId = _uiState.value.currentSessionId.orEmpty(),
                    provenance = event.provenance,
                )
                if (env is GenUiEnvelope.DeleteSurface) {
                    streamingSurfaceOrder.remove(env.surfaceId)
                } else if (!alreadyTracked) {
                    streamingSurfaceOrder += env.surfaceId
                }
                val snapshot = streamingSurfaceOrder.mapIndexedNotNull { idx, sid ->
                    streamingSurfaceLifecycle.get(sid)?.state?.value?.toPersistableRecord(orderIndex = idx)
                }
                _uiState.update { it.copy(streamingSurfaces = snapshot) }
            }

            is AiStreamEvent.MetricsUpdate -> _uiState.update { state ->
                state.copy(
                    streamingCompletionTokens = event.completionTokens,
                    streamingTokensPerSecond = event.tokensPerSecond,
                )
            }

            is AiStreamEvent.ToolStarted -> _uiState.update { state ->
                val trace = event.trace.copy(isRunning = true)
                val traces = state.streamingTraces.filterNot { it.id == trace.id } + trace
                state.copy(streamingTraces = traces)
            }

            is AiStreamEvent.ToolFinished -> _uiState.update { state ->
                val updated = event.trace.copy(isRunning = false)
                val traces = if (state.streamingTraces.any { it.id == updated.id }) {
                    state.streamingTraces.map { if (it.id == updated.id) updated else it }
                } else {
                    state.streamingTraces + updated
                }
                state.copy(streamingTraces = traces)
            }

            is AiStreamEvent.Completed -> {
                streamingSurfaceLifecycle.releaseAll()
                streamingSurfaceOrder.clear()
                _uiState.update { state ->
                    state.copy(
                        isStreaming = false,
                        lastFinishReason = event.finishReason,
                        streamingText = "",
                        streamingReasoning = "",
                        streamingTraces = emptyList(),
                        streamingSurfaces = emptyList(),
                        streamingCompletionTokens = 0,
                        streamingTokensPerSecond = null,
                    )
                }
            }

            is AiStreamEvent.Error -> {
                streamingSurfaceLifecycle.releaseAll()
                streamingSurfaceOrder.clear()
                _uiState.update { state ->
                    state.copy(
                        isStreaming = false,
                        streamingText = "",
                        streamingReasoning = "",
                        streamingTraces = emptyList(),
                        streamingSurfaces = emptyList(),
                        streamingCompletionTokens = 0,
                        streamingTokensPerSecond = null,
                        errorMessage = event.message,
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        streamingSurfaceLifecycle.releaseAll()
        streamingSurfaceOrder.clear()
    }

    private fun stopStreaming() {
        streamToken++
        streamJob?.cancel()
        streamJob = null
        streamingSurfaceLifecycle.releaseAll()
        streamingSurfaceOrder.clear()
        _uiState.update { state ->
            state.copy(
                isStreaming = false,
                streamingText = "",
                streamingReasoning = "",
                streamingTraces = emptyList(),
                streamingSurfaces = emptyList(),
                streamingCompletionTokens = 0,
                streamingTokensPerSecond = null,
            )
        }
    }

    private fun regenerateLastUserMessage(replyId: String) {
        val state = _uiState.value
        if (state.regeneratableReplyId() != replyId) return
        val lastUser = state.messages.lastOrNull { it.role == AiMessageRole.USER } ?: return
        val chips = deriveChipsFromLabels(lastUser.contextLabels)
        sendMessage(lastUser.content, chips, reuseExistingUserMessage = true)
    }

    private fun deriveChipsFromLabels(labels: List<String>): List<AiContextChip> {
        if (labels.isEmpty()) return emptyList()
        val state = _uiState.value
        val candidates = buildList {
            addAll(BaseContextChips)
            addAll(state.selectedContextChips.filterIsInstance<AiContextChip.Character>())
            state.wikiCharacters.forEach { character ->
                add(AiContextChip.Character(character.id, character.name))
            }
        }
        val deduped = mutableListOf<AiContextChip>()
        labels.forEach { label ->
            val match = candidates.firstOrNull { it.label == label } ?: return@forEach
            if (deduped.none { contextChipKey(it) == contextChipKey(match) }) {
                deduped += match
            }
        }
        return deduped
    }

    private fun createNewConversation() {
        if (_uiState.value.isStreaming) stopStreaming()
        viewModelScope.launch {
            runCatching { aiChatRepository.createSession("新对话") }
                .onSuccess { session ->
                    _uiState.update { state ->
                        state.copy(
                            currentSessionId = session.id,
                            messages = emptyList(),
                            isLoadingMessages = true,
                            showHistorySheet = false,
                            input = "",
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "新建对话失败，请重试")
                    }
                }
        }
    }

    private fun selectSession(sessionId: String) {
        if (_uiState.value.isStreaming) stopStreaming()
        _uiState.update { state ->
            if (state.currentSessionId == sessionId) {
                state.copy(showHistorySheet = false, errorMessage = null)
            } else {
                state.copy(
                    currentSessionId = sessionId,
                    messages = emptyList(),
                    isLoadingMessages = true,
                    showHistorySheet = false,
                    errorMessage = null,
                )
            }
        }
    }

    private fun deleteSession(sessionId: String) {
        val deletingCurrent = _uiState.value.currentSessionId == sessionId
        val activeJobToDrain = if (deletingCurrent && _uiState.value.isStreaming) {
            val running = streamJob
            stopStreaming()
            running
        } else {
            null
        }
        viewModelScope.launch {
            try {
                activeJobToDrain?.join()
            } catch (_: Throwable) {
                // Active stream cancellation already completed.
            }
            runCatching { aiChatRepository.deleteSession(sessionId) }
                .onSuccess {
                    if (deletingCurrent) {
                        _uiState.update { state ->
                            if (state.currentSessionId != null && state.currentSessionId != sessionId) {
                                state
                            } else {
                                val next = state.sessions
                                    .filterNot { it.id == sessionId }
                                    .firstOrNull()
                                val switching = next?.id != state.currentSessionId
                                state.copy(
                                    currentSessionId = next?.id,
                                    messages = if (switching) emptyList() else state.messages,
                                    isLoadingMessages = switching && next != null,
                                    errorMessage = null,
                                )
                            }
                        }
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "删除会话失败，请重试")
                    }
                }
        }
    }

    private fun saveTeamPlan(suggestion: AiTeamSuggestion) {
        viewModelScope.launch {
            runCatching { aiChatRepository.saveTeamPlan(suggestion) }
                .onSuccess {
                    val key = teamPlanKey(suggestion.title, suggestion.members.map { it.name })
                    _uiState.update { state ->
                        state.copy(savedTeamKeys = state.savedTeamKeys + key)
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "收藏配队失败，请重试")
                    }
                }
        }
    }

    private fun deleteSavedTeam(id: Long) {
        viewModelScope.launch {
            runCatching { aiChatRepository.deleteSavedTeam(id) }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "删除收藏失败，请重试")
                    }
                }
        }
    }

    companion object {
        private const val STREAM_UI_FLUSH_INTERVAL_MS = 48L

        fun factory(
            aiConfigRepository: AiConfigRepository,
            aiChatRepository: AiChatRepository,
            wikiRepository: WikiRepository,
            pinnedToolRepository: PinnedGenUiToolRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(AssistantViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return AssistantViewModel(
                    aiConfigRepository = aiConfigRepository,
                    aiChatRepository = aiChatRepository,
                    wikiRepository = wikiRepository,
                    pinnedToolRepository = pinnedToolRepository,
                ) as T
            }
        }
    }
}
