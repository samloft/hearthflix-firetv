package app.hearthflix.firetv.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.discovery.CollectionSort
import app.hearthflix.firetv.data.discovery.HomeContent
import app.hearthflix.firetv.data.discovery.canResume
import app.hearthflix.firetv.data.discovery.cast
import app.hearthflix.firetv.data.discovery.collectionProgress
import app.hearthflix.firetv.data.discovery.detailBadges
import app.hearthflix.firetv.data.discovery.directors
import app.hearthflix.firetv.data.discovery.episodeCode
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.logoImage
import app.hearthflix.firetv.data.discovery.nextEpisode
import app.hearthflix.firetv.data.discovery.progress
import app.hearthflix.firetv.data.discovery.stillImage
import app.hearthflix.firetv.data.discovery.timeLeft
import app.hearthflix.firetv.data.discovery.typeName
import app.hearthflix.firetv.data.discovery.upcomingFor
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import kotlinx.coroutines.launch

/** Short of the full 810, so the top of the next section shows that there is more below. */
private const val TOP_HEIGHT = 744

/**
 * A title's own page. StreamFlix shows this as a window over the page; this fills the screen instead,
 * laid out like a TV streaming app, because the owner asked for that.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DetailsPage(
    details: DetailsState,
    state: BrowseState,
    controller: BrowseController,
    /** True while another title's page is open on top. */
    covered: Boolean,
    onShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var choosingSeason by remember { mutableStateOf(false) }
    var trackMenu by remember { mutableStateOf<TrackMenu?>(null) }
    var timeline by remember { mutableStateOf(true) }
    var sort by remember { mutableStateOf(CollectionSort.Release) }
    val memory = remember { FocusMemory() }
    val playFocus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    val appear = remember { Animatable(0f) }
    val list = rememberLazyListState()
    val scroll = remember(list) { PageScroll(list) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = !covered, onBack = controller::closeDetails)
    LaunchedEffect(Unit) { playFocus.focusWhenReady() }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(240, easing = Sf.Ease))
        onShown()
    }
    memory.ReturnWhenUncovered(covered || choosingSeason || trackMenu != null, playFocus)

    val item = details.item.let { it.copy(userData = state.userData(it)) }
    val seasons = remember(details.episodes) { seasonsOf(details.episodes) }
    val season = currentSeason(details, state)
    val episodes = seasons[season].orEmpty().map { it.copy(userData = state.userData(it)) }
    val collection = details.collection.map { it.copy(userData = state.userData(it)) }
    val rich = state.content?.config?.enableCollectionShowcase != false
    val upcoming = remember(details.upcoming, details.episodes) { upcomingFor(details.item.id, details.upcoming, details.episodes) }
    // The file whose tracks can be chosen: this title, or the episode a series would play.
    val tracked = when {
        item.isSeries -> nextEpisode(details.episodes.map { it.copy(userData = state.userData(it)) })
            ?.let { next -> details.upNext?.takeIf { it.key == next.key } }
        item.isCollection -> null
        else -> details.full
    }
    val plan = tracked?.let { controller.plannedTracks(details, it) }
    val shown = if (plan != null && !item.isSeries && item.mediaSources.size > 1) {
        item.copy(mediaStreams = plan.source.mediaStreams, runTimeTicks = plan.source.runTimeTicks ?: item.runTimeTicks)
    } else item
    // Where the Episodes button goes: this episode, or the one that would play next.
    val startAt = maxOf(0, episodes.indexOfFirst { it.key == (if (item.isEpisode) item.key else nextEpisode(episodes)?.key) })

    Box(modifier.fillMaxSize().graphicsLayer { alpha = appear.value }.background(Sf.Background).focusTrap()) {
        // Set to the right, so the text never sits on somebody's face.
        Box(Modifier.align(Alignment.TopEnd).size(1180.css, 664.css)) {
            Artwork(item.wideImage(), 1920, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().artworkFade())
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                // Fade the artwork out as the page scrolls, so the text below stays readable.
                val scrolled = if (list.firstVisibleItemIndex > 0) 1f else list.firstVisibleItemScrollOffset / (size.height * 0.5f)
                drawRect(Sf.Background, alpha = 0.92f * scrolled.coerceIn(0f, 1f))
            },
        )
        CompositionLocalProvider(LocalFocusMemory provides memory, LocalBringIntoViewSpec provides scroll) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 60.css)) {
                item(key = "top") {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = TOP_HEIGHT.css).onFocusChanged { scroll.topFocused = it.hasFocus },
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        if (tracked != null && plan != null) TrackPickers(
                            tracked, plan, item.isSeries, Modifier.align(Alignment.BottomEnd).padding(end = Gutter, bottom = 20.css),
                        ) { trackMenu = it }
                        Summary(shown, details, state, controller, playFocus, hasEpisodes = episodes.isNotEmpty()) {
                            scope.launch {
                                list.animateScrollToItem(EPISODES_INDEX + (if (details.error != null) 1 else 0) + startAt)
                                episodeFocus.focusWhenReady()
                            }
                        }
                    }
                }
                details.error?.let { message ->
                    item(key = "error") {
                        Row(
                            Modifier.padding(horizontal = Gutter, vertical = 12.css),
                            horizontalArrangement = Arrangement.spacedBy(16.css),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SfButton("Try again", controller::retryDetails, icon = SfIcons.Refresh)
                            ErrorBox(message, Modifier.widthIn(max = 700.css))
                        }
                    }
                }
                if (details.loading) item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(24.css), contentAlignment = Alignment.Center) {
                        Spinner(34.css, color = Sf.Red)
                    }
                }
                if (season != null && episodes.isNotEmpty()) {
                    item(key = "episodes") {
                        EpisodesHeader(season, episodes, seasons.size > 1, controller) { choosingSeason = true }
                    }
                    itemsIndexed(episodes, key = { _, it -> "episode-${it.key}" }, contentType = { _, _ -> "episode" }) { index, episode ->
                        EpisodeRow(
                            episode,
                            current = episode.key == item.key,
                            modifier = if (index == startAt) Modifier.focusRequester(episodeFocus) else Modifier,
                            onOpen = { controller.play(episode) },
                            onHold = { controller.showSheet(Sheet.Actions(episode, inResume = false, onPage = true)) },
                            onToggleWatched = {
                                // Otherwise finishing a season would switch to the next one under the remote.
                                controller.chooseSeason(season)
                                controller.togglePlayed(episode)
                            },
                        )
                    }
                }
                upcomingRow(upcoming, controller)
                partsRow(item, details.laterParts, controller)
                collection(collection, rich, timeline, sort, state, controller, { timeline = it }, { sort = it })
                extrasRow(details.extras, controller)
                castRow(item.cast + item.directors, controller)
                similar(details.similar, state, controller)
            }
        }

        if (choosingSeason) ChoicePanel(
            title = "Choose a season",
            options = seasons.map { (number, all) -> seasonLabel(number, all.size) },
            selected = seasons.keys.indexOf(season),
            onChoose = {
                controller.chooseSeason(seasons.keys.elementAt(it))
                choosingSeason = false
            },
            onClose = { choosingSeason = false },
        )
        val menu = trackMenu
        if (menu != null && tracked != null && plan != null) TrackChooser(menu, details, tracked, plan, controller) { trackMenu = null }
    }
}

