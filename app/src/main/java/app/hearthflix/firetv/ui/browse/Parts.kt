package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.discovery.ImageRef
import app.hearthflix.firetv.data.discovery.cardMeta
import app.hearthflix.firetv.data.discovery.ratingText
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import coil3.compose.AsyncImage

internal val Glass = Color(0x9E16161A)
internal val Hairline = Sf.white(0.09f)
internal val Text2 = Sf.white(0.72f)
internal val Text3 = Sf.white(0.5f)
internal val Watched = Color(0xFF46D369)
internal val Gold = Color(0xFFF5C518)
internal val Gutter = 72.css

/** Turns an image reference and a width in real pixels into a URL. */
val LocalImageUrl = staticCompositionLocalOf<(ImageRef, Int) -> String?> { { _, _ -> null } }

@Composable
internal fun Artwork(
    image: ImageRef?,
    width: Int,
    modifier: Modifier,
    scale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
) {
    val url = image?.let { LocalImageUrl.current(it, width) } ?: return
    AsyncImage(url, contentDescription = null, modifier = modifier, alignment = alignment, contentScale = scale)
}

/** The hero and details buttons: white, or glass with a hairline. */
@Composable
internal fun ActionButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    height: Dp = 56.css,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    val content = if (primary) Color(0xFF0B0B0B) else Color.White
    Row(
        modifier
            .remembersFocus()
            .focusOutline(focused, 12.css)
            .background(if (primary) Color.White else if (focused) Sf.white(0.2f) else Glass, shape)
            .border(1.css, if (primary) Color.White else Sf.white(0.16f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(height)
            .padding(horizontal = 24.css),
        horizontalArrangement = Arrangement.spacedBy(10.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SfIcon(icon, 22.css, content)
        BasicText(text, style = sfText(17.cssText, 700, content), maxLines = 1)
    }
}

@Composable
internal fun RoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.css,
    tint: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .remembersFocus()
            .focusOutline(focused, size / 2)
            .background(if (focused) Sf.white(0.2f) else Glass, shape)
            .border(1.css, Sf.white(0.22f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .size(size),
        contentAlignment = Alignment.Center,
    ) { SfIcon(icon, size * 0.42f, tint) }
}

/** A small rounded label, such as "4K" or "PG-13". */
@Composable
internal fun Tag(
    text: String,
    size: Double = 12.0,
    color: Color = Color.White,
    fill: Color = Color.Transparent,
    line: Color = Sf.white(0.35f),
) {
    val shape = RoundedCornerShape(5.css)
    BasicText(
        text,
        Modifier.background(fill, shape).border(1.css, line, shape).padding(horizontal = 6.css, vertical = 2.css),
        style = sfText(size.cssText, 700, color),
        maxLines = 1,
    )
}

@Composable
internal fun RatingLine(item: MediaItem, size: Double) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.css), verticalAlignment = Alignment.CenterVertically) {
        item.ratingText?.let {
            SfIcon(SfIcons.Star, size.css, Gold)
            BasicText(it, style = sfText(size.cssText, 700, Gold))
        }
        BasicText(item.cardMeta, style = sfText(size.cssText, 500, Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun Modifier.progressBar(fraction: Float): Modifier = drawBehind {
    val round = CornerRadius(size.height / 2)
    drawRoundRect(Sf.white(0.28f), cornerRadius = round)
    drawRoundRect(Sf.Red, size = size.copy(width = size.width * fraction), cornerRadius = round)
}
