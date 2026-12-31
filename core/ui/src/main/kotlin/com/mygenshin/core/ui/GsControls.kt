package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiMenu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.progressbar.ProgressBar as CouiProgressBar
import com.itos.coui.sheet.BottomSheet as CouiBottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.slider.Slider as CouiSlider
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.theme.CouiTheme
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsFontManager
import com.mygenshin.core.designsystem.theme.GsTheme

@Composable
fun GsText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    style: TextStyle = GsTheme.textStyles.main,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val pack = GsTheme.fontPack
    val resolvedColor = if (color.isSpecified) color else CouiTheme.contentColor
    val effectiveWeight = when {
        fontWeight != null -> GsFontManager.shiftedWeight(fontWeight, pack.baseWeight)
        else -> style.fontWeight
    }
    val effectiveFamily = when {
        fontFamily != null -> fontFamily
        fontWeight != null -> pack.forWeight(fontWeight)
        style.fontFamily != null -> style.fontFamily
        else -> pack.forWeight(style.fontWeight)
    }
    val merged = style.copy(
        color = resolvedColor,
        fontWeight = effectiveWeight,
        fontFamily = effectiveFamily,
        textAlign = textAlign ?: style.textAlign,
    )
    BasicText(
        text = text,
        modifier = modifier,
        style = merged,
        onTextLayout = onTextLayout,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
    )
}

@Composable
fun GsText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    style: TextStyle = GsTheme.textStyles.main,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val pack = GsTheme.fontPack
    val resolvedColor = if (color.isSpecified) color else CouiTheme.contentColor
    val effectiveWeight = when {
        fontWeight != null -> GsFontManager.shiftedWeight(fontWeight, pack.baseWeight)
        else -> style.fontWeight
    }
    val effectiveFamily = when {
        fontFamily != null -> fontFamily
        fontWeight != null -> pack.forWeight(fontWeight)
        style.fontFamily != null -> style.fontFamily
        else -> pack.forWeight(style.fontWeight)
    }
    val merged = style.copy(
        color = resolvedColor,
        fontWeight = effectiveWeight,
        fontFamily = effectiveFamily,
        textAlign = textAlign ?: style.textAlign,
    )
    BasicText(
        text = text,
        modifier = modifier,
        style = merged,
        onTextLayout = onTextLayout,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
    )
}

private val couiStandaloneRendererAvailable: Boolean by lazy {
    Build.VERSION.SDK_INT >= 34 && runCatching { CouiFloatingRenderer.standalone() }.isSuccess
}

@Composable
fun GsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    transparent: Boolean = false,
    danger: Boolean = false,
    backdrop: GsBackdrop? = null,
    contentPadding: PaddingValues = CouiButtonDefaults.contentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val isDark = GsTheme.isDark
    val colorScheme = GsTheme.colorScheme
    val style = when {
        primary -> CouiButtonStyle.Primary
        transparent -> CouiButtonStyle.Transparent
        else -> CouiButtonStyle.Secondary
    }
    val colors = when {
        danger && primary -> CouiButtonDefaults.primaryColors(colorScheme.error)
        danger && transparent -> CouiButtonDefaults.transparentColors(isDark).copy(
            content = colorScheme.error,
            disabledContent = colorScheme.error.copy(alpha = 0.38f),
        )
        danger -> CouiButtonDefaults.secondaryColors(isDark).copy(
            content = colorScheme.error,
            disabledContent = colorScheme.error.copy(alpha = 0.38f),
        )
        primary -> CouiButtonDefaults.primaryColors(isDark)
        transparent -> CouiButtonDefaults.transparentColors(isDark)
        else -> CouiButtonDefaults.secondaryColors(isDark)
    }
    val safeBackdrop = if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled && couiStandaloneRendererAvailable) {
        backdrop?.coui
    } else {
        null
    }
    CouiButton(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        backdrop = safeBackdrop,
        dark = isDark,
        style = style,
        colors = colors,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun GsTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    transparent: Boolean = false,
    danger: Boolean = false,
    minWidth: Dp = 64.dp,
    minHeight: Dp = 40.dp,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    backdrop: GsBackdrop? = null,
) {
    GsButton(
        onClick = onClick,
        modifier = modifier.widthIn(min = minWidth).heightIn(min = minHeight),
        enabled = enabled,
        primary = primary,
        transparent = transparent,
        danger = danger,
        backdrop = backdrop,
        contentPadding = insideMargin,
    ) {
        GsText(
            text = text,
            style = GsTheme.textStyles.button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun GsIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    GsButton(
        modifier = modifier.size(44.dp),
        onClick = onClick,
        enabled = enabled,
        transparent = true,
        contentPadding = PaddingValues(0.dp),
    ) {
        content()
    }
}

@Composable
fun GsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    onDragCheckedChange: ((Boolean) -> Unit)? = onCheckedChange,
) {
    CouiSwitch(
        modifier = modifier,
        checked = checked,
        onCheckedChange = onCheckedChange,
        dark = GsTheme.isDark,
        enabled = enabled,
        loading = loading,
        interactionSource = interactionSource,
        onDragCheckedChange = onDragCheckedChange,
        hapticFeedbackEnabled = GsTheme.effects.animationsEnabled,
    )
}

@Composable
fun GsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    showTickMarks: Boolean = false,
    enabled: Boolean = true,
    onValueChangeFinished: () -> Unit = {},
) {
    CouiSlider(
        modifier = modifier,
        value = value,
        onValueChange = onValueChange,
        dark = GsTheme.isDark,
        valueRange = valueRange,
        steps = steps,
        showTickMarks = showTickMarks,
        enabled = enabled,
        hapticEnabled = GsTheme.effects.animationsEnabled,
        onValueChangeFinished = onValueChangeFinished,
    )
}

