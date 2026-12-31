package app.hearthflix.firetv.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import coil3.compose.AsyncImage
import kotlin.math.roundToInt

data class WallTile(val name: String, val imageUrl: String)

/** The page behind StreamFlix's sign-in and profile screens: tilted tile wall, wordmark and actions. */
@Composable
fun GateScaffold(
    brandName: String,
    actions: @Composable RowScope.() -> Unit = {},
    wall: List<WallTile> = emptyList(),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Sf.GateBackground)) {
        TileWall(brandName, wall)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 48.css, vertical = 26.css),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo(brandName, 32, 4.0)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.css),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center, content = content)
        }
    }
}

private val TileColors = listOf(
    Color(0xFF2B090C) to Color(0xFF12131A),
    Color(0xFF0D1B2A) to Color(0xFF1B263B),
    Color(0xFF1F1135) to Color(0xFF111625),
    Color(0xFF1B2D2A) to Color(0xFF101820),
    Color(0xFF331812) to Color(0xFF17131C),
    Color(0xFF192236) to Color(0xFF12131A),
)

/**
 * StreamFlix's wall before any artwork is available. The tiles are recorded once and only the layer
 * moves, so the slow drift needs no recomposition or redrawing.
 */
@Composable
private fun TileWall(brandName: String, wall: List<WallTile>) {
    val drift = rememberInfiniteTransition(label = "wall").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(60_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drift",
    )
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                rotationX = 14f
                rotationZ = -9f
                scaleX = 1.18f
                scaleY = 1.18f
                cameraDistance = 1050.css.toPx() / 72f
                translationY = -90.css.toPx() * drift.value
                alpha = 0.82f
            }
            .drawWithCache {
                val columns = WALL_COLUMNS
                val gap = 14.css.toPx()
                val left = -size.width * 0.14f
                val top = -size.height * 0.2f
                val tileWidth = wallTileWidth(size.width, gap)
                val tile = Size(tileWidth, tileWidth * 9f / 16f)
                val rows = (size.height * 1.5f / (tile.height + gap)).toInt() + 1
                val corner = CornerRadius(6.css.toPx())
                val edge = Stroke(1.css.toPx())
                val brushes = TileColors.map { (from, to) ->
                    Brush.linearGradient(
                        0f to from, 0.6f to to, 1f to Color(0xFF090A0F),
                        start = Offset.Zero, end = Offset(tile.width, tile.height),
                    )
                }
                onDrawBehind {
                    for (row in 0 until rows) for (column in 0 until columns) {
                        val x = left + column * (tile.width + gap)
                        val y = top + row * (tile.height + gap)
                        drawContext.transform.translate(x, y)
                        drawRoundRect(brushes[(row * columns + column + row) % brushes.size], size = tile, cornerRadius = corner)
                        drawRoundRect(Sf.white(0.1f), size = tile, cornerRadius = corner, style = edge)
                        drawContext.transform.translate(-x, -y)
                    }
                }
            },
    ) { if (wall.isNotEmpty()) WallArtwork(brandName, wall) }
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val vignette = Brush.radialGradient(
                0f to Color.Black.copy(alpha = 0.34f),
                0.7f to Color.Black.copy(alpha = 0.78f),
                1f to Color.Black.copy(alpha = 0.95f),
                center = Offset(size.width / 2, size.height * 0.45f),
                radius = size.width * 0.57f,
            )
            val bands = Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.84f),
                0.35f to Color.Black.copy(alpha = 0.24f),
                0.68f to Color.Black.copy(alpha = 0.34f),
                1f to Color.Black.copy(alpha = 0.95f),
            )
            // The red horizon line along the bottom edge.
            val arcTop = Offset(-size.width * 0.12f, size.height - 42.css.toPx())
            val arcSize = Size(size.width * 1.24f, 168.css.toPx())
            onDrawBehind {
                drawRect(vignette)
                drawRect(bands)
                drawOval(Sf.Red.copy(alpha = 0.12f), arcTop, arcSize, style = Stroke(20.css.toPx()))
                drawOval(Color(0xFF050505), arcTop, arcSize)
                drawOval(Sf.Red, arcTop, arcSize, style = Stroke(3.css.toPx()))
            }
        },
    )
}

private const val WALL_COLUMNS = 6
private const val WALL_ROWS = 6
private val CaptionShade = Brush.verticalGradient(0f to Color(0x14000000), 0.55f to Color(0x2E000000), 1f to Color(0xC7000000))

private fun wallTileWidth(width: Float, gap: Float) = (width * 1.28f - gap * (WALL_COLUMNS - 1)) / WALL_COLUMNS

/** Pictures laid exactly over the plain tiles, which stay visible until each picture arrives. */
@Composable
private fun WallArtwork(brandName: String, wall: List<WallTile>) = Layout(
    content = {
        repeat(WALL_COLUMNS * WALL_ROWS) { index ->
            val tile = wall[index % wall.size]
            Box(Modifier.clip(RoundedCornerShape(6.css))) {
                AsyncImage(tile.imageUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(CaptionShade))
                BasicText(
                    brandName.take(1).uppercase(), Modifier.padding(horizontal = 9.css, vertical = 7.css),
                    style = sfText(12.cssText, 900, Sf.Red),
                )
                BasicText(
                    tile.name.uppercase(),
                    Modifier.align(Alignment.BottomStart).padding(horizontal = 9.css, vertical = 7.css),
                    style = sfText(11.5.cssText, 800, Sf.white(0.9f), letterSpacing = 0.3.cssText),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    },
) { tiles, constraints ->
    val gap = 14.css.toPx()
    val width = wallTileWidth(constraints.maxWidth.toFloat(), gap)
    val height = width * 9f / 16f
    val placeables = tiles.map { it.measure(Constraints.fixed(width.roundToInt(), height.roundToInt())) }
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeables.forEachIndexed { index, tile ->
            tile.place(
                (-constraints.maxWidth * 0.14f + index % WALL_COLUMNS * (width + gap)).roundToInt(),
                (-constraints.maxHeight * 0.2f + index / WALL_COLUMNS * (height + gap)).roundToInt(),
            )
        }
    }
}
