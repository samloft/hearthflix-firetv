package app.hearthflix.firetv.ui.player

import app.hearthflix.firetv.data.playback.formatRate
import app.hearthflix.firetv.data.playback.PictureFit
import app.hearthflix.firetv.data.discovery.episodeCode
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.discovery.ImageRef
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.progress
import app.hearthflix.firetv.data.discovery.stillImage
import app.hearthflix.firetv.data.playback.ChapterSpan
import app.hearthflix.firetv.data.playback.SUBTITLES_OFF
import app.hearthflix.firetv.data.playback.clock
import app.hearthflix.firetv.playback.PlayerController
import app.hearthflix.firetv.playback.PlayerState
import app.hearthflix.firetv.playback.Sleep
import app.hearthflix.firetv.playback.SubtitleLook
import app.hearthflix.firetv.ui.browse.Artwork
import app.hearthflix.firetv.ui.browse.WatchedMark
import app.hearthflix.firetv.ui.browse.focusTrap
import app.hearthflix.firetv.ui.browse.focusWhenReady
import app.hearthflix.firetv.ui.browse.progressBar
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

/** The box the audio and speed panels sit in, just above the control bar. */
@Composable
private fun Panel(width: Int, modifier: Modifier, spacing: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.css)
    Column(
        modifier
            .padding(end = 48.css, bottom = 108.css)
            .width(width.css)
            .background(PanelFill, shape)
            .border(1.css, Sf.white(0.13f), shape)
            .focusTrap()
            .padding(horizontal = 24.css, vertical = 22.css),
        verticalArrangement = Arrangement.spacedBy(spacing.css),
        content = content,
    )
}

// Audio and subtitles

@Composable
internal fun TracksPanel(
    state: PlayerState,
    controller: PlayerController,
    styling: Boolean,
    onStyling: (Boolean) -> Unit,
    modifier: Modifier,
) = Panel(620, modifier) {
    val start = remember { FocusRequester() }
    LaunchedEffect(styling) { start.focusWhenReady() }
    if (styling) {
        LookSettings(state.look, start, controller::setLook)
        return@Panel
    }
    val stream = state.stream
    Row(horizontalArrangement = Arrangement.spacedBy(20.css)) {
        TrackList("Audio", stream?.audio.orEmpty(), state.audioIndex, false, controller::chooseAudio, start, Modifier.weight(1f))
        TrackList("Subtitles", stream?.subtitles.orEmpty(), state.subtitleIndex, true, controller::chooseSubtitle, null, Modifier.weight(1f))
    }
    if (state.subtitleIndex != SUBTITLES_OFF) Row(verticalAlignment = Alignment.CenterVertically) {
        PanelTitle("Subtitle Sync", Modifier.weight(1f))
        Pill("−250ms", false, { controller.nudgeSubtitles(-250) })
        Pill(syncLabel(state.subtitleDelayMs), false, { controller.nudgeSubtitles(null) })
        Pill("+250ms", false, { controller.nudgeSubtitles(250) })
        Pill("Style", false, { onStyling(true) })
    }
    Row {
        if (state.item.isEpisode) Pill("Remember per Series", state.rememberSeries, controller::toggleRememberSeries, on = SwitchOn)
        Pill("Save as Default", state.isDefault, controller::toggleDefault, on = SwitchOn)
    }
}

private val SwitchOn = Color(0xFF1F8A3B)

private fun syncLabel(ms: Int) = if (ms == 0) "0 ms" else (if (ms > 0) "+" else "−") + "${kotlin.math.abs(ms)} ms"

@Composable
private fun TrackList(
    title: String,
    streams: List<MediaStream>,
    selected: Int?,
    canTurnOff: Boolean,
    onChoose: (Int) -> Unit,
    start: FocusRequester?,
    modifier: Modifier,
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(8.css)) {
    val options = (if (canTurnOff) listOf(SUBTITLES_OFF to "Off") else emptyList()) +
        streams.map { it.index to (it.displayTitle ?: it.title ?: it.language ?: "Track ${it.index}") }
    val current = maxOf(0, options.indexOfFirst { it.first == selected })
    PanelTitle(title, Modifier.padding(start = 12.css))
    if (options.isEmpty()) BasicText("None", Modifier.padding(12.css), style = sfText(16.cssText, color = Sf.white(0.5f)))
    LazyColumn(Modifier.heightIn(max = 340.css), rememberLazyListState(maxOf(0, current - 2))) {
        itemsIndexed(options, key = { _, it -> it.first }) { i, (index, label) ->
            OptionRow(label, index == selected, { onChoose(index) }, if (i == current && start != null) Modifier.focusRequester(start) else Modifier)
        }
    }
}

