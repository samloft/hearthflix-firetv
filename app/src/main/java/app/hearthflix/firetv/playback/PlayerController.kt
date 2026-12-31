@file:OptIn(UnstableApi::class)

package app.hearthflix.firetv.playback

import app.hearthflix.firetv.data.playback.frameRateOf
import app.hearthflix.firetv.data.playback.formatRate
import app.hearthflix.firetv.data.playback.adding
import app.hearthflix.firetv.data.playback.RemoteCommand
import app.hearthflix.firetv.data.playback.PictureFit
import app.hearthflix.firetv.data.playback.FilmParts
import app.hearthflix.firetv.data.playback.PlayChoice
import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.PlaybackReport
import app.hearthflix.firetv.data.api.PlaybackStop
import app.hearthflix.firetv.data.api.TrickplayInfo
import app.hearthflix.firetv.data.api.normaliseId
import app.hearthflix.firetv.data.playback.PlaybackSource
import app.hearthflix.firetv.data.playback.ResolvedStream
import app.hearthflix.firetv.data.playback.SUBTITLES_OFF
import app.hearthflix.firetv.data.playback.Segment
import app.hearthflix.firetv.data.playback.StreamRequest
import app.hearthflix.firetv.data.playback.TICKS_PER_MS
import app.hearthflix.firetv.data.playback.TrackPreference
import app.hearthflix.firetv.data.playback.audioIndexIn
import app.hearthflix.firetv.data.playback.chapterSpans
import app.hearthflix.firetv.data.playback.creditsStart
import app.hearthflix.firetv.data.playback.describeTracks
import app.hearthflix.firetv.data.playback.episodeAfter
import app.hearthflix.firetv.data.playback.filmAfter
import app.hearthflix.firetv.data.playback.isUpNextTime
import app.hearthflix.firetv.data.playback.segmentAt
import app.hearthflix.firetv.data.playback.skipsAutomatically
import app.hearthflix.firetv.data.playback.subtitleIndexIn
import app.hearthflix.firetv.data.playback.toSegments
import app.hearthflix.firetv.data.playback.upNextCountdown
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

/**
 * Plays one title and whatever follows it, until closed. Owns the player, keeps Jellyfin informed, and
 * decides when to offer skipping and the next episode. Runs on the main thread.
 *
 * @param reports a scope that outlives the player, so the final position still reaches the server.
 * @param onClosed gets the IDs of everything that was played, once the server has saved the position.
 */
