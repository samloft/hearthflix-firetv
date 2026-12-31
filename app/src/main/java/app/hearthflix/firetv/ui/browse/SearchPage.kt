package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.discovery.requestKey
import app.hearthflix.firetv.data.discovery.requestable
import app.hearthflix.firetv.data.api.SeerrRequestDto
import androidx.compose.foundation.lazy.LazyRow
import app.hearthflix.firetv.data.discovery.posterImage
import app.hearthflix.firetv.data.discovery.LibrarySort
import app.hearthflix.firetv.data.discovery.LibraryQuery
import app.hearthflix.firetv.data.discovery.LibraryScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.discovery.SearchTab
import app.hearthflix.firetv.data.discovery.commonGenres
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchPage(state: BrowseState, controller: BrowseController, fieldFocus: FocusRequester) {
    val search = state.search ?: return
    val content = state.content ?: return
    val list = rememberLazyListState()
    val scroll = remember(list) { PageScroll(list) }
    var text by remember { mutableStateOf(search.query) }

    BackHandler(onBack = controller::closeSearch)
    LaunchedEffect(Unit) { fieldFocus.focusWhenReady() }

    val popular = remember(content) {
        (content.top10 + content.hero("all") + content.hub.allMovies.take(18) + content.hub.allSeries.take(18))
            .distinctBy { it.key }.take(18)
    }
    val genres = remember(content) { commonGenres(content.hub.allMovies + content.hub.allSeries) }
    val searching = search.query.isNotBlank()
    val everything = remember(search.results, search.episodes) { search.results + search.episodes }
    val offers = remember(search.seerr, search.results) { requestable(search.seerr, search.results) }
    val tabs = remember(everything, search.tab, offers.isNotEmpty()) {
        val found = SearchTab.available(everything, search.tab)
        if (offers.isNotEmpty() && SearchTab.Request !in found) found + SearchTab.Request else found
    }
    val shown = remember(searching, popular, search.results, search.tab, everything) {
        when {
            !searching -> popular
            search.tab == SearchTab.All -> search.results
            search.tab == SearchTab.Episodes -> emptyList()
            else -> search.tab.apply(everything)
        }
    }
    val lines = remember(shown) { shown.chunked(GRID_COLUMNS) }
    val episodeLines = remember(search.episodes) { search.episodes.chunked(3) }
    val nothing = everything.isEmpty() && search.people.isEmpty() && search.genres.isEmpty() && offers.isEmpty()
    fun offer(title: SeerrRequestDto) {
        controller.rememberSearch()
        controller.openRequested(title)
    }

    fun open(item: MediaItem) {
        controller.rememberSearch()
        controller.openDetails(item)
    }
    fun genre(name: String) {
        controller.rememberSearch()
        controller.openGenre(name)
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides scroll) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 92.css, bottom = 80.css)) {
            item(key = "top") {
                Column(Modifier.onFocusChanged { scroll.topFocused = it.hasFocus }) {
                    Box(Modifier.padding(horizontal = Gutter)) {
                        SearchField(text, search.busy, fieldFocus, controller::rememberSearch) {
                            text = it
                            controller.search(it)
                        }
                    }
                    if (!searching && search.recent.isNotEmpty()) {
                        SearchTitle("Recent Searches", small = true)
                        ChipRow {
                            items(search.recent, key = { it }) { recent ->
                                Chip(recent, icon = SfIcons.Clock, onHold = {
                                    fieldFocus.tryFocus()
                                    controller.forgetSearch(recent)
                                }) {
                                    text = recent
                                    fieldFocus.tryFocus()
                                    controller.search(recent)
                                }
                            }
                            item(key = 0) {
                                Chip("Clear", icon = SfIcons.Close) {
                                    fieldFocus.tryFocus()
                                    controller.forgetSearch(null)
                                }
                            }
                        }
                    }
                    val offered = if (searching) search.genres else genres
                    if (offered.isNotEmpty() || (searching && search.people.isNotEmpty())) {
                        SearchTitle(if (searching) "Matching people and genres" else "Genres", small = true)
                        ChipRow {
                            if (searching) items(search.people, key = { "p-${it.key}" }) { person ->
                                Chip(person.name, leading = { Face(person.posterImage(), 32) }) {
                                    controller.rememberSearch()
                                    controller.openBrowser(LibraryScope.person(person), LibraryQuery(sort = LibrarySort.YearNewest))
                                }
                            }
                            items(offered, key = { "g-$it" }) { name -> Chip(name) { genre(name) } }
                        }
                    }
                }
            }
            item(key = "title") {
                SearchTitle(
                    when {
                        !searching -> "Popular Searches"
                        everything.isEmpty() && (search.busy || (search.seerrBusy && offers.isEmpty())) -> "Searching…"
                        nothing -> "No matches for \"${search.query.trim()}\""
                        everything.isEmpty() && offers.isNotEmpty() -> "Nothing in your library matches \"${search.query.trim()}\""
                        everything.isEmpty() -> "No titles match \"${search.query.trim()}\""
                        else -> "Results for \"${search.query.trim()}\""
                    },
                )
            }
            search.error?.let { item(key = "error") { ErrorBox(it, Modifier.padding(horizontal = Gutter)) } }
            if (searching && (tabs.size > 2 || (offers.isNotEmpty() && everything.isNotEmpty()))) item(key = "tabs") {
                ChipRow(Modifier.padding(bottom = 12.css)) {
                    items(tabs, key = { it.name }) { tab ->
                        val more = if (search.found.more && tab != SearchTab.Episodes && tab != SearchTab.Request) "+" else ""
                        val count = if (tab == SearchTab.Request) offers.size else tab.apply(everything).size
                        Chip("${tab.label} $count$more", active = tab == search.tab) { controller.chooseTab(tab) }
                    }
                }
            }
            items(lines, key = { line -> line.first().key }) { line -> PosterLine(line, state, ::open) }
            if (searching && search.tab != SearchTab.Episodes && search.tab != SearchTab.Request) item(key = "more") { MoreFooter(search.found, controller::searchMore) }
            if (searching && episodeLines.isNotEmpty()) when (search.tab) {
                SearchTab.All -> item(key = "episodes") {
                    SearchTitle("Episodes", small = true)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
                        LazyRow(
                            Modifier.fillMaxWidth().horizontalFocusStop(),
                            contentPadding = PaddingValues(horizontal = Gutter, vertical = 16.css),
                            horizontalArrangement = Arrangement.spacedBy(18.css),
                        ) {
                            items(search.episodes, key = { it.key }) { EpisodeCard(it, state, ::open) }
                        }
                    }
                }
                SearchTab.Episodes -> items(episodeLines, key = { "e-${it.first().key}" }) { line ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 22.css).horizontalFocusStop(),
                        horizontalArrangement = Arrangement.spacedBy(18.css),
                    ) { line.forEach { EpisodeCard(it, state, ::open) } }
                }
                else -> Unit
            }
            if (searching && offers.isNotEmpty()) when (search.tab) {
                SearchTab.All -> item(key = "offers") {
                    SearchTitle("Available to Request", small = true)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
                        LazyRow(
                            Modifier.fillMaxWidth().horizontalFocusStop(),
                            contentPadding = PaddingValues(horizontal = Gutter, vertical = 16.css),
                            horizontalArrangement = Arrangement.spacedBy(18.css),
                        ) { items(offers, key = { it.requestKey }) { SeerrCard(it) { offer(it) } } }
                    }
                }
                SearchTab.Request -> items(offers.chunked(GRID_COLUMNS), key = { "r-${it.first().requestKey}" }) { line ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 22.css).horizontalFocusStop(),
                        horizontalArrangement = Arrangement.spacedBy(18.css),
                    ) { line.forEach { SeerrCard(it, GridCardWidth) { offer(it) } } }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun EpisodeCard(episode: MediaItem, state: BrowseState, onOpen: (MediaItem) -> Unit) {
    val info = state.cardInfo(episode)
    WideCard(episode, info, { onOpen(episode) }, wideSubtitle(episode, info))
}

