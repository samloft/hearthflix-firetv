package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.discovery.status
import app.hearthflix.firetv.data.discovery.poster
import app.hearthflix.firetv.data.api.SeerrRequestDto
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.discovery.SpecBadge
import app.hearthflix.firetv.data.discovery.posterImage
import app.hearthflix.firetv.data.discovery.progress
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.data.discovery.wideSubtitle
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Inter
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

/** What a card shows besides the title's own details. */
data class CardInfo(
    val userData: UserData,
    val rank: Int? = null,
    val isNew: Boolean = false,
    val badges: List<SpecBadge> = emptyList(),
    /** Holding Select does nothing, as for an episode that isn't out yet. */
    val noActions: Boolean = false,
    val inResume: Boolean = false,
)

internal fun wideSubtitle(item: MediaItem, info: CardInfo): String = item.copy(userData = info.userData).wideSubtitle

private val CardFill = Color(0xFF1F1F23)
private val OverlayScrim = Brush.verticalGradient(0.3f to Color.Transparent, 0.62f to Color(0xB3000000), 1f to Color(0xF2000000))
private val WideScrim = Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xE6000000))

/** The focus treatment every card shares: lifted, slightly larger, white ring with a red glow line. */
@Composable
internal fun CardFrame(
    label: String,
    width: Dp,
    ratio: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    onHold: (() -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val focused by interaction.collectIsFocusedAsState()
    val corner = if (LocalKids.current) 14.css else 10.css
    val lift = animateFloatAsState(if (focused) 1f else 0f, tween(180, easing = Sf.Ease), label = "lift")
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .width(width)
            .aspectRatio(ratio)
            // Focus comes before the lift, so the page scrolls to where the card rests and not to where
            // the animation has got to. The other way round, the page bounces on every key press.
            .remembersFocus()
            .onHold(onHold)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .graphicsLayer {
                scaleX = 1f + 0.055f * lift.value
                scaleY = scaleX
                translationY = -4.css.toPx() * lift.value
            }
            .drawBehind {
                if (lift.value == 0f) return@drawBehind
                fun ring(distance: Dp, color: Color) {
                    val gap = distance.toPx()
                    drawRoundRect(
                        color.copy(alpha = color.alpha * lift.value),
                        topLeft = Offset(-gap, -gap),
                        size = Size(size.width + gap * 2, size.height + gap * 2),
                        cornerRadius = CornerRadius(corner.toPx() + gap),
                        style = Stroke(3.css.toPx()),
                    )
                }
                ring(4.5.css, Sf.Red.copy(alpha = 0.42f))
                ring(1.5.css, Color.White)
            }
            .clip(RoundedCornerShape(corner))
            .background(CardFill),
    ) { content(focused) }
}

@Composable
private fun holdFor(item: MediaItem, info: CardInfo): (() -> Unit)? {
    val actions = LocalCardActions.current
    return if (actions == null || info.noActions) null else ({ actions(item, info.inResume) })
}

