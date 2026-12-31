package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.Person
import app.hearthflix.firetv.data.discovery.CollectionSort
import app.hearthflix.firetv.data.discovery.UpcomingEpisode
import app.hearthflix.firetv.data.discovery.canJoinPlaylist
import app.hearthflix.firetv.data.discovery.collectionProgress
import app.hearthflix.firetv.data.discovery.episodeCode
import app.hearthflix.firetv.data.discovery.extraSubtitle
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.image
import app.hearthflix.firetv.data.discovery.mediaInfo
import app.hearthflix.firetv.data.discovery.progress
import app.hearthflix.firetv.data.discovery.versionLabel
import app.hearthflix.firetv.data.discovery.versionName
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.data.playback.PlannedTracks
import app.hearthflix.firetv.data.playback.PlayChoice
import app.hearthflix.firetv.data.playback.SUBTITLES_OFF
import app.hearthflix.firetv.data.playback.audioTracks
import app.hearthflix.firetv.data.playback.subtitleTracks
import app.hearthflix.firetv.data.playback.trackName
import app.hearthflix.firetv.data.playback.versions
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import kotlinx.coroutines.launch

// The parts of a title's page around the summary and the episodes.

@Composable
internal fun SectionTitle(text: String) = BasicText(
    text, Modifier.padding(horizontal = Gutter).padding(top = 22.css, bottom = 2.css), style = sfText(26.cssText, 700),
)

/** A row of cards under a heading. */
@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.cardRow(id: String, title: String, content: LazyListScope.() -> Unit) = item(key = id) {
    Column {
        SectionTitle(title)
        CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
            LazyRow(
                Modifier.fillMaxWidth().horizontalFocusStop(),
                contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 16.css, bottom = 18.css),
                horizontalArrangement = Arrangement.spacedBy(18.css),
                content = content,
            )
        }
    }
}

// Credits

/** "Genres: Drama, Comedy", where each name opens a list of titles. */
@Composable
internal fun LinkLine(label: String, links: List<Pair<String, () -> Unit>>) {
    if (links.isEmpty()) return
    Row(Modifier.horizontalFocusStop(), verticalAlignment = Alignment.Top) {
        BasicText("$label:", Modifier.padding(top = 3.css, end = 3.css), style = sfText(14.cssText, color = Text3, lineHeight = 20.cssText))
        FlowRow {
            links.forEachIndexed { index, (name, open) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InlineLink(name, open)
                    if (index < links.lastIndex) BasicText(",", style = sfText(14.cssText, color = Text3))
                }
            }
        }
    }
}

@Composable
private fun InlineLink(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicText(
        text,
        Modifier
            .remembersFocus()
            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(5.css))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 5.css, vertical = 3.css),
        style = sfText(14.cssText, if (focused) 600 else 500, if (focused) Color(0xFF0B0B0B) else Sf.white(0.9f), lineHeight = 20.cssText),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

