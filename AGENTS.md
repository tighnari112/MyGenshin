# MyGenshin Engineering & Agent Guidelines

## 1. Project Overview
- **Target**: Android native Genshin Impact Assistant (CN / Miyoushe), pure client architecture (no self-hosted backend).
- **Platform**: `minSdk = 31`, `targetSdk = 36`, `compileSdk = 37.2` (required by `miuix 0.9.5-rc06` & Compose 1.13+).
- **Toolchain**: Gradle `9.7.1`, AGP `9.5.3` (built-in Kotlin — do **NOT** apply `org.jetbrains.kotlin.android`), Kotlin `2.5.0`, Jetpack Compose BOM `2026.12.00`, Miuix `0.9.5-rc06`.
- **Navigation**: 5-Tab bottom navigation (`今日`, `角色`, `图鉴`, `助手`, `我的`).

## 2. Build & Verification Commands
Always pass `ANDROID_HOME` (worktrees do not contain gitignored `local.properties`):
```bash
ANDROID_HOME=/home/tighnari/Android/Sdk ./gradlew :app:assembleDebug --no-daemon
ANDROID_HOME=/home/tighnari/Android/Sdk ./gradlew testDebugUnitTest --no-daemon
```

## 3. Architecture & Module Rules
- `:core:model`: Pure Kotlin domain models & enums. No Android or Compose dependencies.
- `:core:designsystem`: Wraps `MiuixTheme` into `GsTheme`, provides `GsColors` (light/dark element & rarity tokens), `GsShapes`, `GsSpacing`, `GsIcons`, and safe API 33+ `miuix-blur` gating.
- `:core:ui`: Shared reusable UI building blocks (`GsPage`, `GsCard`, `GsAvatar`, `GsElementChip`, `GsResinRing`, `GsTeamCard`, `GsFilterSheet`, etc.) built strictly on Miuix + `:core:designsystem`.
- `:feature:*` (`today`, `box`, `wiki`, `assistant`, `profile`):
  - Strictly UDF: `Screen(state, onAction)` (pure UI, `@Preview`-ready, no `ViewModel`) + `Route` (`collectAsStateWithLifecycle`) + `ViewModel` (`StateFlow<UiState>`).
  - **MUST NOT** import `androidx.compose.material3.*` or `androidx.compose.material.*`.
  - **MUST NOT** call `top.yukonga.miuix.kmp.blur.*` directly (must go through `:core:designsystem` API 33+ guarded helper).
  - **MUST NOT** hardcode raw `Color(0x...)` in feature screens; always use `MiuixTheme.colorScheme` or `GsTheme.colors`.

## 4. Miuix 0.9.5-rc06 API Contract (ZERO HALLUCINATION RULE)
**ONLY use Miuix APIs verified in [`docs/MIUIX_API_CHEATSHEET.md`](docs/MIUIX_API_CHEATSHEET.md).**
Key breaking differences in `0.9.5-rc06` vs older blog posts/examples:
- Preferences live in `top.yukonga.miuix.kmp.preference.*` and are named `ArrowPreference`, `SwitchPreference`, `OverlayDropdownPreference`, `SliderPreference` (NOT `SuperArrow` / `SuperSwitch` / `SuperDropdown`).
- Overlays live in `top.yukonga.miuix.kmp.overlay.*` and are named `OverlayBottomSheet`, `OverlayDialog`, `OverlayListPopup` (NOT `SuperBottomSheet` / `SuperDialog`).
- Icons from `miuix-icons-symbol` are `VariableSymbol` (`MiuixIcons.Symbol.*`). Render via `Symbol(...)` or `Icon(painter = rememberSymbolPainter(...), ...)`, or convert once via `.toImageVector()` for `NavigationBarItem` / `FloatingNavigationBarItem`.
- `miuix-blur` requires Android 13 (API 33) `RuntimeShader`; every blur modifier MUST be guarded with `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU` and degrade to a translucent surface on API 31–32.