@Composable
private fun LookSettings(look: SubtitleLook, start: FocusRequester, onChange: (SubtitleLook) -> Unit) {
    PillSection("Size") {
        PillRow(SubtitleLook.Size.entries, look.size, { it.label }, { onChange(look.copy(size = it)) }, Modifier.focusRequester(start))
    }
    PillSection("Color") { PillRow(SubtitleLook.Tint.entries, look.color, { it.label }, { onChange(look.copy(color = it)) }) }
    PillSection("Background") { PillRow(SubtitleLook.Backdrop.entries, look.backdrop, { it.label }, { onChange(look.copy(backdrop = it)) }) }
    PillSection("Position") {
        PillRow(listOf(false, true), look.raised, { if (it) "Raised" else "Bottom" }, { onChange(look.copy(raised = it)) })
    }
}

// Speed, quality, picture and sleep

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpeedPanel(
    state: PlayerState,
    controller: PlayerController,
    pipAvailable: Boolean,
    onEnterPip: () -> Unit,
    modifier: Modifier,
) = Panel(560, modifier, spacing = 12) {
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { start.focusWhenReady() }
    PillSection("Playback Speed") {
        PillRow(listOf(0.75f, 1f, 1.25f, 1.5f, 2f), state.speed, ::speedLabel, controller::setSpeed, Modifier.focusRequester(start))
    }
    PillSection("Quality") {
        FlowRow { state.qualities.forEach { Pill(it.label, it == state.quality, { controller.setQuality(it) }) } }
    }
    PillSection("Picture Size") { PillRow(PictureFit.entries, state.fit, { it.label }, controller::setFit) }
    val sleep = state.sleep
    PillSection("Sleep Timer") {
        if (sleep is Sleep.Timer) BasicText(
            "Pauses in ${maxOf(1, (sleep.endsAt - SystemClock.elapsedRealtime() + 59_999) / 60_000)} min",
            Modifier.padding(start = 5.css), style = sfText(14.cssText, 600, Color(0xFF93C5FD)),
        )
        FlowRow {
            Pill("Off", sleep == Sleep.Off, { controller.setSleep(null) })
            listOf(15, 30, 60).forEach { Pill("${it}m", (sleep as? Sleep.Timer)?.minutes == it, { controller.setSleep(it) }) }
            if (state.item.isEpisode || state.queue != null) {
                Pill(if (state.item.isEpisode) "End of Ep" else "End of Video", sleep == Sleep.EndOfEpisode, controller::sleepAtEnd)
            }
        }
    }
    FlowRow {
        Pill("Night Mode (Dialogue)", state.nightMode, controller::toggleNightMode, on = SwitchOn)
        state.matchRefreshRate?.let { Pill("Match Refresh Rate", it, controller::toggleRefreshRate, on = SwitchOn) }
        Pill("Stats for Nerds", state.showStats, controller::toggleStats)
        if (pipAvailable) Pill("Picture-in-Picture", false, onEnterPip)
    }
    if (state.matchRefreshRate == true && state.unmatchedFps != null) BasicText(
        "This device offers no refresh rate that matches ${formatRate(state.unmatchedFps)} fps.",
        Modifier.padding(start = 5.css), style = sfText(13.cssText, color = Sf.white(0.6f)),
    )
}

// Episodes and chapters

@Composable
internal fun EpisodesDrawer(state: PlayerState, positionMs: Long, controller: PlayerController, onDone: () -> Unit, modifier: Modifier) {
    val item = state.item
    val episodes = state.episodes
    val queue = state.queue
    val listed = queue != null || item.isEpisode
    var showChapters by remember { mutableStateOf(!listed) }
    var season by remember { mutableIntStateOf(item.seasonNumber ?: 1) }
    val seasons = remember(episodes) { episodes.map { it.seasonNumber ?: 1 }.distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it } }

    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.48f)), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().width(540.css).background(Color(0xF0101012)).focusTrap().padding(horizontal = 24.css).padding(top = 40.css),
            verticalArrangement = Arrangement.spacedBy(10.css),
        ) {
            BasicText(
                (if (queue != null) "Play Queue" else if (item.isEpisode) "Episodes & Seasons" else "Chapters").uppercase(),
                style = sfText(12.cssText, 800, Sf.Red, letterSpacing = 1.5.cssText),
            )
            BasicText(queue?.name ?: item.seriesName?.takeIf { item.isEpisode } ?: item.name, style = sfText(20.cssText, 800), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (listed && state.chapters.isNotEmpty()) Row {
                Pill(if (queue != null) "Queue" else "Episodes", !showChapters, { showChapters = false }, on = Sf.Red)
                Pill("Chapters", showChapters, { showChapters = true }, on = Sf.Red)
            }
            if (!showChapters && seasons.size > 1) Row {
                seasons.forEach { Pill(if (it == 0) "Specials" else "Season $it", it == season, { season = it }) }
            }
            if (showChapters) {
                val current = maxOf(0, state.chapters.indexOfLast { positionMs / 1000.0 >= it.start })
                DrawerList(state.chapters, current, "chapters", { it.index }) { chapter, modifier ->
                    ChapterRow(item, chapter, chapter.index == current, modifier) {
                        controller.seekTo((chapter.start * 1000).toLong())
                        onDone()
                    }
                }
            } else if (queue != null) {
                DrawerList(queue.items.indices.toList(), queue.index, "queue", { it }) { index, rowModifier ->
                    val entry = queue.items[index]
                    val playing = index == queue.index
                    val titled = entry.copy(
                        name = if (entry.isEpisode) listOfNotNull(entry.seriesName, entry.episodeCode, entry.name).joinToString(" · ") else entry.name,
                        episodeNumber = index + 1, imageTags = if (entry.isEpisode || !entry.hasBackdrop) entry.imageTags else emptyMap(),
                    )
                    EpisodeRow(titled, playing, rowModifier) {
                        if (!playing) controller.jumpTo(index)
                        onDone()
                    }
                }
            } else {
                val shown = episodes.filter { (it.seasonNumber ?: 1) == season }
                DrawerList(shown, maxOf(0, shown.indexOfFirst { it.key == item.key }), "season-$season", { it.key }) { episode, modifier ->
                    val playing = episode.key == item.key
                    EpisodeRow(episode, playing, modifier) {
                        if (!playing) controller.open(episode)
                        onDone()
                    }
                }
            }
        }
    }
}

