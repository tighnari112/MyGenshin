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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
    selectedUid: String? = null,
) {
    var syncedUid by rememberSaveable(selectedUid) { mutableStateOf<String?>(null) }
    var syncedCharPity by rememberSaveable(selectedUid) { mutableIntStateOf(0) }
    var syncedCharGuaranteed by rememberSaveable(selectedUid) { mutableStateOf(false) }
    var syncedWeaponPity by rememberSaveable(selectedUid) { mutableIntStateOf(0) }
    var syncNotice by rememberSaveable(selectedUid) { mutableStateOf<String?>(null) }
    var hasLoadedSummary by rememberSaveable(selectedUid) { mutableStateOf(false) }

    LaunchedEffect(gachaRepository, selectedUid) {
        if (hasLoadedSummary) return@LaunchedEffect
        val uids: List<String> = runCatching { gachaRepository.observeTrackedUids().first() }.getOrDefault(emptyList())
        val targetUid = selectedUid?.takeIf { it in uids } ?: uids.firstOrNull()
        if (targetUid != null) {
            val records = runCatching { gachaRepository.observeRecords(targetUid).first() }.getOrDefault(emptyList())
            val summary = if (records.isNotEmpty()) UigfGachaParser.analyze(targetUid, records) else null
            if (summary != null) {
                val extracted = WishPlannerEngine.extractPityFromSummary(summary)
                syncedUid = targetUid
                syncedCharPity = extracted.charPity
                syncedCharGuaranteed = extracted.charGuaranteed
                syncedWeaponPity = extracted.weaponPity
                syncNotice = "已同步 UID $targetUid 当前垫抽与保底状态"
            } else {
                syncNotice = "当前未读取到抽卡记录，已切换为手动填写模式"
            }
        } else {
            syncNotice = "本地暂无抽卡记录，可直接手动填写当前垫抽"
        }
        hasLoadedSummary = true
    }

    WishPlannerScreen(
        initialSyncedUid = syncedUid,
        initialCharPity = syncedCharPity,
        initialCharGuaranteed = syncedCharGuaranteed,
        initialWeaponPity = syncedWeaponPity,
        syncNotice = syncNotice,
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
    syncNotice: String? = null,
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
                    syncNotice = syncNotice,
                )
            }

            val hasTarget = target.targetCharCopies > 0 || target.targetWeaponCopies > 0
            if (hasTarget && result.worstCasePulls > 0 && result.curvePoints.size >= 2) {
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
                        canMinus = targetCharCopies > 0,
                        canPlus = targetCharCopies < 7,
                        onMinus = { targetCharCopies = (targetCharCopies - 1).coerceAtLeast(0) },
                        onPlus = { targetCharCopies = (targetCharCopies + 1).coerceAtMost(7) },
                    )
                    Spacer(Modifier.height(spacing.sm))
                    StepperRow(
                        label = "目标 UP 武器把数",
                        valueText = if (targetWeaponCopies == 0) "不抽" else "${targetWeaponCopies} 把",
                        canMinus = targetWeaponCopies > 0,
                        canPlus = targetWeaponCopies < 5,
                        onMinus = { targetWeaponCopies = (targetWeaponCopies - 1).coerceAtLeast(0) },
                        onPlus = { targetWeaponCopies = (targetWeaponCopies + 1).coerceAtMost(5) },
                    )
                    if (targetCharCopies > 0) {
                        Spacer(Modifier.height(spacing.md))
                        FineStepperBlock(
                            label = "角色池已垫抽数",
                            valueText = "$charPity / 90",
                            canMinus = charPity > 0,
                            canPlus = charPity < 89,
                            onStep = { delta -> charPity = (charPity + delta).coerceIn(0, 89) },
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
                        FineStepperBlock(
                            label = "武器池已垫抽数",
                            valueText = "$weaponPity / 80",
                            canMinus = weaponPity > 0,
                            canPlus = weaponPity < 79,
                            onStep = { delta -> weaponPity = (weaponPity + delta).coerceIn(0, 79) },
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
                        canMinus = abyssStars > 0,
                        canPlus = abyssStars < 36,
                        onMinus = { abyssStars = (abyssStars - 3).coerceAtLeast(0) },
                        onPlus = { abyssStars = (abyssStars + 3).coerceAtMost(36) },
                    )
                    Spacer(Modifier.height(spacing.xs))
                    StepperRow(
                        label = "幻想真境剧诗每期幕数",
                        valueText = "$theaterActs 幕",
                        canMinus = theaterActs > 0,
                        canPlus = theaterActs < 10,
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
    syncNotice: String?,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val hasTarget = target.targetCharCopies > 0 || target.targetWeaponCopies > 0
    val guaranteedHard = hasTarget && result.budgetPulls >= result.worstCasePulls
    val pct = result.successProbability * 100.0
    val pctLabel = when {
        !hasTarget -> "—"
        guaranteedHard -> "100%"
        pct >= 99.95 -> ">99.9%"
        else -> String.format(Locale.US, "%.1f%%", pct)
    }
    val verdict = when {
        !hasTarget -> "请选择目标"
        guaranteedHard -> "已达保底"
        pct >= 95.0 -> "极高把握"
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
                    text = "目标达成概率",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = pctLabel,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.title1, FontWeight.Bold).copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (hasTarget && (guaranteedHard || pct >= 75.0)) {
                        colorScheme.primary
                    } else {
                        colorScheme.onSurface
                    },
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
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (!syncNotice.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = syncNotice,
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (hasTarget) {
            Spacer(Modifier.height(spacing.md))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    WishStatTile(
                        label = "期望抽数",
                        value = "${String.format(Locale.US, "%.1f", result.expectedPulls)} 抽",
                        modifier = Modifier.weight(1f),
                    )
                    WishStatTile(
                        label = "50% 分位",
                        value = "${result.p50Pulls} 抽",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    WishStatTile(
                        label = "90% 稳妥",
                        value = "${result.p90Pulls} 抽",
                        modifier = Modifier.weight(1f),
                    )
                    WishStatTile(
                        label = "最坏保底",
                        value = "${result.worstCasePulls} 抽",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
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
    Row(
        modifier = modifier
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = GsTheme.typography.numberBody,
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
    val coversHardPity = result.budgetPulls >= result.worstCasePulls

    GsCard {
        Text(
            text = "累积概率曲线 (CDF)",
            style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.Medium),
            color = colorScheme.onSurface,
        )
        Text(
            text = if (coversHardPity) {
                "当前预算 ${result.budgetPulls} 抽已覆盖最坏保底 (${result.worstCasePulls} 抽) · 点击节点查看分位"
            } else {
                "点击节点查看抽数对应成功率 · 金线标记当前预算 (${result.budgetPulls} 抽)"
            },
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
    val height = 180.0
    val padLeft = 36.0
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

    val clampedBudget = result.budgetPulls.coerceAtMost(result.worstCasePulls)
    val budgetX = sx(clampedBudget)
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
                // Horizontal 0%, 50%, 90%, 100% guide lines
                listOf(0.0 to "0%", 0.5 to "50%", 0.9 to "90%", 1.0 to "100%").forEach { (p, label) ->
                    val y = sy(p)
                    add(
                        buildJsonObject {
                            put("type", "line")
                            put("x1", padLeft)
                            put("y1", y)
                            put("x2", width - padRight)
                            put("y2", y)
                            put("stroke", if (p == 0.0) "outline" else "dividerLine")
                            put("strokeWidth", if (p == 0.0) 1.0 else 0.75)
                        },
                    )
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("x", 2.0)
                            put("y", y + 3.5)
                            put("text", label)
                            put("color", "onSurfaceVariant")
                            put("size", 10.5)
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
                        put("stroke", "element.geo")
                        put("strokeWidth", 1.5)
                    },
                )
                // Main CDF curve
                add(
                    buildJsonObject {
                        put("type", "path")
                        put("d", pathData)
                        put("stroke", "primary")
                        put("strokeWidth", 2.4)
                    },
                )
                // Highlight key quantile points (P50, P90) + sparse interactive markers
                val keyPulls = setOf(result.p50Pulls, result.p90Pulls, result.worstCasePulls)
                result.curvePoints.forEachIndexed { idx, pt ->
                    if (pt.pulls in keyPulls || idx % 4 == 0) {
                        add(
                            buildJsonObject {
                                put("type", "circle")
                                put("cx", sx(pt.pulls))
                                put("cy", sy(pt.probability))
                                put("r", if (pt.pulls in keyPulls) 4.0 else 2.8)
                                put("fill", "primary")
                                put(
                                    "tooltip",
                                    "${pt.pulls} 抽 · 达成概率 ${String.format(Locale.US, "%.1f%%", pt.probability * 100.0)}",
                                )
                            },
                        )
                    }
                }
                // Highlight budget point
                val budgetTip = if (result.budgetPulls >= result.worstCasePulls) {
                    "当前预算 ${result.budgetPulls} 抽 · 已覆盖最坏保底 (${result.worstCasePulls} 抽)"
                } else {
                    "当前预算 ${result.budgetPulls} 抽 · ${String.format(Locale.US, "%.1f%%", result.successProbability * 100.0)}"
                }
                add(
                    buildJsonObject {
                        put("type", "circle")
                        put("cx", budgetX)
                        put("cy", budgetY)
                        put("r", 5.5)
                        put("fill", "element.geo")
                        put("tooltip", budgetTip)
                    },
                )
                // X axis labels (left, middle P50, right worst-case)
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("x", padLeft)
                        put("y", height - 6.0)
                        put("text", "0抽")
                        put("color", "onSurfaceVariant")
                        put("size", 10.5)
                    },
                )
                if (result.p50Pulls in 1 until result.worstCasePulls) {
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("x", sx(result.p50Pulls))
                            put("y", height - 6.0)
                            put("text", "${result.p50Pulls}抽")
                            put("color", "onSurfaceVariant")
                            put("size", 10.5)
                            put("align", "center")
                        },
                    )
                }
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("x", width - padRight)
                        put("y", height - 6.0)
                        put("text", "${result.worstCasePulls}抽")
                        put("color", "onSurfaceVariant")
                        put("size", 10.5)
                        put("align", "right")
                    },
                )
            },
        )
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    canMinus: Boolean = true,
    canPlus: Boolean = true,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepPill(text = "−", enabled = canMinus, onClick = onMinus)
            Text(
                text = valueText,
                style = GsTheme.typography.numberBody,
                color = colorScheme.onSurface,
                modifier = Modifier
                    .widthIn(min = 52.dp)
                    .padding(horizontal = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            StepPill(text = "+", enabled = canPlus, onClick = onPlus)
        }
    }
}

@Composable
private fun FineStepperBlock(
    label: String,
    valueText: String,
    canMinus: Boolean,
    canPlus: Boolean,
    onStep: (Int) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = GsTheme.typography.numberBody,
                color = colorScheme.primary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StepPill(text = "−5", enabled = canMinus, onClick = { onStep(-5) }, modifier = Modifier.weight(1f))
            StepPill(text = "−1", enabled = canMinus, onClick = { onStep(-1) }, modifier = Modifier.weight(1f))
            StepPill(text = "+1", enabled = canPlus, onClick = { onStep(1) }, modifier = Modifier.weight(1f))
            StepPill(text = "+5", enabled = canPlus, onClick = { onStep(5) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun StepPill(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .squircleClip(GsTheme.shapes.tag)
            .squircleBackground(
                color = if (enabled) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer,
                cornerRadius = GsTheme.shapes.tag,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
            color = if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f),
        )
    }
}
