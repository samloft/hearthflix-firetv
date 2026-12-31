package app.hearthflix.firetv.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.isTv
import app.hearthflix.firetv.data.discovery.status
import app.hearthflix.firetv.data.discovery.poster
import app.hearthflix.firetv.data.discovery.CalendarEntry
import app.hearthflix.firetv.data.discovery.CalendarGroup
import app.hearthflix.firetv.data.discovery.ComingSoon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import app.hearthflix.firetv.data.discovery.HomeContent
import app.hearthflix.firetv.data.discovery.HotTab
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import java.util.Locale

private const val CALENDAR_COLUMNS = 3
private val AccentText = Color(0xFFFF4B55)

/** The heading and tabs of the New & Popular page, and the choice of view on the Coming Soon tab. */
@Composable
internal fun HotHeader(content: HomeContent, state: BrowseState, controller: BrowseController) {
    val active = remember { FocusRequester() }
    Column(Modifier.padding(top = 10.css, bottom = 14.css)) {
        Row(
            Modifier.padding(horizontal = Gutter).padding(bottom = 10.css),
            horizontalArrangement = Arrangement.spacedBy(12.css), verticalAlignment = Alignment.CenterVertically,
        ) {
            val shape = RoundedCornerShape(6.css)
            Row(
                Modifier.background(Color(0x29F59E0B), shape).border(1.css, Color(0x70FBBF24), shape)
                    .padding(horizontal = 10.css, vertical = 5.css),
                horizontalArrangement = Arrangement.spacedBy(6.css), verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(SfIcons.Flame, 14.css, Color(0xFFFBBF24))
                BasicText("NEW & POPULAR", style = sfText(12.cssText, 800, Color(0xFFFDE68A)))
            }
            BasicText("Trending, Coming Soon & Fresh Arrivals", style = sfText(24.cssText, 700), maxLines = 1)
        }
        ChipRow(Modifier.focusProperties { onEnter = { active.tryFocus() } }) {
            items(HotTab.entries, key = { it.name }) { tab ->
                val count = content.hotCount(tab, state.soon)
                val chosen = tab == state.hotTab
                Chip(
                    if (count > 0) "${tab.label} $count" else tab.label,
                    if (chosen) Modifier.focusRequester(active) else Modifier, active = chosen,
                ) { controller.openHotTab(tab) }
            }
        }
        if (state.hotTab == HotTab.ComingSoon && state.soon.count > 0) ChipRow(Modifier.padding(top = 4.css)) {
            item(key = "calendar") {
                Chip("Calendar View", active = state.calendarView, icon = SfIcons.Calendar) { controller.showCalendar(true) }
            }
            item(key = "rows") { Chip("Row View", active = !state.calendarView) { controller.showCalendar(false) } }
        }
    }
}

/** The calendar, or what shows while there is nothing to list. */
internal fun LazyListScope.comingSoon(soon: ComingSoon, groups: List<CalendarGroup>, controller: BrowseController) {
    if (soon.count == 0) {
        item(key = "soon-empty") { NothingSoon(soon, controller::loadComingSoon) }
        return
    }
    for (group in groups) {
        item(key = "soon-${group.label}", contentType = "soon-title") {
            Row(
                Modifier.padding(horizontal = Gutter).padding(top = 12.css, bottom = 14.css),
                horizontalArrangement = Arrangement.spacedBy(9.css), verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(group.label, style = sfText(19.cssText, 800))
                BasicText(
                    "${group.entries.size}",
                    Modifier.background(Sf.white(0.09f), RoundedCornerShape(50)).padding(horizontal = 9.css, vertical = 3.css),
                    style = sfText(12.cssText, 700, Text2),
                )
            }
        }
        val lines = group.entries.chunked(CALENDAR_COLUMNS)
        items(lines.size, key = { "soon-${group.label}-$it" }, contentType = { "soon-line" }) { index ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Gutter).padding(bottom = 14.css).horizontalFocusStop(),
                horizontalArrangement = Arrangement.spacedBy(14.css), verticalAlignment = Alignment.CenterVertically,
            ) {
                lines[index].forEach { entry ->
                    CalendarCard(entry, Modifier.weight(1f)) {
                        entry.episode?.let(controller::openSeriesOf)
                        entry.request?.let(controller::openRequested)
                    }
                }
                repeat(CALENDAR_COLUMNS - lines[index].size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun NothingSoon(soon: ComingSoon, onRetry: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(top = 90.css),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.css),
) {
    when {
        soon.error != null -> {
            ErrorBox(soon.error, Modifier.widthIn(max = 700.css))
            SfButton("Try again", onRetry, icon = SfIcons.Refresh)
        }
        soon.loading -> {
            Spinner(40.css, color = Sf.Red)
            BasicText("Checking upcoming releases…", style = sfText(17.cssText, color = Text2))
        }
        else -> {
            SfIcon(SfIcons.Calendar, 52.css, Text3)
            BasicText("No scheduled upcoming airings right now", style = sfText(26.cssText, 700))
            BasicText(
                "Upcoming episodes for ongoing series in your library (and requested Seerr titles) appear here automatically.",
                Modifier.widthIn(max = 720.css), style = sfText(17.cssText, color = Text2).copy(textAlign = TextAlign.Center),
            )
        }
    }
}

/** Slightly larger than the web's card, so it reads from across a room. */
@Composable
private fun CalendarCard(entry: CalendarEntry, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Row(
        modifier
            .remembersFocus()
            .focusOutline(focused, 12.css)
            .background(Sf.white(if (focused) 0.12f else 0.04f), shape)
            .border(1.css, Sf.white(if (focused) 0.22f else 0.1f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(10.css),
        horizontalArrangement = Arrangement.spacedBy(10.css), verticalAlignment = Alignment.CenterVertically,
    ) {
        val tile = RoundedCornerShape(10.css)
        Column(
            Modifier.size(52.css, 64.css).background(Sf.Red.copy(alpha = 0.18f), tile).border(1.css, Sf.Red.copy(alpha = 0.45f), tile),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            BasicText(entry.date?.monthName ?: "TBA", style = sfText(12.cssText, 800, AccentText, letterSpacing = 0.7.cssText))
            BasicText(entry.date?.day?.toString() ?: "—", style = sfText(20.cssText, 800, lineHeight = 23.cssText))
        }
        Box(Modifier.size(76.css, 64.css).clip(RoundedCornerShape(8.css)).background(Sf.white(0.07f)), contentAlignment = Alignment.Center) {
            if (entry.image == null) SfIcon(SfIcons.Calendar, 24.css, Text3) else Artwork(
                entry.image, 240, Modifier.fillMaxSize(), alignment = if (entry.request != null) Alignment.TopCenter else Alignment.Center,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.css)) {
            BasicText(entry.title, style = sfText(16.cssText, 700, lineHeight = 19.cssText), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(entry.subtitle, style = sfText(14.cssText, color = Color(0xFF9CA3AF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.css)) {
            BasicText(
                entry.badge,
                Modifier.background(Sf.white(0.1f), RoundedCornerShape(50)).padding(horizontal = 8.css, vertical = 3.css),
                style = sfText(11.5.cssText, 800, Color(0xFFE5E7EB)), maxLines = 1,
            )
            entry.countdown?.let { BasicText(it, style = sfText(13.cssText, 700, AccentText), maxLines = 1) }
        }
    }
}

internal fun requestedMeta(request: SeerrRequestDto): String =
    listOf(request.year, if (request.isTv) "Series" else "Film").filter { it.isNotBlank() }.joinToString(" · ")
