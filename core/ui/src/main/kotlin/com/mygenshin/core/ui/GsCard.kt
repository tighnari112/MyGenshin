package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.theme.GsTheme

@Composable
fun GsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    insideMargin: PaddingValues = PaddingValues(GsTheme.spacing.cardInner),
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GsTheme.spacing
    val shape = CouiShape(GsTheme.shapes.card)
    val cardColor = CouiTheme.colorScheme.card
    val clickModifier = if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        Modifier
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
            .couiButtonFeedback(GsTheme.isDark, source, enabled = true, list = true)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
    } else {
        Modifier
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = spacing.cardGap)
            .then(modifier)
            .gsSpringPress(enabled = onClick != null, inScrollable = true)
            .clip(shape)
            .background(cardColor, shape)
            .then(clickModifier)
            .padding(insideMargin),
    ) {
        CompositionLocalProvider(LocalChipSurface provides cardColor) { content() }
    }
}

/**
 * Virtualized vertical slice of a visual [GsCard] for splitting tall multi-block items across
 * separate `LazyColumn` entries without breaking card styling or [LocalChipSurface].
 */
@Composable
fun GsCardSlice(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    horizontalInnerPadding: androidx.compose.ui.unit.Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GsTheme.spacing
    val cardRadius = GsTheme.shapes.card
    val cardColor = CouiTheme.colorScheme.card
    val shape = when {
        isFirst && isLast -> CouiShape(cardRadius)
        isFirst -> RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius)
        isLast -> RoundedCornerShape(bottomStart = cardRadius, bottomEnd = cardRadius)
        else -> RoundedCornerShape(0.dp)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = if (isLast) spacing.cardGap else 0.dp)
            .clip(shape)
            .background(cardColor, shape)
            .padding(
                start = horizontalInnerPadding,
                end = horizontalInnerPadding,
                top = if (isFirst) 14.dp else 4.dp,
                bottom = if (isLast) 14.dp else 4.dp,
            ),
    ) {
        CompositionLocalProvider(LocalChipSurface provides cardColor) { content() }
    }
}

@Composable
private fun GsCardPreviewContent(onClick: (() -> Unit)? = null) {
    GsCard(onClick = onClick) {
        GsText(
            text = "卡片标题",
            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
            color = GsTheme.colorScheme.onSurface,
        )
        GsText(
            text = "摘要文字使用 onSurfaceVariantSummary。",
            style = GsTheme.textStyles.body2,
            color = GsTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Preview(name = "GsCard Light", showBackground = true)
@Composable
private fun GsCardLightPreview() {
    GsPreviewSurface(dark = false) { GsCardPreviewContent(onClick = {}) }
}

@Preview(name = "GsCard Dark", showBackground = true)
@Composable
private fun GsCardDarkPreview() {
    GsPreviewSurface(dark = true) { GsCardPreviewContent(onClick = {}) }
}
