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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.discovery.PagedItems
import app.hearthflix.firetv.data.discovery.canJoinPlaylist
import app.hearthflix.firetv.data.discovery.canResume
import app.hearthflix.firetv.data.discovery.cardMeta
import app.hearthflix.firetv.data.discovery.progress
import app.hearthflix.firetv.data.discovery.timeLeft
import app.hearthflix.firetv.data.discovery.wideImage
import app.hearthflix.firetv.data.discovery.wideSubtitle
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.components.dimmed
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

/** Opens the quick actions for a card. The flag says whether the card is in Continue Watching. */
internal val LocalCardActions = staticCompositionLocalOf<((MediaItem, Boolean) -> Unit)?> { null }

private fun KeyEvent.isSelect() = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

private class Hold {
    var down = false
    var fired = false
}

/**
 * Calls [onHold] when Select is held down or the remote's Menu key is pressed. Goes before `clickable`,
 * which still handles an ordinary press.
 */
@Composable
internal fun Modifier.onHold(onHold: (() -> Unit)?): Modifier {
    if (onHold == null) return this
    val action by rememberUpdatedState(onHold)
    val hold = remember { Hold() }
    // Previewed, because `clickable` takes the first press for itself.
    return onPreviewKeyEvent { event ->
        when {
            event.key == Key.Menu -> {
                if (event.type == KeyEventType.KeyUp) action()
                true
            }
            !event.isSelect() -> false
            event.type == KeyEventType.KeyDown -> {
                val native = event.nativeKeyEvent
                if (native.repeatCount == 0 && !native.isLongPress) {
                    hold.down = true
                    hold.fired = false
                    false
                } else {
                    if (hold.down && !hold.fired) {
                        hold.fired = true
                        action()
                    }
                    true
                }
            }
            else -> {
                val swallow = hold.fired
                hold.down = false
                hold.fired = false
                swallow
            }
        }
    }
}

/** Ignores the end of the long press that opened a window, so letting go doesn't choose its first entry. */
@Composable
private fun Modifier.freshPressesOnly(): Modifier {
    val hold = remember { Hold() }
    return onPreviewKeyEvent { event ->
        if (!event.isSelect()) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) hold.down = true
        !hold.down
    }
}

@Composable
internal fun SheetWindow(sheet: Sheet, state: BrowseState, controller: BrowseController) {
    val close = { controller.showSheet(null) }
    BackHandler(onBack = close)
    Box(
        Modifier.fillMaxSize().background(Color(0xB306070A)).freshPressesOnly().focusTrap(),
        contentAlignment = Alignment.Center,
    ) {
        when (sheet) {
            is Sheet.Actions -> QuickActions(sheet, state, controller, close)
            is Sheet.Settings -> SettingsPage(sheet, controller, close)
            Sheet.ManageResume -> ManageResume(state, controller, close)
            is Sheet.Requested -> RequestedDetails(sheet, controller.household)
            is HouseholdSheet -> HouseholdWindow(sheet, controller)
            is Sheet.More -> MoreActions(sheet, controller, close)
            is Sheet.MediaInfo -> MediaInfoPanel(sheet, close)
            is Sheet.AddToPlaylist -> AddToPlaylist(sheet, state.playlists, controller)
            is Sheet.Upcoming -> UpcomingDetails(sheet.entry, close)
        }
    }
}

@Composable
internal fun Panel(width: Int, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.css)
    Column(Modifier.width(width.css).background(PanelFill, shape).border(1.css, Sf.white(0.14f), shape).padding(12.css)) {
        content()
    }
}

