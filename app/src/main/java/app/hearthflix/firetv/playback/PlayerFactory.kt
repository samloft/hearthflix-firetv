@file:OptIn(UnstableApi::class)

package app.hearthflix.firetv.playback

import androidx.media3.exoplayer.audio.DefaultAudioSink
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import app.hearthflix.firetv.data.playback.ResolvedStream
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** Marks subtitle files that were added next to the video, followed by the track's index. */
const val EXTERNAL_SUBTITLE = "sf-ext-"

/**
 * Builds an ExoPlayer that suits a streaming stick with 1 GB of memory.
 *
 * @param passthrough whether Dolby and DTS sound may go to the TV untouched. Read each time a file is prepared.
 * @param output told whether the sound now going out is being passed through.
 */
fun buildPlayer(
    context: Context, http: OkHttpClient, headers: Map<String, String>, passthrough: () -> Boolean,
    night: NightModeProcessor, output: (Boolean) -> Unit, subtitleDelayUs: () -> Long,
): ExoPlayer {
    val client = http.newBuilder()
        // A converted stream can take a while to produce its first piece.
        .readTimeout(60, TimeUnit.SECONDS)
        // These requests carry the sign-in, so they must not be sent on elsewhere.
        .followRedirects(false)
        .build()
    val network = OkHttpDataSource.Factory(client).setDefaultRequestProperties(headers)
    val bufferBytes = minOf(Runtime.getRuntime().maxMemory() / 4, 48L * 1024 * 1024).toInt()
    val buffering = DefaultLoadControl.Builder()
        .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
        .setTargetBufferBytes(bufferBytes)
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()
    return ExoPlayer.Builder(context, Renderers(context, passthrough, night, output, subtitleDelayUs))
        .setMediaSourceFactory(DefaultMediaSourceFactory(network))
        .setLoadControl(buffering)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(SKIP_BACK_MS)
        .setSeekForwardIncrementMs(SKIP_FORWARD_MS)
        .build()
}

const val SKIP_BACK_MS = 10_000L
const val SKIP_FORWARD_MS = 30_000L

fun ResolvedStream.toMediaItem(): MediaItem = MediaItem.Builder()
    .setUri(url)
    .setMediaId(itemId)
    .apply { if (isHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
    .setSubtitleConfigurations(
        subtitleUrls.map { (index, address) ->
            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(address))
                .setId("$EXTERNAL_SUBTITLE$index")
                .setMimeType(subtitleType(address))
                .build()
        },
    )
    .build()

private fun subtitleType(address: String) =
    when (address.substringBefore('?').substringAfterLast('.').lowercase()) {
        "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        else -> MimeTypes.TEXT_VTT
    }

/** Sound the TV or amplifier may decode itself. Changing its speed or applying Night Mode needs it decoded here. */
val PASSTHROUGH_TYPES = setOf(
    MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC, MimeTypes.AUDIO_AC4,
    MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS, MimeTypes.AUDIO_TRUEHD,
)

/** The standard renderers, with optional passthrough and subtitles that can be shifted in time. */
private class Renderers(
    context: Context, private val passthrough: () -> Boolean, private val night: NightModeProcessor,
    private val output: (Boolean) -> Unit, private val subtitleDelayUs: () -> Long,
) : DefaultRenderersFactory(context) {
    init {
        setEnableDecoderFallback(true)
    }

    override fun buildVideoRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
        eventHandler: Handler, eventListener: VideoRendererEventListener, allowedVideoJoiningTimeMs: Long, out: ArrayList<Renderer>,
    ) {
        val builder = MediaCodecVideoRenderer.Builder(context)
            .setCodecAdapterFactory(codecAdapterFactory)
            .setMediaCodecSelector(mediaCodecSelector)
            .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs)
            .setEnableDecoderFallback(enableDecoderFallback)
            .setEventHandler(eventHandler)
            .setEventListener(eventListener)
            .setMaxDroppedFramesToNotify(MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
        out += FastVideoRenderer(builder)
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? {
        // The same sink the standard factory builds, with Night Mode in front. Float output would skip it.
        val sink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf(night))
            .build()
        return object : ForwardingAudioSink(sink) {
            override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
                output(audioSinkConfig.format.sampleMimeType in PASSTHROUGH_TYPES)
                super.configure(audioSinkConfig)
            }

            private fun allowed(format: Format) = passthrough() || format.sampleMimeType !in PASSTHROUGH_TYPES

            override fun supportsFormat(format: Format) = allowed(format) && super.supportsFormat(format)

            override fun getFormatSupport(format: Format) =
                if (allowed(format)) super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED
        }
    }

    override fun buildTextRenderers(
        context: Context, output: TextOutput, outputLooper: Looper, extensionRendererMode: Int, out: ArrayList<Renderer>,
    ) {
        val built = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, built)
        built.mapTo(out) { renderer ->
            object : ForwardingRenderer(renderer) {
                override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
                    super.render(maxOf(0, positionUs - subtitleDelayUs()), elapsedRealtimeUs)
            }
        }
    }
}

/**
 * Asks the decoder for full speed whenever a film plays faster than normal. Told the exact rate, the Fire TV
 * Stick's decoder runs too slowly at 1.25x and 1.5x and drops up to a quarter of the frames.
 */
private class FastVideoRenderer(builder: Builder) : MediaCodecVideoRenderer(builder) {
    override fun getCodecOperatingRateV23(targetPlaybackSpeed: Float, format: Format, streamFormats: Array<Format>): Float {
        val rate = super.getCodecOperatingRateV23(targetPlaybackSpeed, format, streamFormats)
        return if (targetPlaybackSpeed > 1f) maxOf(rate, 60f) else rate
    }
}