class PlayerController(
    context: Context,
    http: OkHttpClient,
    private val source: PlaybackSource,
    request: PlayRequest,
    private val settings: PlayerSettings,
    private val autoplayNext: Boolean,
    private val scope: CoroutineScope,
    private val reports: CoroutineScope,
    private val onExpired: () -> Unit,
    private val onClosed: () -> Unit,
    private val onSaved: (Set<String>) -> Unit,
    private val refreshRate: RefreshRate? = null,
) {
    private val _state = MutableStateFlow(
        PlayerState(
            request.item,
            look = settings.look,
            rememberSeries = settings.tracks.rememberSeries,
            qualities = Quality.entries.filter { it.width <= source.device.maxWidth },
            queue = request.queue,
            matchRefreshRate = settings.matchRefreshRate.takeIf { refreshRate?.possible == true },
        ),
    )
    val state = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs = _positionMs.asStateFlow()

    @Volatile private var subtitleDelayUs = 0L
    @Volatile private var passthrough = true
    @Volatile private var passingThrough = false
    private val night = NightModeProcessor()
    val player: ExoPlayer = buildPlayer(context, http, source.headers, { passthrough }, night, { passingThrough = it }) { subtitleDelayUs }
    private val remote = RemoteSession(context, this)

    private var opening: Job? = null
    /** True while the small window should keep playing even if the launcher takes the sound. */
    private var keepSoundInPip = false
    private var resumeInPip = false
    private var details: Job? = null
    private var messageTimer: Job? = null
    private val ticker: Job
    private var closed = false

    private var segments: List<Segment> = emptyList()
    private var autoSkipMode = "off"
    private val dismissed = mutableSetOf<Segment>()
    private var upNextDismissed = false
    private var countdown: Float? = null
    private var countdownFrom = 0
    private var skippedUntil = 0L

    /** Set once the server has been told about the current stream. */
    private var reported: ResolvedStream? = null
    private var lastReport = 0L
    private var reporting = false
    private val reportOrder = Mutex()
    private val played = mutableSetOf<String>()

    private var forceConversion = false
    /** Whether the current stream was asked for with sound decoded here. */
    private var decodedFor = false
    private var networkRetries = 0
    /** Tracks still to be selected once the player has read the file. */
    private var tracksPending = false
    /** Carried from one episode to the next. */
    private var chosenTracks: TrackPreference? = null
    /** Kept until another title opens, so trying again after an error uses the same version and tracks. */
    private var choice: PlayChoice? = request.choice
    private var startPart = request.part

    init {
        player.addListener(Listener())
        ticker = scope.launch {
            while (true) {
                tick()
                delay(TICK_MS)
            }
        }
        open(request.item, request.positionTicks)
    }

    // Opening

    /** Starts a title. A null position carries on from where the server says it was left. */
    fun open(item: MediaItem, positionTicks: Long? = null) {
        stopCurrent()
        details?.cancel()
        if (choice?.isFor(item) == false) choice = null
        val parts = _state.value.parts
        val laterPart = parts?.parts?.indexOfFirst { it.key == item.key }?.takeIf { it > 0 }
        val within = if (parts != null && laterPart != null) parts.copy(index = laterPart) else null
        segments = emptyList()
        dismissed.clear()
        upNextDismissed = false
        countdown = null
        skippedUntil = 0
        forceConversion = false
        networkRetries = 0
        nudgeSubtitles(null)
        _positionMs.value = (positionTicks ?: item.userData.positionTicks) / TICKS_PER_MS
        _state.update {
            it.copy(
                item = item, stream = null, buffering = true, playing = true, error = null, started = false,
                durationMs = (item.runTimeTicks ?: 0) / TICKS_PER_MS, chapters = emptyList(), next = null, prompt = null,
                subtitleIndex = SUBTITLES_OFF, audioIndex = null, parts = within,
            )
        }
        launchOpening {
            var full = source.item(item.id)
            if (within != null) {
                full = within.part(within.index).copy(
                    runTimeTicks = full.runTimeTicks, chapters = full.chapters, trickplay = full.trickplay,
                    mediaStreams = full.mediaStreams, mediaSources = full.mediaSources, userData = full.userData,
                )
            } else if (full.hasParts) {
                val later = source.laterParts(full.id)
                if (later.isNotEmpty()) {
                    val split = FilmParts(listOf(full) + later)
                    _state.update { it.copy(parts = split) }
                    val wantedPart = startPart.takeIf { it in 1..later.size }
                    startPart = 0
                    if (wantedPart != null) return@launchOpening open(split.part(wantedPart), 0)
                }
            }
            val start = positionTicks ?: full.userData.takeIf { !it.played }?.positionTicks ?: 0
            _positionMs.value = start / TICKS_PER_MS
            val chosen = choice
            val version = full.mediaSources.firstOrNull { chosen?.sourceId != null && it.id == chosen.sourceId }
            val streams = version?.mediaStreams?.ifEmpty { null } ?: full.mediaStreams
            val duration = (version?.runTimeTicks ?: full.runTimeTicks ?: 0) / TICKS_PER_MS
            _state.update { it.copy(item = full, durationMs = duration, chapters = chapterSpans(full.chapters, duration / 1000.0)) }
            loadExtras(full)
            val wanted = chosenTracks ?: settings.tracks.preferenceFor(seriesKey(full))
            val audio = chosen?.audioIndex ?: wanted?.audioIndexIn(streams)
            val subtitle = chosen?.subtitleIndex ?: wanted?.subtitleIndexIn(streams)
            // Jellyfin only honours chosen tracks when told which file they belong to.
            val sourceId = version?.id ?: full.mediaSources.firstOrNull()?.id?.takeIf { audio != null || subtitle != null }
            start(
                StreamRequest(
                    full.id, start,
                    maxBitrate = _state.value.quality.bitrate,
                    audioIndex = audio,
                    subtitleIndex = subtitle,
                    mediaSourceId = sourceId,
                    decodeAudio = _state.value.nightMode,
                ),
            )
            if (chosen?.tracksChosen == true) tracksChosen()
        }
    }

    private fun launchOpening(block: suspend () -> Unit) {
        val previous = opening
        opening = scope.launch {
            previous?.cancelAndJoin()
            try {
                block()
            } catch (e: ApiException) {
                if (e.status == 401) onExpired() else fail(e.message.orEmpty())
            }
        }
    }

    private suspend fun start(request: StreamRequest) {
        val stream = source.resolve(request)
        decodedFor = request.decodeAudio
        val fps = frameRateOf(stream.source.mediaStreams)
        _state.update { it.copy(unmatchedFps = fps?.takeIf { rate -> refreshRate?.canMatch(rate) == false }) }
        when (_state.value.matchRefreshRate) {
            true -> refreshRate?.match(fps)
            false -> refreshRate?.match(null)
            null -> Unit
        }
        tracksPending = true
        passingThrough = false
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        player.setMediaItem(stream.toMediaItem(), request.positionTicks / TICKS_PER_MS)
        player.playWhenReady = _state.value.playing
        player.prepare()
        _state.update { it.copy(stream = stream, audioIndex = stream.audioIndex, subtitleIndex = stream.subtitleIndex, error = null) }
        updateDefaultMark()
        val item = _state.value.item
        remote.describe(item.seriesName ?: item.name, item.name.takeIf { item.isEpisode }, _state.value.durationMs)
    }

    /** Asks the server again from the current position, for a change the open stream can't make. */
    private fun restart(audio: Int? = _state.value.audioIndex, subtitle: Int = _state.value.subtitleIndex) {
        val position = _positionMs.value * TICKS_PER_MS
        val current = _state.value
        stopCurrent()
        _state.update { it.copy(buffering = true, error = null, audioIndex = audio, subtitleIndex = subtitle) }
        launchOpening {
            start(
                StreamRequest(
                    current.item.id, position, current.quality.bitrate, audio, subtitle,
                    mediaSourceId = current.stream?.source?.id, forceConversion = forceConversion, decodeAudio = current.nightMode,
                ),
            )
        }
    }

    private fun loadExtras(item: MediaItem) {
        details = scope.launch {
            try {
                val skips = async { source.segments(item.id) }
                val queue = _state.value.queue
                val parts = _state.value.parts
                val title = parts?.film ?: item
                val series = title.seriesId
                val known = _state.value.episodes
                val episodes = when {
                    queue != null || !title.isEpisode || series == null -> emptyList()
                    known.any { it.key == title.key } -> known
                    else -> source.episodes(series)
                }
                val next = when {
                    parts?.next != null -> null
                    queue != null -> queue.next
                    title.isEpisode -> episodeAfter(title, episodes)
                    title.isMovie -> filmAfter(title, source.similar(title.id))
                    else -> null
                }
                _state.update {
                    // Another device may have queued something while this was loading.
                    val queued = it.queue
                    it.copy(episodes = episodes, next = if (queued != null && parts?.next == null) queued.next else next)
                }
                skips.await().let {
                    segments = it.toSegments()
                    autoSkipMode = it.autoSkipMode
                }
            } catch (e: ApiException) {
                if (e.status == 401) onExpired()
            }
        }
    }

    fun retry() {
        networkRetries = 0
        if (_state.value.stream == null) open(_state.value.item, _positionMs.value * TICKS_PER_MS) else restart()
    }

    private fun fail(message: String) {
        stopCurrent(failed = true)
        _state.update { it.copy(error = message, buffering = false, prompt = null) }
    }

    // Controls

    fun togglePlaying() = setPlaying(!_state.value.playing)

    fun setPlaying(playing: Boolean) {
        if (closed || _state.value.error != null) return
        player.playWhenReady = playing
        _state.update { it.copy(playing = playing) }
    }

    /**
     * The Fire TV launcher starts its own video when picture-in-picture reveals the home screen,
     * and that takes the sound. The small window has to keep playing through that.
     */
    fun keepSoundInPip(keep: Boolean) {
        if (closed) return
        if (keep && _state.value.playing) resumeInPip = true
        if (!keep) resumeInPip = false
        keepSoundInPip = keep
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ !keep,
        )
        if (keep) resumePipPlayback()
    }

    private fun resumePipPlayback() {
        if (!resumeInPip || _state.value.error != null || _state.value.stream == null || _state.value.playing) return
        setPlaying(true)
    }

    fun seekBy(ms: Long) = seekTo(_positionMs.value + ms)

    fun seekTo(ms: Long) {
        if (closed || _state.value.stream == null) return
        val duration = _state.value.durationMs
        val target = ms.coerceIn(0, if (duration > 0) maxOf(0, duration - 1_000) else Long.MAX_VALUE)
        player.seekTo(target)
        _positionMs.value = target
        countdown = null
        _state.update { it.copy(prompt = null) }
        report()
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
        updatePassthrough()
    }

    fun toggleNightMode() {
        val on = !_state.value.nightMode
        night.enabled = on
        _state.update { it.copy(nightMode = on) }
        if (on && !decodedFor && !canDecodeAudio()) return restart()
        updatePassthrough()
    }

    /** False when the chosen sound only reaches the TV untouched, so the server has to convert it. */
    private fun canDecodeAudio(): Boolean {
        val state = _state.value
        val stream = state.stream ?: return true
        if (!stream.isDirect) return !passingThrough
        val index = state.audioIndex ?: return true
        val codec = stream.audio.firstOrNull { it.index == index }?.codec?.lowercase() ?: return true
        val name = if (codec == "dca") "dts" else codec
        return name in source.device.decodedAudio || name !in source.device.audio
    }

    private fun updatePassthrough() {
        val untouched = _state.value.speed == 1f && !_state.value.nightMode
        if (untouched == passthrough) return
        passthrough = untouched
        if (player.playbackState == Player.STATE_IDLE || player.audioFormat?.sampleMimeType !in PASSTHROUGH_TYPES) return
        // The player only decides how to handle the sound when it prepares a file. The position is kept.
        tracksPending = true
        player.stop()
        player.prepare()
    }

    fun setFit(fit: PictureFit) = _state.update { it.copy(fit = fit) }

    fun toggleRefreshRate() {
        val on = !(_state.value.matchRefreshRate ?: return)
        settings.matchRefreshRate = on
        _state.update { it.copy(matchRefreshRate = on) }
        val stream = _state.value.stream ?: return
        // Changing the rate under a running decoder can upset HDR and sound, so start the stream again around it.
        if (refreshRate?.wouldChange(if (on) frameRateOf(stream.source.mediaStreams) else null) == true) restart()
    }

    fun setQuality(quality: Quality) {
        if (quality == _state.value.quality) return
        _state.update { it.copy(quality = quality) }
        restart()
    }

    fun setSleep(minutes: Int?) = _state.update {
        it.copy(sleep = if (minutes == null) Sleep.Off else Sleep.Timer(minutes, SystemClock.elapsedRealtime() + minutes * 60_000L))
    }

    fun sleepAtEnd() = _state.update { it.copy(sleep = Sleep.EndOfEpisode) }

    fun toggleStats() = _state.update { it.copy(showStats = !it.showStats) }

    // Tracks

    fun chooseAudio(index: Int) {
        val state = _state.value
        val stream = state.stream ?: return
        if (index == state.audioIndex) return
        val group = if (stream.isDirect) groupFor(C.TRACK_TYPE_AUDIO, stream.audio, index) else null
        if (group != null && group.isSupported) {
            select(group)
            _state.update { it.copy(audioIndex = index) }
            report()
        } else {
            restart(audio = index)
        }
        tracksChosen()
    }

    fun chooseSubtitle(index: Int) {
        val state = _state.value
        val stream = state.stream ?: return
        if (index == state.subtitleIndex) return
        val burnedIn = stream.isBurnedIn(state.subtitleIndex)
        if (!burnedIn && (index == SUBTITLES_OFF || subtitleGroup(stream, index)?.isSupported == true)) {
            showSubtitle(stream, index)
            _state.update { it.copy(subtitleIndex = index) }
            report()
        } else {
            restart(subtitle = index)
        }
        tracksChosen()
    }

    private fun ResolvedStream.isBurnedIn(index: Int) =
        !isDirect && subtitles.any { it.index == index && it.deliveryMethod == "Encode" }

    private fun showSubtitle(stream: ResolvedStream, index: Int): Boolean {
        val group = if (index == SUBTITLES_OFF) null else subtitleGroup(stream, index)?.takeIf { it.isSupported }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, group == null).build()
        group?.let(::select)
        return group != null
    }

    private fun select(group: Tracks.Group) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
    }

    private fun subtitleGroup(stream: ResolvedStream, index: Int): Tracks.Group? {
        if (index in stream.subtitleUrls) return player.currentTracks.groups.firstOrNull {
            it.getTrackFormat(0).id?.endsWith("$EXTERNAL_SUBTITLE$index") == true
        }
        return if (stream.isDirect) groupFor(C.TRACK_TYPE_TEXT, stream.subtitles.filter { it.index !in stream.subtitleUrls }, index) else null
    }

    /**
     * Finds the player's track for one of Jellyfin's. They number tracks differently, so go by order when
     * both see the same number of them, and by the number in the file otherwise.
     */
    private fun groupFor(type: Int, streams: List<MediaStream>, index: Int): Tracks.Group? {
        val groups = player.currentTracks.groups.filter {
            it.type == type && it.getTrackFormat(0).id?.contains(EXTERNAL_SUBTITLE) != true
        }
        val embedded = streams.filter { !it.isExternal }
        val place = embedded.indexOfFirst { it.index == index }
        if (place < 0) return null
        if (groups.size == embedded.size) return groups[place]
        return groups.firstOrNull { it.getTrackFormat(0).id?.substringAfterLast(':') == "${index + 1}" }
    }

    /** Applies the server's choice of tracks once the player knows what is in the file. */
    private fun applyTracks() {
        val state = _state.value
        val stream = state.stream ?: return
        if (!tracksPending || player.currentTracks.isEmpty) return
        tracksPending = false
        val tracks = player.currentTracks
        fun unplayable(type: Int) = tracks.containsType(type) && !tracks.isTypeSupported(type)
        if (stream.isDirect && (unplayable(C.TRACK_TYPE_VIDEO) || unplayable(C.TRACK_TYPE_AUDIO))) {
            forceConversion = true
            return restart()
        }
        if (stream.isDirect && state.audioIndex != null && stream.audio.size > 1) {
            val group = groupFor(C.TRACK_TYPE_AUDIO, stream.audio, state.audioIndex)
            // Night Mode ruled out passing this track through, so the server has to convert it.
            if (group != null && !group.isSupported && state.nightMode && !decodedFor) return restart()
            group?.takeIf { it.isSupported }?.let(::select)
        }
        if (state.subtitleIndex != SUBTITLES_OFF && !stream.isBurnedIn(state.subtitleIndex)) {
            if (!showSubtitle(stream, state.subtitleIndex)) _state.update { it.copy(subtitleIndex = SUBTITLES_OFF) }
        }
    }

    private fun currentPreference(): TrackPreference {
        val state = _state.value
        val streams = state.stream?.source?.mediaStreams.orEmpty()
        return describeTracks(streams.firstOrNull { it.index == state.audioIndex }, streams.firstOrNull { it.index == state.subtitleIndex })
    }

    private fun tracksChosen() {
        val preference = currentPreference().also { chosenTracks = it }
        choice = choice?.copy(audioIndex = _state.value.audioIndex, subtitleIndex = _state.value.subtitleIndex)
        val series = seriesKey(_state.value.item)
        val memory = settings.tracks
        if (memory.rememberSeries && series != null) settings.tracks = memory.copy(bySeries = memory.bySeries + (series to preference))
        updateDefaultMark()
    }

    private fun updateDefaultMark() = _state.update { it.copy(isDefault = settings.tracks.default == currentPreference()) }

    fun toggleRememberSeries() {
        val memory = settings.tracks
        val on = !memory.rememberSeries
        val series = seriesKey(_state.value.item)
        settings.tracks = memory.copy(
            rememberSeries = on,
            bySeries = if (on && series != null) memory.bySeries + (series to currentPreference()) else memory.bySeries,
        )
        _state.update { it.copy(rememberSeries = on) }
    }

    fun toggleDefault() {
        settings.tracks = settings.tracks.copy(default = if (_state.value.isDefault) null else currentPreference())
        updateDefaultMark()
    }

    private fun seriesKey(item: MediaItem) = item.seriesId?.takeIf { item.isEpisode }?.let(::normaliseId)

    fun setLook(look: SubtitleLook) {
        settings.look = look
        _state.update { it.copy(look = look) }
    }

    /** Moves subtitles later or earlier. Null puts them back. */
    fun nudgeSubtitles(byMs: Int?) {
        val delay = if (byMs == null) 0 else (_state.value.subtitleDelayMs + byMs).coerceIn(-10_000, 10_000)
        subtitleDelayUs = delay * 1000L
        _state.update { it.copy(subtitleDelayMs = delay) }
    }

    // Skipping and what comes next

    fun acceptPrompt() {
        when (val prompt = _state.value.prompt) {
            is Prompt.Skip -> {
                dismissed += prompt.segment
                seekTo((prompt.segment.end * 1000).toLong() + 100)
            }
            is Prompt.Skipped -> {
                skippedUntil = 0
                seekTo((prompt.segment.start * 1000).toLong())
            }
            is Prompt.UpNext -> playNext()
            null -> Unit
        }
    }

    fun dismissPrompt() {
        when (val prompt = _state.value.prompt) {
            is Prompt.Skip -> dismissed += prompt.segment
            is Prompt.Skipped -> skippedUntil = 0
            is Prompt.UpNext -> upNextDismissed = true
            null -> Unit
        }
        _state.update { it.copy(prompt = null) }
    }

    fun playNext() {
        val next = _state.value.next ?: return
        _state.value.queue?.let { return jumpTo(it.index + 1) }
        // A suggested film starts from the beginning. An episode carries on if it was already started.
        open(next, if (next.isEpisode) null else 0)
    }

    /** Plays another entry of the queue. */
    fun jumpTo(index: Int) {
        val queue = _state.value.queue?.takeIf { index in it.items.indices }?.at(index) ?: return
        _state.update { it.copy(queue = queue) }
        queue.current?.let { open(it, 0) }
    }

    /** Goes back one title, or to the start of this one when it has been playing a while. */
    fun playPrevious() {
        val state = _state.value
        val queue = state.queue
        val title = state.parts?.film ?: state.item
        val before = if (queue != null) queue.items.getOrNull(queue.index - 1)
        else state.episodes.getOrNull(state.episodes.indexOfFirst { it.key == title.key } - 1)
        when {
            before == null || _positionMs.value > RESTART_AFTER_MS -> seekTo(0)
            queue != null -> jumpTo(queue.index - 1)
            else -> open(before, 0)
        }
    }

    // Control from another device

    fun enqueue(items: List<MediaItem>, next: Boolean) {
        val state = _state.value
        if (closed || items.isEmpty()) return
        val queue = state.queue.adding(state.parts?.film ?: state.item, items, next)
        _state.update { it.copy(queue = queue, next = if (it.parts?.next != null) null else queue.next, prompt = null) }
        upNextDismissed = false
        countdown = null
        say(if (next) "Added to play next." else "Added to the queue.")
    }

    /** Carries out a command meant for the player. */
    fun obey(command: RemoteCommand) {
        if (closed) return
        val state = _state.value
        when (command) {
            RemoteCommand.Transport.Stop -> return close()
            RemoteCommand.Transport.Pause -> setPlaying(false)
            RemoteCommand.Transport.Unpause -> setPlaying(true)
            RemoteCommand.Transport.PlayPause -> togglePlaying()
            RemoteCommand.Transport.Next -> playNext()
            RemoteCommand.Transport.Previous -> playPrevious()
            RemoteCommand.Transport.Rewind -> seekBy(-SKIP_BACK_MS)
            RemoteCommand.Transport.Forward -> seekBy(SKIP_FORWARD_MS)
            is RemoteCommand.Seek -> seekTo(command.positionMs)
            is RemoteCommand.Audio -> if (state.stream?.audio?.any { it.index == command.index } == true) chooseAudio(command.index)
            is RemoteCommand.Subtitle -> if (command.index == SUBTITLES_OFF || state.stream?.subtitles?.any { it.index == command.index } == true) {
                chooseSubtitle(command.index)
            }
            is RemoteCommand.Message -> say(command.text, command.durationMs ?: MESSAGE_MS)
            RemoteCommand.Stats -> toggleStats()
            else -> Unit
        }
        _state.update { it.copy(remoteAction = RemoteAction(command, (it.remoteAction?.count ?: 0) + 1)) }
    }

    /** Whether the next title starts by itself. A playlist always carries on. */
    private val PlayerState.carriesOn: Boolean
        get() = next != null && (queue != null || (next.isEpisode && autoplayNext)) && sleep != Sleep.EndOfEpisode

    private fun tick() {
        if (closed || player.playbackState == Player.STATE_IDLE) return
        val state = _state.value
        if (state.stream == null || state.error != null) return
        _positionMs.value = player.currentPosition
        val now = SystemClock.elapsedRealtime()

        val sleep = state.sleep
        if (sleep is Sleep.Timer && now >= sleep.endsAt) {
            setPlaying(false)
            setSleep(null)
            say("Sleep timer paused playback.")
        }
        if (player.playbackState == Player.STATE_READY) updatePrompt(now)
        if (now - lastReport >= REPORT_MS && state.playing && player.isPlaying) report()
    }

    private fun updatePrompt(now: Long) {
        val state = _state.value
        val position = _positionMs.value / 1000.0
        val duration = state.durationMs / 1000.0
        val next = state.next
        val prompt: Prompt? = when {
            now < skippedUntil -> state.prompt as? Prompt.Skipped

            next != null && !upNextDismissed && isUpNextTime(position, duration, creditsStart(duration, segments)) -> {
                val counts = state.carriesOn
                if (counts && countdown == null) {
                    countdownFrom = upNextCountdown(position, duration)
                    countdown = countdownFrom.toFloat()
                }
                if (counts && player.isPlaying) countdown = countdown!! - TICK_MS / 1000f
                val left = countdown.takeIf { counts }
                if (left != null && left <= 0) return playNext()
                Prompt.UpNext(next, left?.let { kotlin.math.ceil(it).toInt() }, left?.let { 1 - it / countdownFrom } ?: 0f, state.queue != null)
            }

            else -> segmentAt(position, duration, segments, dismissed)?.let { segment ->
                if (skipsAutomatically(segment, position, autoSkipMode)) {
                    dismissed += segment
                    seekTo((segment.end * 1000).toLong() + 100)
                    skippedUntil = now + UNDO_MS
                    Prompt.Skipped(segment)
                } else {
                    val length = segment.end - segment.start
                    Prompt.Skip(segment, kotlin.math.ceil(segment.end - position).toInt(), ((position - segment.start) / length).toFloat())
                }
            }
        }
        if (prompt != state.prompt) _state.update { it.copy(prompt = prompt) }
    }

    private fun finished() {
        val state = _state.value
        val parts = state.parts
        when {
            // The next file of the same film follows straight on.
            parts?.next != null -> {
                if (chosenTracks == null) chosenTracks = currentPreference()
                open(parts.part(parts.index + 1), 0)
            }
            state.carriesOn && !upNextDismissed -> playNext()
            else -> close()
        }
    }

    fun say(message: String, durationMs: Long = MESSAGE_MS) {
        messageTimer?.cancel()
        _state.update { it.copy(message = message) }
        messageTimer = scope.launch {
            delay(durationMs)
            _state.update { it.copy(message = null) }
        }
    }

    // Telling the server

    private fun reportFor(stream: ResolvedStream) = PlaybackReport(
        itemId = stream.itemId,
        mediaSourceId = stream.source.id,
        playSessionId = stream.playSessionId,
        positionTicks = _positionMs.value * TICKS_PER_MS,
        canSeek = true,
        isPaused = !_state.value.playing,
        isMuted = false,
        playMethod = stream.playMethod,
        audioStreamIndex = _state.value.audioIndex,
        subtitleStreamIndex = _state.value.subtitleIndex,
    )

    private fun report() {
        val stream = _state.value.stream ?: return
        if (!_state.value.started || (reporting && reported === stream)) return
        lastReport = SystemClock.elapsedRealtime()
        val first = reported !== stream
        reported = stream
        played += normaliseId(stream.itemId)
        val report = reportFor(stream)
        reporting = true
        reports.launch {
            reportOrder.withLock {
                quietly { if (first) source.reportStart(report) else source.reportProgress(report) }
            }
            reporting = false
        }
    }

    /** Ends the current stream here and on the server. The position is worth a few tries. */
    private fun stopCurrent(failed: Boolean = false) {
        opening?.cancel()
        val stream = reported
        reported = null
        val position = _positionMs.value
        player.stop()
        player.clearMediaItems()
        if (stream == null) return
        val stop = PlaybackStop(stream.itemId, stream.source.id, stream.playSessionId, position * TICKS_PER_MS, failed)
        reports.launch {
            reportOrder.withLock {
                repeat(4) { attempt ->
                    if (quietly { source.reportStopped(stop) }) return@withLock
                    delay(1_000L shl attempt)
                }
            }
        }
    }

    private suspend fun quietly(send: suspend () -> Unit): Boolean = try {
        send()
        true
    } catch (e: ApiException) {
        // Trying again won't help if the server understood and refused.
        e.status in 400..499
    }

    /** Stops for good. Safe to call more than once. */
    fun close() {
        if (closed) return
        stopCurrent()
        closed = true
        ticker.cancel()
        details?.cancel()
        messageTimer?.cancel()
        remote.release()
        refreshRate?.restore()
        player.release()
        onClosed()
        val ids = played.toSet()
        if (ids.isNotEmpty()) reports.launch { reportOrder.withLock { onSaved(ids) } }
    }

    // For the controls

    val headers: Map<String, String> get() = source.headers

    fun previewSheetUrl(info: TrickplayInfo, sheet: Int): String? = _state.value.let { state ->
        state.stream?.source?.id?.let { source.trickplayUrl(state.item.id, info.width, sheet, it) }
    }


    fun stats(): List<Pair<String, String>> {
        val stream = _state.value.stream ?: return emptyList()
        val video = player.videoFormat
        val audio = player.audioFormat
        val counters = player.videoDecoderCounters
        fun megabits(bits: Int) = String.format(Locale.ROOT, "%.1f Mbps", bits / 1_000_000.0)
        return listOfNotNull(
            "Playing" to if (stream.isDirect) "Original file" else "Converted by the server",
            stream.source.container?.let { "Container" to if (stream.isDirect) it else "HLS" },
            video?.let { "Video" to "${it.width}×${it.height} ${it.sampleMimeType?.substringAfter('/')}" },
            frameRateOf(stream.source.mediaStreams)?.let { fps ->
                "Frame rate" to "${formatRate(fps)} fps" + (refreshRate?.let { " on ${formatRate(it.current)} Hz" } ?: "")
            },
            audio?.let {
                "Audio" to "${it.sampleMimeType?.substringAfter('/')} ${it.channelCount} ch ${it.sampleRate} Hz" +
                    (if (passingThrough) " · Passthrough" else "") + (if (_state.value.nightMode) " · Night Mode" else "")
            },
            stream.source.bitrate?.takeIf { stream.isDirect }?.let { "Bitrate" to megabits(it) },
            "Buffer" to "${player.totalBufferedDuration / 1000} s",
            counters?.let { "Dropped frames" to "${it.droppedBufferCount} of ${it.renderedOutputBufferCount + it.droppedBufferCount}" },
        )
    }

    private inner class Listener : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (closed) return
            _state.update { it.copy(buffering = playbackState == Player.STATE_BUFFERING || (it.buffering && playbackState == Player.STATE_IDLE)) }
            when (playbackState) {
                Player.STATE_READY -> {
                    networkRetries = 0
                    if (player.duration != C.TIME_UNSET) _state.update { it.copy(durationMs = player.duration) }
                }
                Player.STATE_ENDED -> {
                    _positionMs.value = _state.value.durationMs
                    finished()
                }
            }
            updateRemote()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Also happens when another app takes the sound, or the headphones disconnect.
            if (closed || player.playbackState == Player.STATE_IDLE) return
            if (!playWhenReady && keepSoundInPip && resumeInPip) {
                resumePipPlayback()
                return
            }
            _state.update { it.copy(playing = playWhenReady) }
            report()
            updateRemote()
        }

        override fun onRenderedFirstFrame() {
            _state.update { it.copy(started = true) }
            report()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width == 0 || videoSize.height == 0) return
            _state.update { it.copy(aspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height) }
        }

        override fun onTracksChanged(tracks: Tracks) = applyTracks()

        override fun onPlayerError(error: PlaybackException) {
            if (closed) return
            val network = error.errorCode in 2000..2999 && error.errorCode != PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
            when {
                network && networkRetries < 3 -> {
                    networkRetries++
                    _state.update { it.copy(buffering = true) }
                    launchOpening {
                        delay(1_500L * networkRetries)
                        // The position is still known, so this carries on from there.
                        player.prepare()
                    }
                }
                network -> fail("Lost the connection to the server.")
                // The file has something this device can't decode after all, so let the server convert it.
                !forceConversion && _state.value.stream?.isDirect == true -> {
                    forceConversion = true
                    restart()
                }
                else -> fail("This title couldn't be played (${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')}).")
            }
        }

        private fun updateRemote() =
            remote.update(_state.value.playing, _state.value.buffering, player.currentPosition, _state.value.speed)
    }

    private companion object {
        const val TICK_MS = 250L
        const val REPORT_MS = 10_000L
        const val UNDO_MS = 4_500L
        const val MESSAGE_MS = 3_500L
        const val RESTART_AFTER_MS = 10_000L
    }
}
