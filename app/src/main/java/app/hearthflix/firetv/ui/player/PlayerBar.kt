package app.hearthflix.firetv.ui.player

import app.hearthflix.firetv.data.playback.laterMs
import app.hearthflix.firetv.data.playback.endsAt
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.text.TextStyle
import java.util.Date
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.hearthflix.firetv.data.api.TrickplayInfo
import app.hearthflix.firetv.data.discovery.episodeCode
import app.hearthflix.firetv.data.playback.clock
import app.hearthflix.firetv.data.playback.previews
import app.hearthflix.firetv.data.playback.tileAt
import app.hearthflix.firetv.playback.PlayerState
import app.hearthflix.firetv.ui.browse.Gutter
import app.hearthflix.firetv.ui.browse.horizontalFocusStop
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap

/** What the bar's controls do, so the bar itself holds no playback logic. */
internal class BarActions(
    val togglePlaying: () -> Unit,
    /** Moves back (-1) or forward (1). The second value counts how long the key has been held. */
    val scrub: (Int, Int) -> Unit,
    /** Jumps to the scrubbed position now. False if nothing was being scrubbed. */
    val commitScrub: () -> Boolean,
    val openEpisodes: () -> Unit,
    val openTracks: () -> Unit,
    val openSpeed: () -> Unit,
    val sheetUrl: (TrickplayInfo, Int) -> String?,
    val headers: Map<String, String>,
)

internal class BarFocus {
    val play = FocusRequester()
    val episodes = FocusRequester()
    val tracks = FocusRequester()
    val speed = FocusRequester()
}

@Composable
internal fun PlayerBar(
    state: PlayerState,
    positionMs: Long,
    scrubbing: Boolean,
    open: Layer,
    focus: BarFocus,
    actions: BarActions,
    modifier: Modifier = Modifier,
) = Column(
    modifier
        .fillMaxWidth()
        .background(Brush.verticalGradient(0f to Color.Transparent, 0.38f to Color.Black.copy(alpha = 0.45f), 1f to Color.Black.copy(alpha = 0.88f)))
        .padding(start = Gutter, end = Gutter, top = 64.css, bottom = 44.css),
    verticalArrangement = Arrangement.spacedBy(8.css),
) {
    Timeline(state, positionMs, scrubbing, focus.play, actions)
    Box(Modifier.fillMaxWidth().heightIn(min = 60.css).horizontalFocusStop()) {
        Row(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(14.css), Alignment.CenterVertically) {
            BarButton(
                if (state.playing) SfIcons.Pause else SfIcons.Play, if (state.playing) "Pause" else "Play",
                actions.togglePlaying, Modifier.focusRequester(focus.play), iconSize = 38.0,
            )
            BarButton(SfIcons.Back, "Back 10 seconds", { actions.scrub(-1, 0) }, iconSize = 36.0, number = "10")
            BarButton(SfIcons.Forward, "Forward 30 seconds", { actions.scrub(1, 0) }, iconSize = 36.0, number = "30")
        }
        BasicText(
            titleOf(state), Modifier.align(Alignment.Center).widthIn(max = 560.css),
            style = sfText(21.cssText, 500, Sf.white(0.72f)).copy(textAlign = TextAlign.Center),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(14.css), Alignment.CenterVertically) {
            if (state.hasDrawer) BarButton(
                SfIcons.Episodes, if (state.queue != null) "Queue" else if (state.item.isEpisode) "Episodes" else "Chapters", actions.openEpisodes,
                Modifier.focusRequester(focus.episodes), active = open == Layer.Episodes,
            )
            BarButton(
                SfIcons.Subtitles, "Audio and subtitles", actions.openTracks,
                Modifier.focusRequester(focus.tracks), active = open == Layer.Tracks || state.subtitleIndex >= 0,
            )
            SpeedButton(state.speed, actions.openSpeed, Modifier.focusRequester(focus.speed))
        }
    }
}

internal val PlayerState.hasDrawer get() = queue != null || item.isEpisode || chapters.isNotEmpty()

private fun titleOf(state: PlayerState) = buildAnnotatedString {
    val item = state.item
    withStyle(SpanStyle(Color.White, fontWeight = FontWeight(700))) { append(item.seriesName?.takeIf { item.isEpisode } ?: item.name) }
    if (item.isEpisode) append("  " + listOfNotNull(item.episodeCode, item.name).joinToString(" · "))
    state.parts?.let { append("  " + it.label) }
}