@Composable
fun PosterCard(
    item: MediaItem,
    info: CardInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 204.css,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    inTop10: Boolean = false,
) = CardFrame(item.name, width, 2f / 3f, onClick, modifier, interaction, holdFor(item, info)) { focused ->
    val look = LocalBadgeLook.current
    val image = item.posterImage()
    if (image == null) NoArtwork(item.name) else Artwork(image, 400, Modifier.fillMaxSize())

    if (focused) {
        Column(
            Modifier.fillMaxSize().background(OverlayScrim).padding(12.css),
            verticalArrangement = Arrangement.spacedBy(5.css, Alignment.Bottom),
        ) {
            BasicText(
                item.name, style = sfText(15.cssText, 700, lineHeight = 18.cssText),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (!inTop10) RatingLine(item, 11.5)
            if (!inTop10 && item.genres.isNotEmpty()) BasicText(
                item.genres.take(2).joinToString(" · "), style = sfText(11.5.cssText, color = Text3),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    } else if (look.status && !inTop10) {
        val data = if (item.isSeries) info.userData else info.userData.copy(unplayedCount = null)
        StatusMark(data, Modifier.align(Alignment.BottomEnd).padding(7.css))
    }
    SpecBadges(info.badges)
    if (look.status) when {
        info.rank != null -> RankBadge(info.rank, look.statusTop(info.badges, 10))
        info.isNew -> NewBadge(look.statusTop(info.badges, 8))
    }
}

@Composable
fun WideCard(item: MediaItem, info: CardInfo, onClick: () -> Unit, subtitle: String = item.wideSubtitle, playable: Boolean = !info.noActions) =
    CardFrame(item.seriesName ?: item.name, 340.css, 16f / 9f, onClick, onHold = holdFor(item, info)) { focused ->
        val image = item.wideImage()
        if (image == null) NoArtwork(item.name) else Artwork(image, 640, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(WideScrim))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 14.css, vertical = 13.css),
            verticalArrangement = Arrangement.spacedBy(3.css),
        ) {
            BasicText(
                item.seriesName?.takeIf { item.isEpisode } ?: item.name,
                style = sfText(14.5.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                subtitle, style = sfText(12.cssText, color = Text2),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (focused && playable) Box(
            Modifier.align(Alignment.Center).size(48.css).background(Color(0xB3000000), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) { SfIcon(SfIcons.Play, 24.css) }
        SpecBadges(info.badges, wide = true)
        val progress = item.copy(userData = info.userData).progress
        if (progress > 0f && !info.userData.played) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.css).progressBar(progress))
        }
    }

/** A poster beside its outlined rank. */
@Composable
fun Top10Card(item: MediaItem, rank: Int, info: CardInfo, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val typeface = LocalFontFamilyResolver.current.resolve(Inter, FontWeight(900)).value as? Typeface
    val density = LocalDensity.current
    val shape = remember(rank, typeface, density) { rankShape(rank, typeface, with(density) { RANK_SIZE.css.toPx() }) }
    Row(
        Modifier.zIndex(if (focused) 1f else 0f),
        horizontalArrangement = Arrangement.spacedBy(with(density) { (-shape.overlap).toDp() }),
        verticalAlignment = Alignment.Bottom,
    ) {
        RankNumber(shape, focused)
        PosterCard(item, info.copy(rank = rank, isNew = false), onClick, width = 170.css, interaction = interaction, inTop10 = true)
    }
}

private const val RANK_SIZE = 166.0

/** The outlines of one rank. The poster covers the rightmost [overlap] pixels. */
private class RankShape(
    val digits: List<androidx.compose.ui.graphics.Path>, val width: Float, val height: Float, val overlap: Float,
)

private val rankShapes = HashMap<Pair<Int, Float>, RankShape>()

/**
 * Inter builds some digits, such as 4, from overlapping shapes, and outlining the text directly shows the
 * lines where they cross. So each digit's shapes are merged first.
 *
 * StreamFlix's spacing is used for 2 to 9. It hides most of a narrow 1 and runs the digits of 10 into each
 * other, so those two are placed by the edges of their digits.
 */
private fun rankShape(rank: Int, typeface: Typeface?, size: Float): RankShape = rankShapes.getOrPut(rank to size) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = size
    }
    // A line 0.78em tall, with the font's own height centred in it.
    val height = size * 0.78f
    val metrics = paint.fontMetrics
    val baseline = (height - (metrics.descent - metrics.ascent)) / 2 - metrics.ascent
    val glyphs = "$rank".map { char ->
        val text = char.toString()
        val glyph = Path()
        paint.getTextPath(text, 0, 1, 0f, baseline, glyph)
        Path().apply { op(glyph, Path.Op.UNION) }
    }
    val edges = RectF()
    glyphs.first().computeBounds(edges, true)
    val left = edges.left
    var right = edges.right
    glyphs.drop(1).forEach { glyph ->
        glyph.computeBounds(edges, true)
        val shift = right + size * 0.04f - edges.left
        glyph.offset(shift, 0f)
        right = edges.right + shift
    }
    val lastWidth = edges.width()
    val paths = glyphs.map { it.asComposePath() }
    when (rank) {
        1 -> RankShape(paths, right, height, (right - left) * 0.18f)
        in 10..Int.MAX_VALUE -> RankShape(paths, right, height, lastWidth * 0.33f)
        else -> RankShape(paths, paint.measureText("$rank") - size * 0.08f, height, size * 0.14f)
    }
}

