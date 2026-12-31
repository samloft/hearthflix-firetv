package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.discovery.personFacts
import app.hearthflix.firetv.data.discovery.posterImage
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.itemsIndexed
import app.hearthflix.firetv.data.discovery.LETTERS
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.discovery.ImageRef
import app.hearthflix.firetv.data.discovery.LibraryQuery
import app.hearthflix.firetv.data.discovery.LibrarySort
import app.hearthflix.firetv.data.discovery.Studio
import app.hearthflix.firetv.data.discovery.WatchState
import app.hearthflix.firetv.data.discovery.YearFilter
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import kotlinx.coroutines.launch

/** One filter menu: what it is called, its choices, and what each choice does to the query. */
private class FilterMenu<T>(
    val name: String,
    val choices: List<T>,
    val current: T,
    val label: (T) -> String,
    val active: Boolean,
    val choose: (T) -> LibraryQuery,
) {
    val labels get() = choices.map(label)
    val selected get() = choices.indexOf(current)
    val summary get() = if (active) label(current) else name
    fun pick(index: Int) = choose(choices[index])
}

private fun menusFor(browser: BrowserState): List<FilterMenu<*>> {
    val q = browser.query
    val f = browser.facets
    return buildList {
        add(FilterMenu("Sort", LibrarySort.entries, q.sort, { it.label }, true) { q.copy(sort = it) })
        val genres = (listOfNotNull(q.genre) + f.genres).distinct().sorted()
        if (genres.isNotEmpty()) add(FilterMenu<String?>("Genre", listOf(null) + genres, q.genre, { it ?: "All Genres" }, q.genre != null) { q.copy(genre = it) })
        if (f.years.isNotEmpty()) add(FilterMenu<YearFilter?>("Year", listOf(null) + f.years, q.year, { it?.label ?: "Any Year" }, q.year != null) { q.copy(year = it) })
        add(FilterMenu("Status", WatchState.entries, q.watch, { it.label }, q.watch != WatchState.All) { q.copy(watch = it) })
        if (f.ratings.isNotEmpty()) add(FilterMenu<String?>("Rating", listOf(null) + f.ratings, q.rating, { it ?: "Any Rating" }, q.rating != null) { q.copy(rating = it) })
        if (f.studios.isNotEmpty()) add(FilterMenu<Studio?>("Studio", listOf(null) + f.studios, q.studio, { it?.name ?: "All Studios" }, q.studio != null) { q.copy(studio = it) })
    }
}

