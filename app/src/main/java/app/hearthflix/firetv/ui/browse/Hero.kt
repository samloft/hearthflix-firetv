package app.hearthflix.firetv.ui.browse

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import android.provider.Settings
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.key
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.hearthflix.firetv.data.discovery.PREVIEW_FADE_OUT_MS
import app.hearthflix.firetv.data.discovery.PREVIEW_FADE_IN_MS
import app.hearthflix.firetv.data.discovery.PREVIEW_PATIENCE_MS
import app.hearthflix.firetv.data.discovery.PREVIEW_LEAD_IN_MS
import app.hearthflix.firetv.data.discovery.previewId
import app.hearthflix.firetv.data.discovery.SlideClock
import app.hearthflix.firetv.data.discovery.HeroPreview
import app.hearthflix.firetv.data.discovery.PreviewPlan
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.discovery.canResume
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.logoImage
import app.hearthflix.firetv.data.discovery.progress
import app.hearthflix.firetv.data.discovery.ratingText
import app.hearthflix.firetv.data.discovery.timeLeft
import app.hearthflix.firetv.data.discovery.typeName
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import coil3.SingletonImageLoader
import coil3.request.ImageRequest

private const val HERO_HEIGHT = 716
private const val ROWS_OVERLAP = 84

/** What the hero needs to play trailers. */
class HeroPreviews(
    val plan: PreviewPlan,
    /** False while the hero is scrolled away or the app is in the background. */
    val active: Boolean,
    val sound: Boolean,
    val mayHave: (String) -> Boolean,
    val find: suspend (String) -> HeroPreview?,
    val setSound: (Boolean) -> Unit,
    val worked: (Boolean) -> Unit,
)

private class Showing(val preview: HeroPreview, val run: PreviewRun)

