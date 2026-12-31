@file:OptIn(UnstableApi::class)

package app.hearthflix.firetv.ui.browse

import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.hearthflix.firetv.HearthFlixApp
import app.hearthflix.firetv.data.discovery.HeroPreview
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Where one trailer preview has got to. */
internal class PreviewRun {
    val started = CompletableDeferred<Boolean>()
    val ended = CompletableDeferred<Unit>()

    /** Set once the picture should be seen. */
    var visible by mutableStateOf(false)
}

/** Sizes a picture to cover its space, cutting off whatever overflows. */
private fun Modifier.cover(ratio: Float) = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val w = maxOf(width.toFloat(), height * ratio).roundToInt()
    val h = (w / ratio).roundToInt()
    val placed = measurable.measure(Constraints.fixed(w, h))
    layout(width, height) { placed.place((width - w) / 2, (height - h) / 2) }
}

private suspend fun fade(from: Float, to: Float, ms: Long, set: (Float) -> Unit) {
    val steps = 8
    for (i in 1..steps) {
        set(from + (to - from) * i / steps)
        delay(ms / steps)
    }
}

@Composable
internal fun FilePreview(preview: HeroPreview, run: PreviewRun, sound: Boolean) {
    val context = LocalContext.current
    var ratio by remember(run) { mutableFloatStateOf(16f / 9f) }
    val player = remember(run) {
        val http = (context.applicationContext as HearthFlixApp).http.newBuilder().followRedirects(false).build()
        val network = OkHttpDataSource.Factory(http).setDefaultRequestProperties(preview.headers)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(network))
            // Only a few seconds are ever played.
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 10_000, 1_000, 2_000).setTargetBufferBytes(12 * 1024 * 1024).build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build().apply {
                volume = 0f
                trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() { run.started.complete(true) }
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) { run.started.complete(false); run.ended.complete(Unit) }
                    }
                    override fun onPlayerError(error: PlaybackException) { run.started.complete(false); run.ended.complete(Unit) }
                    override fun onVideoSizeChanged(size: VideoSize) {
                        if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
                    }
                })
                setMediaItem(MediaItem.fromUri(preview.url))
                playWhenReady = true
                prepare()
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, sound) { fade(player.volume, if (sound) 1f else 0f, 360) { player.volume = it } }
    // A texture, unlike the main player's surface, can sit underneath the artwork.
    Box(Modifier.fillMaxSize().clipToBounds()) {
        AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.cover(ratio))
    }
}
