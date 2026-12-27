package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiShape
import com.itos.coui.textfield.TextField as CouiTextField
import com.mygenshin.core.designsystem.theme.GsTheme

private val GsPasswordMaskOutputTransformation = OutputTransformation {
    for (index in 0 until length) {
        replace(index, index + 1, "\u2022")
    }
}

/**
 * 仅允许十进制数字并限制最大长度的同步 [InputTransformation]，用于 [GsTextField]。
 */
fun gsDigitsOnlyTransformation(maxLength: Int): InputTransformation = InputTransformation {
    val raw = asCharSequence().toString()
    val filtered = raw.filter { it.isDigit() }.take(maxLength.coerceAtLeast(0))
    if (filtered != raw) {
        replace(0, length, filtered)
    }
}

/**
 * 基于 COUI-Kit `com.itos.coui.textfield.TextField(state = TextFieldState, ...)` 的受控输入框封装。
 *
 * 保持外部不可变 `UiState` 与 `TextFieldState` 之间的 IME 安全双向同步，并提供平滑 `CouiShape` 容器。
 */
@Composable
fun GsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    insideMargin: DpSize = DpSize(14.dp, 12.dp),
    backgroundColor: Color = Color.Unspecified,
    cornerRadius: Dp = 14.dp,
    label: String = "",
    useLabelAsPlaceholder: Boolean = true,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    passwordMasked: Boolean = false,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val state = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != latestValue) {
                latestOnValueChange(current)
            }
        }
    }

    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }

    val safeMinLines = if (singleLine) 1 else minLines.coerceAtLeast(1)
    val safeMaxLines = if (singleLine) 1 else maxLines.coerceAtLeast(safeMinLines)
    val resolvedOutputTransformation = if (passwordMasked) {
        GsPasswordMaskOutputTransformation
    } else {
        outputTransformation
    }
    val colorScheme = GsTheme.colorScheme
    val shape = CouiShape(cornerRadius)
    val resolvedBg = if (backgroundColor.isSpecified) {
        backgroundColor
    } else {
        colorScheme.surfaceContainerHigh
    }
    val showBorder = resolvedBg != Color.Transparent

    Box(
        modifier = modifier
            .clip(shape)
            .background(resolvedBg, shape)
            .then(
                if (showBorder) {
                    Modifier.border(0.75.dp, colorScheme.outline.copy(alpha = 0.55f), shape)
                } else {
                    Modifier
                },
            ),
    ) {
        CouiTextField(
            modifier = Modifier.fillMaxWidth(),
            state = state,
            enabled = enabled,
            readOnly = readOnly,
            minLines = safeMinLines,
            maxLines = safeMaxLines,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            inputTransformation = inputTransformation,
            outputTransformation = resolvedOutputTransformation,
            interactionSource = interactionSource,
            dark = GsTheme.isDark,
            contentPadding = PaddingValues(
                horizontal = insideMargin.width,
                vertical = insideMargin.height,
            ),
            textStyle = GsTheme.textStyles.body1,
            title = if (!useLabelAsPlaceholder && label.isNotBlank()) label else null,
            placeholder = if (useLabelAsPlaceholder && label.isNotBlank()) label else null,
            leading = leadingIcon,
            trailing = trailingIcon,
        )
    }
}