/** The first episode's place in the list: after the summary and the Episodes heading. */
private const val EPISODES_INDEX = 2

/** Blends the artwork's left and bottom edges into the page. */
private fun Modifier.artworkFade() = drawWithCache {
    val edge = Sf.Background
    val left = Brush.horizontalGradient(
        0f to edge, 0.12f to edge.copy(alpha = 0.9f), 0.36f to edge.copy(alpha = 0.5f), 0.6f to edge.copy(alpha = 0f),
    )
    val bottom = Brush.verticalGradient(0.5f to edge.copy(alpha = 0f), 0.82f to edge.copy(alpha = 0.7f), 1f to edge)
    onDrawBehind {
        drawRect(left)
        drawRect(bottom)
    }
}

/** Seasons in order, with specials last. */
private fun seasonsOf(episodes: List<MediaItem>): Map<Int, List<MediaItem>> =
    episodes.groupBy { it.seasonNumber ?: 1 }.toSortedMap(compareBy { if (it == 0) Int.MAX_VALUE else it })

private fun seasonLabel(number: Int, count: Int): String =
    (if (number == 0) "Specials" else "Season $number") + " ($count ${if (count == 1) "Episode" else "Episodes"})"

private fun currentSeason(details: DetailsState, state: BrowseState): Int? = details.season
    ?: details.item.seasonNumber?.takeIf { details.item.isEpisode }
    ?: nextEpisode(details.episodes.map { it.copy(userData = state.userData(it)) })?.let { it.seasonNumber ?: 1 }

