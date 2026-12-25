package com.mygenshin.core.genui.renderer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.action.ActionVerificationResult
import com.mygenshin.core.genui.action.GenUiActionDispatcher
import com.mygenshin.core.genui.action.GenUiActionValidator
import com.mygenshin.core.genui.action.GenUiWriteConfirmationRequest
import com.mygenshin.core.genui.action.UserInteractionToken
import com.mygenshin.core.genui.artifact.GenUiArtifactSheet
import com.mygenshin.core.genui.catalog.GenUiCatalogRegistry
import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.runtime.SurfaceRuntimeController
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.genui.state.PatchCommitResult
import com.mygenshin.core.genui.state.SurfaceStateStore
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.GenUiArtifactSpec
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiClientAction
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.GenUiValidationSeverity
import com.mygenshin.core.ptc.GenUiScriptExecutor
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.gsDialogSurface
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant

val LocalGenUiScriptExecutor = compositionLocalOf<GenUiScriptExecutor?> { null }

/**
 * Primary Compose host for a Generative UI Surface (`L1`–`L4`).
 *
 * Responsibilities:
 * - Owns/syncs [SurfaceStateStore] & optional L2 [SurfaceRuntimeController] for [surface]
 * - Displays host-recorded provenance & validation/unverified entity badges
 * - Mints [UserInteractionToken] strictly from real Compose UI callbacks
 * - Verifies all 5 checks via [GenUiActionValidator]
 * - Enforces mandatory Miuix [OverlayDialog] confirmation before any `write.*` action executes
 */
