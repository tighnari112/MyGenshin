package com.mygenshin.feature.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.canvas.GenUiCanvasView
import com.mygenshin.core.model.GachaPoolStats
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.ui.GsCard
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Native 120Hz L3 Canvas bar chart showing recent 5★ pity counts for a gacha pool.
 * Reuses `:core:genui`'s [GenUiCanvasView] with semantic theme colors, a soft-pity
 * reference line (74 for character/permanent, 63 for weapon), and tap-to-inspect tooltips.
 */
@Composable
internal fun GachaPityCanvasCard(
    stats: GachaPoolStats,
    modifier: Modifier = Modifier,
) {
    val historyChrono = remember(stats.fiveStarHistory) {
        stats.fiveStarHistory.take(14).reversed()
    }
    if (historyChrono.size < 2) return

    val softPity = if (stats.pool.hardPity <= 80) 63 else 74
    val maxPity = stats.pool.hardPity.coerceAtLeast(80)
    val canvasNode = remember(historyChrono, softPity, maxPity) {
        GenUiComponentNode(
            id = "gacha_pity_${stats.pool.name}",
            component = "CanvasView",
            props = buildGachaPityCanvasProps(
                history = historyChrono,
                softPity = softPity,
                hardPity = maxPity,
            ),
        )
    }
    val emptyData = remember { buildJsonObject {} }
    val colorScheme = MiuixTheme.colorScheme

    GsCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${stats.pool.displayName} · 近期 5★ 抽数走势",
                    style = GsTheme.emphasized(MiuixTheme.textStyles.subtitle, FontWeight.Medium),
                    color = colorScheme.onSurface,
                )
                Text(
                    text = "点击柱条查看详情 · 橙线为软保底 ($softPity 抽)",
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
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

private fun buildGachaPityCanvasProps(
    history: List<com.mygenshin.core.model.FiveStarPullSummary>,
    softPity: Int,
    hardPity: Int,
): JsonObject {
    val width = 340.0
    val height = 164.0
    val padLeft = 28.0
    val padRight = 12.0
    val padTop = 18.0
    val padBottom = 26.0
    val plotW = width - padLeft - padRight
    val plotH = height - padTop - padBottom
    val count = history.size.coerceAtLeast(1)
    val slotW = plotW / count
    val barW = (slotW * 0.62).coerceIn(10.0, 26.0)
    val softY = padTop + plotH * (1.0 - softPity.toDouble() / hardPity.toDouble())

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
                // Baseline
                add(
                    buildJsonObject {
                        put("type", "line")
                        put("x1", padLeft)
                        put("y1", padTop + plotH)
                        put("x2", width - padRight)
                        put("y2", padTop + plotH)
                        put("stroke", "outline")
                        put("strokeWidth", 1.0)
                    },
                )
                // Soft-pity reference line
                add(
                    buildJsonObject {
                        put("type", "line")
                        put("x1", padLeft)
                        put("y1", softY)
                        put("x2", width - padRight)
                        put("y2", softY)
                        put("stroke", "element.geo")
                        put("strokeWidth", 1.2)
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("x", 4.0)
                        put("y", softY + 3.5)
                        put("text", softPity.toString())
                        put("color", "element.geo")
                        put("size", 10.5)
                    },
                )
                // Bars
                history.forEachIndexed { idx, item ->
                    val pity = item.pityUsed.coerceIn(1, hardPity)
                    val ratio = pity.toDouble() / hardPity.toDouble()
                    val barH = (plotH * ratio).coerceAtLeast(6.0)
                    val cx = padLeft + slotW * (idx + 0.5)
                    val bx = cx - barW / 2.0
                    val by = padTop + plotH - barH
                    val fillToken = when {
                        pity <= 40 -> "element.dendro"
                        pity >= softPity -> "element.pyro"
                        else -> "primary"
                    }
                    val lossTag = if (item.isStandardLoss) "（歪）" else ""
                    add(
                        buildJsonObject {
                            put("type", "roundRect")
                            put("x", bx)
                            put("y", by)
                            put("width", barW)
                            put("height", barH)
                            put("rx", 4.0)
                            put("ry", 4.0)
                            put("fill", fillToken)
                            put("hitId", "pull_$idx")
                            put("tooltip", "${item.record.name}$lossTag · $pity 抽")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("x", cx)
                            put("y", (by - 4.0).coerceAtLeast(10.0))
                            put("text", pity.toString())
                            put("color", "onSurfaceVariant")
                            put("size", 10.0)
                            put("align", "center")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("x", cx)
                            put("y", height - 7.0)
                            put("text", item.record.name.take(2))
                            put("color", "onSurfaceVariant")
                            put("size", 10.0)
                            put("align", "center")
                        },
                    )
                }
            },
        )
    }
}
