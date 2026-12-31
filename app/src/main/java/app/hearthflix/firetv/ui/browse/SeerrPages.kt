package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.discovery.cancellable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import app.hearthflix.firetv.data.discovery.ago
import androidx.compose.foundation.border
import app.hearthflix.firetv.data.discovery.poster
import androidx.compose.foundation.lazy.LazyColumn
import app.hearthflix.firetv.data.discovery.status
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.CompositionLocalProvider
import app.hearthflix.firetv.data.discovery.seerrStatus
import app.hearthflix.firetv.data.discovery.RequestFilter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.SeerrSeason
import app.hearthflix.firetv.data.discovery.SeerrDraft
import app.hearthflix.firetv.data.discovery.StatusPill
import app.hearthflix.firetv.data.discovery.Tone
import app.hearthflix.firetv.data.discovery.formatRuntime
import app.hearthflix.firetv.data.discovery.isTv
import app.hearthflix.firetv.data.discovery.libraryId
import app.hearthflix.firetv.data.discovery.seerrPill
import app.hearthflix.firetv.data.discovery.trackerPill
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.components.dimmed
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import java.util.Locale

/** A Seerr title in search results. */
@Composable
internal fun SeerrCard(title: SeerrRequestDto, width: Dp = 204.css, onClick: () -> Unit) =
    CardFrame(title.title, width, 2f / 3f, onClick) {
        val image = title.poster
        if (image == null) NoArtwork(title.title) else Artwork(image, 400, Modifier.fillMaxSize())
        val pill = seerrPill(title.mediaStatus, title.statusLabel, title.downloadProgress)
        Pill(if (pill.tone == Tone.Plain) StatusPill("+ Request", Tone.Plain) else pill, 12.0, Modifier.padding(8.css), solid = true)
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xF2000000))).padding(12.css),
            verticalArrangement = Arrangement.spacedBy(4.css, Alignment.Bottom),
        ) {
            if (image != null) BasicText(title.title, style = sfText(15.cssText, 700, lineHeight = 18.cssText), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(requestedMeta(title), style = sfText(12.cssText, color = Text2), maxLines = 1)
        }
    }

