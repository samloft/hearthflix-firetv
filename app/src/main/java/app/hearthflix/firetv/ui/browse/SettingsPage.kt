package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.RowScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.discovery.AutoSkip
import app.hearthflix.firetv.data.discovery.BADGE_CHOICES
import app.hearthflix.firetv.data.discovery.LayoutEntry
import app.hearthflix.firetv.data.discovery.LayoutSetup
import app.hearthflix.firetv.data.discovery.SettingsDraft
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

private enum class Section(val label: String, val icon: ImageVector) {
    Playback("Playback", SfIcons.Play),
    Appearance("Appearance", SfIcons.Eye),
    Rows("Home Rows", SfIcons.Episodes),
    Tabs("Menu Tabs", SfIcons.Sliders),
}

private enum class Question { Discard, Reset }

private typealias Edit = ((SettingsDraft) -> SettingsDraft) -> Unit

/** A profile's playback, badge and layout settings. Nothing is stored until Save is pressed. */
@Composable
internal fun SettingsPage(sheet: Sheet.Settings, controller: BrowseController, close: () -> Unit) {
    val form = sheet.form
    val draft = sheet.draft
    var question by remember { mutableStateOf<Question?>(null) }
    val memory = remember { FocusMemory() }
    val changed = form != null && draft != form.initial

    fun leave() {
        if (sheet.saving) return
        if (changed) question = Question.Discard else close()
    }
    BackHandler(onBack = ::leave)

    Box(Modifier.fillMaxSize().background(Sf.Background)) {
        CompositionLocalProvider(LocalFocusMemory provides memory) {
            if (form == null || draft == null) Waiting(sheet.error, controller::openSettings, close)
            else Editor(form.setup, draft, sheet, controller, ::leave) { question = Question.Reset }
        }
        when (question) {
            Question.Discard -> Confirm(
                "Save your changes?", "You changed some settings and haven't saved them.",
                "Save", { question = null; controller.saveSettings() },
                "Discard", close,
            ) { question = null }
            Question.Reset -> Confirm(
                "Use server defaults?",
                "This resets badges, Home rows and menu tabs, along with the theme, sizes and language chosen on the web. Playback settings stay as they are.",
                "Cancel", { question = null },
                "Reset", { question = null; controller.resetLayout() },
            ) { question = null }
            null -> Unit
        }
    }
    memory.ReturnWhenUncovered(question != null)
}

@Composable
internal fun Waiting(error: String?, retry: () -> Unit, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.css, Alignment.CenterVertically),
    ) {
        if (error == null) {
            Spinner(52.css, color = Sf.Red)
        } else {
            LaunchedEffect(Unit) { focus.focusWhenReady() }
            ErrorBox(error, Modifier.width(700.css))
            Row(horizontalArrangement = Arrangement.spacedBy(16.css)) {
                ActionButton("Try again", SfIcons.Refresh, retry, Modifier.focusRequester(focus), primary = true)
                ActionButton("Close", null, close)
            }
        }
    }
}

