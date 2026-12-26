package com.mygenshin.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity

@Immutable
data class GsElementColors(
    val primary: Color,
    val container: Color,
    val onContainer: Color,
)

@Immutable
data class GsGradient(
    val start: Color,
    val end: Color,
) {
    fun brush(): Brush = Brush.linearGradient(listOf(start, end))
}

enum class GsResinState { Normal, NearFull, Full }

/**
 * Pure helper used to pick the resin ring / text color token.
 *
 * `current >= max` is Full; otherwise `current >= ceil(max * 0.8)` is NearFull;
 * everything else is Normal. Non-positive `max` values fall back safely.
 */
fun gsResinStateOf(current: Int, max: Int): GsResinState {
    if (max <= 0) {
        return if (current >= max) GsResinState.Full else GsResinState.Normal
    }
    val nearFullThreshold = (max.toLong() * 8L + 9L) / 10L
    return when {
        current >= max -> GsResinState.Full
        current.toLong() >= nearFullThreshold -> GsResinState.NearFull
        else -> GsResinState.Normal
    }
}

@Immutable
data class GsSyntaxColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val boolean: Color,
    val typeName: Color,
    val jsonKey: Color,
    val nullToken: Color,
    val markBackground: Color,
    val inlineCodeBackground: Color,
)

@Immutable
data class GsColors(
    val pyro: GsElementColors,
    val hydro: GsElementColors,
    val anemo: GsElementColors,
    val electro: GsElementColors,
    val dendro: GsElementColors,
    val cryo: GsElementColors,
    val geo: GsElementColors,
    val rarity5: GsGradient,
    val rarity4: GsGradient,
    val rarity3: GsGradient,
    val rarityLow: GsGradient,
    val resinNormal: Color,
    val resinNearFull: Color,
    val resinFull: Color,
    val resinTrack: Color,
    val onRarity: Color,
    val avatarScrim: Color,
    val skillIconContainer: Color,
    val syntax: GsSyntaxColors,
) {
    fun element(type: ElementType): GsElementColors = when (type) {
        ElementType.PYRO -> pyro
        ElementType.HYDRO -> hydro
        ElementType.ANEMO -> anemo
        ElementType.ELECTRO -> electro
        ElementType.DENDRO -> dendro
        ElementType.CRYO -> cryo
        ElementType.GEO -> geo
    }

    fun rarity(r: Rarity): GsGradient = when (r) {
        Rarity.FIVE -> rarity5
        Rarity.FOUR -> rarity4
        Rarity.THREE -> rarity3
        Rarity.ONE, Rarity.TWO -> rarityLow
    }

    fun resin(s: GsResinState): Color = when (s) {
        GsResinState.Normal -> resinNormal
        GsResinState.NearFull -> resinNearFull
        GsResinState.Full -> resinFull
    }
}

