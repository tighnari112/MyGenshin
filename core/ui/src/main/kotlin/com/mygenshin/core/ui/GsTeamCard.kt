package com.mygenshin.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
data class GsTeamMember(
    val name: String,
    val element: ElementType,
    val rarity: Rarity,
    val badgeText: String? = null,
)

@Composable
fun GsTeamCard(
    title: String,
    members: List<GsTeamMember>,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tags: List<String> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    require(members.size <= 4) { "GsTeamCard supports at most 4 members" }
    val spacing = GsTheme.spacing
    val shapes = GsTheme.shapes
    val colorScheme = MiuixTheme.colorScheme
    GsCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                members.map { it.element }.distinct().forEach { element ->
                    GsElementChip(element = element, showLabel = false)
                }
            }
        }
        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            for (index in 0 until 4) {
                val member = members.getOrNull(index)
                if (member != null) {
                    Column(
                        modifier = Modifier.width(GsAvatarSize.Medium.size),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GsAvatar(
                            name = member.name,
                            rarity = member.rarity,
                            element = member.element,
                            size = GsAvatarSize.Medium,
                            badgeText = member.badgeText,
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = member.name,
                            modifier = Modifier.fillMaxWidth(),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(GsAvatarSize.Medium.size)
                            .squircleBorder(
                                width = 1.dp,
                                color = colorScheme.outline,
                                cornerRadius = shapes.avatarMedium,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(GsIcons.Add, weight = SymbolWeights.Regular),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                tags.take(3).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .wrapContentWidth()
                            .squircleBackground(
                                color = colorScheme.surfaceContainerHigh,
                                cornerRadius = shapes.tag,
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = tag,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceContainer,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "GsTeamCard Light", showBackground = true)
@Composable
private fun GsTeamCardLightPreview() {
    GsPreviewSurface(dark = false) {
        GsTeamCard(
            title = "国家队",
            subtitle = "雷九万班",
            members = listOf(
                GsTeamMember("雷神", ElementType.ELECTRO, Rarity.FIVE, "C0"),
                GsTeamMember("行秋", ElementType.HYDRO, Rarity.FOUR, "Lv.90"),
                GsTeamMember("香菱", ElementType.PYRO, Rarity.FOUR, "Lv.90"),
                GsTeamMember("班尼特", ElementType.PYRO, Rarity.FOUR, "Lv.90"),
            ),
            tags = listOf("国家队", "雷九万班"),
            onClick = {},
        )
    }
}

@Preview(name = "GsTeamCard Dark", showBackground = true)
@Composable
private fun GsTeamCardDarkPreview() {
    GsPreviewSurface(dark = true) {
        GsTeamCard(
            title = "三人示例",
            subtitle = "缺少一名成员",
            members = listOf(
                GsTeamMember("雷神", ElementType.ELECTRO, Rarity.FIVE, "C0"),
                GsTeamMember("行秋", ElementType.HYDRO, Rarity.FOUR, "Lv.90"),
                GsTeamMember("香菱", ElementType.PYRO, Rarity.FOUR, "Lv.90"),
            ),
            tags = listOf("示例"),
            onClick = {},
        )
    }
}