@Composable
private fun SearchTitle(text: String, small: Boolean = false) = BasicText(
    text,
    Modifier.padding(horizontal = Gutter).padding(top = if (small) 22.css else 28.css, bottom = if (small) 6.css else 18.css),
    style = sfText((if (small) 18 else 24).cssText, 700, if (small) Text2 else Color.White),
    maxLines = 1,
)

@Composable
private fun SearchField(text: String, busy: Boolean, focus: FocusRequester, onDone: () -> Unit, onChange: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.css)
    BasicTextField(
        value = text,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .remembersFocus()
            // Single-line text fields swallow up and down, which would trap a remote user here.
            .onPreviewKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionUp -> FocusDirection.Up
                    // Reopens the keyboard after Back has closed it.
                    Key.DirectionCenter -> {
                        if (event.type == KeyEventType.KeyDown) keyboard?.show()
                        return@onPreviewKeyEvent true
                    }
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                true
            },
        textStyle = sfText(20.cssText, 500),
        singleLine = true,
        cursorBrush = SolidColor(Sf.Red),
        interactionSource = interaction,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = { onDone(); focusManager.moveFocus(FocusDirection.Down) },
            onNext = { onDone(); focusManager.moveFocus(FocusDirection.Down) },
            // Fire TV's keyboard sends this for Back and leaves closing the keyboard to the app.
            onPrevious = { keyboard?.hide() },
        ),
        decorationBox = { field ->
            Row(
                Modifier
                    .height(56.css)
                    .background(Glass, shape)
                    .border(if (focused) 3.css else 1.css, if (focused) Color.White else Hairline, shape)
                    .padding(horizontal = 18.css),
                horizontalArrangement = Arrangement.spacedBy(12.css),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(SfIcons.Search, 22.css, Text2)
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) BasicText("Search titles, people, genres and episodes", style = sfText(20.cssText, 500, Text3))
                    field()
                }
                if (busy) Spinner(22.css)
            }
        },
    )
}
