@file:OptIn(UnstableApi::class)

package app.hearthflix.firetv.ui.player

import app.hearthflix.firetv.data.playback.RemoteCommand
import app.hearthflix.firetv.data.playback.PictureFit
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import android.graphics.Typeface
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import app.hearthflix.firetv.data.discovery.ImageRef
import app.hearthflix.firetv.playback.PlayerController
import app.hearthflix.firetv.playback.Prompt
import app.hearthflix.firetv.playback.SKIP_BACK_MS
import app.hearthflix.firetv.playback.SKIP_FORWARD_MS
import app.hearthflix.firetv.playback.SubtitleLook
import app.hearthflix.firetv.ui.browse.LocalImageUrl
import app.hearthflix.firetv.ui.browse.Toast
import app.hearthflix.firetv.ui.browse.focusTrap
import app.hearthflix.firetv.ui.browse.focusWhenReady
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.theme.css
import kotlinx.coroutines.delay

/** What has the remote's attention. */
internal enum class Layer { Picture, Bar, Tracks, Speed, Episodes }

private const val BAR_MS = 4_000L
private const val PEEK_MS = 2_500L
private const val PAUSED_MS = 6_000L
private const val COMMIT_MS = 400L

@Composable
fun PlayerScreen(
    controller: PlayerController,
    imageUrl: (ImageRef, Int) -> String?,
    inPip: Boolean = false,
    pipAvailable: Boolean = false,
    onEnterPip: () -> Unit = {},
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val position by controller.positionMs.collectAsStateWithLifecycle()
    var layer by remember { mutableStateOf(Layer.Picture) }
    /** Shows the bar without moving the remote onto it. */
    var peek by remember { mutableStateOf(false) }
    var styling by remember { mutableStateOf(false) }
    var resting by remember { mutableStateOf(false) }
    /** Counts key presses, which restarts the timers that hide things. */
    var activity by remember { mutableIntStateOf(0) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    var flash by remember { mutableStateOf<Flash?>(null) }
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }

    val picture = remember { FocusRequester() }
    val promptFocus = remember { FocusRequester() }
    val bar = remember { BarFocus() }

    fun flash(icon: androidx.compose.ui.graphics.vector.ImageVector, number: String? = null) {
        flash = Flash(icon, number, (flash?.id ?: 0) + 1)
    }

    fun togglePlaying() {
        flash(if (state.playing) SfIcons.Pause else SfIcons.Play)
        controller.togglePlaying()
    }

    fun commitScrub(): Boolean {
        controller.seekTo(scrub ?: return false)
        scrub = null
        return true
    }

    /** Moves the position marker. The video follows once the presses stop. */
    fun scrub(direction: Int, held: Int) {
        if (state.stream == null || held % 3 != 0) return
        val base = if (direction < 0) SKIP_BACK_MS else SKIP_FORWARD_MS
        // Holding the key speeds up, so the far end of a film is a few seconds away.
        val step = if (held == 0) base else if (held < 24) 20_000L else if (held < 60) 45_000L else 90_000L
        scrub = ((scrub ?: position) + direction * step).coerceIn(0, maxOf(0, state.durationMs - 1_000))
        if (held == 0) flash(if (direction < 0) SfIcons.Back else SfIcons.Forward, "${base / 1000}")
    }

    fun openPanel(panel: Layer, from: FocusRequester) {
        returnTo = from
        styling = false
        layer = panel
    }

    fun showBar(focus: FocusRequester? = null) {
        returnTo = focus
        peek = false
        layer = Layer.Bar
    }

    fun onKey(event: KeyEvent): Boolean {
        val down = event.type == KeyEventType.KeyDown
        val first = down && event.nativeKeyEvent.repeatCount == 0
        if (down) activity++
        when (event.key) {
            Key.MediaPlayPause -> { if (first) togglePlaying(); return true }
            Key.MediaPlay -> { if (first && !state.playing) togglePlaying(); return true }
            Key.MediaPause -> { if (first && state.playing) togglePlaying(); return true }
            Key.MediaRewind, Key.MediaFastForward -> {
                if (down) {
                    if (layer == Layer.Picture) peek = true
                    scrub(if (event.key == Key.MediaRewind) -1 else 1, event.nativeKeyEvent.repeatCount)
                }
                return true
            }
            Key.MediaNext -> { if (first) controller.playNext(); return true }
            Key.MediaStop -> { if (first) controller.close(); return true }
        }
        if (event.key == Key.Back || state.error != null) return false
        val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        if (resting) {
            if (first) {
                resting = false
                if (ok) togglePlaying() else showBar()
            }
            return true
        }
        if (layer != Layer.Picture) return false

        val sideways = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
        return when {
            // The offered button has the focus, so let it have these.
            state.prompt != null && ok -> false
            state.prompt is Prompt.UpNext && sideways -> false
            ok -> {
                if (first && state.stream != null) {
                    togglePlaying()
                    showBar()
                }
                true
            }
            sideways -> {
                if (down) {
                    peek = true
                    scrub(if (event.key == Key.DirectionLeft) -1 else 1, event.nativeKeyEvent.repeatCount)
                }
                true
            }
            event.key == Key.DirectionUp || event.key == Key.DirectionDown -> {
                if (first) showBar()
                true
            }
            else -> false
        }
    }

    BackHandler {
        activity++
        when {
            state.error != null -> controller.close()
            resting -> { resting = false; showBar() }
            layer == Layer.Tracks && styling -> styling = false
            layer != Layer.Picture && layer != Layer.Bar -> layer = Layer.Bar
            layer == Layer.Bar -> layer = Layer.Picture
            state.prompt != null -> controller.dismissPrompt()
            else -> controller.close()
        }
    }

    LaunchedEffect(scrub) {
        if (scrub == null) return@LaunchedEffect
        delay(COMMIT_MS)
        commitScrub()
    }
    LaunchedEffect(activity, layer, state.playing) {
        if (layer != Layer.Bar || !state.playing) return@LaunchedEffect
        delay(BAR_MS)
        layer = Layer.Picture
    }
    LaunchedEffect(activity, peek) {
        delay(PEEK_MS)
        peek = false
    }
    val inPanel = layer != Layer.Picture && layer != Layer.Bar
    LaunchedEffect(activity, inPanel, state.playing, state.error) {
        resting = false
        if (state.playing || state.error != null || !state.started || inPanel) return@LaunchedEffect
        delay(PAUSED_MS)
        resting = true
        layer = Layer.Picture
    }
    LaunchedEffect(state.remoteAction) {
        when (state.remoteAction?.command) {
            RemoteCommand.Transport.Pause, RemoteCommand.Transport.Unpause, RemoteCommand.Transport.PlayPause -> {
                activity++
                flash(if (state.playing) SfIcons.Play else SfIcons.Pause)
                if (!state.playing && layer == Layer.Picture) showBar()
            }
            RemoteCommand.Transport.Rewind, RemoteCommand.Transport.Forward, is RemoteCommand.Seek -> {
                activity++
                if (layer == Layer.Picture) peek = true
            }
            RemoteCommand.Controls -> {
                activity++
                resting = false
                if (layer == Layer.Picture) showBar() else layer = Layer.Picture
            }
            else -> Unit
        }
    }
    // A new title starts with a clear picture.
    LaunchedEffect(state.item.key) {
        scrub = null
        layer = Layer.Picture
    }
    LaunchedEffect(inPip) {
        if (inPip) {
            layer = Layer.Picture
            peek = false
            styling = false
            resting = false
        }
    }
    val prompt = state.prompt.takeIf { !resting && state.error == null }
    LaunchedEffect(layer, resting, prompt?.let { it::class }, state.error == null) {
        if (state.error != null) return@LaunchedEffect
        when (layer) {
            Layer.Picture -> if (prompt == null || !promptFocus.focusWhenReady()) picture.focusWhenReady()
            Layer.Bar -> (returnTo ?: bar.play).focusWhenReady()
            else -> Unit
        }
    }

    CompositionLocalProvider(LocalImageUrl provides imageUrl) {
        // The video surface stays in this one place. Rebuilding it when the small window
        // opens drops the picture, and Fire TV then closes picture-in-picture.
        val barShown = !inPip && (layer != Layer.Picture || peek) && state.error == null && !resting
        Box(
            Modifier.fillMaxSize().background(Color.Black).then(
                if (inPip) Modifier else Modifier.focusTrap().onPreviewKeyEvent(::onKey),
            ),
        ) {
            if (!inPip) {
                // Holds the focus while no control has it. It must not contain the controls: Back moves the focus to
                // a focusable parent first, which would use up the key press.
                Box(Modifier.fillMaxSize().focusRequester(picture).focusProperties { canFocus = layer == Layer.Picture }.focusable())
            }
            // A new surface for each stream. Reusing one leaves the old picture showing around a smaller new one.
            key(state.stream) {
                Video(controller, state.aspectRatio, state.fit, keepAwake = state.playing && state.error == null, Modifier.align(Alignment.Center))
            }
            Subtitles(controller, state.look, raised = barShown)
            if (!inPip) {
                if (!state.started) OpeningView(state.item)
                else if (state.buffering && state.error == null) Spinner(56.css, Modifier.align(Alignment.Center), Color.White)

                AnimatedVisibility(resting, Modifier.fillMaxSize(), fadeIn(), fadeOut()) { PausedView(state.item, Modifier) }
                AnimatedVisibility(barShown, Modifier.align(Alignment.BottomCenter), fadeIn(), fadeOut()) {
                    val actions = remember(controller) {
                        BarActions(
                            togglePlaying = { togglePlaying() },
                            scrub = { direction, held -> scrub(direction, held) },
                            commitScrub = { commitScrub() },
                            openEpisodes = { openPanel(Layer.Episodes, bar.episodes) },
                            openTracks = { openPanel(Layer.Tracks, bar.tracks) },
                            openSpeed = { openPanel(Layer.Speed, bar.speed) },
                            sheetUrl = controller::previewSheetUrl,
                            headers = controller.headers,
                        )
                    }
                    PlayerBar(state, scrub ?: position, scrub != null, layer, bar, actions)
                }
                if (prompt != null && layer == Layer.Picture) {
                    PromptView(prompt, promptFocus, controller::acceptPrompt, controller::dismissPrompt, Modifier.align(Alignment.BottomEnd))
                }
                if (layer == Layer.Tracks) TracksPanel(state, controller, styling, { styling = it }, Modifier.align(Alignment.BottomEnd))
                if (layer == Layer.Speed) SpeedPanel(state, controller, pipAvailable, onEnterPip, Modifier.align(Alignment.BottomEnd))
                AnimatedVisibility(
                    layer == Layer.Episodes, Modifier.fillMaxSize(),
                    slideInHorizontally { it / 3 } + fadeIn(), slideOutHorizontally { it / 3 } + fadeOut(),
                ) { EpisodesDrawer(state, position, controller, { layer = Layer.Picture }, Modifier) }

                flash?.let { FlashView(it, Modifier.align(Alignment.Center)) }
                if (state.showStats) StatsView(controller, Modifier.align(Alignment.TopStart))
                state.error?.let { ErrorView(it, controller::retry, controller::close) }
                state.message?.let { Toast(it, Modifier.align(Alignment.BottomCenter)) }
            }
        }
    }
}