@Composable
fun Hero(
    slides: List<MediaItem>,
    intervalMs: Long,
    paused: Boolean,
    userData: (MediaItem) -> UserData,
    rankOf: (MediaItem) -> Int?,
    isNew: (MediaItem) -> Boolean,
    playFocus: FocusRequester,
    onPlay: (MediaItem) -> Unit,
    onDetails: (MediaItem) -> Unit,
    onToggleList: (MediaItem) -> Unit,
    previews: HeroPreviews? = null,
    /** False holds the artwork still, so that scrolling and anything covering the hero stay smooth. */
    moving: Boolean = true,
) {
    var index by remember(slides.map { it.key }) { mutableIntStateOf(0) }
    var timer by remember { mutableFloatStateOf(0f) }
    var showing by remember { mutableStateOf<Showing?>(null) }
    val slide = slides[index.coerceIn(slides.indices)]
    fun move(by: Int) { index = (index + by).mod(slides.size) }

    val source by rememberUpdatedState(previews)
    val plan = previews?.plan?.takeIf { previews.active }
    LaunchedEffect(slide.key, paused, intervalMs, slides.size, plan) {
        timer = 0f
        showing = null
        if (paused) return@LaunchedEffect
        val rotates = intervalMs > 0 && slides.size > 1
        val id = slide.previewId?.takeIf { plan != null && source?.mayHave?.invoke(it) == true }
        val clock = SlideClock(intervalMs, plan?.durationMs ?: 0, expectsPreview = id != null)
        coroutineScope {
            val preview = if (id == null || plan == null) null else launch {
                try {
                    // Loading begins at once, hidden behind the artwork, which is shown for at least the lead-in.
                    val leadIn = launch { delay(PREVIEW_LEAD_IN_MS) }
                    val next = source?.find?.invoke(id)?.let { Showing(it, PreviewRun()) }
                    showing = next
                    val started = next != null && withTimeoutOrNull(PREVIEW_PATIENCE_MS) { next.run.started.await() } == true
                    if (next != null) source?.worked?.invoke(started)
                    if (next == null || !started) {
                        clock.unavailable()
                        return@launch
                    }
                    leadIn.join()
                    if (next.run.ended.isCompleted) {
                        clock.unavailable()
                        return@launch
                    }
                    clock.started()
                    next.run.visible = true
                    if (withTimeoutOrNull(plan.durationMs) { next.run.ended.await() } != null) clock.endedEarly()
                    next.run.visible = false
                    delay(PREVIEW_FADE_OUT_MS)
                } finally {
                    showing = null
                }
            }
            if (!rotates) return@coroutineScope
            var last = withFrameMillis { it }
            while (!clock.done) {
                val now = withFrameMillis { it }
                clock.advance(now - last)
                last = now
                timer = clock.progress
            }
            preview?.cancel()
            move(1)
        }
    }

    // Fetch the next backdrop early so the crossfade never shows an empty frame.
    val context = LocalContext.current
    val imageUrl = LocalImageUrl.current
    LaunchedEffect(slide.key) {
        val next = slides[(index + 1).mod(slides.size)].wideImage()?.let { imageUrl(it, 1920) } ?: return@LaunchedEffect
        SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(next).build())
    }

    Box(
        Modifier
            .fillMaxWidth()
            // The first row overlaps the bottom of the hero.
            .layout { measurable, constraints ->
                val height = HERO_HEIGHT.css.roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height - ROWS_OVERLAP.css.roundToPx()) { placeable.place(0, 0) }
            },
    ) {
        val current = showing
        val playing = current?.run?.visible == true
        val sound = playing && previews?.sound == true && previews.plan.soundAllowed
        if (current != null) key(current) { FilePreview(current.preview, current.run, sound) }
        // The video plays underneath the artwork, which fades away to reveal it.
        val cover = animateFloatAsState(
            if (playing) 0f else 1f,
            tween(if (playing) PREVIEW_FADE_IN_MS else if (current == null) 0 else PREVIEW_FADE_OUT_MS.toInt()),
            label = "cover",
        )
        Crossfade(
            slide, Modifier.clipToBounds().graphicsLayer { alpha = if (showing == null) 1f else cover.value },
            animationSpec = tween(700), label = "backdrop",
        ) {
            DriftingArtwork(it, moving && !playing)
        }
        Scrims()
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = Gutter, bottom = 132.css).widthIn(max = 680.css),
            verticalArrangement = Arrangement.spacedBy(14.css),
        ) {
            HeroText(slide, userData(slide), rankOf(slide), isNew(slide))
            Row(
                Modifier
                    .padding(top = 6.css)
                    // Arriving with the arrows starts on Play. Returning from a title goes back to the button used.
                    .focusProperties {
                        onEnter = { if (requestedFocusDirection != FocusDirection.Enter) playFocus.requestFocus() }
                    }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(14.css),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val data = userData(slide)
                val resume = slide.copy(userData = data).canResume
                ActionButton(
                    if (resume) "Resume" else "Play", SfIcons.Play, { onPlay(slide) },
                    Modifier.focusRequester(playFocus), primary = true,
                )
                ActionButton("More Info", SfIcons.Info, { onDetails(slide) })
                RoundButton(
                    if (data.isFavorite) SfIcons.Check else SfIcons.Plus,
                    if (data.isFavorite) "Remove from My List" else "Add to My List",
                    { onToggleList(slide) },
                )
                if (previews?.plan?.soundAllowed == true) {
                    // Stays while it has the focus, which would otherwise be lost when the trailer ends.
                    var held by remember { mutableStateOf(false) }
                    if (playing || held) RoundButton(
                        if (previews.sound) SfIcons.Volume else SfIcons.VolumeOff,
                        if (previews.sound) "Turn off trailer audio" else "Turn on trailer audio",
                        { previews.setSound(!previews.sound) },
                        Modifier.onFocusChanged { held = it.isFocused },
                    )
                }
            }
        }
        if (slides.size > 1) Row(
            Modifier.align(Alignment.BottomEnd).padding(end = Gutter, bottom = 138.css),
            horizontalArrangement = Arrangement.spacedBy(14.css),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(SfIcons.ChevronLeft, "Previous", { move(-1) }, size = 44.css)
            Row(horizontalArrangement = Arrangement.spacedBy(6.css)) {
                slides.indices.forEach { i ->
                    val active = i == index
                    Box(
                        Modifier.size(if (active) 56.css else 28.css, 4.css).drawBehind {
                            val round = CornerRadius(size.height / 2)
                            drawRoundRect(Sf.white(0.3f), cornerRadius = round)
                            if (active) drawRoundRect(
                                Color.White, cornerRadius = round,
                                size = size.copy(width = size.width * if (intervalMs > 0) timer else 1f),
                            )
                        },
                    )
                }
            }
            RoundButton(SfIcons.ChevronRight, "Next", { move(1) }, size = 44.css)
        }
    }
}