/** Starts on the current entry. Changing [id] shows a different list. */
@Composable
private fun <T> DrawerList(entries: List<T>, current: Int, id: String, key: (T) -> Any, row: @Composable (T, Modifier) -> Unit) {
    if (entries.isEmpty()) return BasicText("Nothing to show", Modifier.padding(12.css), style = sfText(16.cssText, color = Sf.white(0.6f)))
    androidx.compose.runtime.key(id) {
        val start = remember { FocusRequester() }
        val first = remember { current }
        // Only when the drawer opens, so changing season leaves the remote on the season.
        LaunchedEffect(Unit) { start.focusWhenReady() }
        LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(maxOf(0, first - 1)), verticalArrangement = Arrangement.spacedBy(6.css)) {
            itemsIndexed(entries, key = { _, it -> key(it) }) { i, entry -> row(entry, if (i == first) Modifier.focusRequester(start) else Modifier) }
        }
    }
}

@Composable
private fun DrawerRow(current: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.css)
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) Sf.white(0.14f) else if (current) Sf.Red.copy(alpha = 0.16f) else Color.Transparent, shape)
            .border(3.css, if (focused) Color.White else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(12.css),
        horizontalArrangement = Arrangement.spacedBy(14.css),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun EpisodeRow(episode: MediaItem, playing: Boolean, modifier: Modifier, onClick: () -> Unit) = DrawerRow(playing, modifier, onClick) {
    Box(Modifier.size(128.css, 72.css).clip(RoundedCornerShape(7.css)).background(Color(0xFF26262B))) {
        Artwork(episode.stillImage(), 256, Modifier.fillMaxSize())
        if (playing) Badge("Playing") else WatchedMark(episode.userData, Modifier.align(Alignment.TopEnd).padding(5.css))
        if (!episode.userData.played && episode.progress > 0f) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.css).progressBar(episode.progress))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.css)) {
        BasicText(
            listOfNotNull(episode.episodeNumber?.let { "$it." }, episode.name).joinToString(" "),
            style = sfText(16.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        formatRuntime(episode.runTimeTicks)?.let { BasicText(it, style = sfText(13.cssText, color = Sf.white(0.6f))) }
        if (!episode.overview.isNullOrBlank()) BasicText(
            episode.overview, style = sfText(13.5.cssText, color = Sf.white(0.66f), lineHeight = 18.cssText),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ChapterRow(item: MediaItem, chapter: ChapterSpan, current: Boolean, modifier: Modifier, onClick: () -> Unit) =
    DrawerRow(current, modifier, onClick) {
        Box(
            Modifier.size(128.css, 72.css).clip(RoundedCornerShape(7.css)).background(Color(0xFF26262B)),
            contentAlignment = Alignment.Center,
        ) {
            if (chapter.imageTag != null) Artwork(ImageRef(item.id, "Chapter/${chapter.index}", chapter.imageTag), 256, Modifier.fillMaxSize())
            else BasicText("${chapter.index + 1}", style = sfText(24.cssText, 800, Sf.white(0.5f)))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.css)) {
            BasicText(chapter.name, style = sfText(16.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val minutes = maxOf(1, ((chapter.end - chapter.start) / 60).toInt())
            BasicText(
                "${clock(chapter.start)}  ·  $minutes min" + if (current) "  ·  Playing now" else "",
                style = sfText(13.cssText, color = Sf.white(0.6f)),
            )
        }
    }

@Composable
private fun Badge(text: String) = BasicText(
    text, Modifier.padding(5.css).background(Sf.Red, RoundedCornerShape(4.css)).padding(horizontal = 6.css, vertical = 2.css),
    style = sfText(11.cssText, 800),
)
