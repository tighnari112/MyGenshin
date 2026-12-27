package com.mygenshin.core.designsystem.icon

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.itos.coui.icons.CouiIcons

/**
 * Unified COUI-Kit & Lucide-styled vector icon registry for MyGenshin.
 *
 * Uses official `CouiIcons` for ColorOS native navigation, menu popup arrows, settings,
 * search, filter, close, add, and actions; supplements remaining utility icons with crisp
 * 24dp monochrome `ImageVector` glyphs so all `com.itos.coui.icon.Icon` callers stay
 * single-source and Miuix-free.
 */
object GsIcons {
    // Bottom Navigation paired Outlined / Filled icons
    val TabToday: ImageVector
        @Composable get() = SunOutlinedVector
    val TabTodaySelected: ImageVector
        @Composable get() = SunFilledVector

    val TabBox: ImageVector
        @Composable get() = GridOutlinedVector
    val TabBoxSelected: ImageVector
        @Composable get() = CouiIcons.Filled.Grid

    val TabWiki: ImageVector
        @Composable get() = BookOutlinedVector
    val TabWikiSelected: ImageVector
        @Composable get() = CouiIcons.Filled.BookOpen

    val TabAssistant: ImageVector
        @Composable get() = CouiIcons.Outlined.WandSpark
    val TabAssistantSelected: ImageVector
        @Composable get() = CouiIcons.Filled.WandSpark

    val TabProfile: ImageVector
        @Composable get() = UserOutlinedVector
    val TabProfileSelected: ImageVector
        @Composable get() = CouiIcons.Filled.UserCircle

    // COUI Native Icons
    val Search: ImageVector
        @Composable get() = CouiIcons.Outlined.Search
    val Filter: ImageVector
        @Composable get() = CouiIcons.Outlined.ListFilter
    val Sort: ImageVector
        @Composable get() = CouiIcons.Outlined.SliderCustom
    val Back: ImageVector
        @Composable get() = CouiIcons.Filled.Back
    val Forward: ImageVector
        @Composable get() = CouiIcons.Filled.Next
    val Popup: ImageVector
        @Composable get() = CouiIcons.Outlined.Popup
    val Add: ImageVector
        @Composable get() = CouiIcons.Filled.Add
    val Close: ImageVector
        @Composable get() = CouiIcons.Filled.Close
    val Favorite: ImageVector
        @Composable get() = CouiIcons.Filled.Favorite
    val Unfavorite: ImageVector
        @Composable get() = CouiIcons.Outlined.Favorite
    val Info: ImageVector
        @Composable get() = CouiIcons.Outlined.Info
    val Reminder: ImageVector
        @Composable get() = CouiIcons.Filled.Bell
    val Settings: ImageVector
        @Composable get() = CouiIcons.Outlined.Setting
    val Appearance: ImageVector
        @Composable get() = CouiIcons.Filled.DarkLight
    val Delete: ImageVector
        @Composable get() = CouiIcons.Outlined.Delete
    val Edit: ImageVector
        @Composable get() = CouiIcons.Outlined.Pen
    val More: ImageVector
        @Composable get() = CouiIcons.Outlined.More
    val Send: ImageVector
        @Composable get() = CouiIcons.Filled.Send
    val Scan: ImageVector
        @Composable get() = CouiIcons.Outlined.Scan

    // Crisp monochrome Lucide-style utility vectors
    val Messages: ImageVector
        @Composable get() = MessagesVector
    val Refresh: ImageVector
        @Composable get() = RefreshVector
    val ResinTimer: ImageVector
        @Composable get() = TimerVector
    val Bookmark: ImageVector
        @Composable get() = BookmarkVector
    val Expedition: ImageVector
        @Composable get() = CompassVector
    val VisibilityOn: ImageVector
        @Composable get() = EyeVector
    val VisibilityOff: ImageVector
        @Composable get() = EyeOffVector
    val Copy: ImageVector
        @Composable get() = CopyVector
    val Check: ImageVector
        @Composable get() = CheckVector
    val Redo: ImageVector
        @Composable get() = RedoVector
    val Share: ImageVector
        @Composable get() = ShareVector
}