@Composable
private fun Summary(
    item: MediaItem,
    details: DetailsState,
    state: BrowseState,
    controller: BrowseController,
    playFocus: FocusRequester,
    hasEpisodes: Boolean,
    onEpisodes: () -> Unit,
) = Column(
    Modifier.padding(start = Gutter, top = 48.css, bottom = 20.css).width(640.css),
    verticalArrangement = Arrangement.spacedBy(13.css),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.css), verticalAlignment = Alignment.CenterVertically) {
        BasicText(item.typeName.uppercase(), style = sfText(13.cssText, 700, Text2, letterSpacing = 3.8.cssText))
        if (details.fromSurprise) Tag("SURPRISE PICK")
        state.content?.rankOf(item)?.let {
            Tag("TOP 10", fill = Sf.Red, line = Sf.Red)
            BasicText("#$it Today", style = sfText(13.5.cssText, 700))
        }
    }
    val logo = item.logoImage()
    if (logo != null) {
        Artwork(logo, 800, Modifier.widthIn(max = 460.css).height(124.css), ContentScale.Fit, Alignment.BottomStart)
    } else {
        BasicText(
            item.seriesName?.takeIf { item.isEpisode } ?: item.name,
            style = sfText(54.cssText, 900, letterSpacing = (-1.2).cssText, lineHeight = 58.cssText),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
    if (item.isEpisode) BasicText(
        listOfNotNull(
            item.seasonNumber?.let { "Season $it" },
            item.episodeNumber?.let { "Episode $it — ${item.name}" } ?: item.name,
        ).joinToString(" • "),
        style = sfText(19.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    RatingLine(item, 16.5)
    val badges = if (state.content?.config?.enableRichDetailBadges == false) emptyList() else item.detailBadges()
    if (badges.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(7.css)) { badges.forEach { Tag(it, 11.5) } }
    item.taglines.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
        BasicText(it, style = sfText(17.cssText, 600, Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (!item.overview.isNullOrBlank()) BasicText(
        item.overview, style = sfText(17.cssText, color = Sf.white(0.88f), lineHeight = 25.cssText),
        maxLines = 4, overflow = TextOverflow.Ellipsis,
    )
    Column {
        LinkLine("Cast", item.cast.take(4).map { person -> person.name to { controller.openPerson(person) } })
        val genres = HomeContent.genresFor(item.genres, state.content?.isKids == true)
        LinkLine("Genres", genres.take(4).map { genre -> genre to { controller.openGenreLink(genre) } })
        LinkLine("Director", item.directors.take(2).map { person -> person.name to { controller.openPerson(person) } })
        Fact("Studio", item.studios.take(2).map { it.name })
    }

    // A series plays whichever episode comes next.
    val next = if (item.isSeries) nextEpisode(details.episodes.map { it.copy(userData = state.userData(it)) }) else null
    val showcase = if (item.isCollection && details.collection.isNotEmpty()) {
        collectionProgress(details.collection.map { it.copy(userData = state.userData(it)) })
    } else null
    val target = next ?: showcase?.target ?: item
    target.timeLeft?.let {
        Row(horizontalArrangement = Arrangement.spacedBy(12.css), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(340.css, 4.css).progressBar(target.progress))
            BasicText(it, style = sfText(14.cssText, color = Text2))
        }
    }
    val listed = item.userData.isFavorite
    val verb = if (target.canResume) "Resume" else "Play"
    val actions = listOfNotNull(
        PageAction(showcase?.playLabel ?: listOfNotNull(verb, next?.episodeCode).joinToString(" "), SfIcons.Play) { controller.play(target) },
        PageAction("Play from Beginning", SfIcons.Restart) { controller.play(target, fromStart = true) }.takeIf { target.canResume },
        PageAction("Episodes", SfIcons.ChevronDown, onEpisodes).takeIf { hasEpisodes },
        PageAction("Trailer", SfIcons.Film) { controller.playTrailer(details.trailer) }.takeIf { details.trailer.ok },
        PageAction(if (listed) "Remove from My List" else "Add to My List", if (listed) SfIcons.Check else SfIcons.Plus) {
            controller.toggleFavorite(item)
        },
        PageAction(if (item.userData.played) "Mark as Unwatched" else "Mark as Watched", SfIcons.Eye) {
            controller.togglePlayed(item)
        }.takeIf { !item.isCollection },
        PageAction("Shuffle", SfIcons.Shuffle) { controller.shuffle(details) }
            .takeIf { (item.isSeries && details.episodes.size > 1) || details.collection.count { !it.isSeries } > 1 },
        PageAction("Pick Another", SfIcons.Shuffle) {
            controller.closeDetails()
            controller.surprise()
        }.takeIf { details.fromSurprise },
        PageAction("More", SfIcons.More) {
            controller.showSheet(Sheet.More(item, target.takeIf { !it.isSeries }))
        }.takeIf { !item.isCollection && (controller.hasPlaylists || !target.isSeries || controller.household.canRecommend(item)) },
    )
    Column(verticalArrangement = Arrangement.spacedBy(7.css)) {
        // Keyed by position, so a button keeps the focus when its label changes or a trailer turns up.
        actions.chunked(2).forEachIndexed { line, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.css)) {
                pair.forEachIndexed { side, action ->
                    PageButton(
                        action.text, action.icon,
                        Modifier.width(300.css).then(if (line == 0 && side == 0) Modifier.focusRequester(playFocus) else Modifier),
                        action.onClick,
                    )
                }
            }
        }
    }
}

private class PageAction(val text: String, val icon: ImageVector, val onClick: () -> Unit)

/** A choice that turns white when focused. */
@Composable
private fun PageButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val color = if (focused) Color(0xFF0B0B0B) else Color.White
    Row(
        modifier
            .remembersFocus()
            .background(if (focused) Color.White else Color(0x8C2A2A2E), RoundedCornerShape(6.css))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(46.css)
            .padding(horizontal = 18.css),
        horizontalArrangement = Arrangement.spacedBy(14.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(icon, 21.css, color)
        BasicText(text, style = sfText(17.cssText, 700, color), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Fact(label: String, values: List<String>) {
    if (values.isEmpty()) return
    BasicText(
        buildAnnotatedString {
            withStyle(SpanStyle(color = Text3)) { append("$label: ") }
            append(values.joinToString(", "))
        },
        Modifier.padding(vertical = 3.css),
        style = sfText(14.cssText, color = Sf.white(0.86f), lineHeight = 20.cssText),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun EpisodesHeader(
    season: Int,
    episodes: List<MediaItem>,
    hasMoreSeasons: Boolean,
    controller: BrowseController,
    onChooseSeason: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 14.css, bottom = 14.css).horizontalFocusStop(),
    horizontalArrangement = Arrangement.spacedBy(16.css),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText("Episodes", style = sfText(26.cssText, 700))
    val label = seasonLabel(season, episodes.size)
    if (hasMoreSeasons) ActionButton(label, SfIcons.ChevronDown, onChooseSeason, height = 44.css)
    else BasicText(label, style = sfText(16.cssText, 600, Text2))
    val allWatched = episodes.all { it.userData.played }
    ActionButton(
        if (allWatched) "Mark Season Unwatched" else "Mark Season Watched", SfIcons.Eye,
        {
            controller.chooseSeason(season)
            controller.setSeasonPlayed(episodes, !allWatched)
        },
        height = 44.css,
    )
}

@Composable
private fun EpisodeRow(
    episode: MediaItem,
    current: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
    onHold: () -> Unit,
    onToggleWatched: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Gutter - 14.css, vertical = 4.css).horizontalFocusStop(),
    horizontalArrangement = Arrangement.spacedBy(20.css),
    verticalAlignment = Alignment.CenterVertically,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.css)
    val played = episode.userData.played
    Row(
        modifier
            .weight(1f)
            .remembersFocus()
            .background(if (focused) Sf.white(0.12f) else if (current) Sf.Red.copy(alpha = 0.12f) else Color.Transparent, shape)
            .border(3.css, if (focused) Color.White else Color.Transparent, shape)
            .drawBehind { if (current && !focused) drawRect(Sf.Red, size = size.copy(width = 3.css.toPx())) }
            .onHold(onHold)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onOpen)
            .padding(14.css),
        horizontalArrangement = Arrangement.spacedBy(24.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(240.css, 135.css).clip(RoundedCornerShape(8.css)).background(Color(0xFF26262B))) {
            Artwork(episode.stillImage(), 400, Modifier.fillMaxSize())
            if (!played && episode.progress > 0f) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.css).progressBar(episode.progress))
            }
            WatchedMark(episode.userData, Modifier.align(Alignment.TopEnd).padding(7.css))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.css)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    listOfNotNull(episode.episodeNumber?.let { "$it." }, episode.name).joinToString(" "),
                    Modifier.weight(1f, fill = false), style = sfText(19.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                formatRuntime(episode.runTimeTicks)?.let { BasicText(it, style = sfText(15.cssText, color = Text2)) }
            }
            if (!episode.overview.isNullOrBlank()) BasicText(
                episode.overview, Modifier.widthIn(max = 800.css),
                style = sfText(15.5.cssText, color = Text2, lineHeight = 23.cssText),
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    RoundButton(
        SfIcons.Check, if (played) "Mark as unwatched" else "Mark as watched", onToggleWatched,
        size = 44.css, tint = if (played) Watched else Text3,
    )
}

private fun LazyListScope.similar(items: List<MediaItem>, state: BrowseState, controller: BrowseController) {
    if (items.isEmpty()) return
    cardRow("similar", "More Like This") {
        items(items, key = { it.key }) { PosterCard(it, state.cardInfo(it), { controller.openDetails(it) }) }
    }
}
