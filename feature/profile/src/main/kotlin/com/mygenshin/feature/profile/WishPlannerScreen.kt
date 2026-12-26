package com.mygenshin.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.canvas.GenUiCanvasView
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.UigfGachaParser
import com.mygenshin.core.model.WishBudgetEstimate
import com.mygenshin.core.model.WishIncomeInput
import com.mygenshin.core.model.WishPlanResult
import com.mygenshin.core.model.WishPlanTarget
import com.mygenshin.core.model.WishPlannerEngine
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.gsDigitsOnlyTransformation
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WishPlannerRoute(
    gachaRepository: GachaRepository,
    onBack: () -> Unit,
) {
    var syncedUid by rememberSaveable { mutableStateOf<String?>(null) }
    var syncedCharPity by rememberSaveable { mutableIntStateOf(0) }
    var syncedCharGuaranteed by rememberSaveable { mutableStateOf(false) }
    var syncedWeaponPity by rememberSaveable { mutableIntStateOf(0) }
    var hasLoadedSummary by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(gachaRepository) {
        if (hasLoadedSummary) return@LaunchedEffect
        val uids: List<String> = runCatching { gachaRepository.observeTrackedUids().first() }.getOrDefault(emptyList())
        val firstUid = uids.firstOrNull()
        if (firstUid != null) {
            val records = runCatching { gachaRepository.observeRecords(firstUid).first() }.getOrDefault(emptyList())
            val summary = if (records.isNotEmpty()) UigfGachaParser.analyze(firstUid, records) else null
            val extracted = WishPlannerEngine.extractPityFromSummary(summary)
            syncedUid = firstUid
            syncedCharPity = extracted.charPity
            syncedCharGuaranteed = extracted.charGuaranteed
            syncedWeaponPity = extracted.weaponPity
        }
        hasLoadedSummary = true
    }

    WishPlannerScreen(
        initialSyncedUid = syncedUid,
        initialCharPity = syncedCharPity,
        initialCharGuaranteed = syncedCharGuaranteed,
        initialWeaponPity = syncedWeaponPity,
        onBack = onBack,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WishPlannerScreen(
    initialSyncedUid: String? = null,
    initialCharPity: Int = 0,
    initialCharGuaranteed: Boolean = false,
    initialWeaponPity: Int = 0,
    onBack: () -> Unit = {},
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing

    var primogemsText by rememberSaveable { mutableStateOf("4800") }
    var fatesText by rememberSaveable { mutableStateOf("20") }
    var daysText by rememberSaveable { mutableStateOf("21") }
    var extraGemsText by rememberSaveable { mutableStateOf("0") }
    var hasWelkin by rememberSaveable { mutableStateOf(true) }
    var hasBattlePass by rememberSaveable { mutableStateOf(false) }
    var includeEvents by rememberSaveable { mutableStateOf(true) }
    var abyssStars by rememberSaveable { mutableIntStateOf(36) }
    var theaterActs by rememberSaveable { mutableIntStateOf(8) }

    var targetCharCopies by rememberSaveable { mutableIntStateOf(1) }
    var targetWeaponCopies by rememberSaveable { mutableIntStateOf(0) }
    var charPity by rememberSaveable(initialSyncedUid, initialCharPity) { mutableIntStateOf(initialCharPity) }
    var charGuaranteed by rememberSaveable(initialSyncedUid, initialCharGuaranteed) {
        mutableStateOf(initialCharGuaranteed)
    }
    var charRadiance by rememberSaveable { mutableIntStateOf(0) }
    var weaponPity by rememberSaveable(initialSyncedUid, initialWeaponPity) { mutableIntStateOf(initialWeaponPity) }
    var weaponFatePoints by rememberSaveable { mutableIntStateOf(0) }

    val incomeInput = remember(
        primogemsText, fatesText, daysText, extraGemsText,
        hasWelkin, hasBattlePass, includeEvents, abyssStars, theaterActs,
    ) {
        WishIncomeInput(
            currentPrimogems = primogemsText.toIntOrNull() ?: 0,
            currentIntertwinedFates = fatesText.toIntOrNull() ?: 0,
            daysRemaining = (daysText.toIntOrNull() ?: 0).coerceIn(0, 365),
            hasWelkin = hasWelkin,
            hasBattlePass = hasBattlePass,
            abyssStarsPerCycle = abyssStars,
            theaterActsPerCycle = theaterActs,
            extraPrimogems = extraGemsText.toIntOrNull() ?: 0,
            includeEventsEstimate = includeEvents,
        )
    }

    val target = remember(
        targetCharCopies, targetWeaponCopies, charPity,
        charGuaranteed, charRadiance, weaponPity, weaponFatePoints,
    ) {
        WishPlanTarget(
            targetCharCopies = targetCharCopies,
            targetWeaponCopies = targetWeaponCopies,
            charPity = charPity,
            charGuaranteed = charGuaranteed,
            charRadianceCounter = charRadiance,
            weaponPity = weaponPity,
            weaponFatePoints = weaponFatePoints,
        )
    }

    val budget = remember(incomeInput) { WishPlannerEngine.estimateBudget(incomeInput) }
    val result = remember(budget.totalPulls, target) {
        WishPlannerEngine.computePlan(budget.totalPulls, target)
    }

    Scaffold(containerColor = colorScheme.surface) { innerPadding ->
        GsPage(
            title = "抽卡概率规划",
            contentPadding = innerPadding,
        ) {
            item(key = "hero_result") {
                WishResultHeroCard(
                    budget = budget,
                    result = result,
                    target = target,
                    syncedUid = initialSyncedUid,
                )
            }

            if (result.worstCasePulls > 0 && result.curvePoints.size >= 2) {
                item(key = "cdf_canvas") {
                    WishProbabilityCurveCard(result = result)
                }
            }

            item(key = "target_header") {
                GsSectionHeader(title = "抽取目标与当前垫抽")
            }
            item(key = "target_card") {
                GsCard {
                    StepperRow(
                        label = "目标 UP 角色金数",
                        valueText = if (targetCharCopies == 0) "不抽" else "${targetCharCopies} 金",
                        onMinus = { targetCharCopies = (targetCharCopies - 1).coerceAtLeast(0) },
                        onPlus = { targetCharCopies = (targetCharCopies + 1).coerceAtMost(7) },
                    )
                    Spacer(Modifier.height(spacing.sm))
                    StepperRow(
                        label = "目标 UP 武器把数",
                        valueText = if (targetWeaponCopies == 0) "不抽" else "${targetWeaponCopies} 把",
                        onMinus = { targetWeaponCopies = (targetWeaponCopies - 1).coerceAtLeast(0) },
                        onPlus = { targetWeaponCopies = (targetWeaponCopies + 1).coerceAtMost(5) },
                    )
                    if (targetCharCopies > 0) {
                        Spacer(Modifier.height(spacing.md))
                        StepperRow(
                            label = "角色池已垫抽数",
                            valueText = "$charPity / 90",
                            onMinus = { charPity = (charPity - 5).coerceAtLeast(0) },
                            onPlus = { charPity = (charPity + 5).coerceAtMost(89) },
                            fineStepMinus = { charPity = (charPity - 1).coerceAtLeast(0) },
                            fineStepPlus = { charPity = (charPity + 1).coerceAtMost(89) },
                        )
                        Spacer(Modifier.height(spacing.xs))
                        SwitchPreference(
                            checked = charGuaranteed,
                            onCheckedChange = { charGuaranteed = it },
                            title = "角色池处于大保底",
                            summary = "上次 5★ 歪了常驻角色时开启",
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "捕获明光连歪计数",
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (0..3).forEach { cnt ->
                                    GsChip(
                                        label = "$cnt",
                                        selected = charRadiance == cnt,
                                        onClick = { charRadiance = cnt },
                                    )
                                }
                            }
                        }
                    }
                    if (targetWeaponCopies > 0) {
                        Spacer(Modifier.height(spacing.md))
                        StepperRow(
                            label = "武器池已垫抽数",
                            valueText = "$weaponPity / 80",
                            onMinus = { weaponPity = (weaponPity - 5).coerceAtLeast(0) },
                            onPlus = { weaponPity = (weaponPity + 5).coerceAtMost(79) },
                            fineStepMinus = { weaponPity = (weaponPity - 1).coerceAtLeast(0) },
                            fineStepPlus = { weaponPity = (weaponPity + 1).coerceAtMost(79) },
                        )
                        Spacer(Modifier.height(spacing.xs))
                        SwitchPreference(
                            checked = weaponFatePoints >= 1,
                            onCheckedChange = { weaponFatePoints = if (it) 1 else 0 },
                            title = "武器池已定轨 1/1",
                            summary = "当前 5.0+ 武器池定轨满值下金必出",
                        )
                    }
                }
            }

            item(key = "budget_header") {
                GsSectionHeader(title = "原石与未来收入估算")
            }
            item(key = "budget_card") {
                GsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "当前原石",
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(4.dp))
                            GsTextField(
                                value = primogemsText,
                                onValueChange = { primogemsText = it },
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = DpSize(12.dp, 10.dp),
                                cornerRadius = 12.dp,
                                label = "0",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                inputTransformation = remember { gsDigitsOnlyTransformation(7) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "纠缠之缘",
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(4.dp))
                            GsTextField(
                                value = fatesText,
                                onValueChange = { fatesText = it },
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = DpSize(12.dp, 10.dp),
                                cornerRadius = 12.dp,
                                label = "0",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                inputTransformation = remember { gsDigitsOnlyTransformation(4) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "攒石天数",
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(4.dp))
                            GsTextField(
                                value = daysText,
                                onValueChange = { daysText = it },
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = DpSize(12.dp, 10.dp),
                                cornerRadius = 12.dp,
                                label = "21",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                inputTransformation = remember { gsDigitsOnlyTransformation(3) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "额外原石（探索/任务）",
                                style = MiuixTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(4.dp))
                            GsTextField(
                                value = extraGemsText,
                                onValueChange = { extraGemsText = it },
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = DpSize(12.dp, 10.dp),
                                cornerRadius = 12.dp,
                                label = "0",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                inputTransformation = remember { gsDigitsOnlyTransformation(6) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.sm))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(21 to "半版本 21天", 42 to "一版本 42天", 84 to "两版本 84天").forEach { (d, lbl) ->
                            GsChip(
                                label = lbl,
                                selected = daysText == d.toString(),
                                onClick = { daysText = d.toString() },
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.sm))
                    SwitchPreference(
                        checked = hasWelkin,
                        onCheckedChange = { hasWelkin = it },
                        title = "空月祝福（小月卡）",
                        summary = "每日 +90 原石",
                    )
                    SwitchPreference(
                        checked = hasBattlePass,
                        onCheckedChange = { hasBattlePass = it },
                        title = "珍珠纪行（大月卡）",
                        summary = "每版本折算 680 原石 + 4 纠缠之缘",
                    )
                    SwitchPreference(
                        checked = includeEvents,
                        onCheckedChange = { includeEvents = it },
                        title = "计入版本活动估算",
                        summary = "按每日约 40 原石保守折算",
                    )
                    Spacer(Modifier.height(spacing.xs))
                    StepperRow(
                        label = "深境螺旋每期星数",
                        valueText = "$abyssStars ★",
                        onMinus = { abyssStars = (abyssStars - 3).coerceAtLeast(0) },
                        onPlus = { abyssStars = (abyssStars + 3).coerceAtMost(36) },
                    )
                    Spacer(Modifier.height(spacing.xs))
                    StepperRow(
                        label = "幻想真境剧诗每期幕数",
                        valueText = "$theaterActs 幕",
                        onMinus = { theaterActs = (theaterActs - 2).coerceAtLeast(0) },
                        onPlus = { theaterActs = (theaterActs + 2).coerceAtMost(10) },
                    )
                }
            }

            item(key = "income_breakdown") {
                GsCard {
                    Text(
                        text = "预算来源拆解 · 共 ${budget.totalPulls} 抽",
                        style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(spacing.xs))
                    val rows = listOf(
                        "每日委托" to "${budget.commissionPrimogems} 原石",
                        "空月祝福" to "${budget.welkinPrimogems} 原石",
                        "珍珠纪行" to "${budget.battlePassPrimogems} 原石 + ${budget.battlePassFates} 粉球",
                        "深境螺旋 + 剧诗" to "${budget.abyssPrimogems + budget.theaterPrimogems} 原石",
                        "版本活动 + 额外" to "${budget.eventPrimogems + budget.extraPrimogems} 原石",
                    )
                    rows.forEach { (k, v) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = k,
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Text(
                                text = v,
                                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                color = colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WishResultHeroCard(
    budget: WishBudgetEstimate,
    result: WishPlanResult,
    target: WishPlanTarget,
    syncedUid: String?,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val pct = result.successProbability * 100.0
    val pctLabel = String.format(Locale.US, "%.1f%%", pct)
    val verdict = when {
        target.targetCharCopies == 0 && target.targetWeaponCopies == 0 -> "请选择目标"
        pct >= 99.9 -> "稳拿必出"
        pct >= 80.0 -> "大概率拿下"
        pct >= 50.0 -> "五五开看脸"
        else -> "预算偏紧"
    }

    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "精确达成概率",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = pctLabel,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.title1, FontWeight.Bold).copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (pct >= 75.0) colorScheme.primary else colorScheme.onSurface,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Box(
                    modifier = Modifier
                        .squircleBackground(colorScheme.primaryContainer, GsTheme.shapes.tag)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = verdict,
                        style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
                        color = colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "可用 ${budget.totalPulls} 抽",
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (syncedUid != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "已自动载入 UID $syncedUid 的抽卡垫抽状态",
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.primary,
            )
        }
        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            WishStatTile("期望抽数", String.format(Locale.US, "%.1f", result.expectedPulls), Modifier.weight(1f))
            WishStatTile("50% 分位", "${result.p50Pulls} 抽", Modifier.weight(1f))
            WishStatTile("90% 稳妥", "${result.p90Pulls} 抽", Modifier.weight(1f))
            WishStatTile("最坏保底", "${result.worstCasePulls} 抽", Modifier.weight(1f))
        }
    }
}

@Composable
private fun WishStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold).copy(
                fontFeatureSettings = "tnum",
            ),
            color = colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun WishProbabilityCurveCard(result: WishPlanResult) {
    val colorScheme = MiuixTheme.colorScheme
    val canvasNode = remember(result) {
        GenUiComponentNode(
            id = "wish_cdf_curve",
            component = "CanvasView",
            props = buildWishCdfCanvasProps(result),
        )
    }
    val emptyData = remember { buildJsonObject {} }

    GsCard {
        Text(
            text = "精确累积概率曲线 (CDF)",
            style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.Medium),
            color = colorScheme.onSurface,
        )
        Text(
            text = "点击节点查看抽数对应成功率 · 竖线标记当前预算 (${result.budgetPulls} 抽)",
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(8.dp))
        GenUiCanvasView(
            node = canvasNode,
            dataModel = emptyData,
            scopePrefix = "",
            budget = GenUiBudgetConfig.DEFAULT,
            onTapAction = { _, _ -> },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun buildWishCdfCanvasProps(result: WishPlanResult): JsonObject {
    val width = 340.0
    val height = 176.0
    val padLeft = 32.0
    val padRight = 14.0
    val padTop = 18.0
    val padBottom = 26.0
    val plotW = width - padLeft - padRight
    val plotH = height - padTop - padBottom
    val maxX = result.worstCasePulls.coerceAtLeast(1).toDouble()

    fun sx(pulls: Int): Double = padLeft + (pulls.coerceIn(0, result.worstCasePulls) / maxX) * plotW
    fun sy(prob: Double): Double = padTop + (1.0 - prob.coerceIn(0.0, 1.0)) * plotH

    val pathData = buildString {
        result.curvePoints.forEachIndexed { index, pt ->
            val x = sx(pt.pulls)
            val y = sy(pt.probability)
            append(if (index == 0) "M" else " L")
            append(String.format(Locale.US, "%.1f %.1f", x, y))
        }
    }

    val budgetX = sx(result.budgetPulls)
    val budgetY = sy(result.successProbability)

    return buildJsonObject {
        put("width", width)
        put("height", height)
        put(
            "viewport",
            buildJsonObject {
                put("width", width)
                put("height", height)
            },
        )
        put(
            "layers",
            buildJsonArray {
                // Horizontal 50% and 90% guide lines + baseline
                listOf(0.0 to "0%", 0.5 to "50%", 0.9 to "90%", 1.0 to "100%").forEach { (p, label) ->
                    val y = sy(p)
                    add(
                        buildJsonObject {
                            put("type", "line")
                            put("x1", padLeft)
                            put("y1", y)
                            put("x2", width - padRight)
                            put("y2", y)
                            put("stroke", if (p == 0.0) "outline" else "outlineVariant")
                            put("strokeWidth", if (p == 0.0) 1.0 else 0.8)
                        },
                    )
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("x", 2.0)
                            put("y", y + 3.0)
                            put("text", label)
                            put("fill", "onSurfaceVariant")
                            put("fontSize", 8.5)
                        },
                    )
                }
                // Budget vertical marker line
                add(
                    buildJsonObject {
                        put("type", "line")
                        put("x1", budgetX)
                        put("y1", padTop)
                        put("x2", budgetX)
                        put("y2", padTop + plotH)
                        put("stroke", "warning")
                        put("strokeWidth", 1.5)
                    },
                )
                // Main CDF path
                add(
                    buildJsonObject {
                        put("type", "path")
                        put("d", pathData)
                        put("stroke", "primary")
                        put("strokeWidth", 2.4)
                    },
                )
                // Interactive data dots
                result.curvePoints.forEachIndexed { idx, pt ->
                    if (idx % 2 == 0 || pt.pulls == result.budgetPulls || idx == result.curvePoints.lastIndex) {
                        val isBudget = pt.pulls == result.budgetPulls
                        add(
                            buildJsonObject {
                                put("type", "circle")
                                put("cx", sx(pt.pulls))
                                put("cy", sy(pt.probability))
                                put("r", if (isBudget) 5.0 else 3.2)
                                put("fill", if (isBudget) "warning" else "primary")
                                put(
                                    "tooltip",
                                    "${pt.pulls} 抽 · 达成概率 ${String.format(Locale.US, "%.1f%%", pt.probability * 100.0)}",
                                )
                            },
                        )
                    }
                }
                // Highlight budget point
                add(
                    buildJsonObject {
                        put("type", "circle")
                        put("cx", budgetX)
                        put("cy", budgetY)
                        put("r", 5.5)
                        put("fill", "warning")
                        put(
                            "tooltip",
                            "当前预算 ${result.budgetPulls} 抽 · ${String.format(Locale.US, "%.1f%%", result.successProbability * 100.0)}",
                        )
                    },
                )
                // X axis labels
                listOf(0, result.p50Pulls, result.worstCasePulls).distinct().forEach { xVal ->
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("x", (sx(xVal) - 10.0).coerceIn(padLeft, width - 30.0))
                            put("y", height - 6.0)
                            put("text", "${xVal}抽")
                            put("fill", "onSurfaceVariant")
                            put("fontSize", 8.5)
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    fineStepMinus: (() -> Unit)? = null,
    fineStepPlus: (() -> Unit)? = null,
) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (fineStepMinus != null) {
                StepPill("-5", onMinus)
                StepPill("-1", fineStepMinus)
            } else {
                StepPill("−", onMinus)
            }
            Text(
                text = valueText,
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold).copy(
                    fontFeatureSettings = "tnum",
                ),
                color = colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            if (fineStepPlus != null) {
                StepPill("+1", fineStepPlus)
                StepPill("+5", onPlus)
            } else {
                StepPill("+", onPlus)
            }
        }
    }
}

@Composable
private fun StepPill(
    text: String,
    onClick: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .squircleClip(GsTheme.shapes.tag)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = GsTheme.emphasized(MiuixTheme.textStyles.footnote2, FontWeight.SemiBold),
            color = colorScheme.onSurface,
        )
    }
}
