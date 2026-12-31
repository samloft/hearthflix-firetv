package app.hearthflix.firetv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Icon shapes from StreamFlix's `ICON_PATHS` (GPL-3.0). Rounded rectangles are rewritten as paths. */
object SfIcons {
    val Lock = icon(
        "M7.4 10.5h9.2a2.4 2.4 0 0 1 2.4 2.4v5.2a2.4 2.4 0 0 1-2.4 2.4H7.4a2.4 2.4 0 0 1-2.4-2.4v-5.2a2.4 2.4 0 0 1 2.4-2.4z",
        "M8.2 10.5V7.8a3.8 3.8 0 0 1 7.6 0v2.7",
    )
    val Close = icon("M6 6l12 12M18 6L6 18")
    val Sliders = icon("M4 7h9M17 7h3M4 17h3M11 17h9", "M17 7a2 2 0 1 1-4 0a2 2 0 0 1 4 0z", "M11 17a2 2 0 1 1-4 0a2 2 0 0 1 4 0z")
    val Calendar = icon("M5.7 5h12.6a2.2 2.2 0 0 1 2.2 2.2v11.1a2.2 2.2 0 0 1-2.2 2.2H5.7a2.2 2.2 0 0 1-2.2-2.2V7.2A2.2 2.2 0 0 1 5.7 5z", "M8 3.2v3.2M16 3.2v3.2M3.5 9.8h17M8 14h3M13 14h3")
    val Flame = icon("M12 2.8c1.4 2.8 4.8 4.7 5.8 8.3a6.2 6.2 0 1 1-11.6 0c.5-1.8 1.6-3.2 2.6-4.1.2 1.5 1 2.5 2.1 2.9-.3-2.5.3-5 1.1-7.1z")
    val Clock = icon("M21 12a9 9 0 1 1-18 0a9 9 0 0 1 18 0z", "M12 7v5l3 2")
    val ChevronLeft = icon("M14.5 5.5L8 12l6.5 6.5")
    val Check = icon("M5 12.5l4.5 4.5L19 7.5")
    val BoldCheck = build(arrayOf("M5 12.5l4.5 4.5L19 7.5"), filled = false, weight = 3f)
    val Refresh = icon("M20 11a8 8 0 1 0 2 5.3", "M20 4v7h-7")
    val User = icon("M15.8 8.2a3.8 3.8 0 1 1-7.6 0a3.8 3.8 0 0 1 7.6 0z", "M4.5 20a7.5 7.5 0 0 1 15 0")
    val Logout = icon(
        "M14.5 4.5h3A1.5 1.5 0 0 1 19 6v12a1.5 1.5 0 0 1-1.5 1.5h-3",
        "M10 16.5L5.5 12 10 7.5M5.5 12H15",
    )
    val Server = icon(
        "M4.8 3.5h14.4a1.8 1.8 0 0 1 1.8 1.8v2.9a1.8 1.8 0 0 1-1.8 1.8H4.8a1.8 1.8 0 0 1-1.8-1.8V5.3a1.8 1.8 0 0 1 1.8-1.8z",
        "M4.8 14h14.4a1.8 1.8 0 0 1 1.8 1.8v2.9a1.8 1.8 0 0 1-1.8 1.8H4.8a1.8 1.8 0 0 1-1.8-1.8v-2.9a1.8 1.8 0 0 1 1.8-1.8z",
        "M7 6.75h.01M7 17.25h.01",
    )

