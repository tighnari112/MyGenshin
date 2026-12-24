package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class GsAvatarSize(val size: Dp, val dot: Dp) {
    Small(40.dp, 12.dp),
    Medium(56.dp, 16.dp),
    Large(72.dp, 20.dp),
}

@Composable
fun GsAvatar(
    name: String,
    rarity: Rarity,
    modifier: Modifier = Modifier,
    element: ElementType? = null,
    size: GsAvatarSize = GsAvatarSize.Medium,
    badgeText: String? = null,
    image: (@Composable BoxScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = GsTheme.colors
    val shapes = GsTheme.shapes
    val radius = when (size) {
        GsAvatarSize.Small -> shapes.avatarSmall
        GsAvatarSize.Medium -> shapes.avatarMedium
        GsAvatarSize.Large -> shapes.avatarLarge
    }
    Box(
        modifier = modifier
            .size(size.size)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .squircleClip(cornerRadius = radius)
                .background(colors.rarity(rarity).brush()),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                image()
            } else {
                Text(
                    text = name.take(1),
                    color = colors.onRarity,
                    style = (if (size == GsAvatarSize.Small) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.title3)
                        .copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
            if (badgeText != null && size != GsAvatarSize.Small) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(16.dp)
                        .background(colors.avatarScrim),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        style = GsTheme.typography.badge,
                        color = colors.onRarity,
                        maxLines = 1,
                    )
                }
            }
        }
        if (element != null) {
            val dotSize = size.dot
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = dotSize / 4, y = -dotSize / 4)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(colors.element(element).primary)
                    .border(1.5.dp, MiuixTheme.colorScheme.surfaceContainer, CircleShape),
            )
        }
    }
}

@Preview(name = "GsAvatar Light", showBackground = true)
@Composable
private fun GsAvatarLightPreview() {
    GsPreviewSurface(dark = false) {
        androidx.compose.foundation.layout.Row(
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            GsAvatar(name = "雷神", rarity = Rarity.FIVE, element = ElementType.ELECTRO, badgeText = "C6")
            GsAvatar(name = "行秋", rarity = Rarity.FOUR, element = ElementType.HYDRO, badgeText = "Lv.90")
            GsAvatar(name = "空", rarity = Rarity.THREE, element = ElementType.ANEMO, size = GsAvatarSize.Small, badgeText = "C0")
        }
    }
}

@Preview(name = "GsAvatar Dark", showBackground = true)
@Composable
private fun GsAvatarDarkPreview() {
    GsPreviewSurface(dark = true) {
        androidx.compose.foundation.layout.Row(
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            GsAvatar(name = "雷神", rarity = Rarity.FIVE, element = ElementType.ELECTRO, badgeText = "C6")
            GsAvatar(name = "行秋", rarity = Rarity.FOUR, element = ElementType.HYDRO, badgeText = "Lv.90")
            GsAvatar(name = "空", rarity = Rarity.THREE, element = ElementType.ANEMO, size = GsAvatarSize.Small, badgeText = "C0")
        }
    }
}