@Composable
private fun Editor(
    setup: LayoutSetup,
    draft: SettingsDraft,
    sheet: Sheet.Settings,
    controller: BrowseController,
    leave: () -> Unit,
    reset: () -> Unit,
) {
    var section by remember { mutableStateOf(Section.Playback) }
    val tabs = remember { Section.entries.associateWith { FocusRequester() } }
    val first = remember { FocusRequester() }
    val edit: Edit = controller::editSettings
    LaunchedEffect(Unit) { tabs.getValue(section).focusWhenReady() }

    Row(Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 48.css), horizontalArrangement = Arrangement.spacedBy(48.css)) {
        Column(
            Modifier.width(290.css).fillMaxHeight()
                // Coming back from the right lands on the open section, wherever the focus was.
                .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Left) tabs.getValue(section).tryFocus() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.css),
        ) {
            BasicText("Settings", style = sfText(38.cssText, 800, letterSpacing = (-0.8).cssText))
            BasicText(
                "Saved to this profile, so they apply on the web too.", Modifier.padding(bottom = 22.css),
                style = sfText(15.cssText, color = Text2, lineHeight = 22.cssText),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.css)) {
                Section.entries.forEach { one ->
                    SectionTab(one, one == section, Modifier.focusRequester(tabs.getValue(one))) { section = one }
                }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(horizontal = 6.css), verticalArrangement = Arrangement.spacedBy(16.css)) {
                WideButton(if (sheet.saving) "Saving…" else "Save", controller::saveSettings, primary = true)
                WideButton("Cancel", leave)
                if (setup.customised) WideButton("Use Server Default", { if (!sheet.saving) reset() })
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.css)) {
            sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
            key(section) {
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Right) first.tryFocus() } }
                        .focusGroup(),
                ) {
                    when (section) {
                        Section.Playback -> PlaybackSettings(setup, draft, first, edit)
                        Section.Appearance -> AppearanceSettings(setup, draft, first, edit)
                        Section.Rows -> LayoutList(
                            "Home Screen Row Order", "Untick a row to hide it. Rows with nothing in them stay hidden.",
                            draft.rowEntries(), first, canToggle = true,
                            onToggle = { id -> edit { it.toggleRow(id) } },
                            onMove = { id, by -> edit { it.moveRow(id, by) } },
                        )
                        Section.Tabs -> LayoutList(
                            "Top Bar Order",
                            if (setup.access.hideTabs) "Home is always first. A library tab replaces the built-in tab it matches."
                            else "This sign-in can change the order of tabs but can't hide them.",
                            draft.tabEntries(setup), first, canToggle = setup.access.hideTabs,
                            onToggle = { id -> edit { it.toggleTab(id) } },
                            onMove = { id, by -> edit { it.moveTab(setup, id, by) } },
                            onResetOrder = { edit { it.resetTabOrder(setup) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTab(section: Section, active: Boolean, modifier: Modifier, choose: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    val ink = if (focused) Color(0xFF0B0B0B) else if (active) Color.White else Text2
    Row(
        modifier
            .remembersFocus()
            // Moving through the list shows each section, so one press right enters it.
            .onFocusChanged { if (it.isFocused) choose() }
            .fillMaxWidth()
            .background(if (focused) Color.White else if (active) Sf.white(0.12f) else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = choose)
            .semantics { selected = active }
            .height(56.css)
            .padding(horizontal = 18.css),
        horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(section.icon, 20.css, if (active && !focused) Sf.Red else ink)
        BasicText(section.label, style = sfText(18.cssText, 700, ink), maxLines = 1)
    }
}

@Composable
internal fun WideButton(text: String, onClick: () -> Unit, primary: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Box(
        Modifier
            .remembersFocus()
            .focusOutline(focused, 12.css)
            .fillMaxWidth()
            .background(if (primary) Sf.Red else Sf.white(if (focused) 0.2f else 0.08f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(50.css),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = sfText(17.cssText, 700), maxLines = 1) }
}

@Composable
internal fun Heading(title: String, hint: String? = null, modifier: Modifier = Modifier) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.css)) {
        BasicText(title, style = sfText(24.cssText, 700))
        if (hint != null) BasicText(hint, style = sfText(15.cssText, color = Text2, lineHeight = 22.cssText))
    }

@Composable
internal fun Card(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.css)
    Column(
        Modifier.fillMaxWidth().background(Sf.white(0.04f), shape).border(1.css, Hairline, shape).padding(10.css),
        verticalArrangement = Arrangement.spacedBy(4.css),
    ) { content() }
}

@Composable
private fun PlaybackSettings(setup: LayoutSetup, draft: SettingsDraft, first: FocusRequester, edit: Edit) =
    Column(verticalArrangement = Arrangement.spacedBy(18.css)) {
        Heading("Playback Preferences")
        Card {
            SwitchRow("Autoplay next episode", "Starts the next episode when one ends.", draft.autoplayNext, Modifier.focusRequester(first)) {
                edit { it.copy(autoplayNext = !it.autoplayNext) }
            }
            if (setup.previewsAllowed) {
                SwitchRow("Muted hero video previews", "Plays a short trailer in the banner at the top of Home, when the server has the trailer file.", draft.previews) {
                    edit { it.copy(previews = !it.previews) }
                }
                if (setup.soundAllowed) SwitchRow("Hero Trailer Audio", "Fades the trailer's sound in. Remembered on this TV only.", draft.sound) {
                    edit { it.copy(sound = !it.sound) }
                }
            } else Note("The server has turned off trailer previews in the Home banner.")
        }
        if (setup.access.autoSkip) {
            Heading("Intro & Recap Skipping")
            Card {
                AutoSkip.entries.forEach { mode ->
                    ChoiceRow(mode.label, mode == draft.autoSkip) { edit { it.copy(autoSkip = mode) } }
                }
            }
        } else Note("The server has turned off automatic skipping.")
    }

@Composable
private fun AppearanceSettings(setup: LayoutSetup, draft: SettingsDraft, first: FocusRequester, edit: Edit) =
    Column(verticalArrangement = Arrangement.spacedBy(18.css)) {
        Heading("Poster Badges", "How resolution, HDR and audio badges look on posters.")
        val server = BADGE_CHOICES.firstOrNull { it.first == setup.serverBadge }?.second ?: "Pills"
        Card {
            BADGE_CHOICES.forEach { (id, label) ->
                ChoiceRow(if (id.isEmpty()) "$label ($server)" else label, id == draft.badge,
                    if (id.isEmpty()) Modifier.focusRequester(first) else Modifier,
                ) { edit { it.copy(badge = id) } }
            }
        }
    }

@Composable
internal fun Note(text: String) = BasicText(text, Modifier.padding(16.css), style = sfText(15.cssText, color = Text3))

@Composable
private fun SettingRow(modifier: Modifier, role: Role, on: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Row(
        modifier
            .remembersFocus()
            .fillMaxWidth()
            .background(if (focused) Sf.white(0.12f) else Color.Transparent, shape)
            .border(2.css, if (focused) Color.White else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = role, onClick = onClick)
            .semantics { stateDescription = if (on) "On" else "Off" }
            .padding(horizontal = 16.css, vertical = 14.css),
        horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun SwitchRow(title: String, hint: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SettingRow(modifier, Role.Switch, on, onClick) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.css)) {
        BasicText(title, style = sfText(18.cssText, 600))
        BasicText(hint, style = sfText(14.5.cssText, color = Text2))
    }
    Box(
        Modifier.size(56.css, 32.css).background(if (on) Sf.Red else Sf.white(0.22f), RoundedCornerShape(50)).padding(4.css),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(24.css).background(Color.White, RoundedCornerShape(50))) }
}

@Composable
internal fun ChoiceRow(title: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SettingRow(modifier, Role.RadioButton, on, onClick) {
    Box(
        Modifier.size(24.css).border(2.css, if (on) Sf.Red else Sf.white(0.5f), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center,
    ) { if (on) Box(Modifier.size(12.css).background(Sf.Red, RoundedCornerShape(50))) }
    BasicText(title, style = sfText(17.cssText, 600))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LayoutList(
    title: String,
    hint: String,
    entries: List<LayoutEntry>,
    first: FocusRequester,
    canToggle: Boolean,
    onToggle: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onResetOrder: (() -> Unit)? = null,
) = Column(verticalArrangement = Arrangement.spacedBy(14.css)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.css)) {
        Heading(title, hint, Modifier.weight(1f))
        if (onResetOrder != null) Chip("Reset Order", Modifier.padding(end = 8.css), icon = SfIcons.Restart, onClick = onResetOrder)
    }
    val list = rememberLazyListState()
    var moved by remember { mutableStateOf<String?>(null) }
    // Moving an entry doesn't move the focus, so the list has to be told to follow it.
    LaunchedEffect(entries) {
        val index = entries.indexOfFirst { it.id == moved }
        moved = null
        if (index < 0) return@LaunchedEffect
        val shown = list.layoutInfo.visibleItemsInfo
        val bottom = list.layoutInfo.viewportEndOffset
        val item = shown.firstOrNull { it.index == index }
        if (item == null || item.offset < 0 || index == 0) list.animateScrollToItem(maxOf(0, index - 1))
        else if (item.offset + item.size > bottom) list.animateScrollBy((item.offset + item.size - bottom + item.size / 2).toFloat())
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(vertical = 8.css),
            verticalArrangement = Arrangement.spacedBy(6.css),
        ) {
            // Keyed, so the focus travels with the entry being moved.
            itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
                EntryRow(entry, index > 0, index < entries.lastIndex, canToggle, first.takeIf { index == 0 }, { onToggle(entry.id) }) {
                    moved = entry.id
                    onMove(entry.id, it)
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: LayoutEntry, up: Boolean, down: Boolean, canToggle: Boolean, first: FocusRequester?, onToggle: () -> Unit, onMove: (Int) -> Unit,
) =
    Row(
        Modifier.fillMaxWidth().padding(end = 8.css),
        horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        val shape = RoundedCornerShape(12.css)
        Row(
            Modifier
                .weight(1f)
                .background(Sf.white(if (focused) 0.14f else 0.05f), shape)
                .border(2.css, if (focused) Color.White else Color.Transparent, shape)
                .then(
                    if (canToggle) (if (first != null) Modifier.focusRequester(first) else Modifier).remembersFocus()
                        .clickable(interaction, indication = null, role = Role.Checkbox, onClick = onToggle)
                        .semantics { stateDescription = if (entry.shown) "Shown" else "Hidden" }
                    else Modifier,
                )
                .height(54.css)
                .padding(horizontal = 16.css),
            horizontalArrangement = Arrangement.spacedBy(16.css), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canToggle) {
                val box = RoundedCornerShape(6.css)
                Box(
                    Modifier.size(26.css).background(if (entry.shown) Sf.Red else Color.Transparent, box)
                        .border(2.css, if (entry.shown) Sf.Red else Sf.white(0.5f), box),
                    contentAlignment = Alignment.Center,
                ) { if (entry.shown) SfIcon(SfIcons.BoldCheck, 18.css) }
            }
            BasicText(
                entry.label, Modifier.weight(1f), style = sfText(17.cssText, 600, if (entry.shown) Color.White else Text3),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            entry.note?.let { BasicText(it, style = sfText(14.cssText, color = Text3), maxLines = 1) }
        }
        // Kept focusable at the ends of the list, so the focus isn't lost on arriving there.
        MoveButton(SfIcons.ArrowUp, "Move ${entry.label} up", up, first.takeIf { !canToggle }) { onMove(-1) }
        MoveButton(SfIcons.ArrowDown, "Move ${entry.label} down", down, null) { onMove(1) }
    }

@Composable
private fun MoveButton(icon: ImageVector, label: String, enabled: Boolean, first: FocusRequester?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        (if (first != null) Modifier.focusRequester(first) else Modifier)
            .remembersFocus()
            .focusOutline(focused, 23.css)
            .size(46.css)
            .background(Sf.white(if (focused) 0.22f else 0.07f), RoundedCornerShape(50))
            .clickable(interaction, indication = null, role = Role.Button) { if (enabled) onClick() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { SfIcon(icon, 20.css, modifier = Modifier.dimmed(!enabled)) }
}

@Composable
internal fun Confirm(title: String, text: String, first: String, onFirst: () -> Unit, second: String, onSecond: () -> Unit, dismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    BackHandler(onBack = dismiss)
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Box(Modifier.fillMaxSize().background(Color(0xB306070A)).focusTrap(), contentAlignment = Alignment.Center) {
        Panel(560) {
            Column(Modifier.padding(16.css), verticalArrangement = Arrangement.spacedBy(14.css)) {
                BasicText(title, style = sfText(24.cssText, 700))
                BasicText(text, style = sfText(16.cssText, color = Text2, lineHeight = 24.cssText))
                Row(Modifier.padding(top = 10.css), horizontalArrangement = Arrangement.spacedBy(16.css)) {
                    ActionButton(first, null, onFirst, Modifier.focusRequester(focus), primary = true, height = 50.css)
                    ActionButton(second, null, onSecond, height = 50.css)
                }
            }
        }
    }
}