private fun strokeIcon(
    name: String,
    strokeWidth: Float = 1.9f,
    block: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}.build()

private val SunOutlinedVector: ImageVector by lazy {
    strokeIcon("GsSunOutlined") {
        // Center circle
        moveTo(16f, 12f)
        arcTo(4f, 4f, 0f, true, true, 8f, 12f)
        arcTo(4f, 4f, 0f, true, true, 16f, 12f)
        // 8 rays
        moveTo(12f, 2.5f); lineTo(12f, 4.5f)
        moveTo(12f, 19.5f); lineTo(12f, 21.5f)
        moveTo(2.5f, 12f); lineTo(4.5f, 12f)
        moveTo(19.5f, 12f); lineTo(21.5f, 12f)
        moveTo(5.28f, 5.28f); lineTo(6.7f, 6.7f)
        moveTo(17.3f, 17.3f); lineTo(18.72f, 18.72f)
        moveTo(18.72f, 5.28f); lineTo(17.3f, 6.7f)
        moveTo(6.7f, 17.3f); lineTo(5.28f, 18.72f)
    }
}

private val SunFilledVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "GsSunFilled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(17f, 12f)
            arcTo(5f, 5f, 0f, true, true, 7f, 12f)
            arcTo(5f, 5f, 0f, true, true, 17f, 12f)
            close()
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.1f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(12f, 2.5f); lineTo(12f, 4.5f)
            moveTo(12f, 19.5f); lineTo(12f, 21.5f)
            moveTo(2.5f, 12f); lineTo(4.5f, 12f)
            moveTo(19.5f, 12f); lineTo(21.5f, 12f)
            moveTo(5.28f, 5.28f); lineTo(6.7f, 6.7f)
            moveTo(17.3f, 17.3f); lineTo(18.72f, 18.72f)
            moveTo(18.72f, 5.28f); lineTo(17.3f, 6.7f)
            moveTo(6.7f, 17.3f); lineTo(5.28f, 18.72f)
        }
    }.build()
}

private val GridOutlinedVector: ImageVector by lazy {
    strokeIcon("GsGridOutlined") {
        // 4 rounded squares
        moveTo(4f, 5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 5.5f, 4f)
        lineTo(9f, 4f); arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 5.5f)
        lineTo(10.5f, 9f); arcTo(1.5f, 1.5f, 0f, false, true, 9f, 10.5f)
        lineTo(5.5f, 10.5f); arcTo(1.5f, 1.5f, 0f, false, true, 4f, 9f); close()

        moveTo(13.5f, 5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 15f, 4f)
        lineTo(18.5f, 4f); arcTo(1.5f, 1.5f, 0f, false, true, 20f, 5.5f)
        lineTo(20f, 9f); arcTo(1.5f, 1.5f, 0f, false, true, 18.5f, 10.5f)
        lineTo(15f, 10.5f); arcTo(1.5f, 1.5f, 0f, false, true, 13.5f, 9f); close()

        moveTo(4f, 15f); arcTo(1.5f, 1.5f, 0f, false, true, 5.5f, 13.5f)
        lineTo(9f, 13.5f); arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 15f)
        lineTo(10.5f, 18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 9f, 20f)
        lineTo(5.5f, 20f); arcTo(1.5f, 1.5f, 0f, false, true, 4f, 18.5f); close()

        moveTo(13.5f, 15f); arcTo(1.5f, 1.5f, 0f, false, true, 15f, 13.5f)
        lineTo(18.5f, 13.5f); arcTo(1.5f, 1.5f, 0f, false, true, 20f, 15f)
        lineTo(20f, 18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 18.5f, 20f)
        lineTo(15f, 20f); arcTo(1.5f, 1.5f, 0f, false, true, 13.5f, 18.5f); close()
    }
}

