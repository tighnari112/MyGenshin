package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.genui.protocol.GenUiMarkdownExtractor
import com.mygenshin.core.genui.state.SurfaceLifecycleManager
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.model.AiChatGenerationOptions
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatRepository
import com.mygenshin.core.model.AiChatSession
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiModelMetadataCatalog
import com.mygenshin.core.model.AiRequestDiagnostic
import com.mygenshin.core.model.AiStreamEvent
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.AiTokenMeter
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.AppDiagnosticsRegistry
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.SavedTeamPlan
import com.mygenshin.core.network.AgentContextBudgeter
import com.mygenshin.core.network.OpenAiChatRequestMessage
import com.mygenshin.core.network.OpenAiHttpException
import com.mygenshin.core.network.OpenAiStreamClient
import com.mygenshin.core.network.OpenAiStreamTermination
import com.mygenshin.core.network.OpenAiToolDefinition
import com.mygenshin.core.network.RepeatToolCallTracker
import com.mygenshin.core.ptc.GsIntentRouter
import com.mygenshin.core.ptc.GsPtcWritePolicy
import com.mygenshin.core.ptc.PtcRuntime
import com.mygenshin.core.ptc.PtcWriteScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class AiChatRepositoryImpl(
    private val aiDao: AiDao,
    private val credentialStore: SecureCredentialStore,
    private val streamClient: OpenAiStreamClient,
    private val toolExecutor: LocalGenshinToolExecutor,
    private val ptcRuntime: PtcRuntime,
    private val ptcToolHost: GenshinPtcToolHost,
    private val updateKeepAlive: (String) -> Unit = {},
    private val stopKeepAlive: () -> Unit = {},
) : AiChatRepository {

    private val argsJsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    override fun observeSessions(): Flow<List<AiChatSession>> =
        aiDao.observeSessions().map { list -> list.map { it.toDomain() } }

    override fun observeMessages(sessionId: String): Flow<List<AiChatMessage>> =
        aiDao.observeMessages(sessionId)
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    override fun observeSurfaces(sessionId: String): Flow<List<GenUiSurfaceRecord>> = kotlinx.coroutines.flow.flow {
        // Allocate per-collector cache inside flow { ... } to avoid cross-collector ConcurrentModificationException.
        val decodedCache = LinkedHashMap<String, Pair<String, GenUiSurfaceRecord>>()
        aiDao.observeSurfaces(sessionId).collect { list ->
            val activeIds = HashSet<String>(list.size)
            val result = list.map { entity ->
                activeIds += entity.surfaceId
                val stamp = "${entity.updatedAtMillis}:${entity.stateRevision}:${entity.computedRevision}"
                val cached = decodedCache[entity.surfaceId]
                if (cached != null && cached.first == stamp) {
                    cached.second
                } else {
                    val decoded = entity.toDomain()
                    decodedCache[entity.surfaceId] = stamp to decoded
                    decoded
                }
            }
            decodedCache.keys.retainAll(activeIds)
            emit(result)
        }
    }.flowOn(Dispatchers.Default)

    override fun observeSavedTeams(): Flow<List<SavedTeamPlan>> =
        aiDao.observeSavedTeams().map { list -> list.map { it.toDomain() } }

    override suspend fun updateSurfaceUserState(
        surfaceId: String,
        userDataModel: kotlinx.serialization.json.JsonObject,
        stateRevision: Long,
        computedRevision: Long,
    ) {
        aiDao.updateSurfaceUserState(
            surfaceId = surfaceId,
            userDataModelJson = userDataModel.toString(),
            stateRevision = stateRevision,
            computedRevision = computedRevision,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun createSession(title: String): AiChatSession {
        val session = AiChatSession(
            id = UUID.randomUUID().toString(),
            title = title,
            lastMessagePreview = "",
            updatedAtMillis = System.currentTimeMillis(),
        )
        aiDao.upsertSession(session.toEntity())
        return session
    }

    override suspend fun deleteSession(sessionId: String) {
        aiDao.deleteSessionWithMessages(sessionId)
    }

    override suspend fun renameSession(sessionId: String, newTitle: String) {
        val title = newTitle.trim()
        if (title.isNotEmpty()) aiDao.renameSession(sessionId, title)
    }

    override suspend fun deleteMessage(messageId: String) {
        aiDao.deleteMessageWithSurfaces(messageId)
    }

    override suspend fun truncateSessionFrom(sessionId: String, inclusiveMessageId: String) {
        aiDao.deleteMessagesAndSurfacesFrom(sessionId, inclusiveMessageId)
    }

    override suspend fun searchSessions(query: String): List<AiChatSession> =
        aiDao.searchSessionsByQuery(query.trim()).map { it.toDomain() }

    override suspend fun saveTeamPlan(suggestion: AiTeamSuggestion): Long {
        val plan = SavedTeamPlan(
            title = suggestion.title,
            subtitle = suggestion.subtitle,
            members = suggestion.members,
            rotation = suggestion.rotation,
            substitutes = suggestion.substitutes,
            tags = suggestion.tags,
            createdAtMillis = System.currentTimeMillis(),
        )
        return aiDao.insertSavedTeam(plan.toEntity())
    }

    override suspend fun deleteSavedTeam(id: Long) {
        aiDao.deleteSavedTeamById(id)
    }

    override fun sendMessageStreaming(
        sessionId: String,
        userText: String,
        contextChips: List<AiContextChip>,
        reuseExistingUserMessage: Boolean,
        generationOptions: AiChatGenerationOptions,
    ): Flow<AiStreamEvent> = streamTurn(
        sessionId, userText, contextChips, reuseExistingUserMessage, generationOptions,
    )

    override fun continueLastResponse(
        sessionId: String,
        generationOptions: AiChatGenerationOptions,
    ): Flow<AiStreamEvent> = streamTurn(
        sessionId = sessionId,
        userText = "请紧接上一条回复的末尾继续输出未完成的内容，不要重复前文，保持原有格式。",
        contextChips = emptyList(),
        reuseExistingUserMessage = false,
        generationOptions = generationOptions,
        continuing = true,
    )

    // Cancellation of an old turn must not stop a newer turn's foreground notification.
    private val activeStreams = mutableMapOf<String, String>()

    private fun setStreamStatus(id: String, status: String?) {
        synchronized(activeStreams) {
            if (status == null) {
                activeStreams.remove(id)
                val remaining = activeStreams.values.lastOrNull()
                if (remaining == null) stopKeepAlive() else updateKeepAlive(remaining)
            } else if (activeStreams.put(id, status) != status) {
                updateKeepAlive(status)
            }
        }
    }

    private fun streamTurn(
        sessionId: String,
        userText: String,
        contextChips: List<AiContextChip>,
        reuseExistingUserMessage: Boolean,
        generationOptions: AiChatGenerationOptions,
        continuing: Boolean = false,
    ): Flow<AiStreamEvent> = channelFlow {
        val config = aiDao.getActiveConfig()?.toDomain()
        if (config == null) {
            send(AiStreamEvent.Error("请先在「我的 → AI 服务商配置」中添加并启用一个 OpenAI 兼容模型配置"))
            return@channelFlow
        }
        val apiKey = credentialStore.loadAiApiKey(config.id, config.baseUrl).orEmpty()
        if (apiKey.isBlank() && !AiModelMetadataCatalog.isLocalEndpoint(config.baseUrl)) {
            send(AiStreamEvent.Error("当前配置「${config.name}」尚未填写对应服务商地址的有效 API Key，请前往 AI 服务商配置补充"))
            return@channelFlow
        }

        val now = System.currentTimeMillis()
        val existingSession = aiDao.getSession(sessionId)?.toDomain()
        val sessionTitle = if (existingSession == null || existingSession.title == "新对话") {
            userText.trim().take(18).ifBlank { "原神问答" }
        } else {
            existingSession.title
        }

        val sessionEntity = AiChatSession(
            id = sessionId,
            title = sessionTitle,
            lastMessagePreview = userText.take(40),
            updatedAtMillis = now,
        ).toEntity()
        if (continuing) {
            // The instruction is sent to the model only. Keep the prior response and its surfaces intact.
            if (existingSession == null) {
                send(AiStreamEvent.Error("会话已删除，无法续写"))
                return@channelFlow
            }
        } else if (reuseExistingUserMessage) {
            // A reply may include multiple continuation messages and their own surfaces.
            aiDao.deleteLastResponse(sessionId)
            if (existingSession == null) {
                aiDao.upsertSession(sessionEntity)
            }
        } else {
            val userMessage = AiChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = AiMessageRole.USER,
                content = userText,
                contextLabels = contextChips.map { it.label },
                createdAtMillis = now,
            )
            aiDao.commitUserTurn(
                session = sessionEntity,
                userMessage = userMessage.toEntity(),
            )
        }

        // Build conversation history using indexed SQL LIMIT 14 instead of full-session scan
        val history = aiDao.getRecentMessagesDesc(sessionId, 14)
            .asReversed()
            .map { it.toDomain() }
        if (continuing && history.lastOrNull()?.role != AiMessageRole.ASSISTANT) {
            send(AiStreamEvent.Error("当前会话没有可续写的助手回复"))
            return@channelFlow
        }
        val attachedContext = toolExecutor.buildAttachedContextSummary(contextChips)
        val turnIntent = GsIntentRouter.analyze(userText, contextChips)
        val writeAuth = GsPtcWritePolicy.authorize(userText)

        val systemPrompt = buildString {
            append(DEFAULT_GENSHIN_SYSTEM_PROMPT)
            append("\n\n")
            if (generationOptions.detailedOutput) {
                append(
                    "输出篇幅策略【详尽解析模式】：请在完整推理与本地工具查询的基础上，输出详尽、具体的结构化分析报告，" +
                        "包含关键数据依据、乘区/公式拆解、配队循环手法、替代方案对比与边界前提，确保细节充分。",
                )
            } else {
                append(
                    "输出篇幅策略【简洁结论模式】：请依然在内部完成完整推理与必要的本地工具查询，但最终给用户的可见正文必须极度精炼：\n" +
                        "1. 开头 1–2 句直接给出明确结论/推荐；\n" +
                        "2. 用紧凑要点或极简表格列出核心数字、配装与行动建议，正文原则上控制在 220–380 字以内；\n" +
                        "3. 不铺陈冗长推导与客套话；若使用了 gs.ui.emit()，请在正文合适段落中用 [[ui:surfaceId]] 自然穿插组件，避免开头/结尾堆砌公式化大看板。",
                )
            }
            append("\n\n")
            append(turnIntent.routingDirective)
            append("\n\n当前本地写入权限：")
            when (writeAuth.scope) {
                PtcWriteScope.ALL -> append("【已授权：养成计划与配队收藏】用户本次明确请求写入，可在 run_script 中按需调用相应写入方法；若目标计划已存在且未明确覆盖，请改用 gs.ui.emit() 弹窗由用户确认。")
                PtcWriteScope.BUILD_PLAN -> append("【仅授权：养成计划】用户本次仅明确请求写入养成计划，请勿调用配队收藏写入。")
                PtcWriteScope.TEAM_SAVE -> append("【仅授权：配队收藏】用户本次仅明确请求收藏配队，请勿调用养成计划写入。")
                PtcWriteScope.NONE -> append("【仅只读】用户本次未明确要求写入本地数据，请勿调用任何写入方法；如需推荐配队或养成方案，请通过 gs.ui.emit() 输出交互卡片由用户弹窗确认。")
            }
            if (config.customSystemPrompt.isNotBlank()) {
                append("\n\n用户附加偏好：\n")
                append(config.customSystemPrompt.trim())
            }
            if (attachedContext.isNotBlank()) {
                append("\n\n以下是本次用户主动附加的账号本地数据上下文（请优先基于这些真实数据作答）：\n")
                append(attachedContext)
            }
        }

        val systemMessage = OpenAiChatRequestMessage(role = "system", content = systemPrompt)
        val rawHistoryMessages = history.map { msg ->
            val role = when (msg.role) {
                AiMessageRole.USER -> "user"
                AiMessageRole.ASSISTANT -> "assistant"
                AiMessageRole.SYSTEM -> "system"
            }
            OpenAiChatRequestMessage(role = role, content = msg.content)
        }
        val currentTurnMessages = mutableListOf<OpenAiChatRequestMessage>()
        val (historyMessages, currentUserMessage) = if (continuing) {
            // Keep the response tail in the current turn even when the budget drops earlier history.
            val lastQuestion = rawHistoryMessages.indexOfLast { it.role == "user" }
            val question = rawHistoryMessages.getOrNull(lastQuestion)
                ?: OpenAiChatRequestMessage(role = "user", content = "请继续之前的回答。")
            currentTurnMessages += rawHistoryMessages.drop(lastQuestion + 1)
            currentTurnMessages += OpenAiChatRequestMessage(role = "user", content = userText)
            rawHistoryMessages.take(lastQuestion.coerceAtLeast(0)) to question
        } else if (rawHistoryMessages.lastOrNull()?.role == "user") {
            rawHistoryMessages.dropLast(1) to rawHistoryMessages.last()
        } else {
            rawHistoryMessages to OpenAiChatRequestMessage(role = "user", content = userText)
        }
        val repeatTracker = RepeatToolCallTracker(blockThreshold = 3)
        var stripReasoningFromTurn = false

        var lastSentMessages: List<OpenAiChatRequestMessage> = emptyList()
        var lastDroppedHistoryGroups = 0
        var lastCompactedToolResults = 0
        val turnStartNanos = System.nanoTime()

        val toolDefsForBudget = if (config.enableToolCalling) ptcToolDefinitions() else emptyList()
        val estimatedToolsTokens = rememberToolDefsTokenCost(toolDefsForBudget)

        fun buildBudgetedRequestMessages(
            extraMessages: List<OpenAiChatRequestMessage> = emptyList(),
            includeToolSchemaCost: Boolean = config.enableToolCalling,
        ): List<OpenAiChatRequestMessage> {
            val turnCombined = (currentTurnMessages + extraMessages).map { msg ->
                if (stripReasoningFromTurn && msg.reasoningContent != null) {
                    msg.copy(reasoningContent = null)
                } else {
                    msg
                }
            }
            val budgeted = AgentContextBudgeter.budget(
                systemMessage = systemMessage,
                historyMessages = historyMessages,
                currentUserMessage = currentUserMessage,
                currentTurnMessages = turnCombined,
                contextLength = config.contextLength,
                maxOutputTokens = config.maxOutputTokens,
                keepRecentToolGroups = 2,
                toolsTokens = if (includeToolSchemaCost) estimatedToolsTokens else 0,
            )
            if (!budgeted.report.fitsBudget) {
                throw IllegalStateException(
                    "上下文已超出当前模型窗口上限（估算 ${budgeted.report.estimatedTokens} / 可用 ${budgeted.report.availableTokens} tokens），请新建会话或精简问题后重试。",
                )
            }
            lastDroppedHistoryGroups = maxOf(lastDroppedHistoryGroups, budgeted.report.droppedHistoryGroups)
            lastCompactedToolResults = maxOf(lastCompactedToolResults, budgeted.report.compactedToolResults)
            lastSentMessages = budgeted.messages
            return budgeted.messages
        }

        val assistantMessageId = UUID.randomUUID().toString()
        val turnCommitted = AtomicBoolean(false)
        val budget = GenUiBudgetConfig.DEFAULT
        val allTraces = mutableListOf<AiToolCallTrace>()
        val preTextBlocks = mutableListOf<AiContentBlock>()
        val ptcLifecycle = SurfaceLifecycleManager(budget)
        val ptcSurfaceOrder = mutableListOf<String>()
        val finalTextBuilder = StringBuilder()
        val reasoningBuilder = StringBuilder()
        var useTools = config.enableToolCalling
        var includeUsage = true
        var activeReasoningEffort: String? = generationOptions.reasoningEffort.apiValue
        val toolDefs = if (useTools) ptcToolDefinitions() else emptyList()
        val ptcBridge = ptcToolHost.createBridge(
            authorization = writeAuth,
            budget = budget,
            onUiEnvelope = { env, prov ->
                val namespacedId = "${assistantMessageId}_${env.surfaceId}"
                val remapped = remapSurfaceId(env, namespacedId)
                // Enforce unified message-level surface quota BEFORE creating stores or emitting to UI
                val isExisting = namespacedId in ptcSurfaceOrder
                if (remapped !is GenUiEnvelope.DeleteSurface && !isExisting && ptcSurfaceOrder.size >= budget.maxSurfacesPerMessage) {
                    return@createBridge
                }
                ptcLifecycle.applyEnvelope(
                    envelope = remapped,
                    messageId = assistantMessageId,
                    sessionId = sessionId,
                    provenance = prov,
                )
                if (remapped is GenUiEnvelope.DeleteSurface) {
                    ptcSurfaceOrder.remove(namespacedId)
                    preTextBlocks.removeAll { it is AiContentBlock.SurfaceRef && it.surfaceId == namespacedId }
                } else if (!isExisting) {
                    ptcSurfaceOrder += namespacedId
                    preTextBlocks += AiContentBlock.SurfaceRef(namespacedId)
                }
                send(AiStreamEvent.UiEnvelope(remapped, prov))
            },
        )

        var serverPromptTokens = 0
        var serverCompletionTokens = 0
        var serverTotalTokens = 0
        var hasServerUsage = false

        var firstTextTokenNanos = 0L
        var lastTextTokenNanos = 0L
        var lastMetricsEmitNanos = 0L
        var lastRoundStartNanos = System.nanoTime()

        var streamInterruptedNote: String? = null
        var finishReason: String? = null

        suspend fun runStreamWithRetry(
            reqMessages: List<OpenAiChatRequestMessage>,
            reqTools: List<OpenAiToolDefinition>,
            onReasoningCb: suspend (String) -> Unit,
            onDeltaCb: suspend (String) -> Unit,
        ): com.mygenshin.core.network.OpenAiStreamRoundResult {
            finishReason = null
            setStreamStatus(assistantMessageId, "正在分析问题…")
            var attempt = 0
            while (true) {
                var emittedAnyDelta = false
                var startedText = false
                try {
                    return streamClient.streamChatCompletion(
                        baseUrl = config.baseUrl,
                        apiKey = apiKey,
                        model = config.model,
                        temperature = config.temperature,
                        messages = reqMessages,
                        tools = reqTools,
                        maxOutputTokens = config.maxOutputTokens,
                        supportsReasoning = config.supportsReasoning,
                        reasoningEffort = activeReasoningEffort,
                        sessionId = sessionId,
                        includeUsage = includeUsage,
                        onReasoningDelta = { d ->
                            emittedAnyDelta = true
                            onReasoningCb(d)
                        },
                        onTextDelta = { d ->
                            emittedAnyDelta = true
                            if (!startedText) {
                                startedText = true
                                setStreamStatus(assistantMessageId, "生成回复中…")
                            }
                            onDeltaCb(d)
                        },
                    ).also { finishReason = it.finishReason }
                } catch (err: Throwable) {
                    if (err is CancellationException) throw err
                    if (!emittedAnyDelta &&
                        attempt < MAX_TRANSIENT_RETRIES &&
                        OpenAiStreamClient.isTransientStreamError(err)
                    ) {
                        val backoffMs = TRANSIENT_RETRY_DELAYS_MS.getOrElse(attempt) { 4_500L }
                        attempt++
                        delay(backoffMs)
                        lastRoundStartNanos = System.nanoTime()
                        continue
                    }
                    throw err
                }
            }
        }

        try {
            var round = 0
            var lastRoundHadToolCalls = false
            while (round < MAX_TOOL_ROUNDS) {
                round++
                lastRoundHadToolCalls = false
                lastRoundStartNanos = System.nanoTime()
                var roundSawReasoning = false
                var roundSawText = false
                val roundTextStartLen = finalTextBuilder.length
                val onReasoning: suspend (String) -> Unit = { delta ->
                    val nowNanos = System.nanoTime()
                    if (firstTextTokenNanos == 0L) {
                        firstTextTokenNanos = nowNanos
                    }
                    lastTextTokenNanos = nowNanos
                    if (!roundSawReasoning && reasoningBuilder.isNotEmpty()) {
                        reasoningBuilder.append("\n\n")
                        send(AiStreamEvent.ReasoningDelta("\n\n"))
                    }
                    roundSawReasoning = true
                    reasoningBuilder.append(delta)
                    send(AiStreamEvent.ReasoningDelta(delta))
                    if (nowNanos - lastMetricsEmitNanos >= 180_000_000L) {
                        lastMetricsEmitNanos = nowNanos
                        val estComp = AiTokenMeter.estimateTokens(finalTextBuilder.toString()) +
                            AiTokenMeter.estimateTokens(reasoningBuilder.toString())
                        val elapsedMs = (nowNanos - firstTextTokenNanos) / 1_000_000L
                        val liveTps = AiTokenMeter.computeTokensPerSecond(
                            completionTokens = estComp,
                            durationMillis = if (elapsedMs >= 150L) elapsedMs else (nowNanos - lastRoundStartNanos) / 1_000_000L,
                        )
                        send(
                            AiStreamEvent.MetricsUpdate(
                                completionTokens = estComp,
                                tokensPerSecond = liveTps,
                                isEstimated = true,
                            ),
                        )
                    }
                }
                val onDelta: suspend (String) -> Unit = { delta ->
                    val nowNanos = System.nanoTime()
                    if (firstTextTokenNanos == 0L) {
                        firstTextTokenNanos = nowNanos
                    }
                    lastTextTokenNanos = nowNanos
                    if (!roundSawText && finalTextBuilder.isNotEmpty()) {
                        val existingTrailingNewlines = when {
                            finalTextBuilder.endsWith("\n\n") -> 2
                            finalTextBuilder.endsWith("\n") -> 1
                            else -> 0
                        }
                        val incomingLeadingNewlines = when {
                            delta.startsWith("\n\n") -> 2
                            delta.startsWith("\n") -> 1
                            else -> 0
                        }
                        val needed = (2 - existingTrailingNewlines - incomingLeadingNewlines).coerceAtLeast(0)
                        if (needed > 0) {
                            val sep = "\n".repeat(needed)
                            finalTextBuilder.append(sep)
                            send(AiStreamEvent.TextDelta(sep))
                        }
                    }
                    roundSawText = true
                    finalTextBuilder.append(delta)
                    send(AiStreamEvent.TextDelta(delta))
                    if (nowNanos - lastMetricsEmitNanos >= 180_000_000L) {
                        lastMetricsEmitNanos = nowNanos
                        val estComp = AiTokenMeter.estimateTokens(finalTextBuilder.toString()) +
                            AiTokenMeter.estimateTokens(reasoningBuilder.toString())
                        val elapsedMs = (nowNanos - firstTextTokenNanos) / 1_000_000L
                        val liveTps = AiTokenMeter.computeTokensPerSecond(
                            completionTokens = estComp,
                            durationMillis = if (elapsedMs >= 150L) elapsedMs else (nowNanos - lastRoundStartNanos) / 1_000_000L,
                        )
                        send(
                            AiStreamEvent.MetricsUpdate(
                                completionTokens = estComp,
                                tokensPerSecond = liveTps,
                                isEstimated = true,
                            ),
                        )
                    }
                }
                val roundResult = try {
                    runStreamWithRetry(
                        reqMessages = buildBudgetedRequestMessages(),
                        reqTools = if (useTools) toolDefs else emptyList(),
                        onReasoningCb = onReasoning,
                        onDeltaCb = onDelta,
                    )
                } catch (httpErr: OpenAiHttpException) {
                    // Graceful fallback if provider rejects reasoning_effort, stream_options, tools, or reasoning_content (HTTP 400)
                    val mentionsReasoningEffort = httpErr.message.contains("reasoning_effort", ignoreCase = true)
                    val mentionsReasoning = httpErr.message.contains("reasoning_content", ignoreCase = true)
                    if (httpErr.statusCode == 400 && mentionsReasoningEffort && activeReasoningEffort != null) {
                        activeReasoningEffort = null
                        lastRoundStartNanos = System.nanoTime()
                        runStreamWithRetry(
                            reqMessages = buildBudgetedRequestMessages(),
                            reqTools = if (useTools) toolDefs else emptyList(),
                            onReasoningCb = onReasoning,
                            onDeltaCb = onDelta,
                        )
                    } else if (httpErr.statusCode == 400 && mentionsReasoning && currentTurnMessages.any { it.reasoningContent != null }) {
                        stripReasoningFromTurn = true
                        lastRoundStartNanos = System.nanoTime()
                        runStreamWithRetry(
                            reqMessages = buildBudgetedRequestMessages(),
                            reqTools = if (useTools) toolDefs else emptyList(),
                            onReasoningCb = onReasoning,
                            onDeltaCb = onDelta,
                        )
                    } else if (httpErr.statusCode == 400 && round == 1 && (includeUsage || useTools)) {
                        val mentionsStreamOptions = httpErr.message.contains("stream_options", ignoreCase = true)
                        if (mentionsStreamOptions && includeUsage) {
                            includeUsage = false
                        } else {
                            includeUsage = false
                            useTools = false
                        }
                        lastRoundStartNanos = System.nanoTime()
                        runStreamWithRetry(
                            reqMessages = buildBudgetedRequestMessages(),
                            reqTools = if (useTools) toolDefs else emptyList(),
                            onReasoningCb = onReasoning,
                            onDeltaCb = onDelta,
                        )
                    } else {
                        throw httpErr
                    }
                } catch (streamErr: Throwable) {
                    if (streamErr is CancellationException) throw streamErr
                    val roundEmittedText = finalTextBuilder.length > roundTextStartLen
                    if (OpenAiStreamClient.isTransientStreamError(streamErr) &&
                        (roundEmittedText || finalTextBuilder.isNotBlank() || ptcSurfaceOrder.isNotEmpty())
                    ) {
                        // Mid-stream drop recovery: carry ONLY this round's partial text (not prior tool rounds)
                        val partialSoFar = finalTextBuilder.substring(roundTextStartLen).trim()
                        if (partialSoFar.isNotBlank()) {
                            val resumed = runCatching {
                                val contMessages = buildBudgetedRequestMessages(
                                    extraMessages = listOf(
                                        OpenAiChatRequestMessage(role = "assistant", content = partialSoFar),
                                        OpenAiChatRequestMessage(
                                            role = "user",
                                            content = "连接刚刚中断，请紧接上面已输出内容的末尾自然续写未完成的部分，不要重复前文。",
                                        ),
                                    ),
                                    includeToolSchemaCost = false,
                                )
                                delay(1_200L)
                                runStreamWithRetry(
                                    reqMessages = contMessages,
                                    reqTools = emptyList(),
                                    onReasoningCb = onReasoning,
                                    onDeltaCb = onDelta,
                                )
                            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                            if (resumed != null) {
                                resumed.usage?.let { usage ->
                                    hasServerUsage = true
                                    serverPromptTokens += usage.promptTokens
                                    serverCompletionTokens += usage.completionTokens
                                    serverTotalTokens += usage.totalTokens
                                }
                                break
                            }
                        }
                        streamInterruptedNote = "网络连接中断（${streamErr.message ?: "流异常结束"}），以上为已接收内容，可点击下方重试重新生成。"
                        break
                    }
                    throw streamErr
                }

                roundResult.usage?.let { usage ->
                    hasServerUsage = true
                    serverPromptTokens += usage.promptTokens
                    serverCompletionTokens += usage.completionTokens
                    serverTotalTokens += usage.totalTokens
                }

                // Detect silent EOF truncation without [DONE] or finish_reason and attempt 1 clean continuation
                if (roundResult.termination == OpenAiStreamTermination.UNEXPECTED_EOF &&
                    roundResult.toolCalls.isEmpty() &&
                    roundResult.malformedToolCalls.isEmpty()
                ) {
                    val partialCurrentRound = finalTextBuilder.substring(roundTextStartLen).trim()
                    if (partialCurrentRound.isNotBlank()) {
                        val resumed = runCatching {
                            val contMessages = buildBudgetedRequestMessages(
                                extraMessages = listOf(
                                    OpenAiChatRequestMessage(role = "assistant", content = partialCurrentRound),
                                    OpenAiChatRequestMessage(
                                        role = "user",
                                        content = "连接在回复未完成时提前断开，请紧接上面已输出内容的末尾自然续写未完成的部分，不要重复前文。",
                                    ),
                                ),
                                includeToolSchemaCost = false,
                            )
                            delay(800L)
                            runStreamWithRetry(
                                reqMessages = contMessages,
                                reqTools = emptyList(),
                                onReasoningCb = onReasoning,
                                onDeltaCb = onDelta,
                            )
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                        if (resumed != null) {
                            resumed.usage?.let { usage ->
                                hasServerUsage = true
                                serverPromptTokens += usage.promptTokens
                                serverCompletionTokens += usage.completionTokens
                                serverTotalTokens += usage.totalTokens
                            }
                        } else {
                            streamInterruptedNote = "流在未收到结束标记前提前断开，以上为已接收内容，可点击重试重新生成。"
                        }
                    }
                    break
                }

                // Only execute validated, well-formed tool calls
                val executableToolCalls = roundResult.toolCalls
                if (executableToolCalls.isEmpty()) {
                    if (roundResult.malformedToolCalls.isNotEmpty()) {
                        streamInterruptedNote = "工具调用参数在流传输中损坏，请点击重试重新生成。"
                    }
                    break
                }
                lastRoundHadToolCalls = true

                currentTurnMessages += OpenAiChatRequestMessage(
                    role = "assistant",
                    content = roundResult.content.takeIf { it.isNotEmpty() },
                    reasoningContent = roundResult.reasoning.takeIf { it.isNotEmpty() },
                    toolCalls = executableToolCalls,
                )

                for (tc in executableToolCalls) {
                    setStreamStatus(assistantMessageId, "正在查询本地数据…")
                    val repeatDecision = repeatTracker.record(tc.name, tc.argumentsJson)
                    if (repeatDecision.shouldBlock) {
                        val blockedTrace = AiToolCallTrace(
                            id = tc.id,
                            toolName = tc.name,
                            displayTitle = if (tc.name == PTC_TOOL_NAME) "跳过重复查询" else friendlyToolName(tc.name),
                            argumentsSummary = tc.argumentsJson.take(240),
                            resultSummary = "已拦截重复调用（第 ${repeatDecision.count} 次）",
                            isRunning = false,
                            isError = true,
                        )
                        allTraces += blockedTrace
                        preTextBlocks += AiContentBlock.ToolCall(tc.id)
                        send(AiStreamEvent.ToolStarted(blockedTrace.copy(isRunning = true)))
                        send(AiStreamEvent.ToolFinished(blockedTrace))
                        currentTurnMessages += OpenAiChatRequestMessage(
                            role = "tool",
                            content = buildJsonObject {
                                put("ok", false)
                                put("repeated_call_blocked", true)
                                put("occurrence_count", repeatDecision.count)
                                put("hint", repeatDecision.hint ?: "相同参数已查询多次，请直接基于上文已有结果作答。")
                            }.toString(),
                            toolCallId = tc.id,
                        )
                        continue
                    }

                    if (tc.name == PTC_TOOL_NAME) {
                        val parsedArgs = runCatching {
                            argsJsonParser.parseToJsonElement(tc.argumentsJson).jsonObject
                        }.getOrNull()
                        val script = (parsedArgs?.get("code") as? JsonPrimitive)?.contentOrNull
                            ?: (parsedArgs?.get("script") as? JsonPrimitive)?.contentOrNull
                            ?: ""
                        val purpose = (parsedArgs?.get("purpose") as? JsonPrimitive)?.contentOrNull
                            ?.trim()
                            .orEmpty()
                        val runningTrace = AiToolCallTrace(
                            id = tc.id,
                            toolName = PTC_TOOL_NAME,
                            displayTitle = scriptDisplayTitle(script, purpose),
                            argumentsSummary = script.take(2400),
                            isRunning = true,
                        )
                        allTraces += runningTrace
                        preTextBlocks += AiContentBlock.ToolCall(tc.id)
                        send(AiStreamEvent.ToolStarted(runningTrace))

                        val exec = ptcRuntime.execute(script = script, bridge = ptcBridge)
                        val writeCount = exec.subCalls.count { it.isWrite && !it.isError }
                        val callsSummary = buildString {
                            if (exec.ok) {
                                append("耗时 ${exec.durationMs}ms")
                                if (exec.subCalls.isNotEmpty()) {
                                    append(" · 调用 ${exec.subCalls.size} 项")
                                    append(" (${exec.subCalls.joinToString(", ") { it.toolName }})")
                                }
                                if (writeCount > 0) {
                                    append(" · 已写入 $writeCount 项")
                                }
                            } else {
                                append(exec.error ?: "脚本执行失败")
                            }
                        }
                        val finishedTrace = runningTrace.copy(
                            resultSummary = callsSummary,
                            isRunning = false,
                            isError = !exec.ok,
                        )
                        val idx = allTraces.indexOfLast { it.id == tc.id }
                        if (idx >= 0) allTraces[idx] = finishedTrace
                        send(AiStreamEvent.ToolFinished(finishedTrace))

                        val rawPayload = exec.toLlmToolPayload()
                        val payloadWithHint = if (repeatDecision.isRepeat && !repeatDecision.hint.isNullOrBlank()) {
                            "$rawPayload\n${repeatDecision.hint}"
                        } else {
                            rawPayload
                        }
                        currentTurnMessages += OpenAiChatRequestMessage(
                            role = "tool",
                            content = payloadWithHint,
                            toolCallId = tc.id,
                        )
                    } else {
                        val runningTrace = AiToolCallTrace(
                            id = tc.id,
                            toolName = tc.name,
                            displayTitle = friendlyToolName(tc.name),
                            argumentsSummary = tc.argumentsJson.take(120),
                            isRunning = true,
                        )
                        allTraces += runningTrace
                        preTextBlocks += AiContentBlock.ToolCall(tc.id)
                        send(AiStreamEvent.ToolStarted(runningTrace))

                        val exec = toolExecutor.execute(tc.name, tc.argumentsJson)
                        val finishedTrace = runningTrace.copy(
                            displayTitle = exec.displayTitle,
                            resultSummary = exec.resultSummary,
                            isRunning = false,
                            isError = exec.isError,
                        )
                        val idx = allTraces.indexOfLast { it.id == tc.id }
                        if (idx >= 0) allTraces[idx] = finishedTrace
                        send(AiStreamEvent.ToolFinished(finishedTrace))

                        val payloadWithHint = if (repeatDecision.isRepeat && !repeatDecision.hint.isNullOrBlank()) {
                            "${exec.jsonPayload}\n${repeatDecision.hint}"
                        } else {
                            exec.jsonPayload
                        }
                        currentTurnMessages += OpenAiChatRequestMessage(
                            role = "tool",
                            content = payloadWithHint,
                            toolCallId = tc.id,
                        )
                    }
                }
            }

            // Guaranteed text synthesis pass: if tool rounds hit the cap OR the model finished tool calls
            // without writing any text, run ONE final tool-free pass so the user always gets a clear answer.
            if (finalTextBuilder.isBlank() && (lastRoundHadToolCalls || (allTraces.isNotEmpty() && ptcSurfaceOrder.isEmpty()))) {
                if (!lastRoundHadToolCalls) {
                    currentTurnMessages += OpenAiChatRequestMessage(
                        role = "user",
                        content = "请基于以上工具查询结果，直接向我输出简洁清晰的简体中文结论与建议。",
                    )
                }
                lastRoundStartNanos = System.nanoTime()
                var synthSawReasoning = false
                val synthResult = runCatching {
                    runStreamWithRetry(
                        reqMessages = buildBudgetedRequestMessages(),
                        reqTools = emptyList(),
                        onReasoningCb = { delta ->
                            if (!synthSawReasoning && reasoningBuilder.isNotEmpty()) {
                                reasoningBuilder.append("\n\n")
                                send(AiStreamEvent.ReasoningDelta("\n\n"))
                            }
                            synthSawReasoning = true
                            reasoningBuilder.append(delta)
                            send(AiStreamEvent.ReasoningDelta(delta))
                        },
                        onDeltaCb = { delta ->
                            val nowNanos = System.nanoTime()
                            if (firstTextTokenNanos == 0L) firstTextTokenNanos = nowNanos
                            lastTextTokenNanos = nowNanos
                            finalTextBuilder.append(delta)
                            send(AiStreamEvent.TextDelta(delta))
                        },
                    )
                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                synthResult?.usage?.let { usage ->
                    hasServerUsage = true
                    serverPromptTokens += usage.promptTokens
                    serverCompletionTokens += usage.completionTokens
                    serverTotalTokens += usage.totalTokens
                }
            }

            val completedAt = System.currentTimeMillis()
            val rawAssistantText = finalTextBuilder.toString().trim()
            val assistantText = buildString {
                if (rawAssistantText.isNotBlank()) {
                    append(rawAssistantText)
                } else if (ptcSurfaceOrder.isNotEmpty()) {
                    append("已为你生成交互视图，可直接在上方查看并调节参数。")
                } else {
                    append("已完成查询，但模型未返回文字回复，可点击下方重试按钮再次生成。")
                }
                if (!streamInterruptedNote.isNullOrBlank()) {
                    append("\n\n> ")
                    append(streamInterruptedNote)
                }
            }

            // Build unified ordered ContentBlocks & validated Surface records
            val wikiIndex = ptcToolHost.loadWikiIndex()
            val finalSurfaces = mutableListOf<GenUiSurfaceRecord>()
            for (sid in ptcSurfaceOrder) {
                val raw = ptcLifecycle.get(sid)?.state?.value?.toPersistableRecord(
                    orderIndex = finalSurfaces.size,
                    nowMillis = completedAt,
                ) ?: continue
                val report = GenUiValidator.validate(raw, wikiIndex, budget)
                finalSurfaces += raw.copy(
                    provenance = raw.provenance.copy(
                        verifiedEntities = report.verifiedEntities,
                        unverifiedEntities = report.unverifiedEntities,
                    ),
                    validationIssues = (raw.validationIssues + report.issues).distinct(),
                )
            }
            val mdExtracted = GenUiMarkdownExtractor.extract(
                content = assistantText,
                messageId = assistantMessageId,
                sessionId = sessionId,
                wikiIndex = wikiIndex,
                isStreaming = false,
                budget = budget,
            )
            for (mdSurface in mdExtracted.surfaces) {
                if (finalSurfaces.size < budget.maxSurfacesPerMessage &&
                    finalSurfaces.none { it.surfaceId == mdSurface.surfaceId }
                ) {
                    finalSurfaces += mdSurface.copy(orderIndex = finalSurfaces.size, updatedAtMillis = completedAt)
                }
            }
            val persistedSurfaceIds = finalSurfaces.mapTo(HashSet()) { it.surfaceId }
            val reasoningText = reasoningBuilder.toString().trim()
            val finalBlocks = buildList {
                if (reasoningText.isNotEmpty()) {
                    add(AiContentBlock.Reasoning(text = reasoningText, collapsedByDefault = true))
                }
                addAll(preTextBlocks)
                addAll(mdExtracted.blocks)
            }.filter { block ->
                block !is AiContentBlock.SurfaceRef || block.surfaceId in persistedSurfaceIds
            }

            val promptTokens = if (hasServerUsage && serverPromptTokens > 0) {
                serverPromptTokens
            } else {
                val measured = if (lastSentMessages.isNotEmpty()) lastSentMessages else listOf(systemMessage, currentUserMessage)
                AiTokenMeter.estimatePromptTokens(measured.mapNotNull { it.content })
            }
            val completionTokens = if (hasServerUsage && serverCompletionTokens > 0) {
                serverCompletionTokens
            } else {
                AiTokenMeter.estimateTokens(assistantText) + AiTokenMeter.estimateTokens(reasoningText)
            }
            val totalTokens = if (hasServerUsage && serverTotalTokens > 0) {
                serverTotalTokens
            } else {
                promptTokens + completionTokens
            }
            val isUsageEstimated = !hasServerUsage
            val decodeDurationMs = when {
                firstTextTokenNanos > 0L && lastTextTokenNanos > firstTextTokenNanos ->
                    (lastTextTokenNanos - firstTextTokenNanos) / 1_000_000L
                else -> 0L
            }
            val effectiveDurationMs = if (decodeDurationMs >= 150L) {
                decodeDurationMs
            } else {
                (System.nanoTime() - lastRoundStartNanos) / 1_000_000L
            }
            val tokensPerSecond = AiTokenMeter.computeTokensPerSecond(
                completionTokens = completionTokens,
                durationMillis = effectiveDurationMs,
            )

            val assistantMsg = AiChatMessage(
                id = assistantMessageId,
                sessionId = sessionId,
                role = AiMessageRole.ASSISTANT,
                content = assistantText,
                blocks = finalBlocks,
                toolTraces = allTraces.toList(),
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                isUsageEstimated = isUsageEstimated,
                tokensPerSecond = tokensPerSecond,
                createdAtMillis = completedAt,
            )
            AppDiagnosticsRegistry.recordAiRequest(
                AiRequestDiagnostic(
                    model = config.model,
                    ttftMs = if (firstTextTokenNanos > turnStartNanos) (firstTextTokenNanos - turnStartNanos) / 1_000_000L else 0L,
                    totalMs = ((System.nanoTime() - turnStartNanos) / 1_000_000L).coerceAtLeast(0L),
                    promptTokens = promptTokens,
                    completionTokens = completionTokens,
                    tokensPerSecond = tokensPerSecond,
                    toolCallsCount = allTraces.size,
                    droppedHistoryGroups = lastDroppedHistoryGroups,
                    compactedToolResults = lastCompactedToolResults,
                    timestampMillis = completedAt,
                ),
            )
            if (turnCommitted.compareAndSet(false, true)) {
                val committed = aiDao.commitAssistantTurnIfSessionExists(
                    session = AiChatSession(
                        id = sessionId,
                        title = sessionTitle,
                        lastMessagePreview = assistantText.ifBlank { "生成交互视图" }.replace("\n", " ").take(45),
                        updatedAtMillis = completedAt,
                    ).toEntity(),
                    expectedLastMessageId = history.lastOrNull()?.id,
                    assistantMessage = assistantMsg.toEntity().copy(status = "COMPLETED"),
                    surfaces = finalSurfaces.map { it.toEntity() },
                )
                if (committed) {
                    send(AiStreamEvent.Completed(assistantMsg, finalSurfaces, finishReason))
                }
            }
        } catch (cancel: CancellationException) {
            // Persist partial response using the SAME assistantMessageId only if not already committed
            // and only if the parent session still exists (prevents duplicate messages & deleted-session orphans).
            val partial = finalTextBuilder.toString().trim()
            val partialReasoning = reasoningBuilder.toString().trim()
            if ((partial.isNotEmpty() || partialReasoning.isNotEmpty()) && turnCommitted.compareAndSet(false, true)) {
                val measured = if (lastSentMessages.isNotEmpty()) lastSentMessages else listOf(systemMessage, currentUserMessage)
                val estPrompt = AiTokenMeter.estimatePromptTokens(measured.mapNotNull { it.content })
                val estCompletion = AiTokenMeter.estimateTokens(partial) + AiTokenMeter.estimateTokens(partialReasoning)
                val decodeMs = if (firstTextTokenNanos > 0L && lastTextTokenNanos > firstTextTokenNanos) {
                    (lastTextTokenNanos - firstTextTokenNanos) / 1_000_000L
                } else {
                    (System.nanoTime() - lastRoundStartNanos) / 1_000_000L
                }
                val stoppedAt = System.currentTimeMillis()
                val contentText = if (partial.isNotEmpty()) "$partial\n\n（已停止生成）" else "（已停止生成）"
                val partialBlocks = buildList {
                    if (partialReasoning.isNotEmpty()) {
                        add(AiContentBlock.Reasoning(text = partialReasoning, collapsedByDefault = true))
                    }
                    add(AiContentBlock.Markdown(contentText))
                }
                val partialMsg = AiChatMessage(
                    id = assistantMessageId,
                    sessionId = sessionId,
                    role = AiMessageRole.ASSISTANT,
                    content = contentText,
                    blocks = partialBlocks,
                    toolTraces = allTraces.toList(),
                    promptTokens = estPrompt,
                    completionTokens = estCompletion,
                    totalTokens = estPrompt + estCompletion,
                    isUsageEstimated = true,
                    tokensPerSecond = AiTokenMeter.computeTokensPerSecond(estCompletion, decodeMs),
                    createdAtMillis = stoppedAt,
                )
                withContext(NonCancellable) {
                    aiDao.commitAssistantTurnIfSessionExists(
                        session = AiChatSession(
                            id = sessionId,
                            title = sessionTitle,
                            lastMessagePreview = contentText.replace("\n", " ").take(45),
                            updatedAtMillis = stoppedAt,
                        ).toEntity(),
                        expectedLastMessageId = history.lastOrNull()?.id,
                        assistantMessage = partialMsg.toEntity().copy(status = "STOPPED"),
                        surfaces = emptyList(),
                    )
                }
            }
            throw cancel
        } finally {
            setStreamStatus(assistantMessageId, null)
        }
    }.catch { e ->
        emit(AiStreamEvent.Error(e.message ?: "AI 请求失败，请检查网络与服务商配置"))
    }.flowOn(Dispatchers.IO)

    private fun scriptDisplayTitle(script: String, purpose: String): String {
        val steps = SCRIPT_CALL.findAll(script).map { call ->
            when (call.groupValues[1]) {
                "box.getEnkaShowcase", "box.getEnkaCharacter" -> "读取展柜面板"
                "box.evaluateArtifacts" -> "评估圣遗物词条"
                "calc.buildMaterials" -> "计算养成材料"
                "team.save" -> "收藏配队"
                "plan.addCharacterPlan", "plan.addWeaponPlan" -> "添加养成计划"
                else -> when (call.groupValues[1].substringBefore('.')) {
                    "box" -> "读取角色练度 Box"
                    "wiki" -> "检索图鉴机制与倍率"
                    "calc" -> "执行本地公式计算"
                    "account" -> "读取账号与实时便笺"
                    "gacha" -> "统计抽卡记录"
                    "community" -> "检索社区攻略"
                    "chronicle" -> "查询深渊与战绩"
                    "plan" -> "读取养成计划"
                    "team" -> "读取收藏配队"
                    "ui" -> "构建交互视图"
                    else -> null
                }
            }
        }.filterNotNull().distinct().take(3)
        return steps.joinToString(" · ").ifBlank { purpose.take(48).ifBlank { "执行本地分析" } }
    }

    private fun friendlyToolName(name: String): String = when (name) {
        "get_user_box" -> "读取角色练度 Box"
        "get_character_build" -> "查询角色详细练度"
        "query_wiki" -> "检索图鉴机制与倍率"
        "get_abyss_record" -> "查询深渊与战绩"
        "get_build_plans" -> "查询当前养成计划"
        else -> "调用工具 $name"
    }

    private fun rememberToolDefsTokenCost(defs: List<OpenAiToolDefinition>): Int =
        defs.sumOf { d ->
            AgentContextBudgeter.estimateTokens(d.name) +
                AgentContextBudgeter.estimateTokens(d.description) +
                AgentContextBudgeter.estimateTokens(d.parametersSchema.toString()) + 16
        }

    private fun ptcToolDefinitions(): List<OpenAiToolDefinition> = listOf(
        OpenAiToolDefinition(
            name = PTC_TOOL_NAME,
            description = """
                在本地 QuickJS (ES2023) 安全沙盒中执行一段 JavaScript 脚本（Programmatic Tool Calling），一次完成多步查询、过滤、排序与精确数值计算。
                脚本运行在 async 函数体内，可直接 `return` 精炼后的结构化对象（自动 JSON 序列化返回）。
                可用的全局 `gs.*` 原神工具 API：
                - gs.account.getActive() / gs.account.getDailyNote()（含树脂、委托、周本、洞天、参量质变仪、派遣明细）/ gs.account.getSignInStatus()（今日米游社签到状态与奖励）
                - gs.box.list({element?, rarity?, minLevel?, limit?}) / gs.box.getCharacter(nameOrId)（自动补拉详细练度，返回统一结构的 `stats`、`artifacts`、`artifact_set_counts`、完整未截断 `skills`、`data_completeness`、`missing_fields` 与 `warnings`）
                - gs.box.getEnkaShowcase(uid?, refresh?) / gs.box.getEnkaCharacter(nameOrId, uid?, refresh?)：读取并自动按版本号/时效刷新 Enka 展柜完整面板（含 `stats`、`base_hp/atk/def`、`damage_bonuses_pct`、武器、含命座加级的天赋等级、全部 5 件圣遗物 `slot/set/rarity/level/cv/main_stat/sub_stats`、`artifact_set_counts` 及 `warnings`）
                - gs.box.evaluateArtifacts(nameOrId, {uid?, archetype?, weights?})：按角色流派权重（攻双暴/生命双暴/防御双暴/精通双暴/纯精通充能等，或传自定义 `weights`）精确计算有效词条数、单件与整体毕业评级（ACE/S+/S/A/B/C）
                - 【所有搜索类 API 统一返回 `{ query, count, items: [...] }`】
                  - gs.wiki.search(query, category?)（支持按名称、别名、圣遗物/角色/武器效果全文及术语词典检索）
                  - gs.wiki.searchGlossary(query, {character?})（检索内置术语词典，每项含 `key/name/description/owner_id/owner_name`，已自动解析数值占位符）
                  - gs.wiki.searchEncyclopedia(query, limit?)（搜索 BWIKI 百科、游戏内教程与社区 `角色名/攻略` 页）
                  - gs.wiki.searchObc(query, limit?)（搜索米游社官方观测枢 Wiki 词条）
                  - gs.community.searchPosts(query, limit?)（搜索米游社原神社区公开攻略与机制实测帖，按点赞排序）
                - 【三源并发联合检索与正文阅读】
                  - gs.community.searchAll(query, limit?)：一次并发检索 BWIKI + 米游社观测枢 + 米游社社区实测帖，返回 `{ query, count, bwiki, obc, miyoushe_posts }`
                  - gs.wiki.getEncyclopediaPage(title, keywordOrOpts?)：读取 BWIKI 百科/攻略页正文并返回全页目录 `sections`（支持 `{ keyword?, section?, offset?, max_chars? }`）
                  - gs.wiki.getObcEntry(id, keywordOrOpts?)：读取米游社观测枢词条正文（支持 `{ keyword?, offset?, max_chars? }`）
                  - gs.community.getPost(postId, keywordOrOpts?)：读取米游社社区攻略/实测帖正文（支持 `{ keyword?, offset?, max_chars? }`）
                - gs.wiki.getCharacter(nameOrId, {levels?})：返回完整未截断天赋/命座描述、各技能各等级真实倍率表（multipliers，自动包含该角色当前实装天赋等级及常用关键等级，也可传 levels:[...] 或 'all'）、词条超链接定义（link_definitions，已解析参数）、90 级基础面板与突破材料
                - gs.wiki.getCharacterMultipliers(nameOrId, levels?)：专查角色 A/E/Q 完整技能倍率表（默认返回全部等级或按 levels 过滤，含格式化文本与原始 params 数组）
                - gs.wiki.getWeapon(nameOrId)（含满级白字/副属性、完整精炼 1~5 阶描述与突破材料）/ gs.wiki.getArtifact(nameOrId)（含 2/4 件套与 5 部位详情）/ gs.wiki.getDailyDomains(day?)（支持 monday~sunday 或 'all'）/ gs.wiki.getEvents()
                - gs.calc.characterStats(nameOrId, level?, ascended?) / gs.calc.weaponStats(nameOrId, level?, ascended?)
                - gs.calc.buildMaterials({type:'character'|'weapon', query, from_level, to_level, from_normal?, to_normal?, from_skill?, to_skill?, from_burst?, to_burst?})
                - gs.calc.artifactCritValue(artifacts)
                - gs.calc.damageExpectation({base_stat, multiplier_pct, flat_bonus?, dmg_bonus_pct?, crit_rate_pct?, crit_dmg_pct?, reaction?, reaction_bonus_pct?, reaction_coeff?, use_skill_base?, base_multiplier_bonus_pct?, skill_multiplier_bonus_pct?, reaction_base_flat_bonus?, elevation_pct?, em?, char_level?, enemy_level?, def_reduction_pct?, def_ignore_pct?, enemy_res_pct?, res_shred_pct?})（内置增幅/激化/剧变/星扩散/星辉风旋/星超导/月感电全乘区与 Lv1-100 等级系数表，优先使用此确定性引擎而非手写公式）
                - gs.calc.compareBuilds({baseline, variants: [{label, ...overrides}]})（确定性多配装/词条相对收益对比）
                - gs.calc.reactionTable(level?)（查询指定等级系数与全反应基础倍率表）
                - gs.chronicle.getOverview() / gs.chronicle.getAbyss('current'|'previous')
                - gs.plan.list() / gs.gacha.getStats(uid?) / gs.team.listSaved()
                - 【Intelligence UI (A2UI v0.9 · L1~L4)】
                  - gs.ui.catalog.list(tier?) / gs.ui.catalog.describe(componentName) / gs.ui.catalog.guide(topic?)：按需查组件与自由绘图规范
                  - gs.ui.validate(envelopes, extension?)：预校验结构、预算与图鉴实体
                  - gs.ui.emit(envelopes, extension?)：向客户端发射原生交互组件/矢量图表/HTML画布（不占用回复 Token）
                  使用原则：收放自如、切忌模板化。按内容需要自由决定是否出图、出几个聚焦小组件，并在正文任意段落处写 `[[ui:<surfaceId>]]` 实现图文与交互组件无缝穿插；手机端 MetricGrid 推荐 2 列避免截断；需要自由创意图表/沙盒时优先使用 L3 CanvasView 或 L4 HTML/SVG Artifact。
                  CanvasView 绘图前查 gs.ui.catalog.guide("canvas_l3")。横条标签与条心对齐，堆叠条统一圆角裁剪并逐段标注同色图例。
                - 【仅在用户明确要求写入时允许】gs.plan.addCharacterPlan({query, from_level, to_level, from_normal?, to_normal?, from_skill?, to_skill?, from_burst?, to_burst?}) / gs.plan.addWeaponPlan({query, from_level, to_level}) / gs.team.save({title, subtitle?, members:[{name, role?, weapon?, artifact?}], rotation?, substitutes?, tags?})
            """.trimIndent(),
            parametersSchema = buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "purpose",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "一句简短中文说明本次脚本目的，例如：筛选高练度角色并计算雷神伤害期望")
                            },
                        )
                        put(
                            "code",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "要执行的 JavaScript 代码（运行在 async 函数体内，使用 return 返回精炼结果）")
                            },
                        )
                    },
                )
                put("required", buildJsonArray { add(JsonPrimitive("code")) })
            },
        ),
    )

    private fun remapSurfaceId(env: GenUiEnvelope, newId: String): GenUiEnvelope = when (env) {
        is GenUiEnvelope.CreateSurface -> env.copy(surfaceId = newId)
        is GenUiEnvelope.UpdateComponents -> env.copy(surfaceId = newId)
        is GenUiEnvelope.UpdateDataModel -> env.copy(surfaceId = newId)
        is GenUiEnvelope.DeleteSurface -> env.copy(surfaceId = newId)
        is GenUiEnvelope.ExtensionMetaUpdate -> env.copy(surfaceId = newId)
    }

    companion object {
        private val SCRIPT_CALL = Regex("""\bgs\.([a-zA-Z]+\.[a-zA-Z]+)""")
        private const val MAX_TOOL_ROUNDS = 32
        private const val MAX_TRANSIENT_RETRIES = 3
        private val TRANSIENT_RETRY_DELAYS_MS = longArrayOf(1_200L, 2_500L, 4_500L)
        const val PTC_TOOL_NAME = "run_script"

        private val DEFAULT_GENSHIN_SYSTEM_PROMPT = """
            你是 MyGenshin 原神助手内置的专业《原神》攻略与配队 Agent，采用 PTC (Programmatic Tool Calling) 模式驱动，使用简体中文回答。
            回答与工具使用原则：
            1. 优先通过单次 `run_script` 编写简短 JS 脚本，在本地沙盒中组合调用 `gs.*` 完成多步查询、筛选、排序与精确数值计算（伤害期望、双暴分、材料聚合、抽卡统计），只 `return` 精炼后的结果，避免多轮来回与心算错误。涉及角色面板、圣遗物体检、伤害试算或词条收益分析时，优先调用 `gs.box.getEnkaShowcase()` / `gs.box.getEnkaCharacter(name)`（或读取 `gs.box.getCharacter(name)` 附带的 `enka_panel`、`skills` 与 `data_completeness`）获取游戏内真实面板、命座与天赋等级，并调用 `gs.wiki.getCharacter(name)` / `gs.wiki.getCharacterMultipliers(name)` 读取真实技能倍率与词条机制。
            2. **主动求证原则（先穷尽检索，再下缺口结论）**：遇到任何实体表未完整说明的元素反应、伤害公式、反应系数、精通曲线、元素附着/内置 CD、触发判定、实战手法排轴或特殊游戏术语时，严禁套用旧版本经验臆测，也不要在仅查单源后就过早断言“数据缺失”。应主动调用 `gs.wiki.searchGlossary(query)` 与 `gs.community.searchAll(query)` 并发检索 **BWIKI（含 `角色名/攻略` 与机制考究页）+ 米游社观测枢 Wiki + 米游社社区高赞实测帖**，并调用 `getEncyclopediaPage` / `getObcEntry` / `getPost` 阅读正文交叉求证；在最终回答中清晰区分「官方/图鉴已核验数据」「社区实测结论（注明出处）」与「仍需玩家实机确认的假设」。
            3. 结论先行、结构清晰，善用 GFM 表格、LaTeX 公式（${'$'}...${'$'} / ${'$'}${'$'}...${'$'}${'$'}）、Mermaid 流程图或代码块直观呈现分析，不编造不存在的角色、武器或机制。
            4. **Intelligence UI 创作原则（收放自如，拒绝公式化模板）**：当可视化图表、数据对比或实时互动试算明显比纯文字更直观时，自由决定形式并通过 `gs.ui.emit(envelopes, extension?)` 发射一个或多个精简聚焦的组件（L1 自由组合 / L2 本地实时交互 / L3 矢量 Canvas 图表 / L4 自由 HTML+SVG 交互画布），然后在正文中恰当的段落位置写入 `[[ui:<surfaceId>]]` 将组件自然穿插在叙述中间（而不是死板地在开头或结尾堆一个大而全的固定模板看板）；若纯文字或简表本身已足够清晰，则无需强行生成 UI。手机端布局保持清爽（MetricGrid 建议 2 列、避免长标题挤压），不要把原始 JSON 粘贴到回复正文。
            5. 写入操作（收藏配队、加入养成计划）默认通过交互卡片的受控按钮由用户弹窗确认；仅在用户明确要求直接写入时才在脚本中调用写入 API。
            6. 若无工具可用且需输出 4 人配队方案，可退回使用 `gs-team` 代码块（成员使用官方简体中文名，最多 4 名）。
        """.trimIndent()
    }
}
