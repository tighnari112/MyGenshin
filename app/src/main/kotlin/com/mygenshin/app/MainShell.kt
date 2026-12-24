package com.mygenshin.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.feature.assistant.AssistantRoute
import com.mygenshin.feature.box.BoxRoute
import com.mygenshin.feature.profile.ProfileRoute
import com.mygenshin.feature.today.TodayRoute
import com.mygenshin.feature.wiki.WikiRoute
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector

enum class GsTab(val label: String, val symbol: VariableSymbol) {
    Today("今日", GsIcons.TabToday),
    Box("角色", GsIcons.TabBox),
    Wiki("图鉴", GsIcons.TabWiki),
    Assistant("助手", GsIcons.TabAssistant),
    Profile("我的", GsIcons.TabProfile),
}

@Composable
fun MainShell(
    themeConfig: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
    onOpenCatalog: () -> Unit,
) {
    var current by rememberSaveable { mutableStateOf(GsTab.Today) }
    val stateHolder = rememberSaveableStateHolder()
    val backdrop = rememberGsBackdrop()
    val vectors = remember {
        GsTab.entries.associateWith { tab ->
            tab.symbol.toImageVector(weight = SymbolWeights.Medium)
        }
    }
    Scaffold(
        bottomBar = {
            NavigationBar(
                modifier = Modifier.gsFrostedSurface(backdrop, RectangleShape),
                color = Color.Transparent,
                showDivider = true,
                mode = NavigationBarDisplayMode.IconAndText,
            ) {
                GsTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == current,
                        onClick = { current = tab },
                        icon = vectors.getValue(tab),
                        label = tab.label,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .gsBackdropSource(backdrop),
        ) {
            stateHolder.SaveableStateProvider(current.name) {
                when (current) {
                    GsTab.Today -> TodayRoute(contentPadding = innerPadding)
                    GsTab.Box -> BoxRoute(contentPadding = innerPadding)
                    GsTab.Wiki -> WikiRoute(contentPadding = innerPadding)
                    GsTab.Assistant -> AssistantRoute(contentPadding = innerPadding)
                    GsTab.Profile -> ProfileRoute(
                        contentPadding = innerPadding,
                        themeConfig = themeConfig,
                        onThemeConfigChange = onThemeConfigChange,
                        onOpenCatalog = onOpenCatalog,
                    )
                }
            }
        }
    }
}