@Composable
fun GsLinearProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = GsTheme.colorScheme.primary,
    trackColor: Color = GsTheme.colorScheme.surfaceContainerHighest,
    height: Dp = 6.dp,
) {
    val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val safeHeight = height.coerceAtLeast(1.dp)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        CouiProgressBar(
            modifier = modifier.fillMaxWidth().height(maxOf(safeHeight, 6.dp)),
            progress = clamped,
            playing = false,
            showConicLight = false,
            dark = GsTheme.isDark,
            thickness = safeHeight,
            color = color,
            trackColor = trackColor,
        )
    } else {
        Canvas(modifier = modifier.fillMaxWidth().height(safeHeight)) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, cornerRadius = radius)
            if (clamped > 0f) {
                drawRoundRect(
                    color = color,
                    size = Size(size.width * clamped, size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
fun GsInfiniteProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = GsTheme.colorScheme.primary,
    trackColor: Color = GsTheme.colorScheme.surfaceContainerHighest,
    height: Dp = 4.dp,
) {
    val animationsEnabled = GsTheme.effects.animationsEnabled
    val phase = if (animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "gsInfiniteProgress")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "gsInfiniteProgressPhase",
        )
        animated
    } else {
        0.35f
    }
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = radius)
        val segWidth = size.width * 0.34f
        val left = (size.width + segWidth) * phase - segWidth
        val clampedLeft = left.coerceIn(0f, size.width)
        val clampedRight = (left + segWidth).coerceIn(0f, size.width)
        val drawWidth = (clampedRight - clampedLeft).coerceAtLeast(0f)
        if (drawWidth > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(clampedLeft, 0f),
                size = Size(drawWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
fun GsCheckboxPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: (@Composable () -> Unit)? = null,
    iconSize: Dp = CouiPageDefaults.iconSize,
) {
    val source = remember { MutableInteractionSource() }
    CouiItem(
        modifier = modifier
            .couiButtonFeedback(GsTheme.isDark, source, true, list = true)
            .toggleable(checked, source, null, role = Role.Checkbox, onValueChange = onCheckedChange),
        icon = icon,
        iconSize = iconSize,
        title = { GsText(text = title, style = GsTheme.textStyles.main) },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            { GsText(text = text, style = GsTheme.textStyles.body2, color = GsTheme.colorScheme.onSurfaceVariantSummary) }
        },
        trailing = { Checkbox(checked = checked) },
    )
}

enum class GsGroupEdge { None, First, Last }

private fun Modifier.groupEdge(edge: GsGroupEdge): Modifier =
    if (edge == GsGroupEdge.None) this else defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp)

private fun itemPadding(edge: GsGroupEdge) = PaddingValues(
    start = CouiPageDefaults.rowPadding,
    end = CouiPageDefaults.rowPadding,
    top = CouiPageDefaults.contentPadding + if (edge == GsGroupEdge.First) 2.dp else 0.dp,
    bottom = CouiPageDefaults.contentPadding + if (edge == GsGroupEdge.Last) 2.dp else 0.dp,
)

/**
 * ColorOS 17 style clickable setting / navigation preference row backed by COUI `Item`.
 */