@Composable
fun GenUiSurfaceHost(
    surface: GenUiSurfaceRecord,
    wikiIndex: GenUiWikiIndex,
    actionDispatcher: GenUiActionDispatcher,
    modifier: Modifier = Modifier,
    completedActionKeys: Set<String> = emptySet(),
    budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    scriptExecutor: GenUiScriptExecutor? = LocalGenUiScriptExecutor.current,
    onPersistUserState: (surfaceId: String, userDataModel: JsonObject, stateRevision: Long, computedRevision: Long) -> Unit = { _, _, _, _ -> },
) {
    val store = remember(surface.surfaceId) {
        SurfaceStateStore(
            initial = GenUiLiveSurfaceState.fromRecord(surface),
            budget = budget,
        )
    }

    // Sync incoming streaming updates when server-side components or data change
    LaunchedEffect(surface.components, surface.initialDataModel, surface.validationIssues, surface.provenance) {
        val current = store.state.value
        if (current.componentsById.values.toList() != surface.components ||
            current.stateRevision == 0L && surface.activeDataModel != current.dataModel
        ) {
            // Re-sync structural updates while keeping any newer local user edits intact
            val mergedData = if (current.stateRevision > surface.stateRevision) {
                current.dataModel
            } else {
                surface.activeDataModel
            }
            surface.components.takeIf { it.isNotEmpty() }?.let { comps ->
                store.applyEnvelope(
                    com.mygenshin.core.model.GenUiEnvelope.UpdateComponents(
                        surfaceId = surface.surfaceId,
                        components = comps,
                    ),
                    provenance = surface.provenance,
                )
            }
            if (mergedData != store.state.value.dataModel) {
                store.applyEnvelope(
                    com.mygenshin.core.model.GenUiEnvelope.UpdateDataModel(
                        surfaceId = surface.surfaceId,
                        path = "",
                        value = mergedData,
                    ),
                    provenance = surface.provenance,
                )
            }
        }
    }

    val liveState by store.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val refreshRateHz = remember(view) {
        runCatching { view.display?.refreshRate }.getOrNull()?.takeIf { it >= 30f } ?: 60f
    }
    val logicSpec = liveState.extensionMeta?.logic
    val runtimeController = remember(surface.surfaceId, logicSpec, scriptExecutor, refreshRateHz) {
        if (logicSpec != null && scriptExecutor != null &&
            (logicSpec.script.isNotBlank() || logicSpec.handlers.isNotEmpty())
        ) {
            SurfaceRuntimeController(
                surfaceId = surface.surfaceId,
                logic = logicSpec,
                store = store,
                executor = scriptExecutor,
                scope = scope,
                displayRefreshRateHz = refreshRateHz,
                budget = budget,
                onStateCommitted = onPersistUserState,
            )
        } else {
            null
        }
    }

    LaunchedEffect(runtimeController) {
        runtimeController?.initializeAndCompute()
    }
    DisposableEffect(runtimeController) {
        onDispose {
            runtimeController?.close()
        }
    }

    var pendingConfirm by remember { mutableStateOf<GenUiWriteConfirmationRequest?>(null) }
    var openedArtifact by remember(surface.surfaceId) { mutableStateOf<GenUiArtifactSpec?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var localCompletedKeys by remember(surface.surfaceId) { mutableStateOf(emptySet<String>()) }
    var showDiagnostics by remember(surface.surfaceId) { mutableStateOf(false) }

    val mergedCompletedKeys = completedActionKeys + localCompletedKeys

    fun dispatchFromGesture(sourceComponentId: String, actionName: String, context: JsonObject) {
        val token = UserInteractionToken.mintFromUiGesture(
            surfaceId = liveState.surfaceId,
            sourceComponentId = sourceComponentId,
        )
        val clientAction = GenUiClientAction(
            name = actionName,
            surfaceId = liveState.surfaceId,
            sourceComponentId = sourceComponentId,
            timestampIso = Instant.now().toString(),
            context = context,
            interactionTokenId = token.tokenId,
        )
        when (val verified = GenUiActionValidator.verify(liveState, clientAction, token)) {
            is ActionVerificationResult.Rejected -> {
                actionFeedback = "操作被拦截：${verified.reason}"
                return
            }
            ActionVerificationResult.Valid -> Unit
        }

        if (actionName == "artifact.open") {
            val spec = liveState.extensionMeta?.artifact
            if (spec != null) {
                openedArtifact = spec
            } else {
                actionFeedback = "未找到对应的隔离交互视图内容"
            }
            return
        }

        if (actionName in GenUiCatalogRegistry.WRITE_ACTION_NAMES) {
            val confirmReq = actionDispatcher.describeWriteConfirmation(clientAction)
            if (confirmReq != null) {
                pendingConfirm = confirmReq
                return
            }
        }

        scope.launch {
            val outcome = actionDispatcher.dispatchVerified(clientAction, confirmedByUser = false)
            if (outcome.message.isNotBlank()) actionFeedback = outcome.message
            outcome.completedKey?.let { localCompletedKeys = localCompletedKeys + it }
        }
    }

    fun handleUserInput(path: String, value: JsonElement) {
        val controller = runtimeController
        if (controller != null) {
            controller.onUserInput(path, value)
            return
        }
        when (store.applyUserInput(path, value)) {
            is PatchCommitResult.Committed -> {
                val updated = store.state.value
                onPersistUserState(
                    updated.surfaceId,
                    updated.dataModel,
                    updated.stateRevision,
                    updated.computedRevision,
                )
            }
            is PatchCommitResult.RejectedBudget -> Unit
            is PatchCommitResult.RejectedStale -> Unit
        }
    }

    fun handleLocalFunctionCall(fnName: String, payload: JsonObject) {
        val controller = runtimeController
        if (controller == null) {
            actionFeedback = "当前视图未启用 L2 本地逻辑运行时"
            return
        }
        controller.dispatchLocalHandler(fnName, payload)
    }

    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        if (!liveState.isReadyToRender) {
            GenUiSurfaceLoadingSkeleton()
        } else {
            val hasBlockingError = liveState.validationIssues.any {
                it.severity == GenUiValidationSeverity.ERROR &&
                    (it.code == "COMPONENT_CYCLE_DETECTED" ||
                        it.code == "TREE_DEPTH_EXCEEDED" ||
                        it.code == "EXPANDED_NODE_BUDGET_EXCEEDED" ||
                        it.code == "DATA_MODEL_TOO_LARGE")
            }

            // Host-recorded provenance & diagnostics strip
            GenUiProvenanceHeader(
                provenanceLabel = liveState.provenance.displayLabel,
                tierLabel = liveState.tier.name,
                unverifiedCount = liveState.provenance.unverifiedEntities.size,
                issueCount = liveState.validationIssues.size,
                expanded = showDiagnostics,
                onToggle = { showDiagnostics = !showDiagnostics },
            )

            if (showDiagnostics && liveState.validationIssues.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                        .squircleBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.5f), GsTheme.shapes.cardInner)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    liveState.validationIssues.take(6).forEach { issue ->
                        Text(
                            text = "[${issue.code}] ${issue.message}",
                            style = MiuixTheme.textStyles.footnote2,
                            color = if (issue.severity == GenUiValidationSeverity.ERROR) {
                                colorScheme.error
                            } else {
                                colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                }
            }

            if (hasBlockingError) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleClip(GsTheme.shapes.cardInner)
                        .squircleBackground(colorScheme.errorContainer, GsTheme.shapes.cardInner)
                        .squircleBorder(0.75.dp, colorScheme.error.copy(alpha = 0.45f), GsTheme.shapes.cardInner)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "交互视图未通过安全与预算校验，已降级保护",
                        style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.Medium),
                        color = colorScheme.error,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = liveState.validationIssues
                            .filter { it.severity == GenUiValidationSeverity.ERROR }
                            .joinToString("\n") { "• ${it.message}" },
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            } else {
                val renderContext = GenUiRenderContext(
                    surface = liveState,
                    wikiIndex = wikiIndex,
                    budget = budget,
                    completedActionKeys = mergedCompletedKeys,
                    onUserInput = ::handleUserInput,
                    onGestureAction = ::dispatchFromGesture,
                    onLocalFunctionCall = ::handleLocalFunctionCall,
                )
                val nodeCounter = remember(liveState.surfaceId, liveState.stateRevision, liveState.componentsById.size) {
                    IntArray(1)
                }
                nodeCounter[0] = 0
                GenUiRenderNode(
                    nodeId = "root",
                    scopePrefix = "",
                    depth = 1,
                    expandedCounter = nodeCounter,
                    ctx = renderContext,
                )
            }
        }

        if (!actionFeedback.isNullOrBlank()) {
            Text(
                text = actionFeedback.orEmpty(),
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    val confirmReq = pendingConfirm
    OverlayDialog(
        show = confirmReq != null,
        title = confirmReq?.title.orEmpty(),
        summary = confirmReq?.summary.orEmpty(),
        onDismissRequest = { pendingConfirm = null },
        surface = gsDialogSurface(),
    ) {
        if (confirmReq != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                confirmReq.detailLines.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { pendingConfirm = null },
                        minHeight = 38.dp,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.textButtonColors(),
                    )
                    TextButton(
                        text = "确认写入",
                        onClick = {
                            val confirmedAction = confirmReq.action
                            pendingConfirm = null
                            scope.launch {
                                val outcome = actionDispatcher.dispatchVerified(
                                    action = confirmedAction,
                                    confirmedByUser = true,
                                )
                                if (outcome.message.isNotBlank()) actionFeedback = outcome.message
                                outcome.completedKey?.let { localCompletedKeys = localCompletedKeys + it }
                            }
                        },
                        minHeight = 38.dp,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    val artifactSnapshot = remember(openedArtifact, liveState.dataModel) {
        val path = openedArtifact?.dataSnapshotPath
        if (!path.isNullOrBlank()) {
            (JsonPointer.get(liveState.dataModel, path) as? JsonObject) ?: liveState.dataModel
        } else {
            liveState.dataModel
        }
    }
    GenUiArtifactSheet(
        artifact = openedArtifact,
        dataSnapshot = artifactSnapshot,
        budget = budget,
        onDismiss = { openedArtifact = null },
    )
}

@Composable
fun GenUiSurfaceLoadingSkeleton(modifier: Modifier = Modifier) {
    val colorScheme = MiuixTheme.colorScheme
    val shape = GsTheme.shapes.cardInner
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(shape)
            .squircleBackground(colorScheme.surfaceContainer, shape)
            .squircleBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.35f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "正在生成交互界面…",
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        InfiniteProgressIndicator(modifier = Modifier.fillMaxWidth(0.55f))
    }
}

@Composable
private fun GenUiProvenanceHeader(
    provenanceLabel: String,
    tierLabel: String,
    unverifiedCount: Int,
    issueCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$tierLabel · $provenanceLabel",
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.chip)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            if (unverifiedCount > 0) {
                Text(
                    text = "$unverifiedCount 项未核验",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.error,
                    modifier = Modifier
                        .squircleBackground(colorScheme.errorContainer, GsTheme.shapes.chip)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        if (issueCount > 0) {
            Text(
                text = if (expanded) "收起校验" else "校验($issueCount)",
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.primary,
                modifier = Modifier
                    .squircleClip(GsTheme.shapes.chip)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
