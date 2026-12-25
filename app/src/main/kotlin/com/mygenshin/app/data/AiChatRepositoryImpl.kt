package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.database.security.SecureCredentialStore
import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiChatRepository
import com.mygenshin.core.model.AiChatSession
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiModelMetadataCatalog
import com.mygenshin.core.model.AiStreamEvent
import com.mygenshin.core.model.AiTeamSuggestion
import com.mygenshin.core.model.AiTokenMeter
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.SavedTeamPlan
import com.mygenshin.core.network.OpenAiChatRequestMessage
import com.mygenshin.core.network.OpenAiHttpException
import com.mygenshin.core.network.OpenAiStreamClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class AiChatRepositoryImpl(
    private val aiDao: AiDao,
    private val credentialStore: SecureCredentialStore,
    private val streamClient: OpenAiStreamClient,
    private val toolExecutor: LocalGenshinToolExecutor,
) : AiChatRepository {

    override fun observeSessions(): Flow<List<AiChatSession>> =
        aiDao.observeSessions().map { list -> list.map { it.toDomain() } }

    override fun observeMessages(sessionId: String): Flow<List<AiChatMessage>> =
        aiDao.observeMessages(sessionId).map { list -> list.map { it.toDomain() } }

    override fun observeSavedTeams(): Flow<List<SavedTeamPlan>> =
        aiDao.observeSavedTeams().map { list -> list.map { it.toDomain() } }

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
    ): Flow<AiStreamEvent> = flow {
        val config = aiDao.getActiveConfig()?.toDomain()
        if (config == null) {
            emit(AiStreamEvent.Error("请先在「我的 → AI 服务商配置」中添加并启用一个 OpenAI 兼容模型配置"))
            return@flow
        }
        val apiKey = credentialStore.loadAiApiKey(config.id).orEmpty()
        if (apiKey.isBlank() && !AiModelMetadataCatalog.isLocalEndpoint(config.baseUrl)) {
            emit(AiStreamEvent.Error("当前配置「${config.name}」尚未填写 API Key，请前往 AI 服务商配置补充"))
            return@flow
        }

        val now = System.currentTimeMillis()
        val existingSession = aiDao.getSession(sessionId)?.toDomain()
        val sessionTitle = if (existingSession == null || existingSession.title == "新对话") {
            userText.trim().take(18).ifBlank { "原神问答" }
        } else {
            existingSession.title
        }

        val userMessage = AiChatMessage(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = AiMessageRole.USER,
            content = userText,
            contextLabels = contextChips.map { it.label },
            createdAtMillis = now,
        )
        aiDao.upsertSession(
            AiChatSession(
                id = sessionId,
                title = sessionTitle,
                lastMessagePreview = userText.take(40),
                updatedAtMillis = now,
            ).toEntity(),
        )
        aiDao.upsertMessage(userMessage.toEntity())

        // Build conversation history (keep recent 14 messages to control token budget)
        val history = aiDao.getMessages(sessionId).map { it.toDomain() }.takeLast(14)
        val attachedContext = toolExecutor.buildAttachedContextSummary(contextChips)

        val systemPrompt = buildString {
            append(DEFAULT_GENSHIN_SYSTEM_PROMPT)
            if (config.customSystemPrompt.isNotBlank()) {
                append("\n\n用户附加偏好：\n")
                append(config.customSystemPrompt.trim())
            }
            if (attachedContext.isNotBlank()) {
                append("\n\n以下是本次用户主动附加的账号本地数据上下文（请优先基于这些真实数据作答）：\n")
                append(attachedContext)
            }
        }

        val apiMessages = mutableListOf<OpenAiChatRequestMessage>()
        apiMessages += OpenAiChatRequestMessage(role = "system", content = systemPrompt)
        for (msg in history) {
            val role = when (msg.role) {
                AiMessageRole.USER -> "user"
                AiMessageRole.ASSISTANT -> "assistant"
                AiMessageRole.SYSTEM -> "system"
            }
            apiMessages += OpenAiChatRequestMessage(role = role, content = msg.content)
        }

        val allTraces = mutableListOf<AiToolCallTrace>()
        val finalTextBuilder = StringBuilder()
        var useTools = config.enableToolCalling
        var includeUsage = true
        val toolDefs = if (useTools) toolExecutor.toolDefinitions() else emptyList()

        var serverPromptTokens = 0
        var serverCompletionTokens = 0
        var serverTotalTokens = 0
        var hasServerUsage = false

        var firstTextTokenNanos = 0L
        var lastTextTokenNanos = 0L
        var lastMetricsEmitNanos = 0L
        var lastRoundStartNanos = System.nanoTime()

        try {
            var round = 0
            while (round < MAX_TOOL_ROUNDS) {
                round++
                lastRoundStartNanos = System.nanoTime()
                val onDelta: suspend (String) -> Unit = { delta ->
                    val nowNanos = System.nanoTime()
                    if (firstTextTokenNanos == 0L) {
                        firstTextTokenNanos = nowNanos
                    }
                    lastTextTokenNanos = nowNanos
                    finalTextBuilder.append(delta)
                    emit(AiStreamEvent.TextDelta(delta))
                    if (nowNanos - lastMetricsEmitNanos >= 180_000_000L) {
                        lastMetricsEmitNanos = nowNanos
                        val estComp = AiTokenMeter.estimateTokens(finalTextBuilder.toString())
                        val elapsedMs = (nowNanos - firstTextTokenNanos) / 1_000_000L
                        val liveTps = AiTokenMeter.computeTokensPerSecond(
                            completionTokens = estComp,
                            durationMillis = if (elapsedMs >= 150L) elapsedMs else (nowNanos - lastRoundStartNanos) / 1_000_000L,
                        )
                        emit(
                            AiStreamEvent.MetricsUpdate(
                                completionTokens = estComp,
                                tokensPerSecond = liveTps,
                                isEstimated = true,
                            ),
                        )
                    }
                }
                val roundResult = try {
                    streamClient.streamChatCompletion(
                        baseUrl = config.baseUrl,
                        apiKey = apiKey,
                        model = config.model,
                        temperature = config.temperature,
                        messages = apiMessages,
                        tools = if (useTools) toolDefs else emptyList(),
                        maxOutputTokens = config.maxOutputTokens,
                        supportsReasoning = config.supportsReasoning,
                        sessionId = sessionId,
                        includeUsage = includeUsage,
                        onTextDelta = onDelta,
                    )
                } catch (httpErr: OpenAiHttpException) {
                    // Graceful fallback if provider rejects stream_options or tools parameter (HTTP 400)
                    if (httpErr.statusCode == 400 && round == 1 && (includeUsage || useTools)) {
                        val mentionsStreamOptions = httpErr.message.contains("stream_options", ignoreCase = true)
                        if (mentionsStreamOptions && includeUsage) {
                            includeUsage = false
                        } else {
                            includeUsage = false
                            useTools = false
                        }
                        lastRoundStartNanos = System.nanoTime()
                        streamClient.streamChatCompletion(
                            baseUrl = config.baseUrl,
                            apiKey = apiKey,
                            model = config.model,
                            temperature = config.temperature,
                            messages = apiMessages,
                            tools = if (useTools) toolDefs else emptyList(),
                            maxOutputTokens = config.maxOutputTokens,
                            supportsReasoning = config.supportsReasoning,
                            sessionId = sessionId,
                            includeUsage = includeUsage,
                            onTextDelta = onDelta,
                        )
                    } else {
                        throw httpErr
                    }
                }

                roundResult.usage?.let { usage ->
                    hasServerUsage = true
                    serverPromptTokens += usage.promptTokens
                    serverCompletionTokens += usage.completionTokens
                    serverTotalTokens += usage.totalTokens
                }

                if (roundResult.toolCalls.isEmpty()) {
                    break
                }

                apiMessages += OpenAiChatRequestMessage(
                    role = "assistant",
                    content = roundResult.content.takeIf { it.isNotEmpty() },
                    toolCalls = roundResult.toolCalls,
                )

                for (tc in roundResult.toolCalls) {
                    val runningTrace = AiToolCallTrace(
                        id = tc.id,
                        toolName = tc.name,
                        displayTitle = friendlyToolName(tc.name),
                        argumentsSummary = tc.argumentsJson.take(120),
                        isRunning = true,
                    )
                    allTraces += runningTrace
                    emit(AiStreamEvent.ToolStarted(runningTrace))

                    val exec = toolExecutor.execute(tc.name, tc.argumentsJson)
                    val finishedTrace = runningTrace.copy(
                        displayTitle = exec.displayTitle,
                        resultSummary = exec.resultSummary,
                        isRunning = false,
                        isError = exec.isError,
                    )
                    val idx = allTraces.indexOfLast { it.id == tc.id }
                    if (idx >= 0) allTraces[idx] = finishedTrace
                    emit(AiStreamEvent.ToolFinished(finishedTrace))

                    apiMessages += OpenAiChatRequestMessage(
                        role = "tool",
                        content = exec.jsonPayload,
                        toolCallId = tc.id,
                    )
                }
            }

            val completedAt = System.currentTimeMillis()
            val assistantText = finalTextBuilder.toString().ifBlank { "已完成查询，但模型未返回文字回复。" }
            val promptTokens = if (hasServerUsage && serverPromptTokens > 0) {
                serverPromptTokens
            } else {
                AiTokenMeter.estimatePromptTokens(apiMessages.mapNotNull { it.content })
            }
            val completionTokens = if (hasServerUsage && serverCompletionTokens > 0) {
                serverCompletionTokens
            } else {
                AiTokenMeter.estimateTokens(assistantText)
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
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = AiMessageRole.ASSISTANT,
                content = assistantText,
                toolTraces = allTraces.toList(),
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                isUsageEstimated = isUsageEstimated,
                tokensPerSecond = tokensPerSecond,
                createdAtMillis = completedAt,
            )
            aiDao.upsertMessage(assistantMsg.toEntity())
            aiDao.upsertSession(
                AiChatSession(
                    id = sessionId,
                    title = sessionTitle,
                    lastMessagePreview = assistantText.replace("\n", " ").take(45),
                    updatedAtMillis = completedAt,
                ).toEntity(),
            )
            emit(AiStreamEvent.Completed(assistantMsg))
        } catch (cancel: CancellationException) {
            // Persist partial response if user manually stopped generation mid-stream
            val partial = finalTextBuilder.toString().trim()
            if (partial.isNotEmpty()) {
                val estPrompt = AiTokenMeter.estimatePromptTokens(apiMessages.mapNotNull { it.content })
                val estCompletion = AiTokenMeter.estimateTokens(partial)
                val decodeMs = if (firstTextTokenNanos > 0L && lastTextTokenNanos > firstTextTokenNanos) {
                    (lastTextTokenNanos - firstTextTokenNanos) / 1_000_000L
                } else {
                    (System.nanoTime() - lastRoundStartNanos) / 1_000_000L
                }
                val partialMsg = AiChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    role = AiMessageRole.ASSISTANT,
                    content = "$partial\n\n（已停止生成）",
                    toolTraces = allTraces.toList(),
                    promptTokens = estPrompt,
                    completionTokens = estCompletion,
                    totalTokens = estPrompt + estCompletion,
                    isUsageEstimated = true,
                    tokensPerSecond = AiTokenMeter.computeTokensPerSecond(estCompletion, decodeMs),
                    createdAtMillis = System.currentTimeMillis(),
                )
                withContext(NonCancellable) {
                    aiDao.upsertMessage(partialMsg.toEntity())
                }
            }
            throw cancel
        }
    }.catch { e ->
        emit(AiStreamEvent.Error(e.message ?: "AI 请求失败，请检查网络与服务商配置"))
    }.flowOn(Dispatchers.IO)

    private fun friendlyToolName(name: String): String = when (name) {
        "get_user_box" -> "查询我的角色 Box"
        "get_character_build" -> "查询角色详细练度"
        "query_wiki" -> "查询本地原神图鉴"
        "get_abyss_record" -> "查询深渊与战绩"
        "get_build_plans" -> "查询当前养成计划"
        else -> "调用工具 $name"
    }

    companion object {
        private const val MAX_TOOL_ROUNDS = 4

        private val DEFAULT_GENSHIN_SYSTEM_PROMPT = """
            你是 MyGenshin 原神助手内置的专业《原神》攻略与配队顾问，使用简体中文回答。
            回答原则：
            1. 结论先行、结构清晰、克制精炼，不编造不存在的角色、武器或机制。需要确认玩家练度、Box、深渊、养成计划或图鉴信息时，优先调用可用工具核实。
            2. 每当你给出具体的 4 人配队方案时，请额外输出一个如下格式的代码块，客户端会将其渲染为可交互的配队卡片：
            ```gs-team
            {
              "title": "队伍名称",
              "subtitle": "一句话核心思路",
              "members": [
                {"name": "角色正式中文名", "role": "定位(如主C/副C/增伤/生存)", "weapon": "推荐武器", "artifact": "推荐圣遗物套装"}
              ],
              "rotation": "简明输出手法（如 雷神E -> 班尼特Q -> 香菱QE -> 行秋QE -> 雷神Q站场）",
              "substitutes": "可选下位替代说明",
              "tags": ["标签1", "标签2"]
            }
            ```
            3. `members` 中请务必使用官方简体中文角色名，最多 4 名。
        """.trimIndent()
    }
}
