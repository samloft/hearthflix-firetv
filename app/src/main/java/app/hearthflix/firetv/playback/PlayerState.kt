package app.hearthflix.firetv.playback

import app.hearthflix.firetv.data.playback.RemoteCommand
import app.hearthflix.firetv.data.playback.PictureFit
import app.hearthflix.firetv.data.playback.FilmParts
import app.hearthflix.firetv.data.playback.PlayQueue
import app.hearthflix.firetv.data.playback.PlayChoice
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.playback.ChapterSpan
import app.hearthflix.firetv.data.playback.ResolvedStream
import app.hearthflix.firetv.data.playback.SUBTITLES_OFF
import app.hearthflix.firetv.data.playback.Segment
import app.hearthflix.firetv.data.playback.UNLIMITED_BITRATE

/** What Browse asks for. [positionTicks] is null to carry on from the saved position. */
data class PlayRequest(
    val item: MediaItem,
    val positionTicks: Long? = null,
    val choice: PlayChoice? = null,
    val queue: PlayQueue? = null,
    /** Which file of a split film to start with. [item] is always the film itself. */
    val part: Int = 0,
)

enum class Quality(val label: String, val bitrate: Int, val width: Int) {
    Auto("Auto", UNLIMITED_BITRATE, 0),
    UltraHd("4K 40M", 40_000_000, 3840),
    FullHdHigh("1080p 20M", 20_000_000, 1920),
    FullHd("1080p 8M", 8_000_000, 1920),
    Hd("720p 4M", 4_000_000, 1280),
    Sd("480p 1.5M", 1_500_000, 720),
}

sealed interface Sleep {
    data object Off : Sleep
    data object EndOfEpisode : Sleep
    /** [endsAt] is on the `elapsedRealtime` clock. */
    data class Timer(val minutes: Int, val endsAt: Long) : Sleep
}

/** Something offered over the picture. */
sealed interface Prompt {
    data class Skip(val segment: Segment, val secondsLeft: Int, val progress: Float) : Prompt
    data class Skipped(val segment: Segment) : Prompt
    /** [secondsLeft] is null when it waits to be chosen. */
    data class UpNext(val item: MediaItem, val secondsLeft: Int?, val progress: Float, val queued: Boolean = false) : Prompt
}

data class PlayerState(
    val item: MediaItem,
    val stream: ResolvedStream? = null,
    /** Loading, or waiting for more data. */
    val buffering: Boolean = true,
    /** False when the viewer has paused. */
    val playing: Boolean = true,
    val error: String? = null,
    /** A picture has been shown for this title. */
    val started: Boolean = false,
    val aspectRatio: Float = 16f / 9,
    val durationMs: Long = 0,
    val audioIndex: Int? = null,
    val subtitleIndex: Int = SUBTITLES_OFF,
    val episodes: List<MediaItem> = emptyList(),
    val chapters: List<ChapterSpan> = emptyList(),
    val next: MediaItem? = null,
    val prompt: Prompt? = null,
    val speed: Float = 1f,
    val quality: Quality = Quality.Auto,
    val qualities: List<Quality> = Quality.entries,
    val sleep: Sleep = Sleep.Off,
    val look: SubtitleLook = SubtitleLook(),
    val subtitleDelayMs: Int = 0,
    val rememberSeries: Boolean = false,
    val isDefault: Boolean = false,
    val showStats: Boolean = false,
    val message: String? = null,
    val queue: PlayQueue? = null,
    val parts: FilmParts? = null,
    val nightMode: Boolean = false,
    val fit: PictureFit = PictureFit.Fit,
    /** Null when this TV has only one refresh rate. */
    val matchRefreshRate: Boolean? = null,
    /** Set when the TV offers no rate that suits this video. */
    val unmatchedFps: Float? = null,
    /** The latest thing another device did, for the controls to show. */
    val remoteAction: RemoteAction? = null,
)

/** [count] tells apart two of the same in a row. */
data class RemoteAction(val command: RemoteCommand, val count: Int)
