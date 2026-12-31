package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.discovery.BadgeKind
import app.hearthflix.firetv.data.discovery.BadgeLook
import app.hearthflix.firetv.data.discovery.BadgeStyle
import app.hearthflix.firetv.data.discovery.BadgeTone
import app.hearthflix.firetv.data.discovery.SpecBadge
import app.hearthflix.firetv.data.discovery.ribbonText
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.hexColor
import app.hearthflix.firetv.ui.theme.sfText

// The badges on cards, from StreamFlix 1.0.3's 08f-poster-media-badges.css (GPL-3.0), in its TV sizes.

internal val LocalBadgeLook = staticCompositionLocalOf { BadgeLook() }

private fun rgba(r: Int, g: Int, b: Int, a: Float) = Color(r / 255f, g / 255f, b / 255f, a)

private val Ink = rgba(250, 251, 253, 0.94f)
private val RangeGold = Color(0xFFF2CE7E)
private val Ice = Color(0xFF9AD4FF)
private val Smoke = rgba(7, 8, 12, 0.68f)
private val RankFill = Brush.verticalGradient(listOf(Color(0xFFFF2430), Color(0xFFD40812)))
private val PillShape = RoundedCornerShape(4.css)

private val BadgeLook.accentColor get() = hexColor(accent)
private val Color.ink get() = if (luminance() > 0.45f) Color(0xFF0A0A0A) else Color.White

private fun BadgeLook.inkFor(kind: BadgeKind, plain: Color = Ink) = when {
    tone != BadgeTone.Tint -> plain
    kind == BadgeKind.Range -> RangeGold
    kind == BadgeKind.Audio -> Ice
    else -> Color.White
}

private fun BadgeLook.markFor(ink: Color) = if (tone == BadgeTone.Accent) accentColor else ink

/** Where a rank or "New" badge starts, so that it clears a strip along the top. */
internal fun BadgeLook.statusTop(badges: List<SpecBadge>, plain: Int): Dp =
    if (style == BadgeStyle.Strip && badges.isNotEmpty()) 29.css else plain.css

@Composable
internal fun BoxScope.SpecBadges(all: List<SpecBadge>, wide: Boolean = false) {
    if (all.isEmpty()) return
    val look = LocalBadgeLook.current
    val badges = all.take(if (wide) 2 else 3)
    when (look.styleFor(wide)) {
        BadgeStyle.Off -> Unit
        BadgeStyle.Strip -> Strip(badges, look, wide)
        BadgeStyle.Ribbon -> Ribbon(badges, look)
        BadgeStyle.Pills -> if (wide) Row(
            Modifier.align(Alignment.TopStart).padding(7.css), horizontalArrangement = Arrangement.spacedBy(3.css),
        ) { badges.forEach { SpecPill(it, look) } } else Column(
            Modifier.align(Alignment.TopEnd).padding(7.css),
            verticalArrangement = Arrangement.spacedBy(3.css), horizontalAlignment = Alignment.End,
        ) { badges.forEach { SpecPill(it, look) } }
    }
}

@Composable
private fun SpecPill(badge: SpecBadge, look: BadgeLook) {
    val (fill, line) = when (look.tone) {
        BadgeTone.Monochrome -> rgba(7, 8, 12, 0.56f) to Sf.white(0.11f)
        BadgeTone.Accent -> rgba(10, 11, 16, 0.66f) to look.accentColor.copy(alpha = 0.46f)
        BadgeTone.Tint -> when (badge.kind) {
            BadgeKind.Resolution -> rgba(7, 8, 12, 0.56f) to Sf.white(0.18f)
            BadgeKind.Range -> rgba(22, 16, 7, 0.64f) to RangeGold.copy(alpha = 0.28f)
            BadgeKind.Audio -> rgba(8, 18, 30, 0.64f) to Ice.copy(alpha = 0.26f)
        }
    }
    val ink = look.inkFor(badge.kind)
    SpecContent(
        badge.label, look.icons, ink, look.markFor(ink), 3.5.css,
        Modifier.height(20.css).background(fill, PillShape).border(1.css, line, PillShape).padding(horizontal = 7.5.css),
    )
}

@Composable
private fun BoxScope.Strip(badges: List<SpecBadge>, look: BadgeLook, wide: Boolean) {
    val accent = look.tone == BadgeTone.Accent
    val fill = if (accent) listOf(rgba(8, 9, 14, 0.84f), rgba(10, 11, 16, 0.54f)) else listOf(rgba(6, 7, 11, 0.80f), rgba(7, 9, 14, 0.48f))
    val line = if (accent) look.accentColor.copy(alpha = 0.48f) else Sf.white(0.09f)
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(23.css)
            .background(Brush.verticalGradient(fill))
            .drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 2.css.toPx()) }
            .padding(horizontal = if (wide) 9.css else 7.css)
            .wrapContentSize(if (wide) Alignment.CenterStart else Alignment.Center, unbounded = true),
        horizontalArrangement = Arrangement.spacedBy(5.5.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        badges.forEachIndexed { i, badge ->
            if (i > 0) Box(Modifier.size(1.css, 8.5.css).background(Sf.white(0.22f)))
            val ink = look.inkFor(badge.kind, Ink.copy(alpha = 0.93f))
            SpecContent(badge.label, look.icons, ink, look.markFor(ink), 3.css)
        }
    }
}

