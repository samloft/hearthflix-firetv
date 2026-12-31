package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.layout.defaultMinSize
import app.hearthflix.firetv.data.discovery.posterImage
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import app.hearthflix.firetv.data.discovery.ago
import androidx.compose.foundation.lazy.LazyRow
import app.hearthflix.firetv.data.discovery.HomeRow
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.dimmed
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.data.discovery.senderFace
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.data.discovery.poster
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import app.hearthflix.firetv.data.discovery.MAX_NOTE
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.PaddingValues
import app.hearthflix.firetv.data.discovery.ImageRef
import androidx.compose.foundation.ExperimentalFoundationApi
import app.hearthflix.firetv.data.discovery.NoticeKind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.Person
import app.hearthflix.firetv.data.api.Recommendation
import app.hearthflix.firetv.data.discovery.StatusPill
import app.hearthflix.firetv.data.discovery.Tally
import app.hearthflix.firetv.data.discovery.Tone
import app.hearthflix.firetv.data.discovery.cast
import app.hearthflix.firetv.data.discovery.image
import app.hearthflix.firetv.data.discovery.item
import app.hearthflix.firetv.data.discovery.pill
import app.hearthflix.firetv.data.discovery.sender
import app.hearthflix.firetv.ui.components.FormField
import app.hearthflix.firetv.ui.profiles.CodeDialog
import app.hearthflix.firetv.ui.profiles.CodeTitle
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

// Recommendations, notifications, watch stats and Quick Connect, with the parts every household page shares.

/** Whether a household window fills the screen. */
internal val Sheet?.fillsScreen: Boolean
    get() = this is Sheet.Settings || this is HouseholdSheet.Stats || this is HouseholdSheet.Requests ||
        this is HouseholdSheet.Profiles || this is HouseholdSheet.EditProfile || this is HouseholdSheet.GuestPasses ||
        this is HouseholdSheet.Devices || (this as? Sheet.Requested)?.back?.fillsScreen == true

@Composable
internal fun HouseholdWindow(sheet: HouseholdSheet, controller: BrowseController) {
    val household = controller.household
    val state by household.state.collectAsStateWithLifecycle()
    when (sheet) {
        is HouseholdSheet.Recommend -> RecommendPanel(sheet, state, household)
        HouseholdSheet.Notifications -> NotificationsPanel(state, household)
        is HouseholdSheet.Stats -> StatsPage(sheet, controller)
        is HouseholdSheet.Requests -> RequestsPage(sheet, state.requests, controller)
        is HouseholdSheet.QuickConnect -> QuickConnectDialog(sheet, household)
        is HouseholdSheet.Profiles -> ProfilesPage(sheet, household)
        is HouseholdSheet.EditProfile -> ProfileEditor(sheet, household)
        is HouseholdSheet.GuestPasses -> GuestPassesPage(sheet, household)
        is HouseholdSheet.Devices -> DevicesPage(sheet, household)
    }
}

// Shared parts

/** A question or list shown over a page. */
internal class Overlay(val content: @Composable (close: () -> Unit) -> Unit)

internal fun confirm(title: String, text: String, action: String, onConfirm: () -> Unit) = Overlay { close ->
    Confirm(title, text, "Cancel", close, action, { close(); onConfirm() }, close)
}

internal fun <T> choose(title: String, options: List<Pair<T, String>>, selected: T?, width: Int = 480, onChoose: (T) -> Unit) =
    Overlay { close ->
        ChoicePanel(title, options.map { it.second }, options.indexOfFirst { it.first == selected }, {
            close()
            onChoose(options[it].first)
        }, close, width)
    }

/** A full-screen page. [content] can put a question or a list of choices over it. */
@Composable
internal fun HouseholdFrame(fallback: FocusRequester? = null, content: @Composable (ask: (Overlay) -> Unit) -> Unit) {
    val memory = remember { FocusMemory() }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    Box(Modifier.fillMaxSize().background(Sf.Background)) {
        CompositionLocalProvider(LocalFocusMemory provides memory) { content { overlay = it } }
        overlay?.content?.invoke { overlay = null }
    }
    memory.ReturnWhenUncovered(overlay != null, fallback)
}

