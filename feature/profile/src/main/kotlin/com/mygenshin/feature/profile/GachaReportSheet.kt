package com.mygenshin.feature.profile

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.ui.GachaReportCardExporter
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsSwitch
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun GachaReportSheet(state: GachaUiState, onAction: (GachaAction) -> Unit) {
    val visible = state.detailSheet == GachaDetailSheet.REPORT
    val options = state.reportOptions
    GsBottomSheet(
        show = visible,
        title = "生成祈愿战报",
        onDismissRequest = { onAction(GachaAction.DismissDetail) },
        scrollableContent = false,
    ) {
        val spacing = GsTheme.spacing
        // RenderThread may still hold the previous bitmap. Drop its reference on changes
        // instead of recycling a bitmap that Image may still draw.
        key(visible, state.summary, state.months, options) {
            var busy by remember { mutableStateOf(false) }
            var preview by remember { mutableStateOf<Bitmap?>(null) }
            var feedback by remember { mutableStateOf<String?>(null) }
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            LaunchedEffect(Unit) {
                val summary = state.summary ?: return@LaunchedEffect
                if (!visible) return@LaunchedEffect
                try {
                    preview = GachaReportCardExporter.render(
                        summary, state.months, options.detailed, options.dark, options.hideUid,
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    feedback = "战报生成失败，请重新打开战报重试。"
                }
            }
            val bitmap = preview
            fun export(share: Boolean) {
                if (bitmap == null || busy) return
                busy = true
                feedback = if (share) "正在准备分享…" else "正在保存图片…"
                scope.launch {
                    try {
                        if (share) {
                            val intent = GachaReportCardExporter.createShareIntent(context, bitmap)
                            context.startActivity(Intent.createChooser(intent, "分享祈愿战报"))
                            feedback = "已打开系统分享面板"
                        } else {
                            GachaReportCardExporter.saveToGallery(context, bitmap)
                            feedback = "已保存至相册 Pictures/MyGenshin"
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        feedback = if (share) "无法分享图片，请稍后重试。" else "保存失败，请检查可用存储空间。"
                    } finally {
                        busy = false
                    }
                }
            }

            Column(Modifier.fillMaxWidth().heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).couiVerticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    ReportControls(options, busy, onAction)
                    if (bitmap != null) {
                        Image(
                            bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                            contentDescription = "祈愿战报预览",
                            modifier = Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().heightIn(min = 180.dp), contentAlignment = Alignment.Center) {
                            GsText(feedback ?: "正在绘制战报…", style = GsTheme.textStyles.body2)
                        }
                    }
                }
                if (bitmap != null) {
                    GsText(
                        feedback ?: "上下滑动预览完整长图 · 宽 1080 像素",
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        style = GsTheme.textStyles.footnote1,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    GsTextButton(
                        text = "保存到相册", onClick = { export(share = false) },
                        modifier = Modifier.weight(1f), enabled = bitmap != null && !busy,
                    )
                    GsTextButton(
                        text = "分享图片", onClick = { export(share = true) },
                        modifier = Modifier.weight(1f), enabled = bitmap != null && !busy, primary = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportControls(options: GachaReportOptions, busy: Boolean, onAction: (GachaAction) -> Unit) {
    fun configure(value: GachaReportOptions) {
        if (!busy) onAction(GachaAction.ConfigureReport(value))
    }
    GsSegmentedTabs(
        tabs = listOf("简洁", "详细"),
        selectedIndex = if (options.detailed) 1 else 0,
        onSelect = { configure(options.copy(detailed = it == 1)) },
    )
    GsSegmentedTabs(
        tabs = listOf("典藏星空金", "清透凝光白"),
        selectedIndex = if (options.dark) 0 else 1,
        onSelect = { configure(options.copy(dark = it == 0)) },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        GsText("隐藏 UID", Modifier.weight(1f), style = GsTheme.textStyles.body2)
        GsSwitch(
            checked = options.hideUid,
            enabled = !busy,
            onCheckedChange = { configure(options.copy(hideUid = it)) },
        )
    }
}
