package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.api.Recommendation
import app.hearthflix.firetv.data.discovery.requestKey
import app.hearthflix.firetv.data.discovery.HotTab
import androidx.compose.ui.graphics.vector.ImageVector
import app.hearthflix.firetv.data.discovery.PagedItems
import app.hearthflix.firetv.data.discovery.MyListFilter
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.discovery.HomeRow
import app.hearthflix.firetv.data.discovery.ImageRef
import app.hearthflix.firetv.data.discovery.KidsWorld
import app.hearthflix.firetv.data.discovery.RowStyle
import app.hearthflix.firetv.data.discovery.BadgeLook
import app.hearthflix.firetv.data.discovery.upcomingSubtitle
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
import kotlinx.coroutines.launch

internal const val GRID_COLUMNS = 6
internal val GridCardWidth: Dp = ((1440 - 144 - 18 * (GRID_COLUMNS - 1)) / GRID_COLUMNS).css
private val LinkBlue = Color(0xFF54B9C5)

@Composable
fun BrowseScreen(
    brandName: String,
    profileName: String,
    profile: ProfileDto?,
    avatarUrl: String?,
    controller: BrowseController,
    imageUrl: (ImageRef, Int) -> String?,
    kids: Boolean,
    /** Whether leaving this Kids profile needs an adult. */
    kidsLocked: Boolean,
    onSwitchProfile: () -> Unit,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
    /** True while something is playing on top. */
    playing: Boolean,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val household by controller.household.state.collectAsStateWithLifecycle()
    val access = household.access
    LifecycleResumeEffect(controller) {
        controller.refreshIfStale()
        onPauseOrDispose { }
    }

    val memory = remember { FocusMemory() }
    var menuOpen by remember { mutableStateOf(false) }
    // The control under the profile button: the active navigation pill, or the search box.
    val belowBar = remember { FocusRequester() }
    val covered = playing || menuOpen || state.details.isNotEmpty() || state.sheet != null
    val actions = remember(controller) { { item: MediaItem, inResume: Boolean -> controller.showSheet(Sheet.Actions(item, inResume)) } }

    CompositionLocalProvider(LocalImageUrl provides imageUrl, LocalKids provides kids,
        LocalBadgeLook provides (state.content?.badgeLook ?: BadgeLook()),
        LocalCardActions provides actions,
    ) {
        Box(
            Modifier.fillMaxSize().background(Sf.Background).drawnIf(!playing)
                .then(if (kids) Modifier.kidsGlow() else Modifier),
        ) {
            // Pages hidden behind a full-screen one stay loaded but aren't drawn, which saves the TV's graphics chip work.
            var solidPages by remember { mutableIntStateOf(0) }
            val solid = minOf(solidPages, state.details.size)
            CompositionLocalProvider(LocalFocusMemory provides memory) {
                Box(Modifier.fillMaxSize().drawnIf(solid == 0 && !state.sheet.fillsScreen)) {
                    when {
                        state.content == null -> Opening(state.error, controller, onSwitchProfile)
                        state.search != null -> SearchPage(state, controller, belowBar)
                        else -> BrowsePage(state, household.unread, controller, covered, memory, belowBar)
                    }
                    if (state.content != null) TopBar(
                        brandName, profileName, profile, avatarUrl, belowBar, kids, kidsLocked, onExitKids = onSwitchProfile,
                        unread = household.unreadNotices,
                        onNotifications = if (access.notifications) controller.household::openNotifications else null,
                    ) { menuOpen = true }
                }
            }
            // Keep the last few open, so Back returns to the same place on the page before.
            val top = state.details.lastIndex
            state.details.forEachIndexed { index, details ->
                if (index < top - 2) return@forEachIndexed
                key(index, details.opened.key) {
                    DisposableEffect(Unit) { onDispose { solidPages = minOf(solidPages, index) } }
                    val hidden = playing || index < top || state.sheet != null
                    val shown = { solidPages = maxOf(solidPages, index + 1) }
                    val layer = Modifier.drawnIf(index >= solid - 1)
                    if (details.browser != null) LibraryBrowserPage(details.browser, state, controller, hidden, shown, layer)
                    else if (details.opened.isPlaylist) PlaylistPage(details, state, controller, hidden, shown, layer)
                    else DetailsPage(details, state, controller, hidden, shown, layer)
                }
            }
            if (menuOpen) AccountMenu(
                profileName, profile, avatarUrl, kids, kidsLocked,
                onSwitchProfile = onSwitchProfile,
                onSettings = { controller.openSettings(); menuOpen = false },
                onChangeServer = onChangeServer,
                onSignOut = onSignOut,
                onClose = { menuOpen = false },
                extras = remember(access) {
                    val h = controller.household
                    fun entry(on: Boolean, label: String, icon: ImageVector, open: () -> Unit) =
                        if (on) MenuEntry(label, icon) { open(); menuOpen = false } else null
                    listOfNotNull(
                        entry(access.seerr, "Media Requests", SfIcons.Download, h::openRequests),
                        entry(access.stats, "Watch Stats", SfIcons.Chart, h::openStats),
                        entry(access.quickConnect, "Quick Connect", SfIcons.Tv, h::openQuickConnect),
                        entry(access.profiles, if (access.admin) "Manage Profiles" else "Edit Profile", SfIcons.Users, h::openProfiles),
                        entry(access.guestPasses, "Guest Passes", SfIcons.Ticket, h::openGuestPasses),
                        entry(access.devices, "Signed-in Devices", SfIcons.Shield, h::openDevices),
                    )
                },
            )
            state.sheet?.let { SheetWindow(it, state, controller) }
            state.message?.let { Toast(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }

    memory.ReturnWhenUncovered(covered, belowBar)
}

private fun Modifier.drawnIf(visible: Boolean) = drawWithContent { if (visible) drawContent() }

@Composable
private fun Opening(error: String?, controller: BrowseController, onSwitchProfile: () -> Unit) {
    val focus = remember { FocusRequester() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (error == null) {
            Spinner(52.css, color = Sf.Red)
        } else {
            LaunchedEffect(Unit) { focus.focusWhenReady() }
            // A TV often starts before its Wi-Fi does, or before the server.
            LaunchedEffect(Unit) {
                while (true) {
                    delay(8000)
                    controller.reload(quietly = true)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.css)) {
                ErrorBox(error, Modifier.widthIn(max = 700.css))
                Row(horizontalArrangement = Arrangement.spacedBy(16.css)) {
                    SfButton("Try again", { controller.reload() }, Modifier.focusRequester(focus), icon = SfIcons.Refresh)
                    SfButton("Switch Profile", onSwitchProfile, icon = SfIcons.User)
                }
            }
        }
    }
}

/** One line of the page. Grids are split into lines so only visible posters are kept in memory. */
private sealed interface Block {
    val key: String

    data class Carousel(val row: HomeRow) : Block { override val key get() = row.id }
    data class GridTitle(val row: HomeRow) : Block { override val key get() = "${row.id}-title" }
    data class GridLine(val row: HomeRow, val number: Int, val items: List<MediaItem>) : Block {
        override val key get() = "${row.id}-$number"
    }
}

private fun blocksOf(rows: List<HomeRow>): List<Block> = rows.flatMap { row ->
    if (row.style != RowStyle.Grid) listOf(Block.Carousel(row))
    else listOf(Block.GridTitle(row)) + row.items.chunked(GRID_COLUMNS).mapIndexed { i, line -> Block.GridLine(row, i, line) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowsePage(
    state: BrowseState,
    recommended: List<Recommendation>,
    controller: BrowseController,
    covered: Boolean,
    memory: FocusMemory,
    pillFocus: FocusRequester,
) {
    val content = state.content ?: return
    val page = state.page?.takeIf { it.category == state.category }
    val tools = content.config.enableMyListTools
    val listTools = tools && page?.category == "mylist" && page.rows.isNotEmpty()
    val rows = remember(page, state.listFilter, if (listTools) state.changed else null) {
        val all = page?.rows.orEmpty()
        if (!listTools) all else all.map { row ->
            val kept = state.listFilter.apply(row.items, state::userData)
            row.copy(items = kept, count = kept.size)
        }
    }
    val blocks = remember(rows) { blocksOf(rows) }
    val hot = page?.category == "hot"
    val showSoon = hot && state.hotTab == HotTab.ComingSoon
    val source = state.gridSource?.takeIf { page != null }
    val list = rememberLazyListState()
    val scroll = remember(list) { PageScroll(list) }
    val scope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }
    var atTop by remember { mutableStateOf(true) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }

    fun goToTop() = scope.launch {
        list.scrollToItem(0)
        pillFocus.focusWhenReady()
    }
    BackHandler(enabled = !atTop || state.category != "all") {
        if (!atTop) goToTop() else controller.open("all")
    }

    // Start on the hero. After that, a new category puts focus on its navigation pill.
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(page?.category) {
        val category = page?.category ?: return@LaunchedEffect
        val first = shown == null
        if (shown == category) return@LaunchedEffect
        shown = category
        if (first && memory.last != null) {
            // Coming back from search.
            goToTop()
        } else {
            list.scrollToItem(0)
            if (!(first && page.hero.isNotEmpty() && playFocus.focusWhenReady())) pillFocus.focusWhenReady()
        }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides scroll) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 80.css)) {
            item(key = "top", contentType = "top") {
                Box(
                    Modifier.fillMaxWidth().onFocusChanged {
                        atTop = it.hasFocus
                        scroll.topFocused = it.hasFocus
                    },
                ) {
                    val slides = page?.hero.orEmpty()
                    if (slides.isNotEmpty()) Hero(
                        slides = slides,
                        intervalMs = content.heroIntervalMs,
                        paused = covered,
                        moving = atTop && resumed && !covered,
                        userData = state::userData,
                        rankOf = content::rankOf,
                        isNew = content::isRecentlyAdded,
                        playFocus = playFocus,
                        onPlay = { controller.play(it) },
                        onDetails = controller::openDetails,
                        onToggleList = controller::toggleFavorite,
                        previews = content.previews?.let { plan ->
                            HeroPreviews(
                                plan, active = atTop && resumed, sound = state.previewSound,
                                mayHave = controller::mayHavePreview, find = controller::preview, setSound = controller::setPreviewSound,
                                worked = controller::previewWorked,
                            )
                        },
                    )
                    SubNav(
                        pills = content.pills,
                        active = state.category,
                        activeFocus = pillFocus,
                        canSurprise = content.hub.allMovies.size + content.hub.allSeries.size >= 2,
                        onOpen = controller::open,
                        onSurprise = controller::surprise,
                        onSearch = controller::openSearch,
                        modifier = Modifier.padding(top = 84.css, bottom = 18.css),
                        onBrowse = source?.let { { controller.openBrowser(it.scope) } },
                    )
                }
            }

            if (state.category == "all" && content.worlds.isNotEmpty()) item(key = "worlds", contentType = "worlds") {
                val active = state.world.takeIf { it in content.worlds } ?: KidsWorld.All
                WorldStrip(content.worlds, active, controller::openWorld)
            }

            if (hot) item(key = "hot-tabs", contentType = "hot-tabs") { HotHeader(content, state, controller) }
            if (showSoon) comingSoon(state.soon, page?.calendar.orEmpty(), controller)

            when {
                showSoon -> Unit
                page != null && blocks.isEmpty() -> item(key = "empty") { EmptyPage(state.category, content.isKids) }
                page == null && state.error != null -> item(key = "error") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 120.css),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(22.css),
                    ) {
                        ErrorBox(state.error, Modifier.widthIn(max = 700.css))
                        SfButton("Try again", { controller.open(state.category) }, icon = SfIcons.Refresh)
                    }
                }
                page == null -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(top = 160.css), contentAlignment = Alignment.Center) {
                        Spinner(46.css, color = Sf.Red)
                    }
                }
            }

            if (state.category == "all" && state.removed.isNotEmpty()) item(key = "undo") {
                ChipRow(Modifier.padding(bottom = 12.css)) {
                    item {
                        val one = state.removed.singleOrNull()?.item
                        val what = if (one != null) one.seriesName ?: one.name else "${state.removed.size} titles"
                        Chip("Undo removing $what", icon = SfIcons.Undo) {
                            goToTop()
                            controller.undoRemoval()
                        }
                    }
                }
            }

            if (page?.category == "all" && recommended.isNotEmpty()) item(key = "recommended") {
                RecommendedRow(recommended, controller.household) { goToTop() }
            }

            items(blocks, key = { it.key }, contentType = { it::class }) { block ->
                when (block) {
                    is Block.Carousel -> Carousel(block.row, state, controller)
                    is Block.GridTitle -> {
                        if (source != null && block.row.id == source.rowId) Row(
                            Modifier.fillMaxWidth().padding(top = 14.css, bottom = 16.css, end = Gutter).horizontalFocusStop(),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RowTitle(block.row)
                            Chip("Sort & Filter", icon = SfIcons.Sliders) { controller.openBrowser(source.scope) }
                        } else RowTitle(block.row, Modifier.padding(top = 18.css, bottom = if (listTools) 6.css else 16.css))
                        if (listTools) {
                            ChipRow(Modifier.padding(bottom = 12.css)) {
                                items(MyListFilter.entries, key = { it.name }) { filter ->
                                    Chip(filter.label, active = filter == state.listFilter) { controller.filterList(filter) }
                                }
                                if (block.row.items.size >= 2) item(key = "shuffle") {
                                    Chip("Shuffle", icon = SfIcons.Shuffle) { controller.surpriseFrom(block.row.items) }
                                }
                            }
                            if (block.row.items.isEmpty()) Column(
                                Modifier.fillMaxWidth().padding(top = 70.css),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.css),
                            ) {
                                SfIcon(SfIcons.Bookmark, 48.css, Text3)
                                BasicText("No matching titles in My List", style = sfText(24.cssText, 700))
                                BasicText("Switch the filter above to see all saved titles.", style = sfText(16.cssText, color = Text2))
                            }
                        }
                    }
                    is Block.GridLine -> PosterLine(block.items, state) { controller.openDetails(it) }
                }
            }
            if (page?.category == "mylist" && controller.hasPlaylists) item(key = "playlists") { PlaylistShelf(state.playlists, controller) }
            if (source != null && source.hasMore) item(key = "more-${source.rowId}") {
                MoreFooter(state.grid ?: PagedItems(next = source.loaded, total = source.total), controller::loadMore)
            }
        }
    }
}