@Composable
private fun BoxScope.Ribbon(badges: List<SpecBadge>, look: BadgeLook) {
    val kind = badges.first().kind
    fun sash(edge: Color, middle: Color) = Brush.horizontalGradient(listOf(edge, middle, edge))
    val ink: Color
    val fill: Brush
    val line: Color
    when (look.tone) {
        BadgeTone.Monochrome -> {
            ink = Ink; line = Sf.white(0.16f); fill = sash(rgba(9, 10, 15, 0.78f), rgba(20, 22, 30, 0.84f))
        }
        BadgeTone.Accent -> {
            val accent = look.accentColor
            ink = accent.ink; line = Sf.white(0.24f); fill = sash(accent, accent)
        }
        BadgeTone.Tint -> {
            ink = look.inkFor(kind)
            when (kind) {
                BadgeKind.Range -> { line = RangeGold.copy(alpha = 0.36f); fill = sash(rgba(20, 15, 8, 0.84f), rgba(38, 28, 12, 0.88f)) }
                BadgeKind.Audio -> { line = Ice.copy(alpha = 0.34f); fill = sash(rgba(8, 18, 30, 0.84f), rgba(14, 30, 48, 0.88f)) }
                BadgeKind.Resolution -> { line = Sf.white(0.24f); fill = sash(rgba(14, 15, 21, 0.84f), rgba(28, 30, 40, 0.88f)) }
            }
        }
    }
    Box(
        Modifier.align(Alignment.TopEnd).offset(29.css, 16.css).size(112.css, 15.5.css)
            .graphicsLayer { rotationZ = 45f }
            .background(fill)
            .drawBehind {
                drawLine(line, Offset.Zero, Offset(size.width, 0f), 2.css.toPx())
                drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 2.css.toPx())
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            ribbonText(badges), Modifier.widthIn(max = 66.css),
            style = sfText(7.4.cssText, 800, ink, letterSpacing = 0.055.em), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One badge's logo and wording. */
@Composable
private fun SpecContent(label: String, icons: Boolean, ink: Color, markInk: Color, gap: Dp, modifier: Modifier = Modifier) {
    val mark = if (!icons) null else when (label) {
        "4K" -> BadgeMarks.Uhd4k
        "8K" -> BadgeMarks.Uhd8k
        "HD" -> BadgeMarks.Hd
        "HDR10" -> BadgeMarks.Hdr10
        "HDR10+" -> BadgeMarks.Hdr10Plus
        "HLG", "HDR" -> BadgeMarks.Hdr
        "DV", "ATMOS", "TRUEHD" -> BadgeMarks.Dolby
        "DTS:X", "DTS-HD" -> BadgeMarks.Dts
        "7.1", "5.1" -> BadgeMarks.Surround
        else -> null
    }
    val word = if (mark == null) label else when (label) {
        "4K", "8K", "HD", "HDR10", "HDR10+" -> null
        "DV" -> "VISION"
        "TRUEHD" -> "TrueHD"
        "DTS:X" -> ":X"
        "DTS-HD" -> "HD"
        else -> label
    }
    val dts = mark != null && label.startsWith("DTS")
    Row(
        modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            if (!dts) gap else if (label == "DTS:X") (gap - 1.5.css).coerceAtLeast(0.dp) else gap + 1.css,
        ),
    ) {
        if (mark != null) Mark(mark, markInk)
        if (word != null) BasicText(
            word, maxLines = 1, softWrap = false,
            style = when {
                dts && label == "DTS:X" -> sfText(9.5.cssText, 800, ink, letterSpacing = 0.01.em)
                dts -> sfText(8.74.cssText, 800, ink.copy(alpha = ink.alpha * 0.92f), letterSpacing = 0.04.em)
                else -> sfText(9.5.cssText, 700, ink, letterSpacing = 0.055.em)
            },
        )
    }
}

@Composable
internal fun RankBadge(rank: Int, top: Dp) = Box(
    Modifier.padding(start = 10.css, top = top).height(30.css).widthIn(min = 36.css)
        .background(RankFill, RoundedCornerShape(8.css)).padding(horizontal = 9.css),
    contentAlignment = Alignment.Center,
) { BasicText("#$rank", style = sfText(15.cssText, 900, letterSpacing = (-0.02).em), maxLines = 1) }

@Composable
internal fun NewBadge(top: Dp) {
    val fill = LocalBadgeLook.current.accentColor
    BasicText(
        "NEW",
        Modifier.padding(start = 8.css, top = top).background(fill, RoundedCornerShape(6.css)).padding(horizontal = 7.css, vertical = 3.css),
        style = sfText(10.5.cssText, 800, fill.ink, letterSpacing = 0.04.em), maxLines = 1,
    )
}

/** A tick, or how many episodes are left, in the corner of a poster. */
@Composable
internal fun StatusMark(data: UserData, modifier: Modifier) {
    val unwatched = data.unplayedCount ?: 0
    when {
        data.played -> Box(
            modifier.size(22.css).background(rgba(10, 10, 12, 0.7f), CircleShape).border(1.css, Sf.white(0.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { SfIcon(SfIcons.BoldCheck, 13.css, Watched) }
        unwatched > 0 -> Box(
            modifier.height(20.css).widthIn(min = 20.css).background(Smoke, CircleShape)
                .border(1.css, Sf.white(0.13f), CircleShape).padding(horizontal = 6.5.css),
            contentAlignment = Alignment.Center,
        ) { BasicText(if (unwatched > 99) "99+" else "$unwatched", style = sfText(10.cssText, 700, Ink), maxLines = 1) }
    }
}