    val Play = solid("M7 4.6v14.8a1 1 0 0 0 1.53.85l11.6-7.4a1 1 0 0 0 0-1.7L8.53 3.75A1 1 0 0 0 7 4.6z")
    val Star = solid("M12 3.6l2.55 5.2 5.75.83-4.16 4.05.98 5.72L12 16.7l-5.12 2.7.98-5.72L3.7 9.63l5.75-.83z")
    val Shield = icon("M12 2.8l7.5 3.2v5.6c0 4.9-3.2 8.7-7.5 10.1-4.3-1.4-7.5-5.2-7.5-10.1V6L12 2.8z")
    val Moon = icon("M20.4 14.6A8.5 8.5 0 0 1 9.4 3.6a8.5 8.5 0 1 0 11 11z")
    val Plus = icon("M12 5v14M5 12h14")
    val Info = icon("M21 12a9 9 0 1 1-18 0a9 9 0 0 1 18 0z", "M12 11v5.5M12 7.6v.01")
    val Eye = icon(
        "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z",
        "M14.8 12a2.8 2.8 0 1 1-5.6 0a2.8 2.8 0 0 1 5.6 0z",
    )
    val Search = icon("M17.5 11a6.5 6.5 0 1 1-13 0a6.5 6.5 0 0 1 13 0z", "M20 20l-4.2-4.2")
    val Gear = icon(
        "M15 12a3 3 0 1 1-6 0a3 3 0 0 1 6 0z", "M12 2.8v2.4M12 18.8v2.4M4.2 7.5l2.1 1.2M17.7 15.3l2.1 1.2M4.2 16.5l2.1-1.2M17.7 8.7l2.1-1.2",
        "M19 12a7 7 0 1 1-14 0a7 7 0 0 1 14 0z",
    )
    val Volume = icon("M4 9.5h3.2L12 5.5v13l-4.8-4H4z", "M15.5 9a4.2 4.2 0 0 1 0 6M18.2 6.5a7.8 7.8 0 0 1 0 11")
    val VolumeOff = icon("M4 9.5h3.2L12 5.5v13l-4.8-4H4z", "M16 9.5l5 5M21 9.5l-5 5")
    val ChevronRight = icon("M9.5 5.5L16 12l-6.5 6.5")
    val ChevronDown = icon("M6.5 9.5L12 15l5.5-5.5")
    val Shuffle = icon("M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5")
    val Bookmark = icon("M6.2 4.2h11.6a1.3 1.3 0 0 1 1.3 1.3v14.8L12 16l-7.1 4.3V5.5a1.3 1.3 0 0 1 1.3-1.3z")

    val Pause = solid(
        "M7.2 4.5h1.6a1.2 1.2 0 0 1 1.2 1.2v12.6a1.2 1.2 0 0 1-1.2 1.2H7.2A1.2 1.2 0 0 1 6 18.3V5.7a1.2 1.2 0 0 1 1.2-1.2z",
        "M15.2 4.5h1.6A1.2 1.2 0 0 1 18 5.7v12.6a1.2 1.2 0 0 1-1.2 1.2h-1.6a1.2 1.2 0 0 1-1.2-1.2V5.7a1.2 1.2 0 0 1 1.2-1.2z",
    )
    val Episodes = icon(
        "M5 6.5h10a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z",
        "M7 3.5h12a2 2 0 0 1 2 2v9.5", "M8.5 9.8v4.4l3.8-2.2z",
    )
    val Subtitles = icon(
        "M5 4.5h14A2.5 2.5 0 0 1 21.5 7v10a2.5 2.5 0 0 1-2.5 2.5H5A2.5 2.5 0 0 1 2.5 17V7A2.5 2.5 0 0 1 5 4.5z",
        "M6.5 11h4.5M13.5 11h4M6.5 15h6.5M15.5 15h2",
    )
    val Film = icon(
        "M5.5 4h13a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
        "M7.5 4v16M16.5 4v16M3.5 9h4M3.5 15h4M16.5 9h4M16.5 15h4",
    )
    val SkipForward = icon("M5 5.5v13l9.5-6.5L5 5.5z", "M18.5 5.5v13")
    val Trash = icon("M4.5 7h15M9.5 7V5.2A1.2 1.2 0 0 1 10.7 4h2.6a1.2 1.2 0 0 1 1.2 1.2V7M6.5 7l.8 11.4A1.8 1.8 0 0 0 9.1 20h5.8a1.8 1.8 0 0 0 1.8-1.6L17.5 7M10.2 11v5M13.8 11v5")
    val ArrowUp = icon("M12 19V5M6 11l6-6 6 6")
    val ArrowDown = icon("M12 5v14M6 13l6 6 6-6")
    val More = solid(listOf(5.5, 12.0, 18.5).joinToString("") { x -> "M${x + 1.9} 12a1.9 1.9 0 1 1-3.8 0a1.9 1.9 0 1 1 3.8 0z" })
    val Playlist = icon(
        "M4 6h12M4 11h12M4 16h8", "M16 19V11l5-1v7",
        "M16 19a1.5 1.5 0 1 1-3 0a1.5 1.5 0 1 1 3 0z", "M21 17a1.5 1.5 0 1 1-3 0a1.5 1.5 0 1 1 3 0z",
    )
    val Undo = icon("M9 14L4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11")
    val Restart = icon("M4 12a8 8 0 1 0 2.6-5.9", "M4 4.2v5h5")