internal fun LazyListScope.castRow(people: List<Person>, controller: BrowseController) {
    if (people.isEmpty()) return
    cardRow("cast", "Cast & Crew") {
        items(people, key = { "${it.type}-${it.id ?: it.name}" }) { person ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Column(
                Modifier.width(140.css).remembersFocus()
                    .clickable(interaction, indication = null, role = Role.Button) { controller.openPerson(person) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.focusOutline(focused, 60.css)) { Face(person.image, 120) }
                BasicText(
                    person.name, Modifier.padding(top = 14.css),
                    style = sfText(15.cssText, 700, if (focused) Color.White else Sf.white(0.85f)).copy(textAlign = TextAlign.Center),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val role = if (person.type == "Director") "Director" else person.role.orEmpty()
                if (role.isNotBlank()) BasicText(
                    role, Modifier.padding(top = 3.css), style = sfText(13.5.cssText, color = Text2).copy(textAlign = TextAlign.Center),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// Choices before playing

internal enum class TrackMenu { Version, Audio, Subtitles }

/** Version, audio and subtitles. Sits beside the summary so the summary keeps its height. */
@Composable
internal fun TrackPickers(target: MediaItem, plan: PlannedTracks, forSeries: Boolean, modifier: Modifier, onOpen: (TrackMenu) -> Unit) {
    val versions = target.versions
    Column(modifier.width(430.css), verticalArrangement = Arrangement.spacedBy(8.css)) {
        if (forSeries) BasicText(
            "FOR ${target.episodeCode ?: "NEXT EPISODE"}", Modifier.padding(start = 4.css),
            style = sfText(12.cssText, 700, Text2, letterSpacing = 2.cssText),
        )
        if (versions.size > 1) TrackPicker("Version", plan.source.versionName(versions.indexOf(plan.source))) { onOpen(TrackMenu.Version) }
        plan.audio?.let { TrackPicker("Audio", it.trackName) { onOpen(TrackMenu.Audio) } }
        if (plan.source.subtitleTracks.isNotEmpty()) {
            TrackPicker("Subtitles", plan.subtitle?.trackName ?: "Off") { onOpen(TrackMenu.Subtitles) }
        }
    }
}

@Composable
private fun TrackPicker(label: String, value: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) Color(0xFF0B0B0B) else Color.White
    Row(
        Modifier.fillMaxWidth().remembersFocus()
            .background(if (focused) Color.White else Color(0xB32A2A2E), RoundedCornerShape(6.css))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(46.css).padding(horizontal = 16.css),
        horizontalArrangement = Arrangement.spacedBy(12.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, Modifier.width(84.css), style = sfText(15.cssText, 600, ink.copy(alpha = 0.65f)), maxLines = 1)
        BasicText(value, Modifier.weight(1f), style = sfText(15.5.cssText, 600, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        SfIcon(SfIcons.ChevronDown, 18.css, ink)
    }
}

@Composable
internal fun TrackChooser(menu: TrackMenu, details: DetailsState, target: MediaItem, plan: PlannedTracks, controller: BrowseController, close: () -> Unit) {
    fun pick(change: (PlayChoice) -> PlayChoice) {
        controller.choose(details, target, change)
        close()
    }
    when (menu) {
        TrackMenu.Version -> {
            val versions = target.versions
            ChoicePanel(
                "Version", versions.mapIndexed { i, source -> source.versionLabel(i) }, versions.indexOf(plan.source),
                // Track numbers differ between files, so a new version starts with its own defaults.
                onChoose = { i -> pick { PlayChoice(target.id, sourceId = versions[i].id) } }, onClose = close, width = 680,
            )
        }
        TrackMenu.Audio -> {
            val tracks = plan.source.audioTracks
            ChoicePanel(
                "Audio", tracks.map { it.trackName }, tracks.indexOfFirst { it.index == plan.audioIndex },
                onChoose = { i -> pick { it.copy(audioIndex = tracks[i].index) } }, onClose = close, width = 680,
            )
        }
        TrackMenu.Subtitles -> {
            val tracks = plan.source.subtitleTracks
            val indexes = listOf(SUBTITLES_OFF) + tracks.map { it.index }
            ChoicePanel(
                "Subtitles", listOf("Off") + tracks.map { it.trackName }, indexes.indexOf(plan.subtitleIndex),
                onChoose = { i -> pick { it.copy(subtitleIndex = indexes[i]) } }, onClose = close, width = 680,
            )
        }
    }
}

// More and media info

@Composable
internal fun MoreActions(sheet: Sheet.More, controller: BrowseController, close: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusWhenReady() }
    val playlist = controller.hasPlaylists && sheet.item.canJoinPlaylist
    Panel(460) {
        BasicText(
            sheet.item.name, Modifier.padding(14.css), style = sfText(20.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (playlist) MenuItem("Add to Playlist", SfIcons.Playlist, Modifier.focusRequester(first)) { controller.addToPlaylist(sheet.item) }
        val recommend = controller.household.canRecommend(sheet.item)
        if (recommend) MenuItem("Recommend to Profile", SfIcons.Send, Modifier.focusIf(first, !playlist)) { controller.household.recommend(sheet.item) }
        sheet.target?.let { target ->
            val label = if (target.isEpisode && sheet.item.isSeries) "Media Info (${target.episodeCode ?: target.name})" else "Media Info"
            MenuItem(label, SfIcons.Info, Modifier.focusIf(first, !playlist && !recommend)) {
                close()
                controller.openMediaInfo(target)
            }
        }
    }
}

@Composable
internal fun MediaInfoPanel(sheet: Sheet.MediaInfo, close: () -> Unit) {
    val versions = sheet.item.versions
    val source = versions.firstOrNull { sheet.sourceId != null && it.id == sheet.sourceId } ?: versions.firstOrNull()
    val sections = remember(sheet) { mediaInfo(sheet.item, source, sheet.showPath) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Panel(860) {
        Column(
            Modifier.onKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionDown -> 260f
                    Key.DirectionUp -> -260f
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) scope.launch { list.animateScrollBy(by) }
                true
            }.padding(14.css),
            verticalArrangement = Arrangement.spacedBy(14.css),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.css)) {
                BasicText("Media Info", style = sfText(26.cssText, 700))
                val about = listOfNotNull(
                    sheet.item.seriesName, sheet.item.name,
                    source?.takeIf { versions.size > 1 }?.versionName(versions.indexOf(source)),
                )
                BasicText(about.joinToString(" · "), style = sfText(15.cssText, color = Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (sections.isEmpty()) BasicText("No media stream information available.", style = sfText(16.cssText, color = Text2))
            else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 500.css), list, verticalArrangement = Arrangement.spacedBy(16.css)) {
                items(sections) { section ->
                    Column(
                        Modifier.fillMaxWidth().background(Sf.white(0.05f), RoundedCornerShape(10.css)).padding(16.css),
                        verticalArrangement = Arrangement.spacedBy(7.css),
                    ) {
                        BasicText(section.title.uppercase(), style = sfText(13.cssText, 800, Sf.Red, letterSpacing = 1.cssText))
                        section.rows.forEach { (name, value) ->
                            Row(horizontalArrangement = Arrangement.spacedBy(16.css)) {
                                BasicText(name, Modifier.width(160.css), style = sfText(15.5.cssText, 500, Text2))
                                BasicText(value, style = sfText(15.5.cssText, 500))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    if (list.canScrollForward || list.canScrollBackward) "Use up and down to scroll" else "",
                    style = sfText(14.cssText, color = Text3),
                )
                ActionButton("Close", null, close, Modifier.focusRequester(focus), primary = true, height = 48.css)
            }
        }
    }
}

// Rows under the summary

internal fun LazyListScope.partsRow(film: MediaItem, later: List<MediaItem>, controller: BrowseController) {
    if (later.isEmpty()) return
    cardRow("parts", "Parts") {
        itemsIndexed(listOf(film) + later, key = { _, part -> part.key }) { index, part ->
            val card = part.copy(name = "Part ${index + 1}", type = "Video", seriesName = null)
            val shown = if (card.wideImage() != null) card else film.copy(name = card.name, type = "Video", seriesName = null)
            WideCard(
                shown, CardInfo(part.userData, noActions = true), { controller.play(film, part = index) },
                subtitle = listOfNotNull("${index + 1} of ${later.size + 1}", formatRuntime(part.runTimeTicks)).joinToString(" · "),
                playable = true,
            )
        }
    }
}

internal fun LazyListScope.extrasRow(extras: List<MediaItem>, controller: BrowseController) {
    if (extras.isEmpty()) return
    cardRow("extras", "Extras") {
        items(extras, key = { it.key }) { extra ->
            WideCard(
                extra.copy(seriesName = null), CardInfo(extra.userData, noActions = true),
                { controller.play(extra, fromStart = true) }, subtitle = extra.extraSubtitle, playable = true,
            )
        }
    }
}

private val SoonRed = Color(0xFFFF4B55)

internal fun LazyListScope.upcomingRow(entries: List<UpcomingEpisode>, controller: BrowseController) {
    if (entries.isEmpty()) return
    cardRow("upcoming", "Coming Soon") {
        items(entries, key = { it.episode.key }) { entry ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val shape = RoundedCornerShape(12.css)
            Row(
                Modifier.size(400.css, 124.css).remembersFocus().focusOutline(focused, 12.css)
                    .background(Sf.white(if (focused) 0.12f else 0.05f), shape)
                    .border(1.css, Sf.white(if (focused) 0.22f else 0.1f), shape)
                    .clickable(interaction, indication = null, role = Role.Button) { controller.showSheet(Sheet.Upcoming(entry)) }
                    .padding(14.css),
                horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically,
            ) {
                val tile = RoundedCornerShape(10.css)
                Column(
                    Modifier.size(76.css, 96.css).background(Sf.Red.copy(alpha = 0.18f), tile).border(1.css, Sf.Red.copy(alpha = 0.45f), tile),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    BasicText(entry.date?.monthName ?: "TBA", style = sfText(14.cssText, 800, SoonRed, letterSpacing = 0.8.cssText))
                    BasicText(entry.date?.day?.toString() ?: "—", style = sfText(32.cssText, 800))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.css)) {
                    BasicText(
                        listOfNotNull(entry.episode.episodeCode, entry.episode.name.ifEmpty { null }).joinToString(" · "),
                        style = sfText(17.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(entry.airDate(), style = sfText(15.cssText, color = Text2), maxLines = 1)
                    entry.countdown?.let { BasicText(it, style = sfText(15.cssText, 700, SoonRed), maxLines = 1) }
                }
            }
        }
    }
}

@Composable
internal fun UpcomingDetails(entry: UpcomingEpisode, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Panel(640) {
        Column(Modifier.padding(16.css), verticalArrangement = Arrangement.spacedBy(12.css)) {
            BasicText("COMING SOON", style = sfText(12.cssText, 800, Sf.Red, letterSpacing = 1.5.cssText))
            BasicText(
                listOfNotNull(entry.episode.episodeCode, entry.episode.name).joinToString(" · "),
                style = sfText(26.cssText, 700), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.css), verticalAlignment = Alignment.CenterVertically) {
                BasicText(entry.airDate(), style = sfText(16.cssText, 500, Text2))
                entry.countdown?.let { Tag(it, 13.0, color = SoonRed, fill = Sf.Red.copy(alpha = 0.15f), line = Sf.Red.copy(alpha = 0.5f)) }
            }
            BasicText(
                entry.episode.overview?.ifBlank { null } ?: "There's no description for this episode yet.",
                style = sfText(16.cssText, color = Text2, lineHeight = 23.cssText), maxLines = 8, overflow = TextOverflow.Ellipsis,
            )
            ActionButton("Close", null, close, Modifier.padding(top = 6.css).focusRequester(focus), primary = true, height = 48.css)
        }
    }
}

// Collections

internal fun LazyListScope.collection(
    items: List<MediaItem>,
    rich: Boolean,
    timeline: Boolean,
    sort: CollectionSort,
    state: BrowseState,
    controller: BrowseController,
    onTimeline: (Boolean) -> Unit,
    onSort: (CollectionSort) -> Unit,
) {
    if (items.isEmpty()) return
    val sorted = sort.apply(items)
    if (!rich) {
        item(key = "collection") { Box(Modifier.padding(bottom = 14.css)) { SectionTitle("Collection (${items.size})") } }
    } else {
        val progress = collectionProgress(items)
        item(key = "collection") {
            Column(Modifier.padding(top = 14.css, bottom = 18.css), verticalArrangement = Arrangement.spacedBy(8.css)) {
                Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(6.css)) {
                    BasicText("Franchise Collection (${items.size})", style = sfText(26.cssText, 700))
                    BasicText(progress.summary, style = sfText(16.cssText, 500, Text2))
                }
                ChipRow {
                    item(key = "timeline") { Chip("Timeline", active = timeline) { onTimeline(true) } }
                    item(key = "posters") { Chip("Posters", active = !timeline) { onTimeline(false) } }
                    item(key = "gap") { Box(Modifier.padding(horizontal = 8.css).size(1.css, 28.css).background(Sf.white(0.2f))) }
                    items(CollectionSort.entries, key = { it.name }) { option -> Chip(option.label, active = option == sort) { onSort(option) } }
                }
                Box(
                    Modifier.padding(horizontal = Gutter).padding(top = 4.css).fillMaxWidth().height(6.css)
                        .clip(RoundedCornerShape(50)).background(Sf.white(0.12f)),
                ) {
                    Box(
                        Modifier.fillMaxWidth(progress.percent / 100f).height(6.css).clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(Sf.Red, Watched))),
                    )
                }
            }
        }
        if (timeline) {
            itemsIndexed(sorted, key = { _, it -> "timeline-${it.key}" }, contentType = { _, _ -> "timeline" }) { index, entry ->
                TimelineRow(index + 1, entry, entry.key == progress.nextUnwatched?.key, controller)
            }
            return
        }
    }
    items(sorted.chunked(GRID_COLUMNS), key = { "collection-${it.first().key}" }, contentType = { "posters" }) { line ->
        PosterLine(line, state) { controller.openDetails(it) }
    }
}

@Composable
private fun TimelineRow(number: Int, entry: MediaItem, next: Boolean, controller: BrowseController) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Gutter - 14.css, vertical = 4.css).horizontalFocusStop(),
    horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.css)
    val played = entry.userData.played
    Row(
        Modifier.weight(1f).remembersFocus()
            .background(if (focused) Sf.white(0.12f) else if (next) Sf.Red.copy(alpha = 0.1f) else Color.Transparent, shape)
            .border(3.css, if (focused) Color.White else Color.Transparent, shape)
            .drawBehind { if (next && !focused) drawRect(Sf.Red, size = size.copy(width = 3.css.toPx())) }
            .onHold { controller.showSheet(Sheet.Actions(entry, inResume = false)) }
            .clickable(interaction, indication = null, role = Role.Button) {
                if (entry.isSeries) controller.openDetails(entry) else controller.play(entry)
            }
            .padding(14.css),
        horizontalArrangement = Arrangement.spacedBy(22.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("#$number", Modifier.width(48.css), style = sfText(22.cssText, 700, Text3).copy(textAlign = TextAlign.Center), maxLines = 1)
        Box(Modifier.size(240.css, 135.css).clip(RoundedCornerShape(8.css)).background(Color(0xFF26262B))) {
            Artwork(entry.wideImage(), 400, Modifier.fillMaxSize())
            if (!played && entry.progress > 0f) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.css).progressBar(entry.progress))
            }
            WatchedMark(entry.userData, Modifier.align(Alignment.TopEnd).padding(7.css))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.css)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.css), verticalAlignment = Alignment.CenterVertically) {
                BasicText(entry.name, Modifier.weight(1f, fill = false), style = sfText(19.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (next) Tag("NEXT UNWATCHED", 11.5, fill = Sf.Red, line = Sf.Red)
            }
            RatingLine(entry, 15.0)
            if (!entry.overview.isNullOrBlank()) BasicText(
                entry.overview, Modifier.widthIn(max = 760.css),
                style = sfText(15.5.cssText, color = Text2, lineHeight = 23.cssText), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    RoundButton(SfIcons.Info, "More info", { controller.openDetails(entry) }, size = 44.css, tint = Text2)
    RoundButton(
        SfIcons.Check, if (played) "Mark as unwatched" else "Mark as watched", { controller.togglePlayed(entry) },
        size = 44.css, tint = if (played) Watched else Text3,
    )
}