val LightGsColors: GsColors = GsColors(
    pyro = GsElementColors(
        primary = Color(0xFFE0592A),
        container = Color(0xFFFDE9E1),
        onContainer = Color(0xFF8A2E0F),
    ),
    hydro = GsElementColors(
        primary = Color(0xFF1E88D9),
        container = Color(0xFFE2F1FC),
        onContainer = Color(0xFF0B4F86),
    ),
    anemo = GsElementColors(
        primary = Color(0xFF17977C),
        container = Color(0xFFDFF5EF),
        onContainer = Color(0xFF0B5A49),
    ),
    electro = GsElementColors(
        primary = Color(0xFF8E5CC7),
        container = Color(0xFFF0E8FA),
        onContainer = Color(0xFF55307F),
    ),
    dendro = GsElementColors(
        primary = Color(0xFF5F9A1A),
        container = Color(0xFFEDF5DC),
        onContainer = Color(0xFF3D5E0E),
    ),
    cryo = GsElementColors(
        primary = Color(0xFF2794B3),
        container = Color(0xFFE0F4F8),
        onContainer = Color(0xFF0F5869),
    ),
    geo = GsElementColors(
        primary = Color(0xFFB87A0B),
        container = Color(0xFFFBF0D9),
        onContainer = Color(0xFF6E4A05),
    ),
    rarity5 = GsGradient(start = Color(0xFFA8692E), end = Color(0xFFC98F45)),
    rarity4 = GsGradient(start = Color(0xFF5E4FA2), end = Color(0xFF9576C7)),
    rarity3 = GsGradient(start = Color(0xFF3A6FB0), end = Color(0xFF6E95CC)),
    rarityLow = GsGradient(start = Color(0xFF6B7280), end = Color(0xFF9CA3AF)),
    resinNormal = Color(0xFF2F7CF6),
    resinNearFull = Color(0xFFD66E00),
    resinFull = Color(0xFFE5484D),
    resinTrack = Color(0x14000000),
    onRarity = Color(0xFFFFFFFF),
    avatarScrim = Color(0xA6000000),
    skillIconContainer = Color(0xFF333B4A),
    syntax = GsSyntaxColors(
        keyword = Color(0xFF7C3AED),
        string = Color(0xFF15803D),
        number = Color(0xFFC2410C),
        comment = Color(0xFF6B7280),
        boolean = Color(0xFF0369A1),
        typeName = Color(0xFF0F766E),
        jsonKey = Color(0xFF1D4ED8),
        nullToken = Color(0xFF9333EA),
        markBackground = Color(0x33F59E0B),
        inlineCodeBackground = Color(0x14000000),
    ),
)

val DarkGsColors: GsColors = GsColors(
    pyro = GsElementColors(
        primary = Color(0xFFFF8A5C),
        container = Color(0xFF4A2418),
        onContainer = Color(0xFFFFD2C0),
    ),
    hydro = GsElementColors(
        primary = Color(0xFF5CB8FF),
        container = Color(0xFF15324A),
        onContainer = Color(0xFFCDE8FF),
    ),
    anemo = GsElementColors(
        primary = Color(0xFF5FD6B6),
        container = Color(0xFF123E35),
        onContainer = Color(0xFFC6F2E6),
    ),
    electro = GsElementColors(
        primary = Color(0xFFC39BF0),
        container = Color(0xFF33244A),
        onContainer = Color(0xFFEADCFB),
    ),
    dendro = GsElementColors(
        primary = Color(0xFFA8D65A),
        container = Color(0xFF2B3A14),
        onContainer = Color(0xFFE0F2C2),
    ),
    cryo = GsElementColors(
        primary = Color(0xFF8FDCEB),
        container = Color(0xFF173C45),
        onContainer = Color(0xFFD3F3F9),
    ),
    geo = GsElementColors(
        primary = Color(0xFFF2C14E),
        container = Color(0xFF42330F),
        onContainer = Color(0xFFFBE7B5),
    ),
    rarity5 = GsGradient(start = Color(0xFF8E5A2B), end = Color(0xFFB9864A)),
    rarity4 = GsGradient(start = Color(0xFF4C3F86), end = Color(0xFF7A60AA)),
    rarity3 = GsGradient(start = Color(0xFF2F5A8F), end = Color(0xFF54779F)),
    rarityLow = GsGradient(start = Color(0xFF4B5260), end = Color(0xFF6F7684)),
    resinNormal = Color(0xFF5A9BFF),
    resinNearFull = Color(0xFFFFA733),
    resinFull = Color(0xFFFF6B6B),
    resinTrack = Color(0x1FFFFFFF),
    onRarity = Color(0xFFFFFFFF),
    avatarScrim = Color(0xA6000000),
    skillIconContainer = Color(0xFF2B313E),
    syntax = GsSyntaxColors(
        keyword = Color(0xFFC084FC),
        string = Color(0xFF86EFAC),
        number = Color(0xFFFDBA74),
        comment = Color(0xFF9CA3AF),
        boolean = Color(0xFF7DD3FC),
        typeName = Color(0xFF5EEAD4),
        jsonKey = Color(0xFF93C5FD),
        nullToken = Color(0xFFD8B4FE),
        markBackground = Color(0x40F59E0B),
        inlineCodeBackground = Color(0x22FFFFFF),
    ),
)
