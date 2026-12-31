package app.hearthflix.firetv.ui.browse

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.discovery.entrySubtitle
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.isPlayableVideo
import app.hearthflix.firetv.data.discovery.itemCount
import app.hearthflix.firetv.data.discovery.playlistSubtitle
import app.hearthflix.firetv.data.discovery.posterImage
import app.hearthflix.firetv.data.discovery.stillImage
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.components.dimmed
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Playlists: the shelf under My List, the window for adding a title, and a playlist's own page.


/** The "Your Playlists" shelf at the end of My List. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlaylistShelf(playlists: List<MediaItem>?, controller: BrowseController) {
    if (playlists == null) return
    Column(Modifier.padding(top = 18.css)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Gutter).horizontalFocusStop(),
            horizontalArrangement = Arrangement.spacedBy(10.css), verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("Your Playlists", style = sfText(24.cssText, 700, letterSpacing = (-0.2).cssText))
            if (playlists.isNotEmpty()) BasicText(
                "${playlists.size}",
                Modifier.background(Sf.white(0.09f), RoundedCornerShape(50)).padding(horizontal = 9.css, vertical = 3.css),
                style = sfText(12.cssText, 700, Text2),
            )
            Chip("New Playlist", Modifier.padding(start = 10.css), icon = SfIcons.Plus) { controller.addToPlaylist(null) }
        }
        if (playlists.isEmpty()) {
            BasicText(
                "Create custom playlists to group movies and episodes together.",
                Modifier.padding(horizontal = Gutter, vertical = 16.css), style = sfText(16.cssText, color = Text2),
            )
        } else CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
            LazyRow(
                Modifier.fillMaxWidth().horizontalFocusStop(),
                contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 18.css, bottom = 18.css),
                horizontalArrangement = Arrangement.spacedBy(18.css),
            ) {
                items(playlists, key = { it.key }) { playlist ->
                    Column(Modifier.width(204.css)) {
                        CardFrame(playlist.name, 204.css, 1f, { controller.openDetails(playlist) }) { PlaylistCover(playlist, 400) }
                        BasicText(
                            playlist.name.ifEmpty { "Untitled Playlist" }, Modifier.padding(top = 12.css),
                            style = sfText(16.cssText, 600), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(playlist.playlistSubtitle, Modifier.padding(top = 3.css), style = sfText(14.cssText, color = Text2))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistCover(playlist: MediaItem, width: Int) =
    Box(Modifier.fillMaxSize().background(Color(0xFF1F1F23)), contentAlignment = Alignment.Center) {
        val image = playlist.posterImage()
        if (image == null) SfIcon(SfIcons.Playlist, 52.css, Text3) else Artwork(image, width, Modifier.fillMaxSize())
    }

@Composable
internal fun AddToPlaylist(sheet: Sheet.AddToPlaylist, playlists: List<MediaItem>?, controller: BrowseController) {
    var name by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val firstEntry = remember { FocusRequester() }
    val adding = sheet.item != null
    // Wait for the list, so the keyboard doesn't cover playlists that already exist.
    val ready = !adding || playlists != null
    LaunchedEffect(ready) {
        if (ready) (if (adding && !playlists.isNullOrEmpty()) firstEntry else field).focusWhenReady()
    }
    Panel(620) {
        Column(Modifier.padding(14.css), verticalArrangement = Arrangement.spacedBy(16.css)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    if (sheet.item != null) "Add “${sheet.item.name}” to Playlist" else "Create New Playlist",
                    Modifier.weight(1f), style = sfText(22.cssText, 700), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (sheet.busy) Spinner(24.css, color = Sf.Red)
            }
            sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically) {
                NameField(name, field, Modifier.weight(1f), { controller.createPlaylist(name) }) { name = it.take(80) }
                ActionButton("Create", null, { controller.createPlaylist(name) }, Modifier.dimmed(name.isBlank()), primary = true)
            }
            if (adding) {
                BasicText("Or add to an existing playlist", style = sfText(15.cssText, 600, Text2))
                when {
                    playlists == null -> Spinner(28.css, color = Sf.Red)
                    playlists.isEmpty() -> BasicText("No existing playlists yet. Create one above.", style = sfText(15.cssText, color = Text3))
                    else -> LazyColumn(Modifier.heightIn(max = 380.css)) {
                        itemsIndexed(playlists, key = { _, it -> it.key }) { index, playlist ->
                            MenuItem(
                                "${playlist.name.ifEmpty { "Playlist" }}  ·  ${itemCount(playlist.childCount ?: 0)}", SfIcons.Playlist,
                                if (index == 0) Modifier.focusRequester(firstEntry) else Modifier,
                            ) { controller.addTo(playlist) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NameField(text: String, focus: FocusRequester, modifier: Modifier, onDone: () -> Unit, onChange: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.css)
    BasicTextField(
        value = text,
        onValueChange = onChange,
        modifier = modifier.focusRequester(focus).onPreviewKeyEvent { event ->
            // A single-line field keeps the arrow keys for itself, which would trap a remote user in it.
            val direction = when (event.key) {
                Key.DirectionDown -> FocusDirection.Down
                Key.DirectionUp -> FocusDirection.Up
                Key.DirectionRight -> FocusDirection.Right
                Key.DirectionCenter -> {
                    if (event.type == KeyEventType.KeyDown) keyboard?.show()
                    return@onPreviewKeyEvent true
                }
                else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
            true
        },
        textStyle = sfText(18.cssText, 500),
        singleLine = true,
        cursorBrush = SolidColor(Sf.Red),
        interactionSource = interaction,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = { keyboard?.hide(); onDone() },
            onNext = { keyboard?.hide(); onDone() },
            onPrevious = { keyboard?.hide() },
        ),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().height(56.css).background(Glass, shape)
                    .border(if (focused) 3.css else 1.css, if (focused) Color.White else Sf.white(0.16f), shape)
                    .padding(horizontal = 18.css),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) BasicText("New playlist name…", style = sfText(18.cssText, 500, Text3))
                inner()
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlaylistPage(
    details: DetailsState,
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
    var atTop by remember { mutableStateOf(true) }
    var confirming by remember { mutableStateOf(false) }
    val rows = remember { mutableMapOf<String, FocusRequester>() }

    BackHandler(enabled = !covered) {
        if (atTop) controller.closeDetails() else scope.launch {
            list.scrollToItem(0)
            first.focusWhenReady()
        }
    }
    LaunchedEffect(Unit) {
        onShown()
        first.focusWhenReady()
    }
    LaunchedEffect(confirming) {
        if (confirming) {
            delay(4000)
            confirming = false
        }
    }
    memory.ReturnWhenUncovered(covered, first)

    val playlist = details.item
    val entries = details.entries
    // The same title can appear twice, and newer servers may give both the same ID.
    val keys = remember(entries) {
        val seen = mutableMapOf<String, Int>()
        entries.map { entry ->
            val id = entry.playlistItemId ?: entry.key
            val count = seen.merge(id, 1, Int::plus)
            "$id#$count"
        }
    }
    val playable = entries.any { it.isPlayableVideo }

    Box(modifier.fillMaxSize().background(Sf.Background).focusTrap()) {
        CompositionLocalProvider(LocalFocusMemory provides memory, LocalBringIntoViewSpec provides scroll) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 80.css)) {
                item(key = "top") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(top = 56.css, bottom = 32.css).onFocusChanged {
                            atTop = it.hasFocus
                            scroll.topFocused = it.hasFocus
                        },
                        horizontalArrangement = Arrangement.spacedBy(36.css), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(220.css).clip(RoundedCornerShape(12.css))) { PlaylistCover(playlist, 400) }
                        Column(verticalArrangement = Arrangement.spacedBy(12.css)) {
                            BasicText("PLAYLIST", style = sfText(13.cssText, 800, Sf.Red, letterSpacing = 3.cssText))
                            BasicText(playlist.name.ifEmpty { "Playlist" }, style = sfText(44.cssText, 800), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            BasicText(
                                if (details.loading) "Loading items…"
                                else listOfNotNull(itemCount(entries.size), formatRuntime(entries.sumOf { it.runTimeTicks ?: 0 })).joinToString(" · "),
                                style = sfText(17.cssText, 500, Text2),
                            )
                            Row(Modifier.padding(top = 10.css).horizontalFocusStop(), horizontalArrangement = Arrangement.spacedBy(16.css)) {
                                ActionButton(
                                    "Play All", SfIcons.Play, { controller.playQueue(details) },
                                    Modifier.focusRequester(first).dimmed(!playable), primary = true,
                                )
                                ActionButton("Shuffle", SfIcons.Shuffle, { controller.playQueue(details, shuffled = true) }, Modifier.dimmed(!playable))
                                ActionButton(
                                    if (confirming) "Confirm Delete" else "Delete", SfIcons.Trash,
                                    {
                                        if (confirming) controller.deletePlaylist(playlist)
                                        confirming = !confirming
                                    },
                                    Modifier.onFocusChanged { if (!it.isFocused) confirming = false },
                                )
                            }
                        }
                    }
                }
                when {
                    details.error != null -> item(key = "error") {
                        Row(
                            Modifier.padding(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(16.css),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SfButton("Try again", { first.tryFocus(); controller.retryDetails() }, icon = SfIcons.Refresh)
                            ErrorBox(details.error, Modifier.widthIn(max = 700.css))
                        }
                    }
                    details.loading -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(40.css), contentAlignment = Alignment.Center) { Spinner(36.css, color = Sf.Red) }
                    }
                    entries.isEmpty() -> item(key = "empty") {
                        BasicText(
                            "This playlist is empty. Add movies or episodes with the More button on any title's page.",
                            Modifier.padding(horizontal = Gutter, vertical = 20.css), style = sfText(17.cssText, color = Text2),
                        )
                    }
                }
                itemsIndexed(entries, key = { index, _ -> keys[index] }, contentType = { _, _ -> "entry" }) { index, entry ->
                    EntryRow(
                        index, entries.size, entry.copy(userData = state.userData(entry)),
                        rows.getOrPut(keys[index]) { FocusRequester() },
                        onPlay = {
                            if (entry.isPlayableVideo) controller.playQueue(details, from = entry)
                            else controller.say("This app only plays video.")
                        },
                        onInfo = { controller.openDetails(entry) },
                        onMove = { by -> controller.moveEntry(details, index, index + by) },
                        onRemove = {
                            // The focused row is about to go, so hand the focus to a neighbour first.
                            val neighbour = keys.getOrNull(index + 1) ?: keys.getOrNull(index - 1)
                            if (neighbour == null || rows[neighbour]?.tryFocus() != true) scope.launch {
                                list.scrollToItem(0)
                                first.focusWhenReady()
                            }
                            controller.removeEntry(details, index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    index: Int,
    count: Int,
    entry: MediaItem,
    focus: FocusRequester,
    onPlay: () -> Unit,
    onInfo: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Gutter - 12.css, vertical = 3.css).horizontalFocusStop(),
    horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.css)
    Row(
        Modifier.weight(1f).focusRequester(focus).remembersFocus()
            .background(if (focused) Sf.white(0.12f) else Color.Transparent, shape)
            .border(3.css, if (focused) Color.White else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onPlay)
            .padding(12.css),
        horizontalArrangement = Arrangement.spacedBy(20.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("${index + 1}", Modifier.width(40.css), style = sfText(20.cssText, 700, Text3).copy(textAlign = TextAlign.Center), maxLines = 1)
        Box(Modifier.size(176.css, 99.css).clip(RoundedCornerShape(8.css)).background(Color(0xFF26262B)), contentAlignment = Alignment.Center) {
            Artwork(if (entry.isEpisode) entry.stillImage() else entry.wideImage(), 320, Modifier.fillMaxSize())
            if (focused) Box(
                Modifier.size(44.css).background(Color(0xB3000000), RoundedCornerShape(50)), contentAlignment = Alignment.Center,
            ) { SfIcon(SfIcons.Play, 22.css) }
            WatchedMark(entry.userData, Modifier.align(Alignment.TopEnd).padding(6.css))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.css)) {
            BasicText(entry.name.ifEmpty { "Untitled" }, style = sfText(19.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(entry.entrySubtitle, style = sfText(15.cssText, color = Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (entry.isPlayableVideo) RoundButton(SfIcons.Info, "More info", onInfo, size = 44.css, tint = Text2)
    if (entry.playlistItemId != null) {
        // Kept at the ends of the list, so a row moved to the top doesn't lose the focus.
        RoundButton(SfIcons.ArrowUp, "Move up", { onMove(-1) }, Modifier.dimmed(index == 0), size = 44.css, tint = Text2)
        RoundButton(SfIcons.ArrowDown, "Move down", { onMove(1) }, Modifier.dimmed(index == count - 1), size = 44.css, tint = Text2)
        RoundButton(SfIcons.Close, "Remove from playlist", onRemove, size = 44.css, tint = Text2)
    }
}