private const val DRIFT_MS = 22_000
private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/**
 * The slow zoom out and drift of StreamFlix's `bfxKenBurns` animation. Each slide starts it afresh.
 * It follows the device's animation setting and is left out when animations are off.
 */
@Composable
private fun DriftingArtwork(item: MediaItem, moving: Boolean) {
    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val drift = remember { Animatable(0f) }
    LaunchedEffect(moving) {
        if (still || !moving || drift.value >= 1f) return@LaunchedEffect
        drift.animateTo(1f, tween(((1f - drift.value) * DRIFT_MS).toInt(), easing = LinearEasing))
    }
    Artwork(
        item.wideImage(), 1920,
        if (still) Modifier.fillMaxSize() else Modifier.fillMaxSize().graphicsLayer {
            // Read here so that each frame only moves the layer.
            val left = 1f - EaseOut.transform(drift.value)
            val scale = 1.02f + 0.10f * left
            scaleX = scale
            scaleY = scale
            // CSS applies the shift inside the scale.
            translationX = size.width * 0.012f * left * scale
            translationY = size.height * 0.006f * left * scale
        },
    )
}

@Composable
private fun Scrims() = Box(
    Modifier.fillMaxSize().drawWithCache {
        val edge = Color(0xFF141414)
        val left = Brush.horizontalGradient(
            0f to edge.copy(alpha = 0.92f), 0.28f to edge.copy(alpha = 0.62f),
            0.58f to edge.copy(alpha = 0.12f), 0.75f to edge.copy(alpha = 0f),
        )
        val dark = Color(0xFF0C0C0C)
        val vertical = Brush.verticalGradient(
            0f to dark.copy(alpha = 0.55f), 0.22f to dark.copy(alpha = 0f), 0.55f to edge.copy(alpha = 0f),
            0.84f to edge.copy(alpha = 0.82f), 1f to edge,
        )
        onDrawBehind {
            drawRect(left)
            drawRect(vertical)
        }
    },
)

@Composable
private fun HeroText(item: MediaItem, data: UserData, rank: Int?, isNew: Boolean) {
    val shown = item.copy(userData = data)
    Row(horizontalArrangement = Arrangement.spacedBy(10.css), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(20.css).background(Sf.Red, RoundedCornerShape(5.css)),
            contentAlignment = Alignment.Center,
        ) { SfIcon(SfIcons.Play, 12.css) }
        BasicText(item.typeName.uppercase(), style = sfText(12.cssText, 700, Text2, letterSpacing = 3.8.cssText))
        if (rank != null) {
            Tag("TOP 10", fill = Sf.Red, line = Sf.Red)
            BasicText("#$rank Today", style = sfText(13.cssText, 700))
        } else if (isNew) {
            Tag("Recently added")
        }
    }

    val logo = item.logoImage()
    if (logo != null) {
        Artwork(logo, 800, Modifier.widthIn(max = 460.css).height(130.css), ContentScale.Fit, Alignment.BottomStart)
    } else {
        BasicText(
            item.name,
            style = sfText(60.cssText, 800, letterSpacing = (-1.5).cssText, lineHeight = 64.cssText),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically) {
        val style = sfText(16.5.cssText, 500, Sf.white(0.86f))
        item.ratingText?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(5.css), verticalAlignment = Alignment.CenterVertically) {
                SfIcon(SfIcons.Star, 16.css, Gold)
                BasicText(it, style = sfText(16.5.cssText, 700, Gold))
            }
        }
        item.year?.let { BasicText("$it", style = style) }
        item.officialRating?.takeIf { it.isNotBlank() }?.let { Tag(it, 13.5) }
        if (!item.isSeries) formatRuntime(item.runTimeTicks)?.let { BasicText(it, style = style) }
        if (item.genres.isNotEmpty()) BasicText(
            item.genres.take(3).joinToString(" · "), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }

    if (!item.overview.isNullOrBlank()) BasicText(
        item.overview, Modifier.heightIn(max = 81.css),
        style = sfText(18.cssText, color = Sf.white(0.82f), lineHeight = 27.cssText),
        maxLines = 3, overflow = TextOverflow.Ellipsis,
    )

    shown.timeLeft?.let {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(180.css, 4.css).progressBar(shown.progress))
            Spacer(Modifier.width(12.css))
            BasicText(it, style = sfText(14.cssText, color = Text2))
        }
    }
}