@Composable
fun GsArrowPreference(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    endActions: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    edge: GsGroupEdge = GsGroupEdge.None,
) {
    val colorScheme = GsTheme.colorScheme
    val titleColor = if (enabled) colorScheme.onSurface else colorScheme.onSurface.copy(alpha = 0.38f)
    val summaryColor = if (enabled) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface.copy(alpha = 0.30f)
    CouiItem(
        contentPadding = itemPadding(edge),
        modifier = modifier.groupEdge(edge),
        icon = icon?.let { vector ->
            {
                CouiIcon(
                    modifier = Modifier.size(22.dp),
                    imageVector = vector,
                    contentDescription = null,
                    tint = titleColor,
                )
            }
        },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            {
                GsText(text = text, style = GsTheme.textStyles.body2, color = summaryColor)
            }
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!endActions.isNullOrBlank()) {
                    GsText(
                        text = endActions,
                        style = GsTheme.textStyles.body2,
                        color = summaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CouiIcon(
                    modifier = Modifier.size(16.dp),
                    imageVector = GsIcons.Forward,
                    contentDescription = null,
                    tint = summaryColor,
                )
            }
        },
        onClick = onClick,
        enabled = enabled,
        dark = GsTheme.isDark,
        title = {
            GsText(text = title, style = GsTheme.textStyles.main, color = titleColor)
        },
    )
}

/**
 * ColorOS 17 style switch preference row backed by COUI `Item` + `Switch` with shared
 * `MutableInteractionSource` and haptic feedback.
 */
@Composable
fun GsSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    edge: GsGroupEdge = GsGroupEdge.None,
) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val interactive = enabled && !loading
    val animationsEnabled = GsTheme.effects.animationsEnabled
    val colorScheme = GsTheme.colorScheme
    val titleColor = if (enabled) colorScheme.onSurface else colorScheme.onSurface.copy(alpha = 0.38f)
    val summaryColor = if (enabled) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface.copy(alpha = 0.30f)

    CouiItem(
        contentPadding = itemPadding(edge),
        modifier = modifier.groupEdge(edge)
            .couiButtonFeedback(GsTheme.isDark, source, interactive, list = true)
            .toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                enabled = interactive,
                role = Role.Switch,
            ) { target ->
                view.performCouiHapticFeedback(
                    CouiHapticFeedback.Switch,
                    animationsEnabled,
                )
                onCheckedChange(target)
            },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            {
                GsText(text = text, style = GsTheme.textStyles.body2, color = summaryColor)
            }
        },
        trailing = {
            Spacer(Modifier.width(12.dp))
            GsSwitch(
                checked = checked,
                onCheckedChange = null,
                onDragCheckedChange = onCheckedChange,
                interactionSource = source,
                enabled = enabled,
                loading = loading,
            )
        },
        enabled = interactive,
        dark = GsTheme.isDark,
        title = {
            GsText(text = title, style = GsTheme.textStyles.main, color = titleColor)
        },
    )
}

/**
 * ColorOS 17 style dropdown preference row backed by COUI `Item` + `Menu` + `CouiIcons.Outlined.Popup`.
 */
@Composable
fun GsDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    edge: GsGroupEdge = GsGroupEdge.None,
) {
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val colorScheme = GsTheme.colorScheme
    val titleColor = if (enabled) colorScheme.onSurface else colorScheme.onSurface.copy(alpha = 0.38f)
    val summaryColor = if (enabled) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface.copy(alpha = 0.30f)
    val selectedLabel = items.getOrNull(selectedIndex).orEmpty()

    Box(modifier = modifier) {
        CouiItem(
            contentPadding = itemPadding(edge),
            modifier = Modifier.groupEdge(edge)
                .couiMenuAnchor(anchor)
                .couiButtonFeedback(GsTheme.isDark, source, enabled, list = true, hoverLocked = expanded)
                .clickable(
                    interactionSource = source,
                    indication = null,
                    enabled = enabled && items.isNotEmpty(),
                    role = Role.Button,
                ) {
                    anchor.open { expanded = true }
                },
            summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
                {
                    GsText(text = text, style = GsTheme.textStyles.body2, color = summaryColor)
                }
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (selectedLabel.isNotBlank()) {
                        GsText(
                            text = selectedLabel,
                            style = GsTheme.textStyles.body2,
                            color = summaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CouiIcon(
                        modifier = Modifier.size(16.dp),
                        imageVector = GsIcons.Popup,
                        contentDescription = null,
                        tint = summaryColor,
                    )
                }
            },
            enabled = enabled,
            dark = GsTheme.isDark,
            title = {
                GsText(text = title, style = GsTheme.textStyles.main, color = titleColor)
            },
        )
        CouiMenu(
            anchor = anchor,
            expanded = expanded,
            onDismissRequest = { expanded = false },
            items = items.mapIndexed { idx, label ->
                CouiMenuItem(value = idx, text = label, selected = idx == selectedIndex)
            },
            onItemClick = { clicked ->
                expanded = false
                onSelectedIndexChange(clicked.value)
            },
        )
    }
}

