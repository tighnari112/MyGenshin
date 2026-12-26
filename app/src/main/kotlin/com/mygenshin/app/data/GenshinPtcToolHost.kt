package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.protocol.A2uiProtocolAdapter
import com.mygenshin.core.genui.state.SurfaceLifecycleManager
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.EnkaRepository
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiProvenanceSource
import com.mygenshin.core.model.GenUiTier
import com.mygenshin.core.model.GenUiValidationSeverity
import com.mygenshin.core.model.GenshinStatCalculator
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.ResinEstimator
import com.mygenshin.core.model.SavedTeamPlan
import com.mygenshin.core.model.TalentLevelData
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.UigfGachaParser
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.WikiLinkDefinition
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.network.BwikiApiClient
import com.mygenshin.core.network.MiyousheCommunityClient
import com.mygenshin.core.network.SnapMetadataApiClient
import com.mygenshin.core.ptc.GsPtcCalculators
import com.mygenshin.core.ptc.GsPtcWritePolicy
import com.mygenshin.core.ptc.PtcHostToolOutcome
import com.mygenshin.core.ptc.PtcToolBridge
import com.mygenshin.core.ptc.PtcWriteAuthorization
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.round

/**
 * Host implementation backing the `gs.*` SDK inside the QuickJS-NG PTC sandbox.
 *
 * All local credentials (Cookies, STokens, API Keys) are strictly inaccessible from this host.
 * Write methods (`plan.addCharacterPlan`, `plan.addWeaponPlan`, `team.save`) are only permitted
 * when the corresponding scope is explicitly unlocked for the current user turn via [GsPtcWritePolicy].
 */