/** Every title in a library, genre or filmography, loaded as the remote moves down. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryBrowserPage(
    browser: BrowserState,
    state: BrowseState,
    controller: BrowseController,
    covered: Boolean,
    onShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val memory = remember { FocusMemory() }
    val first = remember { FocusRequester() }
    val list = rememberLazyListState()
    val scroll = remember(list) { PageScroll(list) }
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<FilterMenu<*>?>(null) }
    var atTop by remember { mutableStateOf(true) }

    fun goToTop() = scope.launch {
        list.scrollToItem(0)
        first.focusWhenReady()
    }
    BackHandler(enabled = !covered) { if (atTop) controller.closeDetails() else goToTop() }
    LaunchedEffect(Unit) {
        onShown()
        first.focusWhenReady()
    }
    memory.ReturnWhenUncovered(covered || open != null)

    val query = browser.query
    val found = browser.list
    val menus = remember(query, browser.facets) { menusFor(browser) }
    val lines = remember(found.items) { found.items.chunked(GRID_COLUMNS) }

    Box(modifier.fillMaxSize().background(Sf.Background).focusTrap()) {
        CompositionLocalProvider(LocalFocusMemory provides memory, LocalBringIntoViewSpec provides scroll) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 80.css)) {
                item(key = "top") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 44.css, bottom = 18.css).onFocusChanged {
                            atTop = it.hasFocus
                            scroll.topFocused = it.hasFocus
                        },
                    ) {
                        Row(
                            Modifier.padding(horizontal = Gutter).padding(bottom = 14.css),
                            horizontalArrangement = Arrangement.spacedBy(18.css), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (browser.scope.person != null) Face(browser.scope.image ?: browser.about?.posterImage(), 110)
                            Column(verticalArrangement = Arrangement.spacedBy(4.css)) {
                                BasicText(
                                    browser.scope.kicker ?: if (browser.scope.person != null) "FILMOGRAPHY" else "FULL CATALOG BROWSER",
                                    style = sfText(12.cssText, 800, Sf.Red),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(12.css), verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(browser.scope.title, style = sfText(32.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (found.items.isNotEmpty() || !found.loading) {
                                        val count = if (state.content?.isKids == true && !found.more) found.items.size else found.total
                                        BasicText(
                                            "$count",
                                            Modifier.background(Sf.white(0.09f), RoundedCornerShape(50)).padding(horizontal = 10.css, vertical = 3.css),
                                            style = sfText(14.cssText, 700, Text2),
                                        )
                                    }
                                }
                                browser.about?.let { about ->
                                    about.personFacts.takeIf { it.isNotEmpty() }?.let { BasicText(it, style = sfText(15.cssText, 500, Text2), maxLines = 1) }
                                    about.overview?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                        BasicText(
                                            it, Modifier.widthIn(max = 1000.css), style = sfText(15.cssText, color = Text2, lineHeight = 22.cssText),
                                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        ChipRow {
                            itemsIndexed(menus, key = { _, menu -> menu.name }) { index, menu ->
                                Chip(
                                    menu.summary, if (index == 0) Modifier.focusRequester(first) else Modifier,
                                    active = menu.active && index > 0,
                                    icon = SfIcons.Sliders.takeIf { index == 0 }, trailing = SfIcons.ChevronDown,
                                ) { open = menu }
                            }
                            if (query.filtered) item(key = "reset") {
                                Chip("Reset Filters", icon = SfIcons.Refresh) {
                                    first.tryFocus()
                                    controller.refine(query.cleared())
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 10.css).horizontalFocusStop(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            (listOf<String?>(null) + LETTERS).forEach { letter ->
                                Letter(letter ?: "All", query.letter == letter) { controller.refine(query.copy(letter = letter)) }
                            }
                        }
                    }
                }
                items(lines.size, key = { "line-$it" }, contentType = { "line" }) { index ->
                    PosterLine(lines[index], state) { controller.openDetails(it) }
                }
                if (found.items.isEmpty() && !found.more) item(key = "none") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 80.css),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.css),
                    ) {
                        SfIcon(SfIcons.Film, 48.css, Text3)
                        BasicText("No matching titles", style = sfText(24.cssText, 700))
                        if (query.filtered) BasicText("Try adjusting or resetting your active filters above.", style = sfText(16.cssText, color = Text2))
                    }
                }
                item(key = "more") { MoreFooter(found, controller::loadMoreInBrowser) }
            }
        }
        open?.let { menu ->
            ChoicePanel(menu.name, menu.labels, menu.selected, onChoose = {
                open = null
                if (it != menu.selected) controller.refine(menu.pick(it))
            }, onClose = { open = null })
        }
    }
}

@Composable
private fun Letter(text: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.css)
    Box(
        Modifier
            .remembersFocus()
            .focusOutline(focused, 8.css)
            .background(if (active) Color.White else if (focused) Sf.white(0.2f) else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(38.css).widthIn(min = 40.css).padding(horizontal = 8.css),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = sfText(15.cssText, 600, if (active) Color(0xFF0B0B0B) else Sf.white(0.8f))) }
}

/** A person's photo, or a placeholder. */
@Composable
internal fun Face(image: ImageRef?, size: Int) = Box(
    Modifier.size(size.css).clip(CircleShape).background(Sf.white(0.12f)), contentAlignment = Alignment.Center,
) {
    if (image == null) SfIcon(SfIcons.User, (size / 2).css, Text2) else Artwork(image, size * 2, Modifier.fillMaxSize())
}
