package app.hearthflix.firetv.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.discovery.episodeCode
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.logoImage
import app.hearthflix.firetv.data.discovery.stillImage
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.data.playback.SegmentKind
import app.hearthflix.firetv.playback.PlayerController
import app.hearthflix.firetv.playback.Prompt
import app.hearthflix.firetv.ui.browse.Artwork
import app.hearthflix.firetv.ui.browse.Gutter
import app.hearthflix.firetv.ui.browse.focusTrap
import app.hearthflix.firetv.ui.browse.focusWhenReady
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import kotlinx.coroutines.delay

/** The symbol that appears briefly in the middle after a key press. [id] changes for each press. */
internal data class Flash(val icon: ImageVector, val number: String?, val id: Int)

@Composable
internal fun FlashView(flash: Flash, modifier: Modifier) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(flash.id) {
        fade.snapTo(1f)
        fade.animateTo(0f, tween(700))
    }
    Box(
        modifier
            .graphicsLayer {
                alpha = fade.value
                val scale = 1.15f - 0.15f * fade.value
                scaleX = scale
                scaleY = scale
            }
            .size(96.css)
            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { NumberedIcon(flash.icon, 48.0, flash.number) }
}

/** Covers the picture until the first frame of a title is ready. */
@Composable
internal fun OpeningView(item: MediaItem) = Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
    Artwork(item.wideImage(), 1280, Modifier.fillMaxSize().graphicsLayer { alpha = 0.32f })
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(26.css)) {
        TitleArt(item, Alignment.Center)
        if (item.isEpisode) BasicText(episodeLine(item), style = sfText(20.cssText, 600, Sf.white(0.8f)))
        Spinner(46.css, color = Sf.Red)
    }
}

@Composable
private fun TitleArt(item: MediaItem, alignment: Alignment) {
    val logo = item.logoImage()
    if (logo != null) Artwork(logo, 800, Modifier.widthIn(max = 460.css).height(120.css), ContentScale.Fit, alignment)
    else BasicText(
        item.seriesName?.takeIf { item.isEpisode } ?: item.name, Modifier.widthIn(max = 900.css),
        style = sfText(60.cssText, 800, letterSpacing = (-1).cssText, lineHeight = 64.cssText), maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

private fun episodeLine(item: MediaItem) = listOfNotNull(item.episodeCode, item.name).joinToString(" · ")

/** Shown after a few seconds on pause. */
@Composable
internal fun PausedView(item: MediaItem, modifier: Modifier) = Box(
    modifier.fillMaxSize().background(
        Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.85f), 0.38f to Color.Black.copy(alpha = 0.6f),
            0.72f to Color.Black.copy(alpha = 0.2f), 1f to Color.Black.copy(alpha = 0.05f),
        ),
    ).padding(horizontal = Gutter, vertical = 60.css),
) {
    Column(Modifier.align(Alignment.CenterStart).widthIn(max = 680.css), verticalArrangement = Arrangement.spacedBy(16.css)) {
        BasicText("You're watching", style = sfText(20.cssText, 500, Sf.white(0.7f)))
        TitleArt(item, Alignment.CenterStart)
        BasicText(
            if (item.isEpisode) episodeLine(item)
            else listOfNotNull(item.year?.toString(), item.officialRating, formatRuntime(item.runTimeTicks)).joinToString(" · "),
            style = sfText(22.cssText, 600),
        )
        if (!item.overview.isNullOrBlank()) BasicText(
            item.overview, style = sfText(18.cssText, color = Sf.white(0.78f), lineHeight = 27.cssText),
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
    BasicText("Paused", Modifier.align(Alignment.BottomEnd), style = sfText(28.cssText, 700, Sf.white(0.7f)))
}

/** The skip pill or the Up Next card. */
@Composable
internal fun PromptView(prompt: Prompt, focus: FocusRequester, onAccept: () -> Unit, onDismiss: () -> Unit, modifier: Modifier) =
    Box(modifier.padding(end = 52.css, bottom = 128.css)) {
        when (prompt) {
            is Prompt.Skip -> SkipPill(prompt.segment.kind.label, SfIcons.SkipForward, "${prompt.secondsLeft}s", prompt.progress, onAccept, Modifier.focusRequester(focus))
            is Prompt.Skipped -> SkipPill(
                (if (prompt.segment.kind == SegmentKind.Recap) "Skipped Recap" else "Skipped Intro") + "  ·  Undo",
                SfIcons.Undo, null, 0f, onAccept, Modifier.focusRequester(focus),
            )
            is Prompt.UpNext -> UpNextCard(prompt, focus, onAccept, onDismiss)
        }
    }

@Composable
private fun SkipPill(text: String, icon: ImageVector, time: String?, progress: Float, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val color = if (focused) Ink else Color.White
    val shape = RoundedCornerShape(10.css)
    Row(
        modifier
            .clip(shape)
            .background(if (focused) Color.White else Color(0xE6202024))
            .drawBehind {
                val line = 4.css.toPx()
                drawRect(Sf.Red, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - line), size = size.copy(size.width * progress, line))
            }
            .border(1.css, Sf.white(0.3f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(54.css)
            .padding(horizontal = 22.css),
        horizontalArrangement = Arrangement.spacedBy(12.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text, style = sfText(17.cssText, 800, color))
        SfIcon(icon, 20.css, color)
        if (time != null) BasicText(time, style = sfText(14.cssText, 600, color.copy(alpha = 0.6f)))
    }
}

@Composable
private fun UpNextCard(prompt: Prompt.UpNext, focus: FocusRequester, onPlay: () -> Unit, onDismiss: () -> Unit) {
    val item = prompt.item
    val shape = RoundedCornerShape(14.css)
    Row(
        Modifier.width(488.css).background(PanelFill, shape).border(1.css, Sf.white(0.13f), shape).padding(15.css),
        horizontalArrangement = Arrangement.spacedBy(16.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            if (item.isEpisode) item.stillImage() else item.wideImage(), 300,
            Modifier.size(138.css, 78.css).clip(RoundedCornerShape(8.css)).background(Color(0xFF26262B)),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.css)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.css)) {
                BasicText(if (prompt.queued) "Up Next in Queue" else if (item.isEpisode) "Next Episode" else "Up Next", style = sfText(13.cssText, 700, Sf.white(0.6f)))
                prompt.secondsLeft?.let { BasicText("in ${it}s", style = sfText(13.cssText, 700)) }
            }
            BasicText(
                if (prompt.queued && item.isEpisode) "${item.seriesName.orEmpty()} · ${episodeLine(item)}" else if (item.isEpisode) episodeLine(item) else item.name,
                style = sfText(17.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.css)) {
                CardButton(if (item.isEpisode || prompt.queued) "Play Next" else "Play", SfIcons.Play, true, prompt.progress, onPlay, Modifier.focusRequester(focus))
                CardButton("Watch Credits", null, false, 0f, onDismiss)
            }
        }
    }
}