@Composable
private fun Video(controller: PlayerController, ratio: Float, fit: PictureFit, keepAwake: Boolean, modifier: Modifier) = AndroidView(
    factory = { SurfaceView(it).also(controller.player::setVideoSurfaceView) },
    // Sized by hand, because a zoomed picture has to reach past the edges of the screen.
    modifier = modifier.layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val (w, h) = fit.size(ratio, width, height)
        val placed = measurable.measure(Constraints.fixed(w, h))
        layout(width, height) { placed.place((width - w) / 2, (height - h) / 2) }
    },
    update = { it.keepScreenOn = keepAwake },
)

@Composable
private fun Subtitles(controller: PlayerController, look: SubtitleLook, raised: Boolean) {
    var cues by remember { mutableStateOf(controller.player.currentCues) }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                cues = cueGroup
            }
        }
        controller.player.addListener(listener)
        onDispose { controller.player.removeListener(listener) }
    }
    AndroidView(
        factory = { SubtitleView(it).apply { setApplyEmbeddedStyles(false) } },
        modifier = Modifier.fillMaxSize(),
        update = { view ->
            val shadow = look.backdrop == SubtitleLook.Backdrop.Shadow
            view.setStyle(
                CaptionStyleCompat(
                    look.color.argb.toInt(),
                    android.graphics.Color.argb((look.backdrop.opacity * 255).toInt(), 0, 0, 0),
                    android.graphics.Color.TRANSPARENT,
                    if (shadow) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE,
                    android.graphics.Color.BLACK,
                    Typeface.DEFAULT_BOLD,
                ),
            )
            view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * look.size.scale)
            // Clear of the control bar while it is showing.
            view.setBottomPaddingFraction(if (raised) 0.22f else if (look.raised) 0.14f else 0.07f)
            view.setCues(cues.cues)
        },
    )
}