private val BookOutlinedVector: ImageVector by lazy {
    strokeIcon("GsBookOutlined") {
        moveTo(12f, 6.5f)
        curveTo(10.5f, 5.2f, 8.2f, 4.5f, 4.5f, 4.5f)
        lineTo(3.5f, 4.5f)
        lineTo(3.5f, 18.5f)
        lineTo(5f, 18.5f)
        curveTo(8.5f, 18.5f, 10.6f, 19.1f, 12f, 20.2f)
        moveTo(12f, 6.5f)
        curveTo(13.5f, 5.2f, 15.8f, 4.5f, 19.5f, 4.5f)
        lineTo(20.5f, 4.5f)
        lineTo(20.5f, 18.5f)
        lineTo(19f, 18.5f)
        curveTo(15.5f, 18.5f, 13.4f, 19.1f, 12f, 20.2f)
        moveTo(12f, 6.5f)
        lineTo(12f, 20.2f)
    }
}

private val UserOutlinedVector: ImageVector by lazy {
    strokeIcon("GsUserOutlined") {
        moveTo(16f, 8.5f)
        arcTo(4f, 4f, 0f, true, true, 8f, 8.5f)
        arcTo(4f, 4f, 0f, true, true, 16f, 8.5f)
        moveTo(4.5f, 20f)
        curveTo(4.5f, 16.4f, 7.8f, 14.2f, 12f, 14.2f)
        curveTo(16.2f, 14.2f, 19.5f, 16.4f, 19.5f, 20f)
    }
}

private val MessagesVector: ImageVector by lazy {
    strokeIcon("GsMessages") {
        moveTo(20f, 11.5f)
        curveTo(20f, 15.9f, 16.4f, 19.2f, 12f, 19.2f)
        curveTo(10.6f, 19.2f, 9.2f, 18.9f, 8f, 18.3f)
        lineTo(4f, 19.5f)
        lineTo(5.1f, 15.8f)
        curveTo(4.4f, 14.5f, 4f, 13.1f, 4f, 11.5f)
        curveTo(4f, 7.1f, 7.6f, 3.8f, 12f, 3.8f)
        curveTo(16.4f, 3.8f, 20f, 7.1f, 20f, 11.5f)
        close()
    }
}

private val RefreshVector: ImageVector by lazy {
    strokeIcon("GsRefresh") {
        moveTo(20f, 12f)
        arcTo(8f, 8f, 0f, true, true, 17.6f, 6.3f)
        moveTo(20f, 4.5f)
        lineTo(20f, 8.5f)
        lineTo(16f, 8.5f)
    }
}

private val TimerVector: ImageVector by lazy {
    strokeIcon("GsTimer") {
        moveTo(9.5f, 3f); lineTo(14.5f, 3f)
        moveTo(12f, 13.5f); lineTo(15f, 10.5f)
        moveTo(19.5f, 13.5f)
        arcTo(7.5f, 7.5f, 0f, true, true, 4.5f, 13.5f)
        arcTo(7.5f, 7.5f, 0f, true, true, 19.5f, 13.5f)
    }
}

private val BookmarkVector: ImageVector by lazy {
    strokeIcon("GsBookmark") {
        moveTo(6.5f, 4.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 8f, 3f)
        lineTo(16f, 3f)
        arcTo(1.5f, 1.5f, 0f, false, true, 17.5f, 4.5f)
        lineTo(17.5f, 20.5f)
        lineTo(12f, 16.8f)
        lineTo(6.5f, 20.5f)
        close()
    }
}