    val Bell = icon("M18 8a6 6 0 1 0-12 0c0 7-3 9-3 9h18s-3-2-3-9", "M13.73 21a2 2 0 0 1-3.46 0")
    val Send = icon("M21 3L10 14", "M21 3l-7 18-4-7-7-4z")
    val Users = icon("M12.5 8.5a3.5 3.5 0 1 1-7 0a3.5 3.5 0 0 1 7 0z", "M2.8 19.5a6.2 6.2 0 0 1 12.4 0", "M15.5 5.2a3.5 3.5 0 0 1 0 6.6M17.6 14.2a6.2 6.2 0 0 1 3.6 5.3")
    val Edit = icon("M4 20h4.2L19.1 9.1a2.1 2.1 0 0 0 0-3L17.9 4.9a2.1 2.1 0 0 0-3 0L4 15.8V20z", "M13.5 6.5l4 4")
    val Tv = icon("M5 4.5h14a2.2 2.2 0 0 1 2.2 2.2v8.1a2.2 2.2 0 0 1-2.2 2.2H5a2.2 2.2 0 0 1-2.2-2.2V6.7A2.2 2.2 0 0 1 5 4.5z", "M8.5 20.5h7M12 17v3.5")
    val Ticket = icon("M3 8a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v2.2a2 2 0 0 0 0 3.6V16a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-2.2a2 2 0 0 0 0-3.6V8z", "M9.5 6.5v1.5M9.5 11.2v1.6M9.5 16v1.5")
    val Qr = icon("M3.5 3.5H10V10H3.5zM14 3.5h6.5V10H14zM3.5 14H10v6.5H3.5z", "M14 14h3v3h-3zM18 18h2.5v2.5H18zM18 14h2.5M14 18.5v2")
    val Link = icon("M10 14a4 4 0 0 0 5.66 0l3-3a4 4 0 0 0-5.66-5.66l-1.2 1.2", "M14 10a4 4 0 0 0-5.66 0l-3 3a4 4 0 0 0 5.66 5.66l1.2-1.2")
    val Download = icon("M12 3v12m0 0l-4.5-4.5M12 15l4.5-4.5", "M4 19.5h16")
    val Chart = icon("M4 20h16", "M6 11h3v7H6zM10.5 6h3v12h-3zM15 9h3v9h-3z")

    // Drawn for this app: the web player uses Jellyfin's icon font here. The number is added as text.
    val Back = icon("M12 5a8 8 0 1 1-7.4 5", "M12 1.8L8.6 5 12 8.2")
    val Forward = icon("M12 5a8 8 0 1 0 7.4 5", "M12 1.8L15.4 5 12 8.2")

    private fun icon(vararg paths: String) = build(paths, filled = false)
    private fun solid(vararg paths: String) = build(paths, filled = true)

    private fun build(paths: Array<out String>, filled: Boolean, weight: Float = 2f): ImageVector =
        ImageVector.Builder(
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            val white = SolidColor(Color.White)
            paths.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    fill = white.takeIf { filled },
                    stroke = white.takeUnless { filled },
                    strokeLineWidth = weight,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}

@Composable
fun SfIcon(icon: ImageVector, size: Dp, tint: Color = Color.White, modifier: Modifier = Modifier) {
    Image(icon, contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
