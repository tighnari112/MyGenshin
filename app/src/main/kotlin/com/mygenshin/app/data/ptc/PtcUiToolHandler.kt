package com.mygenshin.app.data.ptc

import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.protocol.A2uiProtocolAdapter
import com.mygenshin.core.genui.state.SurfaceLifecycleManager
import com.mygenshin.core.genui.validation.GenUiValidator
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiEnvelope
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiProvenanceSource
import com.mygenshin.core.model.GenUiTier
import com.mygenshin.core.model.GenUiValidationSeverity
import com.mygenshin.core.model.classifyToolProvenance
import com.mygenshin.core.ptc.PtcHostToolOutcome
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

internal class PtcUiToolHandler(
    private val snapshot: TurnWikiSnapshot,
    private val budget: GenUiBudgetConfig,
    private val onUiEnvelope: suspend (GenUiEnvelope, GenUiProvenanceRecord) -> Unit,
) {
    private val sources = LinkedHashSet<GenUiProvenanceSource>()

    fun recordSource(toolName: String) {
        classifyToolProvenance(toolName)?.let { synchronized(sources) { sources += it } }
    }

    suspend fun dispatch(toolName: String, args: JsonObject?): PtcHostToolOutcome = when (toolName) {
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
            val (envelopes, issues, summary) = parseAndValidateUiArgs(args)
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
            val (envelopes, issues, _, verifiedEntities, unverifiedEntities) = parseAndValidateUiArgs(args)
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
                val effectiveSources = synchronized(sources) { sources.toSet() }.ifEmpty {
                    setOf(GenUiProvenanceSource.MODEL_ASSUMED)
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
        else -> ptcError("未知 UI 工具: $toolName", "未知工具 $toolName")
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
                add(JsonPrimitive("text: x 按 align(left/center/right) 对齐，y 为行中心，size 为视口单位。横条两侧文字 y=条顶+条高/2，预留数字宽度。"))
                add(JsonPrimitive("堆叠占比条用 group.clip={x,y,width,height,radius} 统一裁剪直角色段。组外每段配一行 text，legendColor 与色段 fill 一致，说明占比的分母。"))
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

    private suspend fun parseAndValidateUiArgs(args: JsonObject?): ParsedUiValidationBundle {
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

        val wikiIndex = snapshot.index()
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
}
