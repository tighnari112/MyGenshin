package com.mygenshin.core.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults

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
 * 基于 Miuix `TextField(state = TextFieldState, ...)` 的受控文本输入框封装。
 *
 * 彻底消除旧版 `TextField(value, onValueChange)` 的废弃告警，并保持外部不可变 `UiState` 与
 * `TextFieldState` 之间的 IME 安全双向同步。
 */
@Composable
fun GsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    insideMargin: DpSize = TextFieldDefaults.InsideMargin,
    colors: TextFieldColors = TextFieldDefaults.textFieldColors(),
    cornerRadius: Dp = TextFieldDefaults.CornerRadius,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    passwordMasked: Boolean = false,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    scrollState: ScrollState = rememberScrollState(),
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

    val lineLimits = remember(singleLine, minLines, maxLines) {
        if (singleLine) {
            TextFieldLineLimits.SingleLine
        } else {
            val safeMin = minLines.coerceAtLeast(1)
            val safeMax = maxLines.coerceAtLeast(safeMin)
            TextFieldLineLimits.MultiLine(
                minHeightInLines = safeMin,
                maxHeightInLines = safeMax,
            )
        }
    }

    val resolvedOutputTransformation = if (passwordMasked) {
        GsPasswordMaskOutputTransformation
    } else {
        outputTransformation
    }

    TextField(
        state = state,
        modifier = modifier,
        insideMargin = insideMargin,
        colors = colors,
        cornerRadius = cornerRadius,
        label = label,
        useLabelAsPlaceholder = useLabelAsPlaceholder,
        enabled = enabled,
        readOnly = readOnly,
        inputTransformation = inputTransformation,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        lineLimits = lineLimits,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        interactionSource = interactionSource,
        outputTransformation = resolvedOutputTransformation,
        scrollState = scrollState,
    )
}