@Composable
private fun QuickActions(sheet: Sheet.Actions, state: BrowseState, controller: BrowseController, close: () -> Unit) {
    val item = sheet.item.copy(userData = state.userData(sheet.item))
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusWhenReady() }
    val tools = state.content?.config?.enableMyListTools != false
    fun then(action: () -> Unit): () -> Unit = { close(); action() }

    Panel(460) {
        Column(Modifier.padding(14.css), verticalArrangement = Arrangement.spacedBy(4.css)) {
            BasicText(
                item.seriesName?.takeIf { item.isEpisode } ?: item.name, style = sfText(20.cssText, 700),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val about = if (item.isEpisode) item.wideSubtitle else item.timeLeft ?: item.cardMeta
            if (about.isNotEmpty()) BasicText(about, style = sfText(14.cssText, color = Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MenuItem(if (item.canResume) "Resume" else "Play", SfIcons.Play, Modifier.focusRequester(first), onClick = then { controller.play(item) })
        if (item.canResume) MenuItem("Play from Beginning", SfIcons.Restart, onClick = then { controller.play(item, fromStart = true) })
        MenuItem("More Info", SfIcons.Info, onClick = then { controller.openDetails(item) })
        if (item.isEpisode && item.seriesId != null && !sheet.onPage) MenuItem("Go to Series", SfIcons.Episodes, onClick = then { controller.openSeriesOf(item) })
        MenuItem(
            if (item.userData.isFavorite) "Remove from My List" else "Add to My List",
            if (item.userData.isFavorite) SfIcons.Check else SfIcons.Plus,
            onClick = then { controller.toggleFavorite(item) },
        )
        if (!item.isCollection) MenuItem(
            if (item.userData.played) "Mark as Unwatched" else "Mark as Watched", SfIcons.Eye,
            onClick = then { controller.togglePlayed(item) },
        )
        if (controller.hasPlaylists && item.canJoinPlaylist) MenuItem("Add to Playlist", SfIcons.Playlist) { controller.addToPlaylist(item) }
        if (controller.household.canRecommend(item)) MenuItem("Recommend to Profile", SfIcons.Send) { controller.household.recommend(item) }
        if (sheet.onPage) MenuItem("Media Info", SfIcons.Sliders, onClick = then { controller.openMediaInfo(item) })
        if (sheet.inResume || item.canResume) MenuItem(
            "Remove from Continue Watching", SfIcons.Close, onClick = then { controller.removeFromResume(listOf(item)) },
        )
        if (sheet.inResume && tools) MenuItem("Manage Continue Watching", SfIcons.Sliders) { controller.showSheet(Sheet.ManageResume) }
        if (state.removed.isNotEmpty()) MenuItem("Undo Removal", SfIcons.Undo, onClick = then(controller::undoRemoval))
    }
}

@Composable
private fun ManageResume(state: BrowseState, controller: BrowseController, close: () -> Unit) {
    val items = remember {
        state.content?.hub?.resumeItems.orEmpty()
            .filter { item -> state.removed.none { it.item.key == item.key } }
            .map { it.copy(userData = state.userData(it)) }
    }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusWhenReady() }
    val all = items.isNotEmpty() && chosen.size == items.size

    Panel(720) {
        Column(Modifier.padding(14.css), verticalArrangement = Arrangement.spacedBy(6.css)) {
            BasicText("CLEAN UP", style = sfText(12.cssText, 800, Sf.Red))
            BasicText("Manage Continue Watching", style = sfText(24.cssText, 700))
            BasicText("Select titles to clear from your Continue Watching row.", style = sfText(15.cssText, color = Text2))
        }
        Row(Modifier.padding(horizontal = 14.css, vertical = 8.css), horizontalArrangement = Arrangement.spacedBy(12.css)) {
            Chip("Select < 10% Watched") {
                val barely = items.filter { it.progress < 0.1f }.map { it.key }
                if (barely.isEmpty()) controller.say("No items are under 10% watched.") else chosen = chosen + barely
            }
            Chip(if (all) "Clear Selection" else "Select All") { chosen = if (all) emptySet() else items.map { it.key }.toSet() }
        }
        LazyColumn(Modifier.heightIn(max = 380.css).padding(vertical = 8.css)) {
            itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                val on = item.key in chosen
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val shape = RoundedCornerShape(12.css)
                Row(
                    (if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .fillMaxWidth()
                        .background(if (focused) Sf.white(0.12f) else Color.Transparent, shape)
                        .border(2.css, if (focused) Color.White else Color.Transparent, shape)
                        .clickable(interaction, indication = null, role = Role.Checkbox) {
                            chosen = if (on) chosen - item.key else chosen + item.key
                        }
                        .padding(10.css),
                    horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically,
                ) {
                    val box = RoundedCornerShape(6.css)
                    Box(
                        Modifier.size(26.css).background(if (on) Sf.Red else Color.Transparent, box)
                            .border(2.css, if (on) Sf.Red else Sf.white(0.5f), box),
                        contentAlignment = Alignment.Center,
                    ) { if (on) SfIcon(SfIcons.BoldCheck, 18.css) }
                    Box(Modifier.size(112.css, 63.css).clip(box).background(Sf.white(0.08f))) {
                        Artwork(item.wideImage(), 320, Modifier.fillMaxSize())
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.css)) {
                        BasicText(item.seriesName ?: item.name, style = sfText(16.5.cssText, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val percent = maxOf(1, (item.progress * 100).toInt())
                        BasicText(
                            if (item.isEpisode) "${item.wideSubtitle} ($percent%)"
                            else listOfNotNull(item.year?.toString(), "$percent% watched").joinToString(" · "),
                            style = sfText(14.cssText, color = Text2), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(14.css), horizontalArrangement = Arrangement.spacedBy(14.css, Alignment.End)) {
            ActionButton("Cancel", null, close, height = 48.css)
            ActionButton(
                if (chosen.isEmpty()) "Remove Selected" else "Remove Selected (${chosen.size})", null,
                {
                    if (chosen.isEmpty()) controller.say("Select at least one title.")
                    else controller.removeFromResume(items.filter { it.key in chosen })
                },
                Modifier.dimmed(chosen.isEmpty()), primary = true, height = 48.css,
            )
        }
    }
}

/** A small rounded button for filters, tabs and suggestions. */
@Composable
internal fun Chip(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    icon: ImageVector? = null,
    trailing: ImageVector? = null,
    onHold: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val ink = if (active) Color(0xFF0B0B0B) else Color.White
    Row(
        modifier
            .remembersFocus()
            .focusOutline(focused, 21.css)
            .background(if (active) Color.White else Sf.white(if (focused) 0.2f else 0.08f), shape)
            .border(1.css, if (active) Color.White else Sf.white(0.14f), shape)
            .onHold(onHold)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(42.css)
            .padding(start = if (leading != null) 5.css else 18.css, end = 18.css),
        horizontalArrangement = Arrangement.spacedBy(8.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        if (icon != null) SfIcon(icon, 17.css, ink)
        BasicText(text, Modifier.widthIn(max = 320.css), style = sfText(15.cssText, 600, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) SfIcon(trailing, 16.css, ink)
    }
}

/** A line of chips that scrolls sideways. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChipRow(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) =
    CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
        LazyRow(
            modifier.fillMaxWidth().horizontalFocusStop(),
            contentPadding = PaddingValues(horizontal = Gutter, vertical = 8.css),
            horizontalArrangement = Arrangement.spacedBy(12.css),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }

/** The end of a growing list. Reaching it fetches the next page. */
@Composable
internal fun MoreFooter(list: PagedItems, onMore: () -> Unit) {
    if (!list.more && list.error == null) return
    LaunchedEffect(list.next, list.loading) { if (list.error == null && !list.loading) onMore() }
    Box(Modifier.fillMaxWidth().padding(vertical = 24.css), contentAlignment = Alignment.Center) {
        if (list.error != null) Row(horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically) {
            Chip("Try again", icon = SfIcons.Refresh, onClick = onMore)
            ErrorBox(list.error, Modifier.widthIn(max = 700.css))
        } else Spinner(34.css, color = Sf.Red)
    }
}