@Composable
private fun CardButton(text: String, icon: ImageVector?, primary: Boolean, progress: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.css)
    val color = if (primary) Ink else Color.White
    Row(
        modifier
            .border(3.css, if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.css))
            .padding(5.css)
            .clip(shape)
            .drawBehind {
                if (!primary) return@drawBehind drawRect(Sf.white(if (focused) 0.24f else 0.12f))
                // Fills up as the countdown runs.
                drawRect(if (progress > 0f) Color(0xFFB9B9B9) else Color.White)
                drawRect(Color.White, size = size.copy(width = size.width * progress))
            }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(36.css)
            .padding(horizontal = 14.css),
        horizontalArrangement = Arrangement.spacedBy(8.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SfIcon(icon, 16.css, color)
        BasicText(text, style = sfText(14.cssText, 800, color))
    }
}

@Composable
internal fun ErrorView(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Column(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.86f)).focusTrap(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.css, Alignment.CenterVertically),
    ) {
        ErrorBox(message, Modifier.widthIn(max = 760.css))
        Row(horizontalArrangement = Arrangement.spacedBy(16.css)) {
            SfButton("Try again", onRetry, Modifier.focusRequester(focus), icon = SfIcons.Refresh)
            SfButton("Go back", onBack, icon = SfIcons.ChevronLeft)
        }
    }
}

@Composable
internal fun StatsView(controller: PlayerController, modifier: Modifier) {
    var lines by remember { mutableStateOf(controller.stats()) }
    LaunchedEffect(controller) {
        while (true) {
            lines = controller.stats()
            delay(1000)
        }
    }
    Column(
        modifier.padding(start = 48.css, top = 40.css).background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.css)).padding(16.css),
        verticalArrangement = Arrangement.spacedBy(5.css),
    ) {
        lines.forEach { (name, value) ->
            Row {
                BasicText(name, Modifier.width(140.css), style = sfText(14.cssText, color = Sf.white(0.6f)))
                BasicText(value, style = sfText(14.cssText, 600))
            }
        }
    }
}