internal fun BrowseState.cardInfo(item: MediaItem): CardInfo {
    val content = content ?: return CardInfo(userData(item))
    return CardInfo(
        userData = userData(item),
        rank = content.rankOf(item),
        isNew = content.isRecentlyAdded(item),
        badges = content.badgesOf(item),
    )
}

@Composable
internal fun PosterLine(items: List<MediaItem>, state: BrowseState, onOpen: (MediaItem) -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 26.css).horizontalFocusStop(),
    horizontalArrangement = Arrangement.spacedBy(18.css),
) {
    items.forEach { item -> GridCard(item, state.cardInfo(item), GridCardWidth) { onOpen(item) } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Carousel(row: HomeRow, state: BrowseState, controller: BrowseController) {
    Column(Modifier.padding(bottom = 20.css)) {
        RowTitle(row)
        CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
            LazyRow(
                Modifier.fillMaxWidth().horizontalFocusStop(),
                contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 16.css, bottom = 18.css),
                horizontalArrangement = Arrangement.spacedBy(18.css),
            ) {
                itemsIndexed(row.items, key = { _, item -> item.key }, contentType = { _, _ -> row.style }) { index, item ->
                    val info = state.cardInfo(item)
                    val open = { controller.openDetails(item) }
                    when (row.style) {
                        RowStyle.Wide -> if (row.id == "hot-upcoming") {
                            WideCard(item, info.copy(noActions = true), { controller.openSeriesOf(item) }, item.upcomingSubtitle)
                        } else {
                            WideCard(item, info.copy(inResume = row.id == "resume"), open, subtitle = wideSubtitle(item, info))
                        }
                        RowStyle.Top10 -> Top10Card(item, index + 1, info, open)
                        RowStyle.Library -> LibraryCard(item) { controller.open("lib:${item.id}") }
                        else -> PosterCard(item, info, open)
                    }
                }
                if (row.id == "resume" && row.items.size >= 2 && state.content?.config?.enableMyListTools != false) {
                    item(key = "manage", contentType = "explore") {
                        ExploreCard(191.25, "Manage", SfIcons.Sliders) { controller.showSheet(Sheet.ManageResume) }
                    }
                }
                items(row.requests, key = { it.requestKey }) { request -> RequestedCard(request) { controller.openRequested(request) } }
                row.link?.let { link ->
                    item(key = "explore", contentType = "explore") {
                        // As tall as the row's own cards, or the page would shift on reaching it.
                        val height = when (row.style) {
                            RowStyle.Wide -> 191.25
                            RowStyle.Top10 -> 255.0
                            else -> 306.0
                        }
                        ExploreCard(height) { controller.open(link) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RowTitle(row: HomeRow, modifier: Modifier = Modifier) = Row(
    modifier.padding(horizontal = Gutter),
    horizontalArrangement = Arrangement.spacedBy(10.css),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText(row.title, style = sfText(24.cssText, 700, letterSpacing = (-0.2).cssText), maxLines = 1)
    row.emphasis?.let { BasicText(it, style = sfText(24.cssText, 700, Sf.Red), maxLines = 1) }
    row.count?.let {
        BasicText(
            "$it",
            Modifier.background(Sf.white(0.09f), RoundedCornerShape(50)).padding(horizontal = 9.css, vertical = 3.css),
            style = sfText(12.cssText, 700, Text2),
        )
    }
}

/** The web page's "Explore All" link, moved to the end of the row so the remote can reach it. */
@Composable
internal fun ExploreCard(height: Double, label: String = "Explore All", icon: ImageVector = SfIcons.ChevronRight, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.css)
    Column(
        Modifier
            .remembersFocus()
            .width(150.css)
            .height(height.css)
            .background(if (focused) Sf.white(0.12f) else Sf.white(0.04f), shape)
            .border(if (focused) 3.css else 1.css, if (focused) Color.White else Hairline, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.css, Alignment.CenterVertically),
    ) {
        SfIcon(icon, 28.css, LinkBlue)
        BasicText(label, style = sfText(15.cssText, 700, LinkBlue))
    }
}

@Composable
private fun EmptyPage(category: String, kids: Boolean) = Column(
    // Leaves room for the playlists below an empty My List.
    Modifier.fillMaxWidth().padding(top = if (category == "mylist" && !kids) 50.css else 130.css, bottom = 40.css),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.css),
) {
    val list = category == "mylist"
    SfIcon(SfIcons.Bookmark, 52.css, Text3)
    BasicText(if (list) "Your list is empty" else "Nothing here yet", style = sfText(26.cssText, 700))
    BasicText(
        if (list) "Add movies and shows with the + button and they'll show up here."
        else if (kids) "Titles appear here once the server has some rated for this profile."
        else "Titles appear here once they've been added to the server.",
        style = sfText(17.cssText, color = Text2).copy(textAlign = TextAlign.Center),
    )
}

@Composable
internal fun Toast(message: String, modifier: Modifier) = BasicText(
    message,
    modifier
        .padding(bottom = 44.css)
        .background(Color(0xF21C1C21), RoundedCornerShape(12.css))
        .border(1.css, Sf.white(0.16f), RoundedCornerShape(12.css))
        .padding(horizontal = 22.css, vertical = 14.css),
    style = sfText(16.cssText, 600),
)