@Composable
internal fun PageHeading(kicker: String, title: String, hint: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.css)) {
            BasicText(kicker, style = sfText(12.cssText, 800, Sf.Red, letterSpacing = 1.5.cssText))
            BasicText(title, style = sfText(34.cssText, 800, letterSpacing = (-0.6).cssText), maxLines = 1)
            BasicText(hint, style = sfText(15.5.cssText, color = Text2, lineHeight = 22.cssText))
        }
        actions()
    }

/** A row that can be selected. */
@Composable
internal fun FocusRow(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Row(
        modifier
            .remembersFocus()
            .fillMaxWidth()
            .background(Sf.white(if (focused) 0.13f else 0.04f), shape)
            .border(2.css, if (focused) Color.White else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.css, vertical = 12.css),
        horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun TwoLines(title: String, hint: String, modifier: Modifier = Modifier) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.css)) {
        BasicText(title, style = sfText(17.5.cssText, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (hint.isNotEmpty()) BasicText(hint, style = sfText(14.5.cssText, color = Text2), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }

internal fun Tone.color(): Color = when (this) {
    Tone.Plain -> Color.White
    Tone.Waiting -> Gold
    Tone.Working -> Color(0xFF7CC4FF)
    Tone.Ready -> Watched
    Tone.Failed -> Color(0xFFFF7A80)
}

@Composable
internal fun Pill(pill: StatusPill, size: Double = 13.5, modifier: Modifier = Modifier, solid: Boolean = false) {
    val color = pill.tone.color()
    val shape = RoundedCornerShape(50)
    BasicText(
        pill.text,
        modifier.background(if (solid) Color(0xE6101014) else color.copy(alpha = 0.14f), shape)
            .border(1.css, color.copy(alpha = 0.4f), shape).padding(horizontal = 10.css, vertical = 4.css),
        style = sfText(size.cssText, 700, color), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun EmptyNote(text: String) = Box(Modifier.fillMaxWidth().padding(vertical = 60.css), contentAlignment = Alignment.Center) {
    BasicText(text, Modifier.widthIn(max = 620.css), style = sfText(17.cssText, color = Text2, lineHeight = 25.cssText).copy(textAlign = TextAlign.Center))
}

internal fun Modifier.focusIf(focus: FocusRequester?, on: Boolean = true) = if (on && focus != null) focusRequester(focus) else this

// Recommendations

@Composable
private fun RecommendPanel(sheet: HouseholdSheet.Recommend, state: HouseholdState, household: HouseholdController) {
    val people = state.access.recipients
    var to by remember { mutableStateOf(people.firstOrNull()?.id) }
    var note by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    val send = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusWhenReady() }
    Panel(720) {
        Column(Modifier.padding(16.css), verticalArrangement = Arrangement.spacedBy(14.css)) {
            Heading("Recommend to Profile", "Share ${sheet.item.name.ifEmpty { "this title" }} with someone in your household.")
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.css), horizontalArrangement = Arrangement.spacedBy(14.css)) {
                itemsIndexed(people, key = { _, p -> p.id }) { index, person ->
                    Chip(
                        person.name.ifEmpty { "Profile" } + if (person.isKids) " (Kids)" else "",
                        Modifier.focusIf(first, index == 0), active = person.id == to,
                        leading = { ProfilePicture(person, null, 32, 16) },
                    ) {
                        to = person.id
                        send.tryFocus()
                    }
                }
            }
            BasicText("Personal note (optional)", style = sfText(15.cssText, 600, Text2))
            FormField(note, "You have to watch this!", limit = MAX_NOTE, onDone = { send.tryFocus() }) { note = it }
            sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
            Row(Modifier.padding(top = 8.css), horizontalArrangement = Arrangement.spacedBy(16.css)) {
                ActionButton(if (sheet.busy) "Sending…" else "Send Recommendation", SfIcons.Send, {
                    people.firstOrNull { it.id == to }?.let { household.sendRecommendation(it, note) }
                }, Modifier.focusRequester(send), primary = true, height = 50.css)
                ActionButton("Cancel", null, household::close, height = 50.css)
            }
        }
    }
}

/** The first row on Home while there are unread recommendations. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecommendedRow(unread: List<Recommendation>, household: HouseholdController, leave: () -> Unit) {
    Column(Modifier.padding(bottom = 20.css)) {
        RowTitle(HomeRow("household-recommendations", "Recommended for You", emptyList(), count = unread.size))
        CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
            LazyRow(
                Modifier.fillMaxWidth().horizontalFocusStop(),
                contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 16.css, bottom = 18.css),
                horizontalArrangement = Arrangement.spacedBy(18.css),
            ) {
                items(unread, key = { it.id }) { rec ->
                    CardFrame(rec.itemName, 400.css, 2.5f, { household.openRecommendation(rec) }, onHold = {
                        if (unread.size == 1) leave()
                        household.dismiss(rec)
                    }) { focused ->
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.width(107.css).fillMaxHeight().background(Sf.white(0.06f))) {
                                Artwork(rec.poster, 240, Modifier.fillMaxSize())
                            }
                            Column(Modifier.weight(1f).padding(16.css), verticalArrangement = Arrangement.spacedBy(8.css)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.css), verticalAlignment = Alignment.CenterVertically) {
                                    ProfilePicture(rec.senderFace, null, 26, 13)
                                    BasicText("From ${rec.sender}", style = sfText(14.cssText, 600, Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                BasicText(rec.itemName.ifEmpty { "Title" }, style = sfText(19.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BasicText(
                                    if (rec.note.isNotEmpty()) "“${rec.note}”" else if (focused) "Hold Select to dismiss" else "",
                                    style = sfText(14.5.cssText, color = if (rec.note.isEmpty()) Text3 else Text2, lineHeight = 20.cssText),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                item(key = "dismiss") {
                    ExploreCard(160.0, "Dismiss All", SfIcons.Close) {
                        leave()
                        household.markRead()
                    }
                }
            }
        }
    }
}

// Notifications

@Composable
internal fun BellButton(unread: Int, modifier: Modifier, onClick: () -> Unit) = Box {
    RoundButton(SfIcons.Bell, if (unread > 0) "Notifications, $unread unread" else "Notifications", onClick, modifier, size = 46.css)
    if (unread > 0) Box(
        Modifier.align(Alignment.TopEnd).offset(5.css, (-4).css).defaultMinSize(22.css, 22.css)
            .background(Sf.Red, RoundedCornerShape(50)).padding(horizontal = 5.css),
        contentAlignment = Alignment.Center,
    ) { BasicText(if (unread > 9) "9+" else "$unread", style = sfText(12.cssText, 800)) }
}

@Composable
private fun NotificationsPanel(state: HouseholdState, household: HouseholdController) {
    var tab by remember { mutableStateOf<NoticeKind?>(null) }
    val first = remember { FocusRequester() }
    val top = remember { FocusRequester() }
    val shown = state.notices.filter { tab == null || it.kind == tab }
    LaunchedEffect(Unit) { if (state.notices.isEmpty() || !first.focusWhenReady()) top.focusWhenReady() }
    val shape = RoundedCornerShape(20.css)
    Box(Modifier.fillMaxSize().padding(top = 14.css, end = 60.css, bottom = 30.css), contentAlignment = Alignment.TopEnd) {
        Column(
            Modifier.width(560.css).fillMaxHeight().background(PanelFill, shape).border(1.css, Sf.white(0.14f), shape).padding(18.css),
            verticalArrangement = Arrangement.spacedBy(16.css),
        ) {
            Row(Modifier.fillMaxWidth().padding(4.css), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Notifications", Modifier.weight(1f), style = sfText(24.cssText, 700))
                Chip("Mark all read", Modifier.dimmed(state.unreadNotices == 0), icon = SfIcons.Check) {
                    if (state.unreadNotices > 0) household.markAllRead()
                }
            }
            Row(Modifier.padding(4.css), horizontalArrangement = Arrangement.spacedBy(10.css)) {
                Chip("All", Modifier.focusRequester(top), active = tab == null) { tab = null }
                Chip("Recommendations", active = tab == NoticeKind.Recommendation) { tab = NoticeKind.Recommendation }
                Chip("New & Ready", active = tab == NoticeKind.Arrival) { tab = NoticeKind.Arrival }
            }
            if (shown.isEmpty()) EmptyNote("You're all caught up! Recommendations and fresh arrivals show up here.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.css)) {
                itemsIndexed(shown, key = { _, n -> n.key }) { index, notice ->
                    FocusRow(Modifier.focusIf(first, index == 0), { household.openNotice(notice) }) {
                        val rec = notice.recommendation
                        if (rec != null) ProfilePicture(rec.senderFace, null, 44, 12)
                        else Box(Modifier.size(44.css).background(Sf.white(0.08f), RoundedCornerShape(12.css)), contentAlignment = Alignment.Center) {
                            SfIcon(if (notice.request != null) SfIcons.Download else SfIcons.Film, 22.css, if (notice.request != null) Watched else Color.White)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.css)) {
                            BasicText(notice.title, style = sfText(16.cssText, if (notice.unread) 700 else 500), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val time = rec?.createdAtUtc ?: notice.request?.createdAt ?: notice.item?.dateCreated.orEmpty()
                            BasicText(listOf(notice.text, ago(time)).filter { it.isNotEmpty() }.joinToString(" · "),
                                style = sfText(14.cssText, color = Text2), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (notice.unread) Box(Modifier.size(10.css).background(Sf.Red, RoundedCornerShape(50)))
                    }
                }
            }
        }
    }
}

// Quick Connect

@Composable
private fun QuickConnectDialog(sheet: HouseholdSheet.QuickConnect, household: HouseholdController) {
    val name = household.profileName.ifEmpty { "this profile" }
    if (sheet.done) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.focusWhenReady() }
        Panel(480) {
            Column(Modifier.fillMaxWidth().padding(20.css), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.css)) {
                SfIcon(SfIcons.Check, 44.css, Watched)
                BasicText("Device connected", style = sfText(24.cssText, 800))
                BasicText("Your device is now signed in as $name.", style = sfText(16.cssText, color = Text2))
                ActionButton("Done", null, household::close, Modifier.focusRequester(focus), primary = true, height = 50.css)
            }
        }
    } else CodeDialog(
        length = 6, attempt = sheet.prompt.attempt, error = sheet.prompt.error, busy = sheet.prompt.busy, lockedUntil = 0,
        onSubmit = household::approve, onClose = household::close, visible = true,
    ) {
        CodeTitle("Quick Connect", "Enter the code shown on the other device's Jellyfin sign-in screen. It will sign in as $name.")
    }
}

// Watch stats

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatsPage(sheet: HouseholdSheet.Stats, controller: BrowseController) = HouseholdFrame {
    val household = controller.household
    val stats = sheet.stats
    if (stats == null) return@HouseholdFrame Waiting(sheet.error, household::openStats, household::close)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusWhenReady() }
    Column(Modifier.fillMaxSize().padding(top = 40.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
        PageHeading("YOUR ACTIVITY", "Watch Stats & Year in Review", household.profileName.ifEmpty { "Your Profile" }, Modifier.padding(horizontal = Gutter))
        ChipRow {
            itemsIndexed(sheet.periods) { index, period ->
                Chip(period.label, Modifier.focusIf(first, index == 0), active = period == sheet.period) { household.chooseStats(period) }
            }
        }
        if (stats.count == 0) return@Column EmptyNote("No completed movies or episodes recorded for this period yet.")
        CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 12.css, bottom = 60.css),
                verticalArrangement = Arrangement.spacedBy(20.css),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.css)) {
                        Figure("Watch Time", stats.time, stats.timeHint)
                        Figure("Movies", "${stats.movies}", "Completed films")
                        Figure("Episodes", "${stats.episodes}", stats.showsHint)
                        Figure("Top Genre", stats.genres.firstOrNull()?.name ?: "—", stats.genres.firstOrNull()?.let { "${it.count} titles" } ?: "No data")
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.css)) {
                        Ranking("Top Genres", stats.genres, "No genre tags found.", { "${it.count}" }) {
                            household.close(); controller.openGenreLink(it.name)
                        }
                        Ranking("Most-Watched Shows", stats.series, "No shows watched in this period.", { "${it.count} ep${if (it.count == 1) "" else "s"}" }) {
                            it.id?.let { id -> household.leaveFor(MediaItem(id = id, name = it.name, type = "Series")) }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.css)) {
                        Ranking("Favorite Eras", stats.decades, "No release years found.", { "${it.count}" }, null)
                        Ranking("Top Cast & Directors", stats.people, "No cast information found.", { "${it.count}" }) {
                            household.close(); controller.openPerson(Person(id = it.id, name = it.name))
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(14.css)) {
                        Heading("Recently Completed")
                        LazyRow(Modifier.fillMaxWidth().horizontalFocusStop(), contentPadding = PaddingValues(10.css), horizontalArrangement = Arrangement.spacedBy(18.css)) {
                            items(stats.recent, key = { it.key }) { item ->
                                val series = item.seriesId?.takeIf { item.isEpisode }
                                val shown = if (series != null) MediaItem(id = series, name = item.seriesName ?: item.name, type = "Series") else item
                                val image = item.posterImage() ?: ImageRef(shown.id, "Primary", null)
                                Column(Modifier.width(170.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
                                    CardFrame(shown.name, 170.css, 2f / 3f, { household.leaveFor(shown) }) {
                                        NoArtwork(shown.name)
                                        Artwork(image, 340, Modifier.fillMaxSize())
                                    }
                                    BasicText(shown.name, style = sfText(14.cssText, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.Figure(label: String, value: String, hint: String) {
    val shape = RoundedCornerShape(16.css)
    Column(
        Modifier.weight(1f).background(Sf.white(0.05f), shape).border(1.css, Hairline, shape).padding(20.css),
        verticalArrangement = Arrangement.spacedBy(6.css),
    ) {
        BasicText(label.uppercase(), style = sfText(12.5.cssText, 700, Text3, letterSpacing = 1.cssText))
        BasicText(value, style = sfText(32.cssText, 800), maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicText(hint, style = sfText(14.cssText, color = Text2), maxLines = 1)
    }
}

@Composable
private fun RowScope.Ranking(title: String, tallies: List<Tally>, empty: String, count: (Tally) -> String, open: ((Tally) -> Unit)?) {
    val shape = RoundedCornerShape(16.css)
    val most = tallies.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    Column(
        Modifier.weight(1f).background(Sf.white(0.03f), shape).border(1.css, Hairline, shape).padding(18.css),
        verticalArrangement = Arrangement.spacedBy(6.css),
    ) {
        BasicText(title, Modifier.padding(start = 8.css, bottom = 8.css), style = sfText(20.cssText, 700))
        if (tallies.isEmpty()) Note(empty)
        tallies.forEach { tally ->
            // Rows that lead nowhere still take focus, so the remote can scroll past them.
            FocusRow(onClick = { open?.invoke(tally) }) {
                BasicText(tally.name, Modifier.weight(1f), style = sfText(16.cssText, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.width(180.css).height(6.css).progressBar(tally.count.toFloat() / most))
                BasicText(count(tally), Modifier.width(70.css), style = sfText(15.cssText, 600, Text2).copy(textAlign = TextAlign.End), maxLines = 1)
            }
        }
    }
}
