package com.mygenshin.feature.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsNetworkImage
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun WikiChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val shapes = GsTheme.shapes
    Box(
        modifier = modifier
            .height(36.dp)
            .squircleBackground(
                color = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh,
                cornerRadius = shapes.chip,
            )
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier.squircleBorder(
                        width = 1.dp,
                        color = colorScheme.outline.copy(alpha = 0.55f),
                        cornerRadius = shapes.chip,
                    )
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun WikiTag(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .squircleBackground(
                color = colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.tag,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceContainer,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun MaterialIconBox(
    icon: String,
    contentDescription: String,
    rarity: Rarity,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    cornerRadius: Dp = GsTheme.shapes.avatarMedium,
) {
    val colors = GsTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .squircleClip(cornerRadius = cornerRadius)
            .background(colors.rarity(rarity).brush()),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = contentDescription,
            modifier = Modifier.matchParentSize(),
            fallback = {
                Text(
                    text = contentDescription.take(1),
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onRarity,
                    maxLines = 1,
                )
            },
        )
    }
}

/**
 * High-contrast dark squircle badge for white transparent Genshin talent & constellation icons.
 * Uses the character's dark element tone (or deep slate fallback) so white line-art icons remain
 * razor-sharp in both Light and Dark themes.
 */
@Composable
internal fun FlatIconBox(
    icon: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    element: ElementType? = null,
) {
    val colors = GsTheme.colors
    val isDark = GsTheme.isDark
    val containerColor = when {
        element != null && isDark -> colors.element(element).container
        element != null -> colors.element(element).onContainer
        else -> colors.skillIconContainer
    }
    Box(
        modifier = modifier
            .size(size)
            .squircleClip(cornerRadius = GsTheme.shapes.cardInner)
            .background(containerColor)
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = contentDescription,
            modifier = Modifier.matchParentSize(),
            fallback = {
                Text(
                    text = contentDescription.take(1),
                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                    color = colors.onRarity,
                    maxLines = 1,
                )
            },
        )
    }
}

@Composable
internal fun LevelNodeRow(
    levels: List<Int>,
    selectedLevel: Int,
    onSelectLevel: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: (Int) -> String = { "Lv.$it" },
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        levels.forEach { level ->
            WikiChip(
                label = label(level),
                selected = level == selectedLevel,
                onClick = { onSelectLevel(level) },
            )
        }
    }
}

@Composable
internal fun StepButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .size(36.dp)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.chip)
            .squircleBorder(
                width = 1.dp,
                color = colorScheme.outline.copy(alpha = 0.55f),
                cornerRadius = GsTheme.shapes.chip,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.title4,
            color = colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
internal fun MaterialRequirementRow(
    requirement: MaterialRequirement,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MaterialIconBox(
            icon = requirement.icon,
            contentDescription = requirement.name,
            rarity = requirement.rarity,
            size = 36.dp,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                text = requirement.name,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (requirement.category.isNotBlank()) {
                Text(
                    text = requirement.category,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "×${requirement.count}",
            style = GsTheme.typography.numberBody,
            color = colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
internal fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(12.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = GsTheme.typography.numberTitle,
            color = colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
internal fun StarsText(
    rarity: Rarity,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "★".repeat(rarity.stars),
        modifier = modifier,
        style = GsTheme.typography.numberCaption,
        color = MiuixTheme.colorScheme.primary,
        maxLines = 1,
    )
}

@Composable
internal fun CardSubtitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MiuixTheme.textStyles.subtitle,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
internal fun LoadingCard(message: String) {
    GsCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            InfiniteProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
