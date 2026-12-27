package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.segmentbutton.SegmentedControl
import com.mygenshin.core.designsystem.theme.GsTheme

/** Opt in to a local glass backing for standalone tabs. Sheets keep COUI's filled preset. */
@Composable
fun GsSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    glass: Boolean = false,
) {
    if (tabs.isEmpty()) return
    val safeSelected = selectedIndex.coerceIn(0, tabs.lastIndex)
    val renderer = if (glass && Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) {
        remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
    } else null
    GsControlSurface(modifier.fillMaxWidth(), glass = renderer != null) { backdrop ->
        SegmentedControl(
            modifier = Modifier.fillMaxWidth(),
            labels = tabs,
            selectedIndex = safeSelected,
            onSelected = onSelect,
            dark = GsTheme.isDark,
            backdrop = backdrop?.coui,
            renderer = renderer,
        )
    }
}