private val CompassVector: ImageVector by lazy {
    strokeIcon("GsCompass") {
        moveTo(20.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
        moveTo(15.4f, 8.6f)
        lineTo(13.5f, 13.5f)
        lineTo(8.6f, 15.4f)
        lineTo(10.5f, 10.5f)
        close()
    }
}

private val EyeVector: ImageVector by lazy {
    strokeIcon("GsEye") {
        moveTo(2.5f, 12f)
        curveTo(4.6f, 7.8f, 8f, 5.8f, 12f, 5.8f)
        curveTo(16f, 5.8f, 19.4f, 7.8f, 21.5f, 12f)
        curveTo(19.4f, 16.2f, 16f, 18.2f, 12f, 18.2f)
        curveTo(8f, 18.2f, 4.6f, 16.2f, 2.5f, 12f)
        close()
        moveTo(14.8f, 12f)
        arcTo(2.8f, 2.8f, 0f, true, true, 9.2f, 12f)
        arcTo(2.8f, 2.8f, 0f, true, true, 14.8f, 12f)
    }
}

private val EyeOffVector: ImageVector by lazy {
    strokeIcon("GsEyeOff") {
        moveTo(3.5f, 3.5f); lineTo(20.5f, 20.5f)
        moveTo(10.6f, 6.1f)
        curveTo(11.1f, 5.9f, 11.5f, 5.8f, 12f, 5.8f)
        curveTo(16f, 5.8f, 19.4f, 7.8f, 21.5f, 12f)
        curveTo(20.6f, 13.7f, 19.4f, 15.1f, 18f, 16.2f)
        moveTo(14.6f, 17.8f)
        curveTo(13.8f, 18.1f, 12.9f, 18.2f, 12f, 18.2f)
        curveTo(8f, 18.2f, 4.6f, 16.2f, 2.5f, 12f)
        curveTo(3.6f, 9.9f, 5.1f, 8.2f, 6.9f, 7.2f)
    }
}

private val CopyVector: ImageVector by lazy {
    strokeIcon("GsCopy") {
        moveTo(9.5f, 8.5f)
        lineTo(18f, 8.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 10f)
        lineTo(19.5f, 18.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 18f, 20f)
        lineTo(9.5f, 20f)
        arcTo(1.5f, 1.5f, 0f, false, true, 8f, 18.5f)
        lineTo(8f, 10f)
        arcTo(1.5f, 1.5f, 0f, false, true, 9.5f, 8.5f)
        close()
        moveTo(5.5f, 15.5f)
        lineTo(5f, 15.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 3.5f, 14f)
        lineTo(3.5f, 5.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 5f, 4f)
        lineTo(13.5f, 4f)
        arcTo(1.5f, 1.5f, 0f, false, true, 15f, 5.5f)
        lineTo(15f, 6f)
    }
}

private val CheckVector: ImageVector by lazy {
    strokeIcon("GsCheck", strokeWidth = 2.1f) {
        moveTo(5f, 12.5f)
        lineTo(9.8f, 17.2f)
        lineTo(19f, 7.2f)
    }
}

private val RedoVector: ImageVector by lazy {
    strokeIcon("GsRedo") {
        moveTo(19.5f, 9.5f)
        lineTo(15.5f, 5.5f)
        moveTo(19.5f, 9.5f)
        lineTo(15.5f, 13.5f)
        moveTo(19.5f, 9.5f)
        lineTo(10.5f, 9.5f)
        arcTo(5f, 5f, 0f, false, false, 5.5f, 14.5f)
        arcTo(5f, 5f, 0f, false, false, 10.5f, 19.5f)
        lineTo(14.5f, 19.5f)
    }
}

private val ShareVector: ImageVector by lazy {
    strokeIcon("GsShare") {
        moveTo(12f, 3.5f); lineTo(12f, 14.5f)
        moveTo(8f, 7.5f); lineTo(12f, 3.5f); lineTo(16f, 7.5f)
        moveTo(5f, 13.5f); lineTo(5f, 18.5f)
        arcTo(1.5f, 1.5f, 0f, false, false, 6.5f, 20f)
        lineTo(17.5f, 20f)
        arcTo(1.5f, 1.5f, 0f, false, false, 19f, 18.5f)
        lineTo(19f, 13.5f)
    }
}