class GenshinPtcToolHost(
    private val accountDao: AccountDao,
    private val playerCacheDao: PlayerCacheDao,
    private val wikiDao: WikiDao,
    private val buildPlanDao: BuildPlanDao,
    private val gachaDao: GachaDao,
    private val enkaDao: EnkaDao,
    private val aiDao: AiDao,
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
    private val enkaRepository: EnkaRepository,
    private val playerDataRepository: PlayerDataRepository,
    private val snapClient: SnapMetadataApiClient = SnapMetadataApiClient(),
    private val bwikiClient: BwikiApiClient = BwikiApiClient(),
    private val communityClient: MiyousheCommunityClient = MiyousheCommunityClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun loadWikiIndex(): GenUiWikiIndex = GenUiWikiIndex(
        characters = wikiDao.observeCharacters().first().map { it.toDomain() },
        weapons = wikiDao.observeWeapons().first().map { it.toDomain() },
    )

    private class Turn(
        val acc: MiyousheAccount?,
        val enka: EnkaProfileResolver,
        val authorization: PtcWriteAuthorization,
    )

    // A legacy Boolean carries neither tool scope nor overwrite intent. Fail closed.
    @Suppress("UNUSED_PARAMETER")
    suspend fun createBridge(
        allowWrite: Boolean,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
        onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit = { _, _ -> },
    ): PtcToolBridge = createBridge(GsPtcWritePolicy.authorize(""), budget, onUiEnvelope)

    suspend fun createBridge(
        authorization: PtcWriteAuthorization,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
        onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit = { _, _ -> },
    ): PtcToolBridge {
        val account = accountDao.getActiveAccount()?.toDomain()
        val enka = EnkaProfileResolver(enkaDao, account?.activeGameUid, enkaRepository::fetchShowcase)
        return Turn(account, enka, authorization).bridge(budget, onUiEnvelope)
    }

    private fun Turn.bridge(
        budget: GenUiBudgetConfig,
        onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit,
    ): PtcToolBridge = object : PtcToolBridge {
        private val hostRecordedSources = LinkedHashSet<GenUiProvenanceSource>()

        override suspend fun invoke(toolName: String, argsJson: String): PtcHostToolOutcome {
            val args = runCatching { json.parseToJsonElement(argsJson).jsonObject }.getOrNull()
            if (GsPtcWritePolicy.isWriteTool(toolName) && !authorization.allows(toolName)) {
                return PtcHostToolOutcome(
                    jsonResult = buildJsonObject {
                        put(
                            "__ptc_error",
                            "写入被拒绝：用户本次对话未明确要求写入本地数据。请保持只读，改用 gs.ui.emit() 输出交互卡片由用户手动确认写入。",
                        )
                    }.toString(),
                    summary = "已拦截未授权写入 ($toolName)",
                    isWrite = true,
                    isError = true,
                )
            }
            if (toolName.startsWith("ui.")) {
                return dispatchUiTool(toolName, args, hostRecordedSources, budget, onUiEnvelope)
            }
            val outcome = dispatch(toolName, args)
            if (!outcome.isError) {
                when {
                    toolName.startsWith("calc.") -> hostRecordedSources += GenUiProvenanceSource.DETERMINISTIC_COMPUTED
                    toolName.startsWith("account.") ||
                        toolName.startsWith("box.") ||
                        toolName.startsWith("wiki.") ||
                        toolName.startsWith("community.") ||
                        toolName.startsWith("chronicle.") ||
                        toolName == "plan.list" ||
                        toolName == "gacha.getStats" ||
                        toolName == "team.listSaved" -> hostRecordedSources += GenUiProvenanceSource.REAL_DB_DATA
                }
            }
            return outcome
        }
    }

    private suspend fun dispatchUiTool(
        toolName: String,
        args: JsonObject?,
        hostRecordedSources: Set<GenUiProvenanceSource>,
        budget: GenUiBudgetConfig,
        onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit,
    ): PtcHostToolOutcome = when (toolName) {
        "ui.catalog.list" -> {
            val tierRaw = args.str("tier").uppercase()
            val tierFilter = runCatching { GenUiTier.valueOf(tierRaw) }.getOrNull()
            val catalogJson = GenUiCatalogRegistry.listAsJson(tierFilter).toString()
            PtcHostToolOutcome(catalogJson, "查询组件目录")
        }
        "ui.catalog.describe" -> {
            val comp = args.str("component", "name")
            val descJson = GenUiCatalogRegistry.describeAsJson(comp).toString()
            PtcHostToolOutcome(descJson, "查询组件规范：$comp")
        }
        "ui.catalog.guide" -> {
            val topic = args.str("topic").ifBlank { "overview" }
            val guideJson = buildUiSkillGuide(topic).toString()
            PtcHostToolOutcome(guideJson, "读取 GenUI Skill 指南：$topic")
        }
        "ui.validate" -> {
            val (envelopes, issues, summary) = parseAndValidateUiArgs(args, budget)
            val hasErrors = issues.any { it.severity == GenUiValidationSeverity.ERROR }
            val receipt = buildJsonObject {
                put("valid", !hasErrors && envelopes.isNotEmpty())
                put("envelope_count", envelopes.size)
                put(
                    "issues",
                    buildJsonArray {
                        issues.take(12).forEach { i ->
                            add(
                                buildJsonObject {
                                    put("code", i.code)
                                    put("severity", i.severity.name)
                                    put("path", i.path)
                                    put("message", i.message)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(receipt, summary, isError = hasErrors)
        }
        "ui.emit" -> {
            val (envelopes, issues, _, verifiedEntities, unverifiedEntities) = parseAndValidateUiArgs(args, budget)
            val errors = issues.filter { it.severity == GenUiValidationSeverity.ERROR }
            if (envelopes.isEmpty() || errors.isNotEmpty()) {
                val errPayload = buildJsonObject {
                    put("ok", false)
                    put(
                        "errors",
                        buildJsonArray {
                            if (envelopes.isEmpty()) add(JsonPrimitive("未解析到有效的 A2UI v0.9 信封"))
                            errors.forEach { add(JsonPrimitive("[${it.code}] ${it.message}")) }
                        },
                    )
                }.toString()
                PtcHostToolOutcome(errPayload, "UI 校验未通过", isError = true)
            } else {
                // Host-recorded provenance: never blindly trust LLM self-claims
                val effectiveSources = if (hostRecordedSources.isEmpty()) {
                    setOf(GenUiProvenanceSource.MODEL_ASSUMED)
                } else {
                    hostRecordedSources.toSet()
                }
                val provenance = GenUiProvenanceRecord(
                    sources = effectiveSources,
                    verifiedEntities = verifiedEntities,
                    unverifiedEntities = unverifiedEntities,
                    recordedByHost = true,
                )
                val emittedIds = LinkedHashSet<String>()
                for (env in envelopes) {
                    emittedIds += env.surfaceId
                    onUiEnvelope(env, provenance)
                }
                val warnings = issues.filter { it.severity == GenUiValidationSeverity.WARNING }
                val receipt = buildJsonObject {
                    put("ok", true)
                    put("emitted_surfaces", buildJsonArray { emittedIds.forEach { add(JsonPrimitive(it)) } })
                    put("provenance", provenance.displayLabel)
                    if (warnings.isNotEmpty()) {
                        put(
                            "warnings",
                            buildJsonArray { warnings.take(8).forEach { add(JsonPrimitive("[${it.code}] ${it.message}")) } },
                        )
                    }
                }.toString()
                PtcHostToolOutcome(receipt, "已发送 ${emittedIds.size} 个交互视图")
            }
        }
        else -> PtcHostToolOutcome(
            jsonResult = buildJsonObject { put("__ptc_error", "未知 UI 工具: $toolName") }.toString(),
            summary = "未知工具 $toolName",
            isError = true,
        )
    }

    private fun buildUiSkillGuide(topic: String): JsonObject = when (topic.lowercase()) {
        "reactive_l2", "l2" -> buildJsonObject {
            put("topic", "reactive_l2")
            put("summary", "使用通用控件(Slider/Switch/ChoicePicker/Stepper/MetricGrid/CanvasView) + 独立 extension.logic 实现本地零延迟响应式计算")
            put("minimalTemplate", """gs.ui.emit([{version:'v0.9',createSurface:{surfaceId:'calc',catalogId:'mygenshin://catalog/v1'}},{version:'v0.9',updateComponents:{surfaceId:'calc',components:[{id:'root',component:'Card',title:'动态试算',children:['s1','m1']},{id:'s1',component:'Slider',label:'暴击率',valuePath:'/inputs/cr',min:5,max:100,step:1,unit:'%'},{id:'m1',component:'MetricGrid',columns:2,items:[{label:'期望',value:{path:'/computed/expText'}}]}]}},{version:'v0.9',updateDataModel:{surfaceId:'calc',path:'',value:{inputs:{cr:70},computed:{expText:'--'}}}}],{surfaceId:'calc',tier:'L2',logic:{entry:'compute',script:'function compute(s){var cr=Math.min(100,s.inputs.cr)/100;return {expText:String(Math.round(10000*(1+cr*1.5)))};}'}})""")
            put("rules", buildJsonArray {
                add(JsonPrimitive("所有输入控件使用 valuePath（如 '/inputs/critRate'）双向绑定 Data Model"))
                add(JsonPrimitive("extension 独立作为 gs.ui.emit 第二参数传入，绝不混入 createSurface 内部"))
                add(JsonPrimitive("UI Runtime 无特权 API（禁止调用 gs.*），单次执行 < 60ms，返回扁平对象会自动写入 /computed/*"))
            })
        }
        "canvas_l3", "l3" -> buildJsonObject {
            put("topic", "canvas_l3")
            put("summary", "使用 CanvasView 原生 Compose 2D 矢量图元与数据绑定绘制动态图表")
            put("rules", buildJsonArray {
                add(JsonPrimitive("viewport: {width, height} + 可选 coordinateMapping: {domainX:[min,max], domainY:[min,max]}"))
                add(JsonPrimitive("支持 path(d)/line/rect/roundRect/circle/arc/polygon/text/group(transform/clip/forEach)"))
                add(JsonPrimitive("颜色仅使用语义主题 Token：primary/secondary/onSurface/onSurfaceVariant/outline/error/element.pyro..geo"))
                add(JsonPrimitive("交互支持 hitId + tooltip（DynamicString）+ panZoom: {enabled: true}"))
            })
        }
        "artifact_l4", "l4" -> buildJsonObject {
            put("topic", "artifact_l4")
            put("summary", "按需全屏隔离离线 WebView Artifact（流内仅显示原生 ArtifactCard 封面）")
            put("rules", buildJsonArray {
                add(JsonPrimitive("组件树放 ArtifactCard(artifactId, title, summary)，HTML 放独立 extension.artifact"))
                add(JsonPrimitive("离线零外网 CSP，使用 var(--gs-surface) / var(--gs-primary) / var(--gs-on-surface) 与只读 window.__GS_DATA__"))
            })
        }
        "actions" -> buildJsonObject {
            put("topic", "actions")
            put("allowedActions", buildJsonArray {
                GenUiCatalogRegistry.ALLOWED_ACTION_NAMES.sorted().forEach { add(JsonPrimitive(it)) }
            })
            put("note", "所有 write.* 动作由客户端弹出 Miuix 确认对话框经用户点击确认后才写库；本地状态重置请用 action.functionCall")
        }
        else -> buildJsonObject {
            put("topic", "overview")
            put("envelopeFormat", "严格 A2UI v0.9 信封数组：[ {version:'v0.9', createSurface:{surfaceId, catalogId:'mygenshin://catalog/v1'}}, {version:'v0.9', updateComponents:{surfaceId, components:[{id:'root',...}]}}, {version:'v0.9', updateDataModel:{surfaceId, path:'', value:{...}}} ]")
            put("tips", buildJsonArray {
                add(JsonPrimitive("先用 gs.ui.catalog.list() 与 gs.ui.catalog.describe(name) 按需查询组件"))
                add(JsonPrimitive("先用 gs.ui.validate(envelopes, extension) 自检无误后再调用 gs.ui.emit(envelopes, extension)"))
                add(JsonPrimitive("更多主题：gs.ui.catalog.guide('reactive_l2' | 'canvas_l3' | 'artifact_l4' | 'actions')"))
            })
        }
    }

    private data class ParsedUiValidationBundle(
        val envelopes: List<GenUiEnvelope>,
        val issues: List<com.mygenshin.core.model.GenUiValidationIssue>,
        val summary: String,
        val verifiedEntities: List<String> = emptyList(),
        val unverifiedEntities: List<String> = emptyList(),
    )

    private suspend fun parseAndValidateUiArgs(
        args: JsonObject?,
        budget: GenUiBudgetConfig,
    ): ParsedUiValidationBundle {
        val payloadEl = args?.get("payload")
        val rawPayload = when (payloadEl) {
            is JsonPrimitive -> payloadEl.contentOrNull.orEmpty()
            null -> ""
            else -> payloadEl.toString()
        }
        val parsed = A2uiProtocolAdapter.parseWirePayload(rawPayload, strictA2uiV09 = true)
        val allEnvelopes = mutableListOf<GenUiEnvelope>()
        allEnvelopes += parsed.envelopes
        val allIssues = mutableListOf<com.mygenshin.core.model.GenUiValidationIssue>()
        allIssues += parsed.issues

        // Optional separated MyGenshin extension sidecar
        val extEl = args?.get("extension")
        if (extEl is JsonObject && extEl.isNotEmpty()) {
            val wrappedExt = buildJsonObject { put("mygenshinExtension", extEl) }.toString()
            val extParsed = A2uiProtocolAdapter.parseWirePayload(wrappedExt, strictA2uiV09 = true)
            allEnvelopes += extParsed.envelopes
            allIssues += extParsed.issues
        }

        val wikiIndex = loadWikiIndex()
        val lifecycle = SurfaceLifecycleManager(budget)
        val surfaceIds = LinkedHashSet<String>()
        for (env in allEnvelopes) {
            lifecycle.applyEnvelope(env)
            if (env !is GenUiEnvelope.DeleteSurface) surfaceIds += env.surfaceId else surfaceIds.remove(env.surfaceId)
        }

        val verified = LinkedHashSet<String>()
        val unverified = LinkedHashSet<String>()
        for (sid in surfaceIds) {
            val rec = lifecycle.get(sid)?.state?.value?.toPersistableRecord() ?: continue
            val report = GenUiValidator.validate(rec, wikiIndex, budget)
            allIssues += report.issues
            verified += report.verifiedEntities
            unverified += report.unverifiedEntities
        }
        val errCount = allIssues.count { it.severity == GenUiValidationSeverity.ERROR }
        val summary = if (errCount == 0) "UI 校验通过 (${surfaceIds.size} 个视图)" else "UI 校验失败 ($errCount 项错误)"
        return ParsedUiValidationBundle(
            envelopes = allEnvelopes,
            issues = allIssues.distinct(),
            summary = summary,
            verifiedEntities = verified.toList(),
            unverifiedEntities = unverified.toList(),
        )
    }

    private suspend fun Turn.dispatch(toolName: String, args: JsonObject?): PtcHostToolOutcome = when (toolName) {
        "account.getActive" -> accountGetActive()
        "account.getDailyNote" -> accountGetDailyNote()
        "account.getSignInStatus" -> accountGetSignInStatus()
        "box.list" -> boxList(args)
        "box.getCharacter" -> boxGetCharacter(args)
        "box.getEnkaShowcase" -> boxGetEnkaShowcase(args)
        "box.getEnkaCharacter" -> boxGetEnkaCharacter(args)
        "wiki.search" -> wikiSearch(args)
        "wiki.getCharacter" -> wikiGetCharacter(args)
        "wiki.getCharacterMultipliers" -> wikiGetCharacterMultipliers(args)
        "wiki.getWeapon" -> wikiGetWeapon(args)
        "wiki.getArtifact" -> wikiGetArtifact(args)
        "wiki.getDailyDomains" -> wikiGetDailyDomains(args)
        "wiki.getEvents" -> wikiGetEvents()
        "wiki.searchGlossary" -> wikiSearchGlossary(args)
        "wiki.searchEncyclopedia" -> wikiSearchEncyclopedia(args)
        "wiki.getEncyclopediaPage" -> wikiGetEncyclopediaPage(args)
        "wiki.searchObc" -> wikiSearchObc(args)
        "wiki.getObcEntry" -> wikiGetObcEntry(args)
        "community.searchAll" -> communitySearchAll(args)
        "community.searchPosts" -> communitySearchPosts(args)
        "community.getPost" -> communityGetPost(args)
        "calc.characterStats" -> calcCharacterStats(args)
        "calc.weaponStats" -> calcWeaponStats(args)
        "calc.buildMaterials" -> calcBuildMaterials(args)
        "calc.artifactCritValue" -> {
            val res = GsPtcCalculators.computeArtifactCritValue(args)
            PtcHostToolOutcome(res.toString(), "计算圣遗物双暴分")
        }
        "calc.damageExpectation" -> {
            val res = GsPtcCalculators.computeDamageExpectation(args)
            PtcHostToolOutcome(res.toString(), "计算期望伤害")
        }
        "chronicle.getOverview" -> chronicleGetOverview()
        "chronicle.getAbyss" -> chronicleGetAbyss(args)
        "plan.list" -> planList()
        "plan.addCharacterPlan" -> planAddCharacter(args)
        "plan.addWeaponPlan" -> planAddWeapon(args)
        "gacha.getStats" -> gachaGetStats(args)
        "team.listSaved" -> teamListSaved()
        "team.save" -> teamSave(args)
        else -> PtcHostToolOutcome(
            jsonResult = buildJsonObject { put("__ptc_error", "未知本地工具: $toolName") }.toString(),
            summary = "未知工具 $toolName",
            isError = true,
        )
    }

    // ======================== Account & Daily Note ========================

    private suspend fun Turn.accountGetActive(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"logged_in":false}""", "未登录账号")
        val payload = buildJsonObject {
            put("logged_in", true)
            put("uid", acc.activeGameUid)
            put("nickname", acc.activeRoleNickname.ifBlank { acc.nickname })
            put("server", acc.activeServerName)
            put("adventure_rank", acc.activeRoleLevel)
        }.toString()
        return PtcHostToolOutcome(payload, "UID ${acc.activeGameUid}")
    }

    private suspend fun Turn.accountGetDailyNote(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val note = playerCacheDao.getDailyNote(acc.activeGameUid)?.toDomain()
            ?: return PtcHostToolOutcome("""{"status":"empty"}""", "暂无便笺缓存")
        val now = System.currentTimeMillis()
        val live = ResinEstimator.estimate(note, now)
        val payload = buildJsonObject {
            put("uid", acc.activeGameUid)
            put("current_resin", live.currentResin)
            put("max_resin", live.maxResin)
            put("is_resin_full", live.isResinFull)
            put("remaining_resin_seconds", live.remainingResinSeconds)
            put("estimated_full_text", ResinEstimator.formatEstimatedFullTime(live.estimatedFullAtMillis, now))
            put("commissions_done", note.finishedTaskNum)
            put("commissions_total", note.totalTaskNum)
            put("extra_commission_claimed", note.isExtraTaskRewardReceived)
            put("weekly_boss_discount_remaining", note.remainResinDiscountNum)
            put("weekly_boss_discount_limit", note.resinDiscountNumLimit)
            put("home_coin", live.currentHomeCoin)
            put("max_home_coin", live.maxHomeCoin)
            put("transformer_obtained", note.transformerObtained)
            put("transformer_ready", note.transformerReached)
            put("transformer_recovery", note.transformerRecoveryText)
            put("expedition_count", note.currentExpeditionNum)
            put("expedition_max", note.maxExpeditionNum)
            put(
                "expeditions",
                buildJsonArray {
                    note.expeditions.forEach { exp ->
                        add(
                            buildJsonObject {
                                put("status", exp.status)
                                put("remaining_seconds", exp.remainedTimeSeconds)
                            },
                        )
                    }
                },
            )
            put("synced_ago", live.syncedAgoText)
        }.toString()
        return PtcHostToolOutcome(payload, "树脂 ${live.currentResin}/${live.maxResin}")
    }

    private suspend fun Turn.accountGetSignInStatus(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val status = playerDataRepository.getSignInStatus(force = false).getOrNull()
            ?.takeIf { it.gameUid == acc.activeGameUid }
            ?: return PtcHostToolOutcome("""{"status":"unavailable"}""", "无法获取签到状态")
        val payload = buildJsonObject {
            put("uid", status.gameUid)
            put("is_signed_today", status.isSignedToday)
            put("total_sign_days", status.totalSignDays)
            put("missed_days", status.missedDays)
            put("today_date", status.todayDate)
            status.todayAward?.let { award ->
                put(
                    "today_award",
                    buildJsonObject {
                        put("name", award.name)
                        put("count", award.count)
                    },
                )
            }
            put("message", status.message)
        }.toString()
        val short = if (status.isSignedToday) "已签到(${status.totalSignDays}天)" else "今日未签到"
        return PtcHostToolOutcome(payload, short)
    }

    // ======================== Box & Enka ========================

    private suspend fun Turn.boxList(args: JsonObject?): PtcHostToolOutcome {
        val filterEl = parseElement(args.str("element"))
        val filterRarity = args.intOrNull("rarity")
        val minLevel = args.intOrNull("minLevel", "min_level") ?: 0
        val limit = (args.intOrNull("limit") ?: 80).coerceIn(1, 120)

        val requestedUid = args.str("uid")
        val resolution = enka.resolve(requestedUid)
        val enkaProfile = resolution.profile
        val enkaByAvatarId = enkaProfile?.characters?.associateBy { it.avatarId }.orEmpty()

        if (acc == null || (requestedUid.isNotBlank() && requestedUid != acc.activeGameUid)) {
            if (enkaProfile != null && enkaProfile.characters.isNotEmpty()) {
                val filteredEnka = enkaProfile.characters
                    .filter { filterEl == null || it.element == filterEl }
                    .filter { filterRarity == null || it.rarity.stars == filterRarity }
                    .filter { it.level >= minLevel }
                val payload = buildJsonObject {
                    putEnkaSource(resolution)
                    put("uid", enkaProfile.uid)
                    put("total_count", filteredEnka.size)
                    put(
                        "characters",
                        buildJsonArray {
                            filteredEnka.take(limit).forEach { add(serializeEnkaCharacter(it)) }
                        },
                    )
                }.toString()
                return PtcHostToolOutcome(payload, "Enka 展柜 ${filteredEnka.size} 人")
            }
            if (requestedUid.isNotBlank()) {
                return PtcHostToolOutcome("""{"status":"empty","characters":[]}""", "指定 UID 暂无展柜缓存")
            }
            return PtcHostToolOutcome("""{"status":"not_logged_in","characters":[]}""", "未登录")
        }

        val chars = playerCacheDao.getOwnedCharacters(acc.activeGameUid)
            .mapNotNull { it.toDomain() }
            .filter { filterEl == null || it.element == filterEl }
            .filter { filterRarity == null || it.rarity.stars == filterRarity }
            .filter { it.level >= minLevel }
            .sortedWith(
                compareByDescending<com.mygenshin.core.model.OwnedCharacter> { it.level }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.activedConstellationNum },
            )

        val payload = buildJsonObject {
            put("uid", acc.activeGameUid)
            put("total_count", chars.size)
            if (enkaProfile != null) {
                put("enka_cached_uid", enkaProfile.uid)
                put("enka_showcase_count", enkaProfile.characters.size)
            }
            put(
                "characters",
                buildJsonArray {
                    chars.take(limit).forEach { c ->
                        val totalCv = c.artifacts.sumOf { art ->
                            art.subStats.sumOf { sub ->
                                GsPtcCalculators.cvContribution(sub.propName, GsPtcCalculators.parsePercent(sub.value))
                            }
                        }
                        val enkaMatch = enkaByAvatarId[c.id]
                        add(
                            buildJsonObject {
                                put("id", c.id.toString())
                                put("name", c.name)
                                put("element", c.element?.displayName ?: "无")
                                put("rarity", c.rarity.stars)
                                put("level", c.level)
                                put("constellation", c.activedConstellationNum)
                                put("fetter", c.fetter)
                                c.weapon?.let { w ->
                                    put("weapon", w.name)
                                    put("weapon_level", w.level)
                                    put("weapon_refinement", w.affixLevel)
                                }
                                if (c.artifacts.isNotEmpty()) {
                                    val sets = c.artifacts.groupingBy { it.setName }.eachCount()
                                        .filter { it.key.isNotBlank() && it.value >= 2 }
                                        .entries.joinToString("+") { "${it.key}x${it.value}" }
                                    if (sets.isNotBlank()) put("artifact_sets", sets)
                                    if (totalCv > 0.0) put("artifact_cv", round(totalCv * 10.0) / 10.0)
                                }
                                if (c.skills.isNotEmpty()) {
                                    val activeSkills = c.skills.filter { it.isActive }.ifEmpty { c.skills.take(3) }
                                    if (activeSkills.isNotEmpty()) {
                                        put("skills_text", activeSkills.joinToString(" / ") { "${it.name} Lv.${it.level}" })
                                    }
                                } else if (enkaMatch != null && enkaMatch.skillLevels.isNotEmpty()) {
                                    val labels = listOf("A", "E", "Q")
                                    put(
                                        "skills_text",
                                        enkaMatch.skillLevels.take(3).mapIndexed { i, lv -> "${labels[i]} $lv" }.joinToString(" / "),
                                    )
                                }
                                if (enkaMatch != null) {
                                    put("has_enka_panel", true)
                                    put("enka_max_hp", round(enkaMatch.maxHp))
                                    put("enka_atk", round(enkaMatch.atk))
                                    put("enka_crit_rate_pct", round(enkaMatch.critRate * 1000.0) / 10.0)
                                    put("enka_crit_dmg_pct", round(enkaMatch.critDmg * 1000.0) / 10.0)
                                }
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "共 ${chars.size} 名角色")
    }

    private suspend fun Turn.boxGetCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val travelerElement = parseTravelerElementQuery(query)
        val requestedUid = args.str("uid")
        val owned = acc?.takeIf { requestedUid.isBlank() || requestedUid == it.activeGameUid }
            ?.let { playerCacheDao.getOwnedCharacters(it.activeGameUid).mapNotNull { e -> e.toDomain() } }.orEmpty()
        var matched = owned.firstOrNull {
            it.id.toString() == query ||
                it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, "") ||
                (travelerElement != null && TravelerIdResolver.isTravelerId(it.id.toString()))
        }
        // Auto-sync full Miyoushe detail (weapons/artifacts/skills) once if only summary is cached
        if (matched != null && !matched.hasFullDetail) {
            runCatching { playerDataRepository.refreshOwnedCharacterDetail(matched.id).getOrNull() }
                .getOrNull()
                ?.takeIf { it.gameUid == acc?.activeGameUid && it.id == matched.id }
                ?.let { fresh -> matched = fresh }
        }

        // Resolve Enka showcase (prefer cached, auto-fetch active UID once if missing/outdated)
        val resolution = resolveEnkaProfile(requestedUid, forceRefresh = false)
        val (enkaProfile, enkaRefreshWarning) = resolution
        val enkaMatch = enkaProfile?.characters?.firstOrNull { ch ->
            if (matched != null) {
                ch.avatarId == matched.id || ch.name.equals(matched.name, ignoreCase = true)
            } else {
                ch.avatarId.toString() == query ||
                    ch.name.equals(query, ignoreCase = true) ||
                    GenshinTextFormatter.matchesSearch(query, ch.name, "") ||
                    (travelerElement != null && TravelerIdResolver.isTravelerId(ch.avatarId.toString()))
            }
        }

        if (matched == null) {
            if (enkaMatch != null) {
                val payload = buildJsonObject {
                    putEnkaSource(resolution)
                    put("uid", enkaProfile.uid)
                    put("fetched_at_millis", enkaProfile.fetchedAtMillis)
                    val ageMin = ((System.currentTimeMillis() - enkaProfile.fetchedAtMillis).coerceAtLeast(0L) / 60_000L)
                    put("age_minutes", ageMin)
                    put("is_stale", ageMin > 60L)
                    if (enkaRefreshWarning != null) put("enka_refresh_warning", enkaRefreshWarning)
                    serializeEnkaCharacterFields(enkaMatch, this)
                }.toString()
                return PtcHostToolOutcome(payload, "${enkaMatch.name} Enka 面板 Lv.${enkaMatch.level}")
            }
            if (acc == null) {
                return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录且无 Enka 展柜")
            }
            return PtcHostToolOutcome("""{"status":"not_owned","query":"$query"}""", "未拥有 $query")
        }

        // Resolve untruncated official skill names by skillId from local Wiki cache (Miyoushe truncates names at 8 chars)
        val wikiSkillNamesById = resolveWikiSkillNamesById(matched.id.toString(), matched.element)

        var totalCv = 0.0
        val setCounts = LinkedHashMap<String, Int>()
        val artifactsJson = buildJsonArray {
            matched.artifacts.forEach { art ->
                if (art.setName.isNotBlank()) {
                    setCounts[art.setName] = (setCounts[art.setName] ?: 0) + 1
                }
                val pieceCv = art.subStats.sumOf { sub ->
                    GsPtcCalculators.cvContribution(sub.propName, GsPtcCalculators.parsePercent(sub.value))
                }
                totalCv += pieceCv
                val subsArray = buildJsonArray {
                    art.subStats.forEach { s ->
                        add(
                            buildJsonObject {
                                put("name", s.propName)
                                put("value", s.value)
                                if (s.times > 0) put("rolls", s.times)
                            },
                        )
                    }
                }
                add(
                    buildJsonObject {
                        put("slot", art.posName)
                        put("pos", art.posName)
                        put("set", art.setName)
                        put("rarity", art.rarity.stars)
                        put("level", art.level)
                        put("main_stat", "${art.mainPropName} ${art.mainPropValue}".trim())
                        put("cv", round(pieceCv * 10.0) / 10.0)
                        put("sub_stats", subsArray)
                        put("subs", subsArray)
                    },
                )
            }
        }

        val hasSkills = matched.skills.isNotEmpty() || (enkaMatch?.skillLevels?.isNotEmpty() == true)
        val hasArtifacts = matched.artifacts.isNotEmpty() || (enkaMatch?.artifacts?.isNotEmpty() == true)
        val hasWeapon = matched.weapon != null || enkaMatch?.weapon != null
        val missingFields = buildList {
            if (!hasSkills) add("skills")
            if (!hasArtifacts) add("artifacts")
            if (!hasWeapon) add("weapon")
            if (enkaMatch == null) add("enka_panel")
        }
        val completeness = when {
            hasSkills && hasArtifacts && hasWeapon && enkaMatch != null -> "full_with_enka"
            hasSkills && hasArtifacts && hasWeapon -> "full_miyoushe"
            enkaMatch != null -> "partial_with_enka"
            else -> "summary_only"
        }

        val activeMiyousheLevels = matched.skills.filter { it.isActive }.take(3).map { it.level }
        val enkaLevels = enkaMatch?.skillLevels?.take(3).orEmpty()
        val skillsConflict = activeMiyousheLevels.size == 3 &&
            enkaLevels.size == 3 &&
            activeMiyousheLevels != enkaLevels
        val unleveledArtifactsCount = if (matched.artifacts.isNotEmpty()) {
            matched.artifacts.count { it.level == 0 }
        } else {
            enkaMatch?.artifacts?.count { it.level == 0 } ?: 0
        }
        val equippedArtifactCount = if (matched.artifacts.isNotEmpty()) matched.artifacts.size else (enkaMatch?.artifacts?.size ?: 0)
        val warnings = buildList {
            if (unleveledArtifactsCount > 0) add("已装备圣遗物中有 $unleveledArtifactsCount 件为 Lv.0")
            if (equippedArtifactCount in 1..4) add("仅装备 $equippedArtifactCount/5 件圣遗物")
            if (skillsConflict) {
                add("米游社天赋(${activeMiyousheLevels.joinToString("/")})与 Enka 展柜(${enkaLevels.joinToString("/")})不一致，建议核对最新同步数据")
            }
            if (enkaRefreshWarning != null) add("Enka 刷新未成功，当前使用旧缓存：$enkaRefreshWarning")
        }
        val nowMillis = System.currentTimeMillis()
        val boxAgeMin = ((nowMillis - matched.fetchedAtMillis).coerceAtLeast(0L) / 60_000L)

        val payload = buildJsonObject {
            put("id", matched.id.toString())
            put("name", matched.name)
            put("level", matched.level)
            put("constellation", matched.activedConstellationNum)
            put("fetter", matched.fetter)
            put("element", matched.element?.displayName ?: "无")
            put("data_completeness", completeness)
            put("fetched_at_millis", matched.fetchedAtMillis)
            put("age_minutes", boxAgeMin)
            if (missingFields.isNotEmpty()) {
                put("missing_fields", buildJsonArray { missingFields.forEach { add(JsonPrimitive(it)) } })
            }
            if (unleveledArtifactsCount > 0) put("unleveled_artifacts_count", unleveledArtifactsCount)
            if (skillsConflict) put("skills_conflict", true)
            if (warnings.isNotEmpty()) {
                put("warnings", buildJsonArray { warnings.forEach { add(JsonPrimitive(it)) } })
            }
            put("total_cv", round(totalCv * 10.0) / 10.0)
            if (setCounts.isNotEmpty()) {
                put(
                    "artifact_set_counts",
                    buildJsonObject { setCounts.forEach { (k, v) -> put(k, v) } },
                )
                val activeSets = setCounts.filterValues { it >= 2 }.entries.joinToString("+") { "${it.key}x${it.value}" }
                if (activeSets.isNotBlank()) put("artifact_sets", activeSets)
            }
            if (enkaMatch != null) {
                put("stats", buildEnkaStatsJson(enkaMatch))
            }
            matched.weapon?.let { w ->
                put(
                    "weapon",
                    buildJsonObject {
                        put("name", w.name)
                        put("level", w.level)
                        put("refinement", w.affixLevel)
                        put("main_stat", "${w.mainStatLabel} ${w.mainStatValue}".trim())
                        put("sub_stat", "${w.subStatLabel} ${w.subStatValue}".trim())
                    },
                )
            }
            if (matched.skills.isNotEmpty()) {
                put("skills_source", "miyoushe_detail")
                put(
                    "skills",
                    buildJsonArray {
                        matched.skills.forEach { sk ->
                            val fullName = wikiSkillNamesById[sk.skillId]?.takeIf { it.isNotBlank() } ?: sk.name
                            add(
                                buildJsonObject {
                                    put("skill_id", sk.skillId)
                                    put("name", fullName)
                                    put("level", sk.level)
                                    put("is_active", sk.isActive)
                                },
                            )
                        }
                    },
                )
            } else if (enkaMatch != null && enkaMatch.skillLevels.isNotEmpty()) {
                val labels = listOf("普通攻击(A)", "元素战技(E)", "元素爆发(Q)")
                put("skills_source", "enka_showcase")
                put(
                    "skills_text",
                    enkaMatch.skillLevels.take(3).mapIndexed { i, lv -> "${listOf("A", "E", "Q")[i]} $lv" }.joinToString(" / "),
                )
                put(
                    "skills",
                    buildJsonArray {
                        enkaMatch.skillLevels.take(3).forEachIndexed { idx, lv ->
                            add(
                                buildJsonObject {
                                    put("name", labels[idx])
                                    put("level", lv)
                                    put("is_active", true)
                                },
                            )
                        }
                    },
                )
            } else {
                put("skills", buildJsonArray {})
            }
            put("artifacts", artifactsJson)
            if (enkaMatch != null) {
                put("enka_uid", enkaProfile.uid)
                put("enka_fetched_at_millis", enkaProfile.fetchedAtMillis)
                if (enkaRefreshWarning != null) put("enka_refresh_warning", enkaRefreshWarning)
                put("enka_panel", serializeEnkaCharacter(enkaMatch))
            }
        }.toString()
        val suffix = if (enkaMatch != null) " (含 Enka 面板)" else ""
        return PtcHostToolOutcome(payload, "${matched.name} Lv.${matched.level}$suffix")
    }

    private suspend fun Turn.boxGetEnkaShowcase(args: JsonObject?): PtcHostToolOutcome {
        val requestedUid = args.str("uid")
        val forceRefresh = args.bool("refresh", false)
        val resolution = resolveEnkaProfile(requestedUid, forceRefresh)
        val (profile, errorMsg) = resolution
        if (profile == null) {
            val payload = buildJsonObject {
                put("status", if (errorMsg != null) "fetch_failed" else "empty")
                if (requestedUid.isNotBlank()) put("uid", requestedUid)
                if (errorMsg != null) put("error", errorMsg)
                put("characters", buildJsonArray {})
                put("hint", "请先在「角色 → Enka 展柜查询」或传入 9–10 位 UID 查询公开角色展柜，并确保游戏内已开启展示详情。")
            }.toString()
            return PtcHostToolOutcome(payload, errorMsg ?: "暂无 Enka 展柜数据")
        }

        val payload = buildJsonObject {
            put("status", "ok")
            putEnkaSource(resolution)
            put("uid", profile.uid)
            put("nickname", profile.nickname)
            put("signature", profile.signature)
            put("level", profile.level)
            put("world_level", profile.worldLevel)
            put("achievements", profile.finishAchievementNum)
            put("tower_floor", profile.towerFloorIndex)
            put("tower_level", profile.towerLevelIndex)
            put("fetched_at_millis", profile.fetchedAtMillis)
            put("character_count", profile.characters.size)
            if (errorMsg != null) put("refresh_warning", errorMsg)
            put(
                "characters",
                buildJsonArray {
                    profile.characters.forEach { ch -> add(serializeEnkaCharacter(ch)) }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "Enka 展柜 ${profile.characters.size} 人")
    }

    private suspend fun Turn.boxGetEnkaCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val requestedUid = args.str("uid")
        val forceRefresh = args.bool("refresh", false)
        val resolution = resolveEnkaProfile(requestedUid, forceRefresh)
        val (profile, errorMsg) = resolution
        if (profile == null) {
            val payload = buildJsonObject {
                put("status", if (errorMsg != null) "fetch_failed" else "empty")
                if (errorMsg != null) put("error", errorMsg)
                put("query", query)
            }.toString()
            return PtcHostToolOutcome(payload, errorMsg ?: "暂无 Enka 展柜数据")
        }

        val travelerElement = parseTravelerElementQuery(query)
        val matched = profile.characters.firstOrNull { ch ->
            ch.avatarId.toString() == query ||
                ch.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, ch.name, "") ||
                (travelerElement != null && TravelerIdResolver.isTravelerId(ch.avatarId.toString()))
        }
        if (matched == null) {
            val payload = buildJsonObject {
                put("status", "not_in_showcase")
                putEnkaSource(resolution)
                put("uid", profile.uid)
                put("query", query)
                put(
                    "available_characters",
                    buildJsonArray { profile.characters.forEach { add(JsonPrimitive(it.name)) } },
                )
            }.toString()
            return PtcHostToolOutcome(payload, "$query 不在 Enka 展柜中")
        }

        val ageMin = ((System.currentTimeMillis() - profile.fetchedAtMillis).coerceAtLeast(0L) / 60_000L)
        val payload = buildJsonObject {
            put("status", "ok")
            putEnkaSource(resolution)
            put("uid", profile.uid)
            put("nickname", profile.nickname)
            put("fetched_at_millis", profile.fetchedAtMillis)
            put("age_minutes", ageMin)
            put("is_stale", ageMin > 60L)
            if (errorMsg != null) put("refresh_warning", errorMsg)
            serializeEnkaCharacterFields(matched, this)
        }.toString()
        return PtcHostToolOutcome(payload, "Enka 面板：${matched.name} Lv.${matched.level}")
    }

    private suspend fun Turn.resolveEnkaProfile(requestedUid: String, forceRefresh: Boolean): EnkaResolution {
        val result = enka.resolve(requestedUid, allowNetwork = true, forceRefresh = forceRefresh)
        return result.copy(profile = result.profile?.let { backfillArtifactSetNamesIfBlank(it) })
    }

    private suspend fun backfillArtifactSetNamesIfBlank(profile: EnkaProfile): EnkaProfile {
        val needsBackfill = profile.characters.any { ch -> ch.artifacts.any { it.setName.isBlank() && it.icon.startsWith("UI_RelicIcon_") } }
        if (!needsBackfill) return profile
        val artifactsById = wikiDao.observeArtifacts().first().associate { it.id to it.name }
        if (artifactsById.isEmpty()) return profile
        return profile.copy(
            characters = profile.characters.map { ch ->
                ch.copy(
                    artifacts = ch.artifacts.map { art ->
                        if (art.setName.isNotBlank()) {
                            art
                        } else {
                            val setId = art.icon.removePrefix("UI_RelicIcon_").substringBefore('_').toIntOrNull()
                            val resolved = setId?.let { artifactsById[it] }.orEmpty()
                            if (resolved.isNotBlank()) art.copy(setName = resolved) else art
                        }
                    },
                )
            },
        )
    }

    private fun serializeEnkaCharacter(ch: EnkaCharacter): JsonObject = buildJsonObject {
        serializeEnkaCharacterFields(ch, this)
    }

    private fun buildEnkaStatsJson(ch: EnkaCharacter): JsonObject = buildJsonObject {
        put("max_hp", round(ch.maxHp))
        put("atk", round(ch.atk))
        put("def", round(ch.def))
        if (ch.baseHp > 0.0) put("base_hp", round(ch.baseHp))
        if (ch.baseAtk > 0.0) put("base_atk", round(ch.baseAtk))
        if (ch.baseDef > 0.0) put("base_def", round(ch.baseDef))
        put("crit_rate_pct", round(ch.critRate * 1000.0) / 10.0)
        put("crit_dmg_pct", round(ch.critDmg * 1000.0) / 10.0)
        put("er_pct", round(ch.energyRecharge * 1000.0) / 10.0)
        put("em", round(ch.elementalMastery))
        if (ch.healingBonus > 0.001) {
            put("healing_bonus_pct", round(ch.healingBonus * 1000.0) / 10.0)
        }
        if (ch.damageBonuses.isNotEmpty()) {
            put(
                "damage_bonuses_pct",
                buildJsonObject {
                    ch.damageBonuses.forEach { (label, value) ->
                        put(label, round(value * 1000.0) / 10.0)
                    }
                },
            )
        }
        if (ch.elementalBonusName.isNotBlank() && ch.elementalBonusValue > 0.0) {
            put("elemental_bonus_name", ch.elementalBonusName)
            put("elemental_bonus_pct", round(ch.elementalBonusValue * 1000.0) / 10.0)
        }
        val summedCv = ch.artifacts.sumOf { it.critValue }.takeIf { it > 0.0 } ?: ch.totalArtifactCritValue
        put("total_cv", round(summedCv * 10.0) / 10.0)
    }

    private fun serializeEnkaCharacterFields(
        ch: EnkaCharacter,
        builder: kotlinx.serialization.json.JsonObjectBuilder,
    ) {
        builder.put("avatar_id", ch.avatarId)
        builder.put("name", ch.name)
        builder.put("element", ch.element?.displayName ?: "无")
        builder.put("rarity", ch.rarity.stars)
        builder.put("level", ch.level)
        builder.put("constellation", ch.constellation)
        builder.put("friendship", ch.friendship)
        builder.put("stats", buildEnkaStatsJson(ch))
        builder.put("max_hp", round(ch.maxHp))
        builder.put("atk", round(ch.atk))
        builder.put("def", round(ch.def))
        if (ch.baseHp > 0.0) builder.put("base_hp", round(ch.baseHp))
        if (ch.baseAtk > 0.0) builder.put("base_atk", round(ch.baseAtk))
        if (ch.baseDef > 0.0) builder.put("base_def", round(ch.baseDef))
        builder.put("crit_rate_pct", round(ch.critRate * 1000.0) / 10.0)
        builder.put("crit_dmg_pct", round(ch.critDmg * 1000.0) / 10.0)
        builder.put("er_pct", round(ch.energyRecharge * 1000.0) / 10.0)
        builder.put("em", round(ch.elementalMastery))
        if (ch.healingBonus > 0.001) {
            builder.put("healing_bonus_pct", round(ch.healingBonus * 1000.0) / 10.0)
        }
        if (ch.skillDepotId > 0) {
            builder.put("skill_depot_id", ch.skillDepotId)
        }
        if (ch.damageBonuses.isNotEmpty()) {
            builder.put(
                "damage_bonuses_pct",
                buildJsonObject {
                    ch.damageBonuses.forEach { (label, value) ->
                        put(label, round(value * 1000.0) / 10.0)
                    }
                },
            )
        }
        if (ch.elementalBonusName.isNotBlank() && ch.elementalBonusValue > 0.0) {
            builder.put("elemental_bonus_name", ch.elementalBonusName)
            builder.put("elemental_bonus_pct", round(ch.elementalBonusValue * 1000.0) / 10.0)
        }
        val summedCv = ch.artifacts.sumOf { it.critValue }.takeIf { it > 0.0 } ?: ch.totalArtifactCritValue
        builder.put("total_cv", round(summedCv * 10.0) / 10.0)
        val unleveledCount = ch.artifacts.count { it.level == 0 }
        if (unleveledCount > 0) {
            builder.put("unleveled_artifacts_count", unleveledCount)
        }
        val enkaWarnings = buildList {
            if (unleveledCount > 0) add("已装备圣遗物中有 $unleveledCount 件为 Lv.0")
            if (ch.artifacts.size in 1..4) add("仅装备 ${ch.artifacts.size}/5 件圣遗物")
        }
        if (enkaWarnings.isNotEmpty()) {
            builder.put("warnings", buildJsonArray { enkaWarnings.forEach { add(JsonPrimitive(it)) } })
        }
        builder.put("skills", buildJsonArray { ch.skillLevels.forEach { add(JsonPrimitive(it)) } })
        val skillLabels = listOf("A", "E", "Q")
        if (ch.skillLevels.isNotEmpty()) {
            builder.put(
                "skills_text",
                ch.skillLevels.take(3).mapIndexed { idx, lv -> "${skillLabels[idx]} $lv" }.joinToString(" / "),
            )
        }
        ch.weapon?.let { w ->
            builder.put("weapon_summary", "${w.name}(Lv.${w.level}/R${w.refinement})")
            builder.put(
                "weapon",
                buildJsonObject {
                    put("item_id", w.itemId)
                    put("name", w.name)
                    put("rarity", w.rarity.stars)
                    put("level", w.level)
                    put("promote_level", w.promoteLevel)
                    put("refinement", w.refinement)
                    put("base_atk", round(w.baseAtk))
                    if (w.subStatName.isNotBlank()) {
                        put("sub_stat_name", w.subStatName)
                        put("sub_stat_value", w.subStatValueText)
                    }
                },
            )
        }
        if (ch.artifacts.isNotEmpty()) {
            val allSetCounts = ch.artifacts.groupingBy { it.setName }.eachCount().filterKeys { it.isNotBlank() }
            if (allSetCounts.isNotEmpty()) {
                builder.put(
                    "artifact_set_counts",
                    buildJsonObject { allSetCounts.forEach { (k, v) -> put(k, v) } },
                )
            }
            val sets = allSetCounts
                .filter { it.value >= 2 }
                .entries.joinToString("+") { "${it.key}x${it.value}" }
            if (sets.isNotBlank()) builder.put("artifact_sets", sets)
            builder.put(
                "artifacts",
                buildJsonArray {
                    ch.artifacts.forEach { art ->
                        add(
                            buildJsonObject {
                                put("slot", art.slotName)
                                put("equip_type", art.equipType)
                                if (art.setName.isNotBlank()) put("set", art.setName)
                                put("rarity", art.rarity.stars)
                                put("level", art.level)
                                put("cv", round(art.critValue * 10.0) / 10.0)
                                put(
                                    "main_stat",
                                    buildJsonObject {
                                        put("prop_id", art.mainStat.propId)
                                        put("name", art.mainStat.propName)
                                        put("value", art.mainStat.valueText)
                                        put("raw_value", art.mainStat.rawValue)
                                    },
                                )
                                put(
                                    "sub_stats",
                                    buildJsonArray {
                                        art.subStats.forEach { sub ->
                                            add(
                                                buildJsonObject {
                                                    put("prop_id", sub.propId)
                                                    put("name", sub.propName)
                                                    put("value", sub.valueText)
                                                    put("raw_value", sub.rawValue)
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    // ======================== Wiki ========================

    private suspend fun wikiSearch(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query")
        val category = args.str("category").lowercase()
        if (query.isBlank()) return PtcHostToolOutcome("""{"items":[]}""", "空查询")

        val items = buildJsonArray {
            if (category.isBlank() || category == "character") {
                val allChars = wikiDao.observeCharacters().first().map { it.toDomain() }
                val byName = allChars.filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                val seenIds = LinkedHashSet<String>()
                byName.take(8).forEach { c ->
                    seenIds += c.id
                    add(
                        buildJsonObject {
                            put("type", "character")
                            put("id", c.id)
                            put("name", c.name)
                            put("rarity", c.rarity.stars)
                            put("element", c.element?.displayName ?: "无")
                            put("weapon_type", c.weaponType.displayName)
                            put("region", c.regionDisplayName)
                            put("ascension_stat", c.specialPropName)
                        },
                    )
                }
                if (seenIds.size < 6) {
                    val charById = allChars.associateBy { it.id }
                    runCatching { wikiDao.getCachedCharacterDetails() }.getOrDefault(emptyList())
                        .filter { it.id !in seenIds && it.detailJson.contains(query, ignoreCase = true) }
                        .take(6 - seenIds.size)
                        .forEach { row ->
                            val c = charById[row.id] ?: return@forEach
                            seenIds += c.id
                            add(
                                buildJsonObject {
                                    put("type", "character")
                                    put("id", c.id)
                                    put("name", c.name)
                                    put("rarity", c.rarity.stars)
                                    put("element", c.element?.displayName ?: "无")
                                    put("weapon_type", c.weaponType.displayName)
                                    put("matched_in", "talents_or_constellations")
                                },
                            )
                        }
                }
            }
            if (category.isBlank() || category == "weapon") {
                val allWeapons = wikiDao.observeWeapons().first().map { it.toDomain() }
                val seenIds = LinkedHashSet<Int>()
                allWeapons
                    .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                    .take(8)
                    .forEach { w ->
                        seenIds += w.id
                        add(
                            buildJsonObject {
                                put("type", "weapon")
                                put("id", w.id)
                                put("name", w.name)
                                put("rarity", w.rarity.stars)
                                put("weapon_type", w.weaponType.displayName)
                                put("sub_stat", w.specialPropName)
                            },
                        )
                    }
                if (seenIds.size < 6) {
                    val weaponById = allWeapons.associateBy { it.id }
                    runCatching { wikiDao.getCachedWeaponDetails() }.getOrDefault(emptyList())
                        .filter { it.id !in seenIds && it.detailJson.contains(query, ignoreCase = true) }
                        .take(6 - seenIds.size)
                        .forEach { row ->
                            val w = weaponById[row.id] ?: return@forEach
                            seenIds += w.id
                            add(
                                buildJsonObject {
                                    put("type", "weapon")
                                    put("id", w.id)
                                    put("name", w.name)
                                    put("rarity", w.rarity.stars)
                                    put("weapon_type", w.weaponType.displayName)
                                    put("sub_stat", w.specialPropName)
                                    put("matched_in", "passive_effect")
                                },
                            )
                        }
                }
            }
            if (category.isBlank() || category == "artifact") {
                wikiDao.observeArtifacts().first().map { it.toDomain() }
                    .filter { a ->
                        GenshinTextFormatter.matchesSearch(query, a.name, a.route) ||
                            a.twoPieceBonus.contains(query, ignoreCase = true) ||
                            a.fourPieceBonus.contains(query, ignoreCase = true)
                    }
                    .take(8)
                    .forEach { a ->
                        add(
                            buildJsonObject {
                                put("type", "artifact")
                                put("id", a.id)
                                put("name", a.name)
                                put("two_piece", GenshinTextFormatter.cleanDescription(a.twoPieceBonus))
                                put("four_piece", GenshinTextFormatter.cleanDescription(a.fourPieceBonus))
                            },
                        )
                    }
            }
            if (category == "material") {
                wikiDao.observeMaterials().first().map { it.toDomain() }
                    .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                    .take(8)
                    .forEach { m ->
                        add(
                            buildJsonObject {
                                put("type", "material")
                                put("id", m.id)
                                put("name", m.name)
                                put("rarity", m.rarity.stars)
                                put("category", m.typeDisplayName)
                            },
                        )
                    }
            }
            if (category.isBlank() || category == "glossary") {
                searchGlossaryEntries(query, characterFilter = "", limit = if (category == "glossary") 12 else 6).forEach { hit ->
                    add(
                        buildJsonObject {
                            put("type", "glossary")
                            put("key", hit.definition.key)
                            put("name", hit.definition.name)
                            put("description", hit.definition.description)
                            if (hit.ownerId.isNotBlank()) put("owner_id", hit.ownerId)
                            if (hit.ownerName.isNotBlank()) put("owner_name", hit.ownerName)
                        },
                    )
                }
            }
        }
        return PtcHostToolOutcome(
            buildJsonObject {
                put("query", query)
                put("count", items.size)
                put("items", items)
            }.toString(),
            "图鉴命中 ${items.size} 条",
        )
    }

    private suspend fun Turn.wikiGetCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val summary = findWikiCharacter(query)
            ?: return PtcHostToolOutcome("""{"status":"not_found","query":"$query"}""", "未找到角色 $query")
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome(
                buildJsonObject {
                    put("id", summary.id)
                    put("name", summary.name)
                    put("rarity", summary.rarity.stars)
                    put("element", summary.element?.displayName ?: "无")
                    put("weapon_type", summary.weaponType.displayName)
                    put("ascension_stat", summary.specialPropName)
                }.toString(),
                summary.name,
            )

        val explicitLevels = args?.get("levels")
        val resolution = if (explicitLevels == null || explicitLevels is kotlinx.serialization.json.JsonNull) {
            enka.resolve()
        } else null
        val ownedTalentLevels = if (resolution != null) {
            resolveOwnedTalentLevelsForCharacter(detail.summary.id, resolution)
        } else {
            emptySet()
        }
        val effectiveDefaultLevels = if (ownedTalentLevels.isEmpty()) {
            DEFAULT_TALENT_KEY_LEVELS
        } else {
            DEFAULT_TALENT_KEY_LEVELS + ownedTalentLevels
        }
        val requestedLevels = parseRequestedTalentLevels(explicitLevels, defaultKeyLevels = effectiveDefaultLevels)
        val curve = wikiRepository.getStatCurves("avatar")
        val lv90Stats = if (detail.baseProps.isNotEmpty()) {
            runCatching { GenshinStatCalculator.calculateCharacterStats(detail, 90, true, curve) }.getOrNull()
        } else {
            null
        }
        val materialsMap = if (detail.ascensionMaterialIds.isNotEmpty()) {
            wikiRepository.getMaterialsByIds(detail.ascensionMaterialIds)
        } else {
            emptyMap()
        }

        val payload = buildJsonObject {
            if (resolution?.isOfflineFallback == true && ownedTalentLevels.isNotEmpty()) {
                putEnkaSource(resolution)
                put("enka_uid", resolution.profile?.uid)
            }
            put("id", detail.summary.id)
            put("name", detail.summary.name)
            put("title", detail.title)
            put("rarity", detail.summary.rarity.stars)
            put("element", detail.summary.element?.displayName ?: "无")
            put("weapon_type", detail.summary.weaponType.displayName)
            put("region", detail.summary.regionDisplayName)
            if (detail.affiliation.isNotBlank()) put("affiliation", detail.affiliation)
            if (detail.constellationName.isNotBlank()) put("constellation_name", detail.constellationName)
            put("ascension_stat", detail.summary.specialPropName)
            if (lv90Stats != null) {
                put(
                    "lv90_base_stats",
                    buildJsonObject {
                        put("base_hp", round(lv90Stats.maxHp))
                        put("base_atk", round(lv90Stats.atk))
                        put("base_def", round(lv90Stats.def))
                        put("ascension_stat", lv90Stats.specialPropName)
                        put(
                            "ascension_value",
                            GenshinStatCalculator.formatPropValue(lv90Stats.specialPropType, lv90Stats.specialPropValue),
                        )
                    },
                )
            }
            if (detail.ascensionMaterialIds.isNotEmpty()) {
                put(
                    "ascension_materials",
                    buildJsonArray {
                        detail.ascensionMaterialIds.mapNotNull { materialsMap[it]?.name }.distinct()
                            .forEach { add(JsonPrimitive(it)) }
                    },
                )
            }
            put(
                "talents",
                buildJsonArray {
                    detail.talents
                        .filterNot { it.name.isBlank() && it.description.isBlank() && it.levels.isEmpty() }
                        .forEach { t ->
                            add(
                                buildJsonObject {
                                    put("skill_id", t.skillId)
                                    put("name", t.name)
                                    put("type", t.type)
                                    put("role", talentTypeLabel(t.type))
                                    put("description", GenshinTextFormatter.cleanDescription(t.description))
                                    if (t.levels.isNotEmpty()) {
                                        put("max_level", t.levels.maxOf { it.level })
                                        put(
                                            "available_levels",
                                            buildJsonArray { t.levels.forEach { lv -> add(JsonPrimitive(lv.level)) } },
                                        )
                                        put("multipliers", buildTalentMultipliersJson(t.levels, requestedLevels, includeRawParams = false))
                                    }
                                },
                            )
                        }
                },
            )
            put(
                "constellations",
                buildJsonArray {
                    detail.constellations.forEach { c ->
                        add(
                            buildJsonObject {
                                put("index", c.index)
                                put("name", c.name)
                                put("description", GenshinTextFormatter.cleanDescription(c.description))
                            },
                        )
                    }
                },
            )
            if (detail.linkDefinitions.isNotEmpty()) {
                put(
                    "link_definitions",
                    buildJsonObject {
                        detail.linkDefinitions.values.forEach { def ->
                            put(
                                def.name.ifBlank { def.key },
                                buildJsonObject {
                                    put("key", def.key)
                                    put("description", def.description)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        val hasMultipliers = detail.talents.any { it.levels.isNotEmpty() }
        val suffix = if (hasMultipliers) " (含倍率)" else ""
        return PtcHostToolOutcome(payload, "图鉴 ${detail.summary.name}$suffix")
    }

    private suspend fun wikiGetCharacterMultipliers(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val summary = findWikiCharacter(query)
            ?: return PtcHostToolOutcome("""{"status":"not_found","query":"$query"}""", "未找到角色 $query")
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome("""{"status":"detail_unavailable","name":"${summary.name}"}""", "详情不可用")
        val requestedLevels = parseRequestedTalentLevels(args?.get("levels"), defaultKeyLevels = null)

        val combatTalents = detail.talents.filter { it.levels.isNotEmpty() }
        val payload = buildJsonObject {
            put("id", detail.summary.id)
            put("name", detail.summary.name)
            put("element", detail.summary.element?.displayName ?: "无")
            put("weapon_type", detail.summary.weaponType.displayName)
            put(
                "skills",
                buildJsonArray {
                    combatTalents.forEachIndexed { idx, t ->
                        val slot = when (idx) {
                            0 -> "A"
                            1 -> "E"
                            2 -> "Q"
                            else -> "S${idx + 1}"
                        }
                        add(
                            buildJsonObject {
                                put("slot", slot)
                                put("skill_id", t.skillId)
                                put("name", t.name)
                                put("type", t.type)
                                put("max_level", t.levels.maxOf { it.level })
                                put("levels", buildTalentMultipliersJson(t.levels, requestedLevels, includeRawParams = true))
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "${detail.summary.name} 技能倍率 (${combatTalents.size} 项)")
    }

    private fun parseRequestedTalentLevels(
        raw: kotlinx.serialization.json.JsonElement?,
        defaultKeyLevels: Set<Int>?,
    ): Set<Int>? = when (raw) {
        null, kotlinx.serialization.json.JsonNull -> defaultKeyLevels
        is JsonPrimitive -> {
            val s = raw.contentOrNull?.trim()?.lowercase().orEmpty()
            when {
                s == "all" || s == "*" -> null
                raw.intOrNull != null -> setOf(raw.intOrNull!!)
                else -> defaultKeyLevels
            }
        }
        is JsonArray -> {
            val parsed = raw.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.toSet()
            parsed.takeIf { it.isNotEmpty() } ?: defaultKeyLevels
        }
        else -> defaultKeyLevels
    }

    private fun buildTalentMultipliersJson(
        levels: List<TalentLevelData>,
        requestedLevels: Set<Int>?,
        includeRawParams: Boolean,
    ): JsonObject = buildJsonObject {
        val selected = if (requestedLevels == null) {
            levels
        } else {
            levels.filter { it.level in requestedLevels }.ifEmpty { levels.take(1) }
        }
        selected.forEach { lv ->
            put(
                "Lv.${lv.level}",
                buildJsonObject {
                    lv.descriptions.forEach { template ->
                        val formatted = GenshinTextFormatter.formatTalentRow(template, lv.params)
                        if (formatted != null) {
                            put(formatted.first, formatted.second)
                        }
                    }
                    if (includeRawParams && lv.params.isNotEmpty()) {
                        put(
                            "_params",
                            buildJsonArray {
                                lv.params.forEach { p -> add(JsonPrimitive(round(p * 10000.0) / 10000.0)) }
                            },
                        )
                    }
                },
            )
        }
    }

    private fun talentTypeLabel(type: Int): String = when (type) {
        0 -> "战斗天赋"
        1 -> "元素爆发/冲刺"
        2 -> "固有天赋"
        else -> "天赋"
    }

    private suspend fun wikiGetWeapon(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val summary = findWikiWeapon(query)
            ?: return PtcHostToolOutcome("""{"status":"not_found","query":"$query"}""", "未找到武器 $query")
        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome(
                buildJsonObject {
                    put("id", summary.id)
                    put("name", summary.name)
                    put("rarity", summary.rarity.stars)
                    put("weapon_type", summary.weaponType.displayName)
                    put("sub_stat", summary.specialPropName)
                }.toString(),
                summary.name,
            )
        val curve = wikiRepository.getStatCurves("weapon")
        val maxLv = detail.promotes.maxOfOrNull { it.unlockMaxLevel } ?: 90
        val maxStats = if (detail.baseProps.isNotEmpty()) {
            runCatching { GenshinStatCalculator.calculateWeaponStats(detail, maxLv, false, curve) }.getOrNull()
        } else {
            null
        }
        val materialsMap = if (detail.ascensionMaterialIds.isNotEmpty()) {
            wikiRepository.getMaterialsByIds(detail.ascensionMaterialIds)
        } else {
            emptyMap()
        }
        val payload = buildJsonObject {
            put("id", detail.summary.id)
            put("name", detail.summary.name)
            put("rarity", detail.summary.rarity.stars)
            put("weapon_type", detail.summary.weaponType.displayName)
            put("sub_stat", detail.summary.specialPropName)
            if (maxStats != null) {
                put("max_level", maxStats.level)
                put("base_atk", round(maxStats.baseAtk))
                if (maxStats.subStatType != "NONE" && maxStats.subStatType.isNotBlank()) {
                    put(
                        "sub_value",
                        GenshinStatCalculator.formatPropValue(maxStats.subStatType, maxStats.subStatValue),
                    )
                }
            }
            if (detail.description.isNotBlank()) put("description", detail.description)
            put("affix_name", detail.affixName)
            put(
                "refinements",
                buildJsonArray {
                    detail.refinements.forEach { r ->
                        add(
                            buildJsonObject {
                                put("level", r.level)
                                put("description", GenshinTextFormatter.cleanDescription(r.description))
                            },
                        )
                    }
                },
            )
            if (detail.ascensionMaterialIds.isNotEmpty()) {
                put(
                    "ascension_materials",
                    buildJsonArray {
                        detail.ascensionMaterialIds.mapNotNull { materialsMap[it]?.name }.distinct()
                            .forEach { add(JsonPrimitive(it)) }
                    },
                )
            }
        }.toString()
        return PtcHostToolOutcome(payload, "图鉴 ${detail.summary.name}")
    }

    private suspend fun wikiGetArtifact(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val art = wikiDao.observeArtifacts().first().map { it.toDomain() }.firstOrNull {
            it.id.toString() == query ||
                it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, it.route)
        } ?: return PtcHostToolOutcome("""{"status":"not_found","query":"$query"}""", "未找到圣遗物")
        val detail = wikiRepository.getArtifactDetail(art.id).getOrNull()
        val summary = detail?.summary ?: art
        val payload = buildJsonObject {
            put("id", summary.id)
            put("name", summary.name)
            put("max_rarity", summary.maxRarity.stars)
            put("two_piece", GenshinTextFormatter.cleanDescription(summary.twoPieceBonus))
            put("four_piece", GenshinTextFormatter.cleanDescription(summary.fourPieceBonus))
            if (detail != null && detail.pieces.isNotEmpty()) {
                put(
                    "pieces",
                    buildJsonArray {
                        detail.pieces.forEach { p ->
                            add(
                                buildJsonObject {
                                    put("slot", p.slotName)
                                    put("name", p.name)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        return PtcHostToolOutcome(payload, summary.name)
    }

    private suspend fun wikiGetDailyDomains(args: JsonObject?): PtcHostToolOutcome {
        val rawDay = args.str("day").lowercase()
        val mats = wikiDao.observeMaterials().first().map { it.toDomain() }.associateBy { it.id }
        if (rawDay == "all") {
            val allDomains = wikiDao.observeAllDailyDomains().first().map { it.toDomain() }
            val payload = buildJsonObject {
                put("day", "全周")
                put(
                    "domains",
                    buildJsonArray {
                        allDomains.forEach { d ->
                            add(
                                buildJsonObject {
                                    put("day", d.dayOfWeek.displayName)
                                    put("city", d.cityName)
                                    put("name", d.name)
                                    put(
                                        "materials",
                                        buildJsonArray {
                                            d.rewardMaterialIds.mapNotNull { mats[it]?.name }.distinct()
                                                .forEach { add(JsonPrimitive(it)) }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            }.toString()
            return PtcHostToolOutcome(payload, "全周 ${allDomains.size} 条秘境")
        }
        val dayKey = parseDayOfWeek(rawDay) ?: currentGenshinServerDay()
        val domains = wikiDao.observeDailyDomains(dayKey.apiKey).first().map { it.toDomain() }
        val payload = buildJsonObject {
            put("day", dayKey.displayName)
            put(
                "domains",
                buildJsonArray {
                    domains.forEach { d ->
                        add(
                            buildJsonObject {
                                put("city", d.cityName)
                                put("name", d.name)
                                put(
                                    "materials",
                                    buildJsonArray {
                                        d.rewardMaterialIds.mapNotNull { mats[it]?.name }.distinct()
                                            .forEach { add(JsonPrimitive(it)) }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "${dayKey.displayName} ${domains.size} 秘境")
    }

    private suspend fun wikiGetEvents(): PtcHostToolOutcome {
        val events = wikiRepository.fetchGameEvents(forceRefresh = false).getOrDefault(emptyList())
        val payload = buildJsonObject {
            put(
                "events",
                buildJsonArray {
                    events.take(12).forEach { ev ->
                        add(
                            buildJsonObject {
                                put("title", ev.subtitle.ifBlank { ev.title })
                                put("is_wish_banner", ev.isWishBanner)
                                put("start_time", ev.startTime)
                                put("end_time", ev.endTime)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "活动 ${events.size} 条")
    }

    private data class GlossaryHit(
        val definition: WikiLinkDefinition,
        val ownerId: String = "",
        val ownerName: String = "",
    )

    private suspend fun wikiSearchGlossary(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "term")
        val characterFilter = args.str("character", "owner")
        if (query.isBlank() && characterFilter.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空术语查询")
        }
        val hits = searchGlossaryEntries(query, characterFilter = characterFilter, limit = 16)
        val payload = buildJsonObject {
            put("query", query)
            if (characterFilter.isNotBlank()) put("character", characterFilter)
            put("count", hits.size)
            put(
                "items",
                buildJsonArray {
                    hits.forEach { hit ->
                        add(
                            buildJsonObject {
                                put("key", hit.definition.key)
                                put("name", hit.definition.name)
                                put("description", hit.definition.description)
                                if (hit.ownerId.isNotBlank()) put("owner_id", hit.ownerId)
                                if (hit.ownerName.isNotBlank()) put("owner_name", hit.ownerName)
                            },
                        )
                    }
                },
            )
            if (hits.isEmpty()) {
                put("hint", "内置术语词典未命中，请调用 gs.wiki.searchEncyclopedia('$query') 搜索 BWIKI 权威机制词条。")
            }
        }.toString()
        return PtcHostToolOutcome(payload, "术语命中 ${hits.size} 条")
    }

    private suspend fun searchGlossaryEntries(
        query: String,
        characterFilter: String = "",
        limit: Int,
    ): List<GlossaryHit> {
        val clean = query.trim()
        val charQuery = characterFilter.trim()
        if (clean.isEmpty() && charQuery.isEmpty()) return emptyList()
        val allChars = wikiDao.observeCharacters().first().map { it.toDomain() }
        val charsByNumericId = allChars.associateBy { TravelerIdResolver.numericCharacterId(it.id) ?: -1 }
        val targetOwnerNumericId = if (charQuery.isNotBlank()) {
            findWikiCharacter(charQuery)?.let { TravelerIdResolver.numericCharacterId(it.id) }
        } else {
            null
        }

        val merged = LinkedHashMap<String, GlossaryHit>()
        // 1. Local cached character link_definitions (already parameter-resolved when healed)
        runCatching { wikiDao.getCachedCharacterDetails() }.getOrDefault(emptyList()).forEach { row ->
            val raw = row.detailJson
            if (clean.isNotEmpty() && !raw.contains(clean, ignoreCase = true)) return@forEach
            val detail = runCatching { json.decodeFromString<WikiCharacterDetail>(raw) }.getOrNull() ?: return@forEach
            val ownerNumId = TravelerIdResolver.numericCharacterId(detail.summary.id)
            if (targetOwnerNumericId != null && ownerNumId != targetOwnerNumericId) return@forEach
            detail.linkDefinitions.values.forEach { def ->
                val matchesQuery = clean.isEmpty() ||
                    def.name.contains(clean, ignoreCase = true) ||
                    def.description.contains(clean, ignoreCase = true)
                if (matchesQuery) {
                    merged.putIfAbsent(
                        def.key,
                        GlossaryHit(
                            definition = def,
                            ownerId = detail.summary.id,
                            ownerName = detail.summary.name,
                        ),
                    )
                }
            }
        }
        // 2. Snap.Metadata global HyperLinkName.json (128+ official game glossary terms)
        val hyperLinks = runCatching { snapClient.fetchHyperLinks() }.getOrDefault(emptyList())
        hyperLinks.forEach { def ->
            val matchesQuery = clean.isEmpty() ||
                def.name.contains(clean, ignoreCase = true) ||
                def.description.contains(clean, ignoreCase = true)
            if (!matchesQuery) return@forEach
            val numericKey = def.key.removePrefix("N").toIntOrNull()
            val derivedOwnerId = if (numericKey != null && numericKey in 10_000_000..19_999_999) {
                10_000_000 + (numericKey - 10_000_000) / 10_000
            } else {
                null
            }
            val ownerChar = derivedOwnerId?.let { charsByNumericId[it] }
            if (targetOwnerNumericId != null && derivedOwnerId != targetOwnerNumericId) return@forEach
            merged.putIfAbsent(
                def.key,
                GlossaryHit(
                    definition = def,
                    ownerId = ownerChar?.id.orEmpty(),
                    ownerName = ownerChar?.name.orEmpty(),
                ),
            )
        }
        return merged.values
            .sortedByDescending { if (clean.isNotEmpty() && it.definition.name.contains(clean, ignoreCase = true)) 2 else 1 }
            .take(limit)
            .map { hit ->
                if (hit.definition.description.contains("{PARAM#")) {
                    val resolved = runCatching { snapClient.resolveHyperLink(hit.definition) }.getOrDefault(hit.definition)
                    hit.copy(definition = resolved)
                } else {
                    hit
                }
            }
    }

    private suspend fun resolveWikiSkillNamesById(characterId: String, element: ElementType?): Map<Int, String> {
        val resolvedId = TravelerIdResolver.resolveWikiCharacterId(characterId, element)
        val detail = wikiRepository.getCharacterDetail(resolvedId).getOrNull() ?: return emptyMap()
        return detail.talents
            .filter { it.skillId > 0 && it.name.isNotBlank() }
            .associate { it.skillId to it.name }
    }

    private suspend fun wikiSearchEncyclopedia(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "term", "title")
        val limit = (args.intOrNull("limit") ?: 6).coerceIn(1, 10)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空百科查询")
        }
        return runCatching {
            val hits = bwikiClient.searchPages(query, limit)
            val payload = buildJsonObject {
                put("source", "BWIKI (wiki.biligame.com/ys)")
                put("query", query)
                put("count", hits.size)
                put(
                    "items",
                    buildJsonArray {
                        hits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("title", hit.title)
                                    put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "百科命中 ${hits.size} 篇")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("error", err.message ?: "BWIKI 搜索失败")
                    put("items", buildJsonArray {})
                }.toString(),
                "百科搜索失败",
            )
        }
    }

    private suspend fun wikiGetEncyclopediaPage(args: JsonObject?): PtcHostToolOutcome {
        val title = args.str("title", "query", "page")
        val keyword = args.str("keyword")
        val section = args.str("section")
        val offset = (args.intOrNull("offset") ?: 0).coerceAtLeast(0)
        val maxChars = args.intOrNull("max_chars", "maxChars") ?: 14_000
        if (title.isBlank()) {
            return PtcHostToolOutcome("""{"__ptc_error":"请提供 BWIKI 词条标题 title"}""", "缺少词条标题", isError = true)
        }
        return runCatching {
            val excerpt = bwikiClient.fetchPageContent(
                title = title,
                keyword = keyword,
                section = section,
                offset = offset,
                maxChars = maxChars,
            )
            val payload = buildJsonObject {
                put("source", "BWIKI (wiki.biligame.com/ys)")
                put("title", excerpt.title)
                if (excerpt.matchedKeyword.isNotBlank()) put("keyword", excerpt.matchedKeyword)
                put("offset", excerpt.offset)
                excerpt.nextOffset?.let { put("next_offset", it) }
                put("total_chars", excerpt.totalChars)
                put("truncated", excerpt.truncated)
                if (excerpt.sections.isNotEmpty()) {
                    put(
                        "sections",
                        buildJsonArray {
                            excerpt.sections.forEach { s ->
                                add(
                                    buildJsonObject {
                                        put("heading", s.heading)
                                        put("offset", s.offset)
                                        put("length", s.length)
                                    },
                                )
                            }
                        },
                    )
                }
                put("content", excerpt.content)
            }.toString()
            PtcHostToolOutcome(payload, "百科：${excerpt.title}")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("title", title)
                    put("error", err.message ?: "读取 BWIKI 词条失败")
                }.toString(),
                "读取百科失败",
            )
        }
    }

    private suspend fun wikiSearchObc(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "term", "title")
        val limit = (args.intOrNull("limit") ?: 6).coerceIn(1, 10)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空观测枢查询")
        }
        return runCatching {
            val hits = communityClient.searchObcWiki(query, limit)
            val payload = buildJsonObject {
                put("source", "米游社观测枢 Wiki")
                put("query", query)
                put("count", hits.size)
                put(
                    "items",
                    buildJsonArray {
                        hits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("id", hit.id)
                                    put("title", hit.title)
                                    if (hit.summary.isNotBlank()) put("summary", hit.summary)
                                    if (hit.channel.isNotBlank()) put("channel", hit.channel)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "观测枢命中 ${hits.size} 条")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("query", query)
                    put("count", 0)
                    put("error", err.message ?: "观测枢搜索失败")
                    put("items", buildJsonArray {})
                }.toString(),
                "观测枢搜索失败",
            )
        }
    }

    private suspend fun wikiGetObcEntry(args: JsonObject?): PtcHostToolOutcome {
        val id = args.str("id", "entry_id", "entryId")
        val keyword = args.str("keyword")
        val offset = (args.intOrNull("offset") ?: 0).coerceAtLeast(0)
        val maxChars = args.intOrNull("max_chars", "maxChars") ?: 10_000
        if (id.isBlank()) {
            return PtcHostToolOutcome("""{"__ptc_error":"请提供观测枢词条 id"}""", "缺少词条 ID", isError = true)
        }
        return runCatching {
            val excerpt = communityClient.fetchObcEntry(
                entryId = id,
                keyword = keyword,
                offset = offset,
                maxChars = maxChars,
            )
            val payload = buildJsonObject {
                put("source", "米游社观测枢 Wiki")
                put("id", excerpt.id)
                put("title", excerpt.title)
                if (excerpt.desc.isNotBlank()) put("desc", excerpt.desc)
                put("offset", excerpt.offset)
                excerpt.nextOffset?.let { put("next_offset", it) }
                put("total_chars", excerpt.totalChars)
                put("truncated", excerpt.truncated)
                put("content", excerpt.content)
            }.toString()
            PtcHostToolOutcome(payload, "观测枢：${excerpt.title}")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("id", id)
                    put("error", err.message ?: "读取观测枢词条失败")
                }.toString(),
                "读取观测枢失败",
            )
        }
    }

    private suspend fun communitySearchPosts(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "keyword", "term")
        val limit = (args.intOrNull("limit") ?: 6).coerceIn(1, 10)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空社区查询")
        }
        return runCatching {
            val hits = communityClient.searchCommunityPosts(query, limit)
            val payload = buildJsonObject {
                put("source", "米游社原神社区")
                put("query", query)
                put("count", hits.size)
                put(
                    "items",
                    buildJsonArray {
                        hits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("post_id", hit.postId)
                                    put("title", hit.title)
                                    if (hit.author.isNotBlank()) put("author", hit.author)
                                    put("likes", hit.likes)
                                    put("replies", hit.replies)
                                    if (hit.snippet.isNotBlank()) put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "社区命中 ${hits.size} 帖")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("query", query)
                    put("count", 0)
                    put("error", err.message ?: "米游社帖子搜索失败")
                    put("items", buildJsonArray {})
                }.toString(),
                "社区搜索失败",
            )
        }
    }

    private suspend fun communityGetPost(args: JsonObject?): PtcHostToolOutcome {
        val postId = args.str("post_id", "postId", "id")
        val keyword = args.str("keyword")
        val offset = (args.intOrNull("offset") ?: 0).coerceAtLeast(0)
        val maxChars = args.intOrNull("max_chars", "maxChars") ?: 10_000
        if (postId.isBlank()) {
            return PtcHostToolOutcome("""{"__ptc_error":"请提供米游社帖子 post_id"}""", "缺少帖子 ID", isError = true)
        }
        return runCatching {
            val excerpt = communityClient.fetchCommunityPost(
                postId = postId,
                keyword = keyword,
                offset = offset,
                maxChars = maxChars,
            )
            val payload = buildJsonObject {
                put("source", "米游社原神社区")
                put("post_id", excerpt.postId)
                put("title", excerpt.title)
                if (excerpt.author.isNotBlank()) put("author", excerpt.author)
                put("likes", excerpt.likes)
                put("replies", excerpt.replies)
                put("offset", excerpt.offset)
                excerpt.nextOffset?.let { put("next_offset", it) }
                put("total_chars", excerpt.totalChars)
                put("truncated", excerpt.truncated)
                put("content", excerpt.content)
            }.toString()
            PtcHostToolOutcome(payload, "帖子：${excerpt.title.take(18)}")
        }.getOrElse { err ->
            PtcHostToolOutcome(
                buildJsonObject {
                    put("status", "fetch_failed")
                    put("post_id", postId)
                    put("error", err.message ?: "读取米游社帖子失败")
                }.toString(),
                "读取帖子失败",
            )
        }
    }

    private suspend fun communitySearchAll(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "keyword", "term")
        val limit = (args.intOrNull("limit") ?: 5).coerceIn(1, 8)
        if (query.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"bwiki":[],"obc":[],"miyoushe_posts":[]}""", "空联合检索")
        }
        return coroutineScope {
            val bwikiDef = async { runCatching { bwikiClient.searchPages(query, limit) }.getOrDefault(emptyList()) }
            val obcDef = async { runCatching { communityClient.searchObcWiki(query, limit) }.getOrDefault(emptyList()) }
            val postsDef = async { runCatching { communityClient.searchCommunityPosts(query, limit) }.getOrDefault(emptyList()) }
            val bwikiHits = bwikiDef.await()
            val obcHits = obcDef.await()
            val postHits = postsDef.await()
            val total = bwikiHits.size + obcHits.size + postHits.size
            val payload = buildJsonObject {
                put("query", query)
                put("count", total)
                put(
                    "bwiki",
                    buildJsonArray {
                        bwikiHits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("title", hit.title)
                                    put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
                put(
                    "obc",
                    buildJsonArray {
                        obcHits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("id", hit.id)
                                    put("title", hit.title)
                                    if (hit.summary.isNotBlank()) put("summary", hit.summary)
                                    if (hit.channel.isNotBlank()) put("channel", hit.channel)
                                },
                            )
                        }
                    },
                )
                put(
                    "miyoushe_posts",
                    buildJsonArray {
                        postHits.forEach { hit ->
                            add(
                                buildJsonObject {
                                    put("post_id", hit.postId)
                                    put("title", hit.title)
                                    if (hit.author.isNotBlank()) put("author", hit.author)
                                    put("likes", hit.likes)
                                    put("replies", hit.replies)
                                    if (hit.snippet.isNotBlank()) put("snippet", hit.snippet)
                                },
                            )
                        }
                    },
                )
            }.toString()
            PtcHostToolOutcome(payload, "三源联合命中 $total 条")
        }
    }

    // ======================== Calculators ========================

    private suspend fun calcCharacterStats(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val level = (args.intOrNull("level") ?: 90).coerceIn(1, 90)
        val ascended = args.bool("ascended", default = false)
        val summary = findWikiCharacter(query)
            ?: return PtcHostToolOutcome("""{"__ptc_error":"未找到角色: $query"}""", "角色不存在", isError = true)
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome("""{"__ptc_error":"未能获取角色详情"}""", "详情失败", isError = true)
        val curve = wikiRepository.getStatCurves("avatar")
        val stats = GenshinStatCalculator.calculateCharacterStats(detail, level, ascended, curve)
        val payload = buildJsonObject {
            put("name", summary.name)
            put("level", stats.level)
            put("ascended", stats.ascended)
            put("base_hp", round(stats.maxHp))
            put("base_atk", round(stats.atk))
            put("base_def", round(stats.def))
            put("ascension_stat", stats.specialPropName)
            put("ascension_value", GenshinStatCalculator.formatPropValue(stats.specialPropType, stats.specialPropValue))
        }.toString()
        return PtcHostToolOutcome(payload, "${summary.name} Lv.$level 面板")
    }

    private suspend fun calcWeaponStats(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val level = (args.intOrNull("level") ?: 90).coerceIn(1, 90)
        val ascended = args.bool("ascended", default = false)
        val summary = findWikiWeapon(query)
            ?: return PtcHostToolOutcome("""{"__ptc_error":"未找到武器: $query"}""", "武器不存在", isError = true)
        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome("""{"__ptc_error":"未能获取武器详情"}""", "详情失败", isError = true)
        val curve = wikiRepository.getStatCurves("weapon")
        val stats = GenshinStatCalculator.calculateWeaponStats(detail, level, ascended, curve)
        val payload = buildJsonObject {
            put("name", summary.name)
            put("level", stats.level)
            put("base_atk", round(stats.baseAtk))
            put("sub_stat", stats.subStatName)
            put("sub_value", GenshinStatCalculator.formatPropValue(stats.subStatType, stats.subStatValue))
        }.toString()
        return PtcHostToolOutcome(payload, "${summary.name} Lv.$level 面板")
    }

    private suspend fun calcBuildMaterials(args: JsonObject?): PtcHostToolOutcome {
        val type = args.str("type").lowercase().ifBlank { "character" }
        val query = args.str("query", "name", "id")
        val fromLv = (args.intOrNull("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (args.intOrNull("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val allMaterials = wikiDao.observeMaterials().first().map { it.toDomain() }.associateBy { it.id }

        val reqs = if (type == "weapon") {
            val w = findWikiWeapon(query)
                ?: return PtcHostToolOutcome("""{"__ptc_error":"未找到武器: $query"}""", "武器不存在", isError = true)
            val detail = wikiRepository.getWeaponDetail(w.id).getOrNull()
                ?: return PtcHostToolOutcome("""{"__ptc_error":"武器详情获取失败"}""", "详情失败", isError = true)
            BuildPlanCalculator.calculateWeaponRequirements(detail, fromLv, toLv, allMaterials)
        } else {
            val c = findWikiCharacter(query)
                ?: return PtcHostToolOutcome("""{"__ptc_error":"未找到角色: $query"}""", "角色不存在", isError = true)
            val detail = wikiRepository.getCharacterDetail(c.id).getOrNull()
                ?: return PtcHostToolOutcome("""{"__ptc_error":"角色详情获取失败"}""", "详情失败", isError = true)
            BuildPlanCalculator.calculateCharacterRequirements(
                detail = detail,
                fromLevel = fromLv,
                toLevel = toLv,
                fromNormal = (args.intOrNull("from_normal", "fromNormal") ?: 1).coerceIn(1, 10),
                toNormal = (args.intOrNull("to_normal", "toNormal") ?: 1).coerceIn(1, 10),
                fromSkill = (args.intOrNull("from_skill", "fromSkill") ?: 1).coerceIn(1, 10),
                toSkill = (args.intOrNull("to_skill", "toSkill") ?: 9).coerceIn(1, 10),
                fromBurst = (args.intOrNull("from_burst", "fromBurst") ?: 1).coerceIn(1, 10),
                toBurst = (args.intOrNull("to_burst", "toBurst") ?: 9).coerceIn(1, 10),
                materials = allMaterials,
            )
        }

        val payload = buildJsonObject {
            put("query", query)
            put("from_level", fromLv)
            put("to_level", toLv)
            put(
                "materials",
                buildJsonArray {
                    reqs.forEach { m ->
                        add(
                            buildJsonObject {
                                put("name", m.name)
                                put("count", m.count)
                                put("category", m.category)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "共 ${reqs.size} 种材料")
    }

    // ======================== Chronicle & Gacha ========================

    private suspend fun Turn.chronicleGetOverview(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val chronicle = playerCacheDao.getBattleChronicle(acc.activeGameUid)?.toDomain()
            ?: return PtcHostToolOutcome("""{"status":"empty"}""", "未同步战绩")
        val payload = buildJsonObject {
            put("active_days", chronicle.activeDayNumber)
            put("achievements", chronicle.achievementNumber)
            put("avatar_count", chronicle.avatarNumber)
            put("way_points", chronicle.wayPointNumber)
            put("domains", chronicle.domainNumber)
            put("spiral_abyss", chronicle.spiralAbyssLabel)
            put("role_combat", chronicle.roleCombatSummary)
            if (chronicle.worldExplorations.isNotEmpty()) {
                put(
                    "world_explorations",
                    buildJsonArray {
                        chronicle.worldExplorations.forEach { exp ->
                            add(
                                buildJsonObject {
                                    put("name", exp.name)
                                    put("exploration_pct", round(exp.explorationPercentage.toDouble()) / 10.0)
                                    put("level", exp.level)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        return PtcHostToolOutcome(payload, chronicle.spiralAbyssLabel.ifBlank { "战绩概览" })
    }

    private suspend fun Turn.chronicleGetAbyss(args: JsonObject?): PtcHostToolOutcome {
        val schedule = args.str("schedule").lowercase()
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val chronicle = playerCacheDao.getBattleChronicle(acc.activeGameUid)?.toDomain()
            ?: return PtcHostToolOutcome("""{"status":"empty"}""", "未同步战绩")
        val abyss = if (schedule == "previous") chronicle.previousAbyss else chronicle.currentAbyss
        if (abyss == null) {
            return PtcHostToolOutcome("""{"status":"empty"}""", "暂无深渊数据")
        }
        val payload = buildJsonObject {
            put("schedule", if (schedule == "previous") "previous" else "current")
            put("max_floor", abyss.maxFloor)
            put("total_star", abyss.totalStar)
            put("total_battles", abyss.totalBattleTimes)
            put(
                "floors",
                buildJsonArray {
                    abyss.floors.forEach { f ->
                        add(
                            buildJsonObject {
                                put("floor", f.index)
                                put("star", f.star)
                                put("max_star", f.maxStar)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "深渊 ${abyss.maxFloor} (${abyss.totalStar}★)")
    }

    private suspend fun Turn.gachaGetStats(args: JsonObject?): PtcHostToolOutcome {
        val requestedUid = args.str("uid")
        val uid = requestedUid.ifBlank {
            acc?.activeGameUid
                ?: gachaDao.observeTrackedUids().first().firstOrNull().orEmpty()
        }
        if (uid.isBlank()) {
            return PtcHostToolOutcome("""{"status":"empty"}""", "暂无抽卡记录")
        }
        val records = gachaDao.getRecords(uid).map { it.toDomain() }
        if (records.isEmpty()) {
            return PtcHostToolOutcome("""{"status":"empty","uid":"$uid"}""", "暂无抽卡记录")
        }
        val summary = UigfGachaParser.analyze(uid, records)
        val payload = buildJsonObject {
            put("uid", summary.uid)
            put("total_pulls", summary.totalPulls)
            put("total_five_stars", summary.totalFiveStars)
            put(
                "pools",
                buildJsonArray {
                    summary.pools.forEach { pool ->
                        add(
                            buildJsonObject {
                                put("pool", pool.pool.displayName)
                                put("total_pulls", pool.totalPulls)
                                put("current_pity", pool.currentFiveStarPity)
                                put("hard_pity", pool.pool.hardPity)
                                put("five_star_count", pool.fiveStarCount)
                                put("avg_five_star_pity", round(pool.averageFiveStarPity * 10.0) / 10.0)
                                pool.fiftyFiftyWinRate?.let { put("fifty_fifty_win_rate_pct", round(it * 1000.0) / 10.0) }
                                put(
                                    "recent_five_stars",
                                    buildJsonArray {
                                        pool.fiveStarHistory.take(8).forEach { h ->
                                            add(
                                                buildJsonObject {
                                                    put("name", h.record.name)
                                                    put("pity", h.pityUsed)
                                                    put("is_standard_loss", h.isStandardLoss)
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "抽卡 ${summary.totalPulls} 抽")
    }

    // ======================== Plans & Saved Teams (Read + Guarded Write) ========================

    private suspend fun planList(): PtcHostToolOutcome {
        val plans = buildPlanDao.observePlans().first().map { it.toDomain() }
        val aggregated = BuildPlanCalculator.aggregatePlans(plans)
        val payload = buildJsonObject {
            put(
                "plans",
                buildJsonArray {
                    plans.forEach { p ->
                        add(
                            buildJsonObject {
                                put("type", p.targetType.name)
                                put("name", p.targetName)
                                put("level", "${p.currentLevel}->${p.targetLevel}")
                                if (p.targetType == BuildPlanTargetType.CHARACTER) {
                                    put(
                                        "talents",
                                        "${p.currentNormalLevel}/${p.currentSkillLevel}/${p.currentBurstLevel}->${p.targetNormalLevel}/${p.targetSkillLevel}/${p.targetBurstLevel}",
                                    )
                                }
                            },
                        )
                    }
                },
            )
            put(
                "top_materials",
                buildJsonArray {
                    aggregated.take(20).forEach { m ->
                        add(buildJsonObject { put("name", m.name); put("count", m.count) })
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "共 ${plans.size} 项计划")
    }

    private suspend fun Turn.savePlan(plan: BuildPlan, args: JsonObject?): PtcHostToolOutcome? = writeLock.withLock {
        val existing = buildPlanDao.findByTarget(plan.targetType.name, plan.targetId)?.toDomain()
        val confirmed = args?.get("confirm_overwrite") == JsonPrimitive(true)
        if (existing != null && !authorization.canOverwrite(confirmed)) {
            val result = buildJsonObject {
                put("written", false)
                put("requires_confirmation", true)
                put("name", plan.targetName)
                put("id", plan.targetId)
                put("diff", planDiff(existing, plan))
                put("hint", "已有同目标计划，请用 gs.ui.emit 展示变更并由用户手动确认。")
            }
            return@withLock PtcHostToolOutcome(result.toString(), "已有计划，等待确认", isWrite = true)
        }
        buildPlanRepository.upsertPlan(plan.copy(id = existing?.id ?: 0L))
        null
    }

    private suspend fun Turn.planAddCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val all = wikiDao.observeCharacters().first().map { it.toDomain() }
        val candidates = writeCandidates(query, all.map { WriteTarget(it.id, it.name, it.route) })
        val target = candidates.singleOrNull() ?: return unresolvedTarget(query, candidates)
        val summary = all.first { it.id == target.id }
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome("""{"__ptc_error":"未能获取角色详情"}""", "详情失败", isWrite = true, isError = true)

        val fromLv = (args.intOrNull("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (args.intOrNull("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val fromN = (args.intOrNull("from_normal", "fromNormal") ?: 1).coerceIn(1, 10)
        val toN = (args.intOrNull("to_normal", "toNormal") ?: fromN).coerceIn(fromN, 10)
        val fromE = (args.intOrNull("from_skill", "fromSkill") ?: 1).coerceIn(1, 10)
        val toE = (args.intOrNull("to_skill", "toSkill") ?: maxOf(fromE, 9)).coerceIn(fromE, 10)
        val fromQ = (args.intOrNull("from_burst", "fromBurst") ?: 1).coerceIn(1, 10)
        val toQ = (args.intOrNull("to_burst", "toBurst") ?: maxOf(fromQ, 9)).coerceIn(fromQ, 10)

        val allMaterials = wikiDao.observeMaterials().first().map { it.toDomain() }.associateBy { it.id }
        val reqs = BuildPlanCalculator.calculateCharacterRequirements(
            detail = detail,
            fromLevel = fromLv,
            toLevel = toLv,
            fromNormal = fromN,
            toNormal = toN,
            fromSkill = fromE,
            toSkill = toE,
            fromBurst = fromQ,
            toBurst = toQ,
            materials = allMaterials,
        )
        val plan = BuildPlan(
            targetType = BuildPlanTargetType.CHARACTER,
            targetId = summary.id,
            targetName = summary.name,
            targetIcon = summary.icon,
            rarity = summary.rarity,
            element = summary.element,
            currentLevel = fromLv,
            targetLevel = toLv,
            currentNormalLevel = fromN,
            targetNormalLevel = toN,
            currentSkillLevel = fromE,
            targetSkillLevel = toE,
            currentBurstLevel = fromQ,
            targetBurstLevel = toQ,
            requirements = reqs,
            updatedAtMillis = System.currentTimeMillis(),
        )
        savePlan(plan, args)?.let { return it }
        val payload = buildJsonObject {
            put("written", true)
            put("name", summary.name)
            put("level", "$fromLv->$toLv")
            put("talents", "$fromN/$fromE/$fromQ->$toN/$toE/$toQ")
            put("material_types", reqs.size)
        }.toString()
        return PtcHostToolOutcome(payload, "已写入养成计划：${summary.name}", isWrite = true)
    }

    private suspend fun Turn.planAddWeapon(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val all = wikiDao.observeWeapons().first().map { it.toDomain() }
        val candidates = writeCandidates(query, all.map { WriteTarget(it.id.toString(), it.name, it.route) })
        val target = candidates.singleOrNull() ?: return unresolvedTarget(query, candidates)
        val summary = all.first { it.id.toString() == target.id }
        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome("""{"__ptc_error":"未能获取武器详情"}""", "详情失败", isWrite = true, isError = true)

        val fromLv = (args.intOrNull("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (args.intOrNull("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val allMaterials = wikiDao.observeMaterials().first().map { it.toDomain() }.associateBy { it.id }
        val reqs = BuildPlanCalculator.calculateWeaponRequirements(detail, fromLv, toLv, allMaterials)
        val plan = BuildPlan(
            targetType = BuildPlanTargetType.WEAPON,
            targetId = summary.id.toString(),
            targetName = summary.name,
            targetIcon = summary.icon,
            rarity = summary.rarity,
            element = null,
            currentLevel = fromLv,
            targetLevel = toLv,
            requirements = reqs,
            updatedAtMillis = System.currentTimeMillis(),
        )
        savePlan(plan, args)?.let { return it }
        val payload = buildJsonObject {
            put("written", true)
            put("name", summary.name)
            put("level", "$fromLv->$toLv")
            put("material_types", reqs.size)
        }.toString()
        return PtcHostToolOutcome(payload, "已写入武器养成：${summary.name}", isWrite = true)
    }

    private suspend fun teamListSaved(): PtcHostToolOutcome {
        val teams = aiDao.observeSavedTeams().first().map { it.toDomain() }
        val payload = buildJsonObject {
            put(
                "teams",
                buildJsonArray {
                    teams.forEach { t ->
                        add(
                            buildJsonObject {
                                put("title", t.title)
                                put("subtitle", t.subtitle)
                                put("members", buildJsonArray { t.members.forEach { add(JsonPrimitive(it.name)) } })
                                put("rotation", t.rotation)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "已收藏 ${teams.size} 支队伍")
    }

    private suspend fun teamSave(args: JsonObject?): PtcHostToolOutcome {
        val title = args.str("title").ifBlank { "推荐配队" }
        val subtitle = args.str("subtitle")
        val rotation = args.str("rotation")
        val substitutes = args.str("substitutes")
        val wikiChars = wikiDao.observeCharacters().first().map { it.toDomain() }
        val membersArr = args?.get("members") as? JsonArray ?: JsonArray(emptyList())
        if (membersArr.size !in 1..4) {
            return PtcHostToolOutcome("""{"__ptc_error":"配队需提供 1–4 名角色"}""", "保存失败", isWrite = true, isError = true)
        }
        val targets = wikiChars.map { WriteTarget(it.id, it.name, it.route) }
        val members = membersArr.map { el ->
            val obj = el as? JsonObject
            val query = (el as? JsonPrimitive)?.contentOrNull?.trim() ?: obj.str("id", "name")
            val candidates = writeCandidates(query, targets)
            val target = candidates.singleOrNull() ?: return unresolvedTarget(query, candidates)
            val matched = wikiChars.first { it.id == target.id }
            AiTeamMemberSuggestion(
                name = matched.name,
                roleLabel = obj.str("role", "roleLabel"),
                weaponName = obj.str("weapon", "weaponName"),
                artifactSet = obj.str("artifact", "artifactSet"),
                element = matched.element,
                rarity = matched.rarity,
                icon = matched.icon,
                verifiedCharacterId = matched.id,
                isVerified = true,
            )
        }.distinctBy { it.verifiedCharacterId }
        val tags = (args?.get("tags") as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        val plan = SavedTeamPlan(
            title = title,
            subtitle = subtitle,
            members = members,
            rotation = rotation,
            substitutes = substitutes,
            tags = tags,
            createdAtMillis = System.currentTimeMillis(),
        )
        val identity = plan.identity()
        val id = writeLock.withLock {
            val duplicate = aiDao.observeSavedTeams().first().firstOrNull { it.toDomain().identity() == identity }
            if (duplicate != null) {
                val receipt = buildJsonObject {
                    put("written", false)
                    put("duplicate", true)
                    put("id", duplicate.id)
                    put("title", duplicate.title)
                }
                return PtcHostToolOutcome(receipt.toString(), "配队已收藏：$title", isWrite = true)
            }
            aiDao.insertSavedTeam(plan.toEntity())
        }
        val payload = buildJsonObject {
            put("written", true)
            put("id", id)
            put("title", title)
            put("members", buildJsonArray { members.forEach { add(JsonPrimitive(it.name)) } })
        }.toString()
        return PtcHostToolOutcome(payload, "已收藏配队：$title", isWrite = true)
    }

    // ======================== Lookup & Parsing Helpers ========================

    private suspend fun Turn.resolveOwnedTalentLevelsForCharacter(
        wikiCharacterId: String,
        resolution: EnkaResolution,
    ): Set<Int> {
        val numericId = TravelerIdResolver.numericCharacterId(wikiCharacterId) ?: return emptySet()
        val out = LinkedHashSet<Int>()
        if (acc != null) {
            playerCacheDao.getOwnedCharacters(acc.activeGameUid)
                .mapNotNull { it.toDomain() }
                .firstOrNull { it.id == numericId }
                ?.skills
                ?.filter { it.isActive && it.level > 0 }
                ?.forEach { out += it.level }
        }
        val enkaProfile = resolution.profile
        enkaProfile?.characters
            ?.firstOrNull { it.avatarId == numericId }
            ?.skillLevels
            ?.filter { it > 0 }
            ?.forEach { out += it }
        return out
    }

    private suspend fun findWikiCharacter(query: String): WikiCharacter? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        val all = wikiDao.observeCharacters().first().map { it.toDomain() }
        // Element-specific Traveler shorthand (e.g. "冰主", "草主", "火主", "旅行者·冰")
        val travelerElement = parseTravelerElementQuery(clean)
        if (travelerElement != null) {
            val slug = TravelerIdResolver.elementSlug(travelerElement)
            all.firstOrNull {
                TravelerIdResolver.isTravelerId(it.id) &&
                    (it.element == travelerElement || it.id.endsWith("-$slug", ignoreCase = true))
            }?.let { return it }
        }
        return all.firstOrNull { it.id.equals(clean, ignoreCase = true) || it.name.equals(clean, ignoreCase = true) }
            ?: all.firstOrNull { GenshinTextFormatter.matchesSearch(clean, it.name, it.route) }
    }

    private fun parseTravelerElementQuery(raw: String): ElementType? {
        val q = raw.trim().lowercase()
        val isTravelerMention = q.contains("旅行者") || q.endsWith("主") || q.contains("traveler") || q.contains("空") || q.contains("荧")
        if (!isTravelerMention) return null
        return when {
            q.contains("火") || q.contains("pyro") -> ElementType.PYRO
            q.contains("水") || q.contains("hydro") -> ElementType.HYDRO
            q.contains("风") || q.contains("anemo") -> ElementType.ANEMO
            q.contains("雷") || q.contains("electro") -> ElementType.ELECTRO
            q.contains("草") || q.contains("dendro") -> ElementType.DENDRO
            q.contains("冰") || q.contains("cryo") -> ElementType.CRYO
            q.contains("岩") || q.contains("geo") -> ElementType.GEO
            else -> null
        }
    }

    companion object {
        // Shared by all turns, including retries running concurrently in separate bridges.
        private val writeLock = Mutex()
        private val DEFAULT_TALENT_KEY_LEVELS = setOf(1, 6, 8, 9, 10, 12, 13)
    }

    private suspend fun findWikiWeapon(query: String) =
        if (query.isBlank()) null else wikiDao.observeWeapons().first().map { it.toDomain() }.firstOrNull {
            it.id.toString() == query || it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, it.route)
        }

    private fun parseElement(raw: String): ElementType? = when (raw.lowercase()) {
        "pyro", "fire", "火" -> ElementType.PYRO
        "hydro", "water", "水" -> ElementType.HYDRO
        "anemo", "wind", "风" -> ElementType.ANEMO
        "electro", "electric", "雷" -> ElementType.ELECTRO
        "dendro", "grass", "草" -> ElementType.DENDRO
        "cryo", "ice", "冰" -> ElementType.CRYO
        "geo", "rock", "岩" -> ElementType.GEO
        else -> null
    }

    private fun parseDayOfWeek(raw: String): DayOfWeekKey? = when (raw.lowercase()) {
        "monday", "mon", "周一", "星期一", "1" -> DayOfWeekKey.MONDAY
        "tuesday", "tue", "周二", "星期二", "2" -> DayOfWeekKey.TUESDAY
        "wednesday", "wed", "周三", "星期三", "3" -> DayOfWeekKey.WEDNESDAY
        "thursday", "thu", "周四", "星期四", "4" -> DayOfWeekKey.THURSDAY
        "friday", "fri", "周五", "星期五", "5" -> DayOfWeekKey.FRIDAY
        "saturday", "sat", "周六", "星期六", "6" -> DayOfWeekKey.SATURDAY
        "sunday", "sun", "周日", "星期日", "7" -> DayOfWeekKey.SUNDAY
        else -> null
    }

    private fun currentGenshinServerDay(): DayOfWeekKey {
        val serverTime = ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).minusHours(4)
        return when (serverTime.dayOfWeek) {
            DayOfWeek.MONDAY -> DayOfWeekKey.MONDAY
            DayOfWeek.TUESDAY -> DayOfWeekKey.TUESDAY
            DayOfWeek.WEDNESDAY -> DayOfWeekKey.WEDNESDAY
            DayOfWeek.THURSDAY -> DayOfWeekKey.THURSDAY
            DayOfWeek.FRIDAY -> DayOfWeekKey.FRIDAY
            DayOfWeek.SATURDAY -> DayOfWeekKey.SATURDAY
            DayOfWeek.SUNDAY -> DayOfWeekKey.SUNDAY
            null -> DayOfWeekKey.MONDAY
        }
    }

    private fun JsonObject?.str(vararg keys: String): String =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.contentOrNull }?.trim() ?: ""

    private fun JsonObject?.intOrNull(vararg keys: String): Int? =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.intOrNull }

    private fun JsonObject?.bool(key: String, default: Boolean = false): Boolean =
        (this?.get(key) as? JsonPrimitive)?.booleanOrNull ?: default
}

private data class WriteTarget(val id: String, val name: String, val route: String)

/** IDs and exact names win. Never choose an arbitrary first hit from a search result. */
private fun writeCandidates(raw: String, targets: List<WriteTarget>): List<WriteTarget> {
    val query = raw.trim()
    if (query.isBlank()) return emptyList()
    return targets.filter { it.id.equals(query, true) }.ifEmpty {
        targets.filter { it.name.equals(query, true) || it.route.equals(query, true) }
    }.ifEmpty {
        targets.filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
    }
}

private fun unresolvedTarget(query: String, candidates: List<WriteTarget>): PtcHostToolOutcome {
    val message = if (candidates.isEmpty()) "请提供有效的名称或 ID" else "请确认目标后使用完整名称或 ID"
    val result = buildJsonObject {
        put("written", false)
        put("query", query)
        put("message", message)
        put("candidates", buildJsonArray {
            candidates.forEach { add(buildJsonObject { put("id", it.id); put("name", it.name) }) }
        })
    }
    return PtcHostToolOutcome(result.toString(), message, isWrite = true, isError = true)
}

private fun planDiff(existing: BuildPlan, proposed: BuildPlan): JsonObject = buildJsonObject {
    fun change(field: String, before: Int, after: Int) {
        if (before != after) put(field, buildJsonObject { put("before", before); put("after", after) })
    }
    change("from_level", existing.currentLevel, proposed.currentLevel)
    change("to_level", existing.targetLevel, proposed.targetLevel)
    if (existing.targetType == BuildPlanTargetType.CHARACTER) {
        change("from_normal", existing.currentNormalLevel, proposed.currentNormalLevel)
        change("to_normal", existing.targetNormalLevel, proposed.targetNormalLevel)
        change("from_skill", existing.currentSkillLevel, proposed.currentSkillLevel)
        change("to_skill", existing.targetSkillLevel, proposed.targetSkillLevel)
        change("from_burst", existing.currentBurstLevel, proposed.currentBurstLevel)
        change("to_burst", existing.targetBurstLevel, proposed.targetBurstLevel)
    }
}

private fun SavedTeamPlan.identity(): Pair<String, Set<String>> {
    val normalizedTitle = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC)
        .trim().lowercase().replace(Regex("""\s+"""), " ")
    val ids = members.mapTo(mutableSetOf()) {
        it.verifiedCharacterId?.trim()?.lowercase()?.takeIf(String::isNotEmpty) ?: "name:" + it.name.trim().lowercase()
    }
    return normalizedTitle to ids
}