/** A title in Seerr, where it can be requested or a pending request withdrawn. */
@Composable
internal fun RequestedDetails(sheet: Sheet.Requested, household: HouseholdController) {
    val request = sheet.request
    val details = sheet.details
    val draft = sheet.draft?.takeIf { household.access.seerr }
    val close = { household.closeSeerr(sheet) }
    BackHandler(onBack = close)
    val focus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    val library = libraryId(details?.jellyfinMediaId ?: request.jellyfinMediaId)
    val offers = draft?.offersRequest == true
    val cancels = draft?.canCancel == true
    LaunchedEffect(sheet.loading, offers, cancels, library) {
        if (offers || cancels || library != null) focus.focusWhenReady() else closeFocus.focusWhenReady()
    }
    val seasons = if (request.isTv) details?.seasons.orEmpty() else emptyList()

    Panel(if (seasons.isEmpty()) 900 else 1240) {
        Row(Modifier.padding(18.css), horizontalArrangement = Arrangement.spacedBy(28.css)) {
            Box(Modifier.size(260.css, 390.css).clip(RoundedCornerShape(10.css)).background(Sf.white(0.08f)), contentAlignment = Alignment.Center) {
                val poster = request.poster
                if (poster == null) SfIcon(SfIcons.Film, 48.css, Text3) else Artwork(poster, 400, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).heightIn(min = 390.css), verticalArrangement = Arrangement.spacedBy(12.css)) {
                BasicText("SEERR", style = sfText(12.cssText, 800, Sf.Red, letterSpacing = 1.5.cssText))
                BasicText(request.title, style = sfText(28.cssText, 700), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(
                    details?.rating?.takeIf { it > 0 }?.let { String.format(Locale.US, "★ %.1f", it) },
                    requestedMeta(request),
                    details?.let { formatRuntime(it.runtimeMinutes * 600_000_000L) },
                    details?.genres?.take(2)?.joinToString(", ")?.ifEmpty { null },
                )
                BasicText(facts.joinToString(" · "), style = sfText(15.cssText, 500, Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.css), verticalAlignment = Alignment.CenterVertically) {
                    Pill(if (request.statusKey.isNotEmpty()) request.trackerPill else sheet.draft?.pill ?: seerrPill(request.mediaStatus, request.statusLabel, request.downloadProgress))
                    if (request.seasons.isNotEmpty()) BasicText(
                        request.seasons.joinToString(", ", prefix = if (request.seasons.size == 1) "Season " else "Seasons "),
                        style = sfText(15.cssText, 600, Text2), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(Modifier.heightIn(min = 120.css)) {
                    if (sheet.loading) Spinner(26.css)
                    else if (details != null) BasicText(
                        details.overview.ifEmpty { "No synopsis available on TMDB." },
                        style = sfText(16.cssText, color = Text2, lineHeight = 23.cssText), maxLines = 5, overflow = TextOverflow.Ellipsis,
                    )
                }
                sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
                if (draft != null && draft.canChooseServer) {
                    BasicText("Quality / Target Server", style = sfText(14.cssText, 600, Text2))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
                        draft.details.servers.forEach { server ->
                            Chip(server.name + if (server.is4k) " (4K)" else "", active = server.id == draft.serverId) {
                                household.editSeerr { it.copy(serverId = server.id) }
                            }
                        }
                    }
                }
                FlowRow(Modifier.padding(top = 8.css), horizontalArrangement = Arrangement.spacedBy(14.css), verticalArrangement = Arrangement.spacedBy(14.css)) {
                    if (draft != null && offers) ActionButton(
                        if (sheet.busy) "Requesting…" else draft.submitLabel, SfIcons.Plus, household::submitSeerr,
                        Modifier.focusRequester(focus).dimmed(!draft.canSubmit), primary = true, height = 48.css,
                    )
                    if (library != null) ActionButton("Open in Library", SfIcons.Play, {
                        household.leaveFor(MediaItem(id = library, name = request.title, type = if (request.isTv) "Series" else "Movie"))
                    }, Modifier.focusIf(focus, !offers), primary = !offers, height = 48.css)
                    if (cancels) ActionButton(
                        if (sheet.busy) "Cancelling…" else "Cancel Request", SfIcons.Close, household::cancelSeerr,
                        Modifier.focusIf(focus, !offers && library == null), height = 48.css,
                    )
                    ActionButton("Close", null, close, Modifier.focusRequester(closeFocus), height = 48.css)
                }
            }
            if (seasons.isNotEmpty()) SeasonPicker(seasons, draft, household)
        }
    }
}

@Composable
private fun SeasonPicker(seasons: List<SeerrSeason>, draft: SeerrDraft?, household: HouseholdController) {
    Column(Modifier.width(360.css), verticalArrangement = Arrangement.spacedBy(12.css)) {
        val choosing = draft != null && draft.open.isNotEmpty()
        BasicText(if (choosing) "Select Seasons to Request" else "Seasons", style = sfText(18.cssText, 700))
        if (choosing && draft != null) {
            if (draft.canChooseSeasons) Chip(
                if (draft.seasons.size == draft.open.size) "Clear All" else "Select All (${draft.open.size})",
                Modifier.padding(6.css),
            ) { household.editSeerr { it.toggleAll() } }
            else BasicText("Full-series mode is active in Seerr — all unrequested seasons are requested together.", style = sfText(14.cssText, color = Text2, lineHeight = 20.cssText))
        }
        LazyColumn(Modifier.heightIn(max = 480.css), verticalArrangement = Arrangement.spacedBy(6.css)) {
            items(seasons, key = { it.seasonNumber }) { season ->
                val open = draft != null && season.seasonNumber in draft.open
                val on = open && season.seasonNumber in draft!!.seasons
                FocusRow(onClick = { if (open) household.editSeerr { it.toggle(season.seasonNumber) } }) {
                    if (open) {
                        val box = RoundedCornerShape(6.css)
                        Box(
                            Modifier.size(24.css).background(if (on) Sf.Red else Color.Transparent, box).border(2.css, if (on) Sf.Red else Sf.white(0.5f), box),
                            contentAlignment = Alignment.Center,
                        ) { if (on) SfIcon(SfIcons.BoldCheck, 16.css) }
                    }
                    val about = listOfNotNull(
                        season.year.ifEmpty { null },
                        if (season.episodeCount > 0) "${season.episodeCount} episode${if (season.episodeCount == 1) "" else "s"}" else null,
                    ).joinToString(" · ")
                    TwoLines(season.name.ifEmpty { "Season ${season.seasonNumber}" }, about, Modifier.weight(1f))
                    if (seerrStatus(season.status) != 1) Pill(seerrPill(season.status, season.statusLabel), 12.0)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RequestsPage(sheet: HouseholdSheet.Requests, requests: List<SeerrRequestDto>?, controller: BrowseController) {
    val household = controller.household
    val first = remember { FocusRequester() }
    HouseholdFrame(first) { ask ->
        if (requests == null) return@HouseholdFrame Waiting(sheet.error, household::loadRequests, household::close)
        val shown = sheet.filter.apply(requests)
        LaunchedEffect(Unit) { first.focusWhenReady() }
        Column(Modifier.fillMaxSize().padding(top = 40.css), verticalArrangement = Arrangement.spacedBy(12.css)) {
            PageHeading("SEERR TRACKER", "Media Requests", "Track requested movies and TV seasons from queue to download to ready-to-watch.", Modifier.padding(horizontal = Gutter)) {
                Chip("Find Something", icon = SfIcons.Search) {
                    household.close()
                    controller.openSearch()
                }
                Chip("Refresh", icon = SfIcons.Refresh, onClick = household::loadRequests)
            }
            ChipRow {
                itemsIndexed(RequestFilter.entries) { index, filter ->
                    Chip("${filter.label} ${filter.apply(requests).size}", Modifier.focusIf(first, index == 0), active = filter == sheet.filter) {
                        household.filterRequests(filter)
                    }
                }
            }
            sheet.error?.let { ErrorBox(it, Modifier.padding(horizontal = Gutter)) }
            if (shown.isEmpty()) EmptyNote(
                if (requests.isEmpty()) "No media requests yet. Search for any movie or show to request it!"
                else "No requests match this filter right now.",
            )
            CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
                LazyColumn(
                    Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 8.css, bottom = 60.css),
                    verticalArrangement = Arrangement.spacedBy(10.css),
                ) {
                    itemsIndexed(shown, key = { index, r -> if (r.requestId > 0) r.requestId else "i$index" }) { _, request ->
                        Row(horizontalArrangement = Arrangement.spacedBy(18.css), verticalAlignment = Alignment.CenterVertically) {
                            FocusRow(Modifier.weight(1f), { household.openRequest(request) }) {
                                Box(Modifier.size(60.css, 90.css).clip(RoundedCornerShape(6.css)).background(Sf.white(0.08f)), contentAlignment = Alignment.Center) {
                                    val poster = request.poster
                                    if (poster == null) SfIcon(SfIcons.Film, 24.css, Text3) else Artwork(poster, 160, Modifier.fillMaxSize())
                                }
                                val about = listOfNotNull(
                                    requestedMeta(request),
                                    request.seasons.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Seasons: "),
                                    ago(request.createdAt).ifEmpty { null },
                                ).joinToString(" · ")
                                TwoLines(request.title.ifEmpty { "Requested Title" }, about, Modifier.weight(1f))
                                request.downloadProgress?.takeIf { it > 0 }?.let { Box(Modifier.width(160.css).height(6.css).progressBar(it / 100f)) }
                                Pill(request.trackerPill)
                            }
                            if (request.cancellable) Chip(if (sheet.cancelling == request.requestId) "Cancelling…" else "Cancel", icon = SfIcons.Close) {
                                ask(confirm("Cancel this request?", "“${request.title}” will be withdrawn from Seerr.", "Cancel Request") {
                                    first.tryFocus()
                                    household.cancelListed(request)
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