@Composable
private fun RankNumber(shape: RankShape, focused: Boolean) {
    val density = LocalDensity.current
    val outline = if (focused) Color.White else Sf.white(0.42f)
    Box(
        with(density) { Modifier.size(shape.width.toDp(), shape.height.toDp()) }.drawWithCache {
            val fill = Brush.verticalGradient(listOf(Sf.white(0.16f), Sf.white(0f)), startY = 0f, endY = size.height * 0.8f)
            val stroke = Stroke(2.5.css.toPx(), join = StrokeJoin.Round)
            onDrawBehind {
                shape.digits.forEach {
                    drawPath(it, fill)
                    drawPath(it, outline, style = stroke)
                }
            }
        },
    )
}

@Composable
fun LibraryCard(view: MediaItem, onClick: () -> Unit) = CardFrame(view.name, 340.css, 16f / 9f, onClick) {
    Artwork(view.wideImage(), 640, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(WideScrim))
    BasicText(view.name, Modifier.align(Alignment.BottomStart).padding(16.css), style = sfText(18.cssText, 700), maxLines = 1)
}

/** A title requested through Seerr, with how far along it is. */
@Composable
fun RequestedCard(request: SeerrRequestDto, onClick: () -> Unit) = CardFrame(request.title, 204.css, 2f / 3f, onClick) {
    val image = request.poster
    if (image == null) NoArtwork(request.title) else Artwork(image, 400, Modifier.fillMaxSize())
    Row(
        Modifier.padding(8.css).background(Color(0xD9101014), RoundedCornerShape(50)).padding(horizontal = 9.css, vertical = 4.css),
        horizontalArrangement = Arrangement.spacedBy(5.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(SfIcons.Clock, 13.css, Gold)
        BasicText(request.status, style = sfText(11.5.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(
        Modifier.fillMaxSize().background(OverlayScrim).padding(12.css),
        verticalArrangement = Arrangement.spacedBy(4.css, Alignment.Bottom),
    ) {
        if (image != null) BasicText(request.title, style = sfText(15.cssText, 700, lineHeight = 18.cssText), maxLines = 2, overflow = TextOverflow.Ellipsis)
        BasicText(requestedMeta(request), style = sfText(11.5.cssText, color = Text2), maxLines = 1)
    }
    request.downloadProgress?.takeIf { it > 0 }?.let {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.css).progressBar(it / 100f))
    }
}

/** A poster with its name underneath, used in grids. */
@Composable
fun GridCard(item: MediaItem, info: CardInfo, width: Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(Modifier.zIndex(if (focused) 1f else 0f).width(width)) {
        PosterCard(item, info, onClick, width = width, interaction = interaction)
        BasicText(
            item.name, Modifier.padding(top = 10.css), style = sfText(13.5.cssText, 600),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.padding(top = 3.css)) { RatingLine(item, 12.0) }
    }
}

@Composable
internal fun WatchedMark(data: UserData, modifier: Modifier) {
    val unwatched = data.unplayedCount ?: 0
    when {
        data.played -> Box(modifier.size(22.css).background(Watched, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            SfIcon(SfIcons.Check, 14.css, Color(0xFF06240F))
        }
        unwatched > 0 -> BasicText(
            if (unwatched > 99) "99+" else "$unwatched",
            modifier.background(Color(0xC7101014), RoundedCornerShape(50)).padding(horizontal = 8.css, vertical = 3.css),
            style = sfText(11.cssText, 700),
        )
    }
}

@Composable
internal fun BoxScope.NoArtwork(name: String) = BasicText(
    name,
    Modifier.align(Alignment.Center).padding(14.css),
    style = sfText(16.cssText, 700, Text2).copy(textAlign = TextAlign.Center),
    maxLines = 4,
    overflow = TextOverflow.Ellipsis,
)