@Composable
private fun SpeedButton(speed: Float, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(9.css)
    Box(
        modifier
            .background(if (focused) Color.White else Color.Transparent, shape)
            .border(2.css, if (focused) Color.White else Sf.white(0.55f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .size(56.css, 36.css),
        contentAlignment = Alignment.Center,
    ) { BasicText(speedLabel(speed), style = sfText(15.cssText, 800, if (focused) Ink else Color.White)) }
}

internal fun speedLabel(speed: Float) = (if (speed % 1f == 0f) "${speed.toInt()}" else "$speed") + "×"

@Composable
private fun Timeline(state: PlayerState, positionMs: Long, scrubbing: Boolean, below: FocusRequester, actions: BarActions) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fraction = if (state.durationMs > 0) (positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val time = sfText(14.cssText, 500, Sf.white(0.9f)).copy(fontFeatureSettings = "tnum")
    Row(
        Modifier.fillMaxWidth().height(26.css),
        horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(clock(positionMs / 1000.0), style = time)
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(26.css)
                .onKeyEvent { event ->
                    val down = event.type == KeyEventType.KeyDown
                    when (event.key) {
                        Key.DirectionLeft, Key.DirectionRight -> {
                            if (down) actions.scrub(if (event.key == Key.DirectionLeft) -1 else 1, event.nativeKeyEvent.repeatCount)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (down && event.nativeKeyEvent.repeatCount == 0 && !actions.commitScrub()) actions.togglePlaying()
                            true
                        }
                        else -> false
                    }
                }
                .focusProperties { down = below }
                .focusable(interactionSource = interaction)
                .drawBehind {
                    val line = (if (focused) 8.css else 4.css).toPx()
                    val radius = CornerRadius(line / 2)
                    val top = (size.height - line) / 2
                    drawRoundRect(Sf.white(0.4f), Offset(0f, top), Size(size.width, line), radius)
                    drawRoundRect(Sf.Red, Offset(0f, top), Size(size.width * fraction, line), radius)
                    if (focused || scrubbing) drawCircle(Sf.Red, 10.css.toPx(), Offset(size.width * fraction, size.height / 2))
                },
        ) {
            if (scrubbing) {
                val info = remember(state.item, state.stream) { state.item.previews(state.stream?.source?.id) }
                val width = if (info != null) PREVIEW_WIDTH else 90
                val left = (maxWidth * fraction - width.css / 2).coerceIn(0.dp, maxOf(0.dp, maxWidth - width.css))
                // Sits above the line without taking up room in the bar.
                Box(Modifier.offset(left, if (info != null) (-190).css else (-44).css)) {
                    Preview(info, positionMs, width, actions)
                }
            }
        }
        BasicText(clock(state.durationMs / 1000.0), style = time)
        EndsAt(state, positionMs, time.copy(color = Sf.white(0.7f)))
    }
}

/** "Ends at 22:45", in the TV's own clock format. */
@Composable
private fun EndsAt(state: PlayerState, positionMs: Long, style: TextStyle) {
    val context = LocalContext.current
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    // While paused the position stands still, but the finishing time moves on.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(5_000)
        }
    }
    val end = endsAt(maxOf(now, System.currentTimeMillis()), positionMs, state.durationMs, state.speed, state.parts?.laterMs ?: 0) ?: return
    val minute = end / 60_000
    val text = remember(minute) { "Ends at " + format.format(Date(minute * 60_000)) }
    BasicText(text, style = style, maxLines = 1)
}

private const val PREVIEW_WIDTH = 256

@Composable
private fun Preview(info: TrickplayInfo?, positionMs: Long, width: Int, actions: BarActions) = Column(
    // Measured freely, because the timeline it hangs from is only as tall as the line.
    Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.css),
) {
    val tile = info?.tileAt(positionMs)
    if (info != null && tile != null) {
        val url = actions.sheetUrl(info, tile.sheet)
        val sheet = rememberSheet(url, info, actions.headers)
        val shape = RoundedCornerShape(8.css)
        Box(Modifier.size(width.css, (width * info.height / info.width).css).clip(shape).background(Color.Black).border(2.css, Sf.white(0.8f), shape)) {
            if (sheet != null) Canvas(Modifier.matchParentSize()) {
                val w = sheet.width / info.tileWidth
                val h = sheet.height / info.tileHeight
                drawImage(
                    sheet, IntOffset(tile.column * w, tile.row * h), IntSize(w, h),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        }
    }
    BasicText(
        clock(positionMs / 1000.0),
        Modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.css)).padding(horizontal = 10.css, vertical = 4.css),
        style = sfText(15.cssText, 700),
    )
}

/** Loads one sheet of preview pictures at half size, as a full one would take over 20 MB of memory. */
@Composable
private fun rememberSheet(url: String?, info: TrickplayInfo, headers: Map<String, String>): ImageBitmap? {
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<Pair<String, ImageBitmap>?>(null) }
    LaunchedEffect(url) {
        if (url == null || sheet?.first == url) return@LaunchedEffect
        val request = ImageRequest.Builder(context).data(url)
            .httpHeaders(NetworkHeaders.Builder().apply { headers.forEach { (name, value) -> set(name, value) } }.build())
            .size(info.width * info.tileWidth / 2, info.height * info.tileHeight / 2)
            .precision(Precision.EXACT)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        SingletonImageLoader.get(context).execute(request).image?.let { sheet = url to it.toBitmap().asImageBitmap() }
    }
    return sheet?.takeIf { it.first == url }?.second
}