/**
 * Always-composed COUI `BottomSheet` wrapper that syncs external boolean [show] into the
 * internal `MutableState<Boolean>` required by COUI-Kit so enter/exit spring physics and
 * API 33+ window-backdrop glass blur work reliably.
 */
@Composable
fun GsBottomSheet(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrollableContent: Boolean = true,
    showCloseButton: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibleState = remember { mutableStateOf(show) }
    LaunchedEffect(show) {
        if (visibleState.value != show) {
            visibleState.value = show
        }
    }
    val backdrop = rememberCouiWindowBackdrop()
    CouiBottomSheet(
        backdrop = backdrop,
        material = if (GsTheme.effects.blurEnabled && backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
            CouiSheetDefaults.material(GsTheme.isDark)
        } else null,
        modifier = modifier,
        visible = visibleState,
        onDismissRequest = {
            visibleState.value = false
            onDismissRequest()
        },
        dark = GsTheme.isDark,
        scrollableContent = scrollableContent,
        showDragHandle = true,
        titleContent = {
            GsText(
                text = title,
                style = GsTheme.emphasized(GsTheme.textStyles.headline1, FontWeight.SemiBold),
                color = GsTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingButton = if (showCloseButton) {
            CouiSheetButton(
                onClick = {
                    visibleState.value = false
                    onDismissRequest()
                },
                icon = {
                    CouiIcon(
                        modifier = Modifier.size(18.dp),
                        imageVector = GsIcons.Close,
                        contentDescription = "关闭",
                    )
                },
                enabled = visibleState.value,
            )
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GsTheme.spacing.pageHorizontal, vertical = GsTheme.spacing.sm),
            content = content,
        )
    }
}

/**
 * Always-composed COUI `Dialog` wrapper with automatic API 33+ window-backdrop glass blur.
 *
 * When [confirmText] is provided, renders native COUI dialog action buttons; when omitted,
 * renders a dismissible dialog with custom [content] (for dialogs that embed their own
 * custom button rows).
 */
@Composable
fun GsDialog(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmDanger: Boolean = false,
    dismissText: String = "取消",
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val isDark = GsTheme.isDark
    val windowBackdrop = rememberCouiWindowBackdrop()
    val material = if (GsTheme.effects.blurEnabled &&
        CouiDialogDefaults.isMaterialSupported() &&
        windowBackdrop != null
    ) {
        CouiDialogDefaults.material(isDark)
    } else {
        null
    }

    if (confirmText != null && onConfirm != null) {
        val confirmColors = if (confirmDanger) {
            CouiDialogDefaults.primaryActionColors(GsTheme.colorScheme.error)
        } else {
            null
        }
        CouiDialog(
            modifier = modifier,
            visible = show,
            onDismissRequest = onDismissRequest,
            dark = isDark,
            title = title,
            message = summary,
            placement = CouiDialogPlacement.Center,
            confirmAction = CouiDialogAction(
                text = confirmText,
                onClick = onConfirm,
                style = CouiDialogActionStyle.Primary,
                colors = confirmColors,
            ),
            dismissAction = CouiDialogAction(
                text = dismissText,
                onClick = onDismissRequest,
                style = CouiDialogActionStyle.Secondary,
            ),
            material = material,
            backdrop = windowBackdrop,
            content = content,
        )
    } else {
        CouiDialog(
            modifier = modifier,
            visible = show,
            onDismissRequest = onDismissRequest,
            dark = isDark,
            title = title,
            message = summary,
            placement = CouiDialogPlacement.Center,
            confirmAction = CouiDialogAction(
                text = dismissText,
                onClick = onDismissRequest,
                style = CouiDialogActionStyle.Secondary,
            ),
            material = material,
            backdrop = windowBackdrop,
            content = content,
        )
    }
}
