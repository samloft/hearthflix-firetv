package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.discovery.requestKey
import app.hearthflix.firetv.data.discovery.MemorySeenNotices
import app.hearthflix.firetv.data.discovery.SeenNotices
import app.hearthflix.firetv.data.discovery.SeerrDraft
import app.hearthflix.firetv.data.discovery.HeroPreview
import app.hearthflix.firetv.data.discovery.MemoryPreviewSound
import app.hearthflix.firetv.data.discovery.PreviewSound
import app.hearthflix.firetv.data.discovery.SavedSettings
import app.hearthflix.firetv.data.discovery.SettingsDraft
import app.hearthflix.firetv.data.discovery.SettingsForm
import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.Bedtime
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.Person
import app.hearthflix.firetv.data.api.SeerrDetailsDto
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.TrailerDto
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.api.normaliseId
import app.hearthflix.firetv.data.discovery.CalendarGroup
import app.hearthflix.firetv.data.discovery.Catalog
import app.hearthflix.firetv.data.discovery.ComingSoon
import app.hearthflix.firetv.data.discovery.GridSource
import app.hearthflix.firetv.data.discovery.HomeContent
import app.hearthflix.firetv.data.discovery.HomeRow
import app.hearthflix.firetv.data.discovery.HotTab
import app.hearthflix.firetv.data.discovery.KidsWorld
import app.hearthflix.firetv.data.discovery.LibraryFacets
import app.hearthflix.firetv.data.discovery.LibraryPage
import app.hearthflix.firetv.data.discovery.LibraryQuery
import app.hearthflix.firetv.data.discovery.LibraryScope
import app.hearthflix.firetv.data.discovery.LibrarySort
import app.hearthflix.firetv.data.discovery.MemorySearchHistory
import app.hearthflix.firetv.data.discovery.MyListFilter
import app.hearthflix.firetv.data.discovery.PagedItems
import app.hearthflix.firetv.data.discovery.PersonalRows
import app.hearthflix.firetv.data.discovery.SearchHistory
import app.hearthflix.firetv.data.discovery.SearchTab
import app.hearthflix.firetv.data.discovery.UpcomingEpisode
import app.hearthflix.firetv.data.discovery.collectionProgress
import app.hearthflix.firetv.data.discovery.comingSoonCalendar
import app.hearthflix.firetv.data.discovery.commonGenres
import app.hearthflix.firetv.data.discovery.isPlayableVideo
import app.hearthflix.firetv.data.discovery.moved
import app.hearthflix.firetv.data.discovery.nextEpisode
import app.hearthflix.firetv.data.discovery.searchLocally
import app.hearthflix.firetv.data.discovery.withSearch
import app.hearthflix.firetv.data.playback.PlannedTracks
import app.hearthflix.firetv.data.playback.PlayChoice
import app.hearthflix.firetv.data.playback.PlayQueue
import app.hearthflix.firetv.data.playback.TrackMemory
import app.hearthflix.firetv.data.playback.planTracks
import app.hearthflix.firetv.playback.PlayRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Page(
    val category: String,
    val hero: List<MediaItem>,
    val rows: List<HomeRow>,
    /** Set on the Coming Soon tab while it is shown as a calendar. */
    val calendar: List<CalendarGroup> = emptyList(),
)

data class SearchState(
    val query: String = "",
    val results: List<MediaItem> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val episodes: List<MediaItem> = emptyList(),
    val people: List<MediaItem> = emptyList(),
    val genres: List<String> = emptyList(),
    val tab: SearchTab = SearchTab.All,
    val recent: List<String> = emptyList(),
    /** How far through the server's results this has got. */
    val found: PagedItems = PagedItems(more = false),
    /** What Seerr found, including titles the library has. */
    val seerr: List<SeerrRequestDto> = emptyList(),
    val seerrBusy: Boolean = false,
)

data class BrowserState(
    val scope: LibraryScope,
    val query: LibraryQuery = LibraryQuery(),
    val facets: LibraryFacets = LibraryFacets(),
    val list: PagedItems = PagedItems(),
    /** What is known about the person whose titles these are. */
    val about: MediaItem? = null,
)

/** A window over the current page. */
sealed interface Sheet {
    data class Actions(val item: MediaItem, val inResume: Boolean, val onPage: Boolean = false) : Sheet
    /** The less used actions of a title's page. [target] is what Play would start. */
    data class More(val item: MediaItem, val target: MediaItem?) : Sheet
    data class MediaInfo(val item: MediaItem, val sourceId: String?, val showPath: Boolean) : Sheet
    /** With no [item], this only creates a playlist. */
    data class AddToPlaylist(val item: MediaItem?, val busy: Boolean = false, val error: String? = null) : Sheet
    data class Upcoming(val entry: UpcomingEpisode) : Sheet
    data object ManageResume : Sheet
    data class Settings(
        val form: SettingsForm? = null,
        val draft: SettingsDraft? = null,
        val saving: Boolean = false,
        val error: String? = null,
    ) : Sheet
    /** A Seerr title. [back] is the window to return to. */
    data class Requested(
        val request: SeerrRequestDto,
        val details: SeerrDetailsDto? = null,
        val loading: Boolean = true,
        val error: String? = null,
        val draft: SeerrDraft? = null,
        val busy: Boolean = false,
        val back: Sheet? = null,
    ) : Sheet
}

/** A title taken out of Continue Watching, kept so that it can be put back. */
data class Removed(val item: MediaItem, val before: UserData)

data class DetailsState(
    /** What was opened. Shown until [full] arrives. */
    val opened: MediaItem,
    val full: MediaItem? = null,
    val episodes: List<MediaItem> = emptyList(),
    val season: Int? = null,
    val collection: List<MediaItem> = emptyList(),
    val similar: List<MediaItem> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val fromSurprise: Boolean = false,
    val trailer: TrailerDto = TrailerDto(),
    /** Set when this page is a list of titles and not one title. */
    val browser: BrowserState? = null,
    val choice: PlayChoice? = null,
    /** The full details of the episode a series' Play button starts, for its tracks. */
    val upNext: MediaItem? = null,
    val extras: List<MediaItem> = emptyList(),
    val laterParts: List<MediaItem> = emptyList(),
    val upcoming: List<MediaItem> = emptyList(),
    /** A playlist's entries, in order. */
    val entries: List<MediaItem> = emptyList(),
) {
    val item: MediaItem get() = full ?: opened
}

data class BrowseState(
    val content: HomeContent? = null,
    val category: String = "all",
    /** The Kids World chosen on the home page. */
    val world: KidsWorld = KidsWorld.All,
    val page: Page? = null,
    val error: String? = null,
    /** Set while the search page is open. */
    val search: SearchState? = null,
    /** Open details windows, the visible one last. */
    val details: List<DetailsState> = emptyList(),
    /** Changes made here that the loaded lists don't include yet. */
    val changed: Map<String, UserData> = emptyMap(),
    val message: String? = null,
    /** Set while a Kids profile is closed for the night. */
    val bedtime: Bedtime? = null,
    val sheet: Sheet? = null,
    val listFilter: MyListFilter = MyListFilter.All,
    /** The end of the page's "All ..." grid, once it has started growing. */
    val grid: PagedItems? = null,
    val gridSource: GridSource? = null,
    val removed: List<Removed> = emptyList(),
    val hotTab: HotTab = HotTab.All,
    val calendarView: Boolean = true,
    val soon: ComingSoon = ComingSoon(),
    /** Null until loaded. */
    val playlists: List<MediaItem>? = null,
    val previewSound: Boolean = false,
) {
    fun userData(item: MediaItem): UserData = changed[item.key] ?: item.userData
}

/**
 * Forgets changes the freshly loaded home lists already include. Open titles and search results aren't
 * reloaded with them, so the changes are written into those first.
 */
internal fun BrowseState.settled(done: Map<String, UserData>): BrowseState {
    fun MediaItem.kept() = changed[key]?.let { copy(userData = it) } ?: this
    fun List<MediaItem>.kept() = map { it.kept() }
    return copy(
        changed = changed.filter { (id, data) -> done[id] != data },
        search = search?.let { it.copy(results = it.results.kept(), episodes = it.episodes.kept()) },
        grid = grid?.let { it.copy(items = it.items.kept()) },
        removed = removed.map { it.copy(item = it.item.kept()) },
        details = details.map {
            it.copy(
                browser = it.browser?.let { b -> b.copy(list = b.list.copy(items = b.list.items.kept())) },
                opened = it.opened.kept(), full = it.full?.kept(), episodes = it.episodes.kept(),
                collection = it.collection.kept(), similar = it.similar.kept(), entries = it.entries.kept(),
            )
        },
    )
}

/** Loads and holds everything the browsing screens show for one profile. Runs on the main thread. */
class BrowseController(
    private val catalog: Catalog,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val onExpired: () -> Unit,
    private val onPlay: (PlayRequest) -> Unit,
    private val onTrailer: (TrailerDto) -> Unit,
    private val onBedtime: () -> Unit,
    private val history: SearchHistory = MemorySearchHistory(),
    private val trackMemory: () -> TrackMemory = { TrackMemory() },
    private val sound: PreviewSound = MemoryPreviewSound(),
    seen: SeenNotices = MemorySeenNotices(),
    onProfilesChanged: (String, String?) -> Unit = { _, _ -> },
    onSignedOut: () -> Unit = {},
) {
    private val _state = MutableStateFlow(BrowseState(previewSound = sound.on))
    val state = _state.asStateFlow()

    private var personal = PersonalRows()
    private var soonStale = true
    private val libraries = mutableMapOf<String, LibraryPage>()
    private var loadedAt = 0L
    private var loading: Job? = null
    private var searching: Job? = null
    private var starting: Job? = null
    private var messageTimer: Job? = null
    private var lastSurprise: String? = null
    private var pastBedtime = false
    private var paging: Job? = null
    private var browsing: Job? = null
    private var browsers = 0

    private var seerrSearch: Job? = null

    val household = HouseholdController(
        catalog, { _state.value }, ::showSheet, ::attempt, { say(it) }, { openDetails(it) }, clock, seen,
        onProfilesChanged = { id, name ->
            onProfilesChanged(id, name)
            // Who can be recommended to may have changed.
            loading?.cancel()
            reload(quietly = true)
        },
        onSignedOut = onSignedOut,
        onRequestsChanged = { changed ->
            soonStale = true
            updateSearch { s -> s.copy(seerr = s.seerr.map { if (it.requestKey == changed.requestKey) it.copy(mediaStatus = changed.mediaStatus, statusLabel = changed.statusLabel, downloadProgress = null) else it }) }
        },
    )

    /** Loads the home page, or reloads it when it is more than five minutes old. */
    fun refreshIfStale() {
        if (_state.value.content == null || clock() - loadedAt > 5 * 60_000) reload()
    }

    /** [quietly] leaves an error on screen until the page has loaded, so the remote isn't interrupted. */
    fun reload(quietly: Boolean = false) {
        if (loading?.isActive == true) return
        if (!quietly) _state.update { it.copy(error = null) }
        val pending = _state.value.changed
        loading = attempt({ e -> _state.update { if (it.content == null) it.copy(error = e.message) else it } }) {
            val content = catalog.home()
            loadedAt = clock()
            libraries.clear()
            soonStale = true
            // Changes made while this was loading may not be in the reply, so keep those.
            _state.update { it.settled(pending).copy(content = content, error = null, bedtime = it.bedtime.takeIf { pastBedtime }) }
            household.load(content)
            loadPage()
            personal = catalog.personalRows(content.hub)
            render()
        }
    }

    fun open(category: String) {
        paging?.cancel()
        _state.update {
            it.copy(
                category = category, world = KidsWorld.All, search = null, error = null,
                listFilter = MyListFilter.All, grid = null, gridSource = null,
            )
        }
        attempt(::pageFailed) { loadPage() }
    }

    /** Choosing the open world again goes back to all of them. */
    fun openWorld(world: KidsWorld) {
        _state.update { it.copy(world = if (it.world == world) KidsWorld.All else world) }
        attempt(::pageFailed) { render() }
    }

    private fun pageFailed(e: ApiException) = _state.update { it.copy(error = e.message) }

    private suspend fun loadPage() {
        val category = _state.value.category
        val library = viewFor(category)
        if (library != null && category !in libraries) libraries[category] = catalog.library(library)
        render()
        if (category == "hot" && soonStale) loadComingSoon()
        if (category == "mylist") loadPlaylists()
    }

    // Settings

    val hasSettings get() = catalog.hasSettings

    private var settingsBase: HomeContent? = null

    fun openSettings() {
        val content = _state.value.content ?: return
        if (!hasSettings) return
        val opened = Sheet.Settings()
        showSheet(opened)
        attempt({ e -> settleSettings(opened, opened.copy(error = e.message)) }) {
            val (fresh, form) = catalog.settings(content, sound.on)
            settingsBase = fresh
            settleSettings(opened, Sheet.Settings(form, form.initial))
        }
    }

    fun editSettings(change: (SettingsDraft) -> SettingsDraft) = _state.update { state ->
        val sheet = state.sheet as? Sheet.Settings
        if (sheet?.draft == null || sheet.saving) state else state.copy(sheet = sheet.copy(draft = change(sheet.draft), error = null))
    }

    fun saveSettings() {
        val sheet = _state.value.sheet as? Sheet.Settings ?: return
        val form = sheet.form ?: return
        val draft = sheet.draft ?: return
        val change = form.change(draft)
        storeSettings(sheet) { base ->
            val saved = catalog.saveSettings(base, change)
            if (draft.sound != form.initial.sound) setPreviewSound(draft.sound)
            saved
        }
    }

    fun resetLayout() {
        val sheet = _state.value.sheet as? Sheet.Settings ?: return
        storeSettings(sheet, "Appearance, navigation & Home layout reset to server defaults.") { SavedSettings(catalog.resetLayout(it)) }
    }

    private fun storeSettings(sheet: Sheet.Settings, done: String = "Settings saved.", store: suspend (HomeContent) -> SavedSettings) {
        val base = settingsBase ?: return
        if (sheet.saving) return
        val busy = sheet.copy(saving = true, error = null)
        showSheet(busy)
        attempt({ e -> settleSettings(busy, sheet.copy(error = e.message)) }) {
            val saved = store(base)
            // A reload that began before the save would bring the old settings back.
            val interrupted = loading?.isActive == true
            loading?.cancel()
            _state.update { it.copy(content = saved.content) }
            settleSettings(busy, null)
            say(saved.problem ?: done, if (saved.problem != null) 6000 else 3500)
            val category = _state.value.category
            if (base.pills.any { it.id == category } && saved.content.pills.none { it.id == category }) open("all") else render()
            if (interrupted) reload(quietly = true)
        }
    }

    private fun settleSettings(expected: Sheet.Settings, next: Sheet.Settings?) =
        _state.update { if (it.sheet === expected) it.copy(sheet = next) else it }

    // Hero previews

    fun mayHavePreview(id: String) = catalog.mayHavePreview(id)
    fun previewWorked(worked: Boolean) = catalog.previewWorked(worked)

    suspend fun preview(id: String): HeroPreview? = try {
        catalog.preview(id)
    } catch (e: ApiException) {
        if (e.status == 401) onExpired()
        null
    }

    fun setPreviewSound(on: Boolean) {
        sound.on = on
        _state.update { it.copy(previewSound = on) }
    }

    // Playlists

    val hasPlaylists get() = catalog.hasPlaylists

    private fun loadPlaylists() {
        if (!hasPlaylists) return
        attempt({ e ->
            _state.update { state ->
                val sheet = (state.sheet as? Sheet.AddToPlaylist)?.copy(error = e.message)
                state.copy(playlists = state.playlists.orEmpty(), sheet = sheet ?: state.sheet)
            }
        }) {
            val found = catalog.playlists()
            _state.update { it.copy(playlists = found) }
        }
    }

    fun addToPlaylist(item: MediaItem?) {
        showSheet(Sheet.AddToPlaylist(item))
        if (item != null) loadPlaylists()
    }

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return say("Give the playlist a name.")
        saveToPlaylist("Created playlist “$clean”.") { ids -> catalog.createPlaylist(clean, ids) }
    }

    fun addTo(playlist: MediaItem) = saveToPlaylist("Added to “${playlist.name}”.") { ids -> catalog.addToPlaylist(playlist.id, ids) }

    private fun saveToPlaylist(done: String, save: suspend (List<String>) -> Unit) {
        val sheet = (_state.value.sheet as? Sheet.AddToPlaylist)?.takeIf { !it.busy } ?: return
        val busy = sheet.copy(busy = true, error = null)
        showSheet(busy)
        fun settle(next: Sheet?) = _state.update { if (it.sheet === busy) it.copy(sheet = next) else it }
        attempt({ e -> settle(sheet.copy(error = e.message)) }) {
            save(listOfNotNull(sheet.item?.id))
            settle(null)
            say(done)
            loadPlaylists()
        }
    }

    /** Plays a playlist's videos in order from [from], or all of them shuffled. */
    fun playQueue(details: DetailsState, from: MediaItem? = null, shuffled: Boolean = false) {
        val entries = details.entries.filter { it.isPlayableVideo }.let { if (shuffled) it.shuffled() else it }
        if (entries.isEmpty()) return say("There's nothing to play in this playlist yet.")
        val index = from?.let { start -> entries.indexOfFirst { it.playlistItemId == start.playlistItemId && it.key == start.key } } ?: 0
        val queue = PlayQueue(details.item.name, entries).at(index)
        onPlay(PlayRequest(entries[queue.index], 0, queue = queue))
    }

    fun moveEntry(details: DetailsState, from: Int, to: Int) {
        val entry = details.entries.getOrNull(from)?.playlistItemId ?: return
        if (to !in details.entries.indices) return
        editPlaylist(details, details.entries.moved(from, to)) { catalog.movePlaylistEntry(details.item.id, entry, to) }
    }

    fun removeEntry(details: DetailsState, index: Int) {
        val entry = details.entries.getOrNull(index)?.playlistItemId ?: return
        editPlaylist(details, details.entries.filterIndexed { i, _ -> i != index }) {
            catalog.removePlaylistEntry(details.item.id, entry)
            loadPlaylists()
        }
    }

    private var editing: Job? = null

    /** One change at a time, because each position depends on the change before it. */
    private fun editPlaylist(details: DetailsState, after: List<MediaItem>, send: suspend () -> Unit) {
        if (editing?.isActive == true) return
        val key = details.opened.key
        updateDetails(key) { it.copy(entries = after) }
        editing = attempt({ e ->
            updateDetails(key) { it.copy(entries = details.entries) }
            say(e.message.orEmpty())
        }) { send() }
    }

    fun deletePlaylist(playlist: MediaItem) {
        if (editing?.isActive == true) return
        editing = attempt({ say("Couldn't delete the playlist. Check this profile's Jellyfin permissions.") }) {
            catalog.deletePlaylist(playlist)
            _state.update { state ->
                state.copy(
                    playlists = state.playlists?.filter { it.key != playlist.key },
                    details = state.details.filter { it.opened.key != playlist.key },
                )
            }
            say("Deleted playlist “${playlist.name}”.")
        }
    }

    // New & Popular

    /** Episodes and Seerr requests appear separately, because Seerr can be slow to answer. */
    fun loadComingSoon() {
        soonStale = false
        _state.update { it.copy(soon = if (it.soon.error != null) it.soon.copy(episodes = null, error = null) else it.soon) }
        attempt({ e ->
            soonStale = true
            _state.update { it.copy(soon = it.soon.copy(episodes = it.soon.episodes.orEmpty(), error = e.message)) }
        }) {
            val episodes = catalog.upcoming()
            _state.update { it.copy(soon = it.soon.copy(episodes = episodes, error = null)) }
            render()
        }
        attempt({ }) {
            val requests = catalog.pendingSeerr()
            _state.update { it.copy(soon = it.soon.copy(requests = requests)) }
            render()
            catalog.nameRequests(requests) { named -> _state.update { it.copy(soon = it.soon.copy(requests = named)) } }
            render()
        }
    }

    fun openHotTab(tab: HotTab) {
        _state.update { it.copy(hotTab = tab) }
        attempt(::pageFailed) { render() }
    }

    fun showCalendar(on: Boolean) {
        _state.update { it.copy(calendarView = on) }
        attempt(::pageFailed) { render() }
    }

    fun openRequested(request: SeerrRequestDto) = household.openSeerr(request)

    private fun viewFor(category: String): MediaItem? {
        if (!category.startsWith("lib:")) return null
        val key = normaliseId(category.drop(4))
        return _state.value.content?.hub?.views?.firstOrNull { it.key == key }
    }

    private suspend fun render() {
        val content = _state.value.content ?: return
        val category = _state.value.category
        val world = _state.value.world
        val view = viewFor(category)
        val library = libraries[category]
        val personal = personal
        val (soon, hotTab, calendar) = _state.value.let { Triple(it.soon, it.hotTab, it.calendarView) }
        val source = content.gridSource(category, view, library)
        val extra = _state.value.grid?.takeIf { _state.value.gridSource?.rowId == source?.rowId }?.items.orEmpty()
        val gone = _state.value.removed.map { it.item.key }.toSet()
        val built = withContext(Dispatchers.Default) {
            if (view != null && library != null) {
                Page(category, content.libraryHero(library.recent), content.libraryRows(view, library.recent, library.rated, library.total))
            } else if (category == "hot") {
                val groups = if (hotTab == HotTab.ComingSoon && calendar) comingSoonCalendar(soon) else emptyList()
                Page(category, emptyList(), content.hotRows(hotTab, soon, calendar), groups)
            } else {
                Page(
                    category, content.hero(category),
                    (if (category == "all") content.worldRows(world) else null) ?: content.rows(category, personal),
                )
            }
        }
        val page = built.copy(rows = built.rows.mapNotNull { row ->
            when {
                row.id == "resume" && gone.isNotEmpty() ->
                    row.copy(items = row.items.filter { it.key !in gone }).takeIf { it.items.isNotEmpty() }
                row.id == source?.rowId && extra.isNotEmpty() -> row.copy(items = (row.items + extra).distinctBy { it.key })
                else -> row
            }
        })
        _state.update {
            if (it.category == category && it.world == world && it.content === content &&
                (category != "hot" || (it.soon === soon && it.hotTab == hotTab && it.calendarView == calendar))
            ) {
                it.copy(page = page, gridSource = source)
            } else it
        }
    }

    /** Carries on the "All ..." grid at the end of a page. */
    fun loadMore() {
        val state = _state.value
        val source = state.gridSource?.takeIf { it.hasMore } ?: return
        val soFar = state.grid ?: PagedItems(next = source.loaded, total = source.total)
        if (!soFar.more || paging?.isActive == true) return
        _state.update { it.copy(grid = soFar.copy(loading = true, error = null)) }
        paging = attempt({ e -> _state.update { it.copy(grid = soFar.copy(error = e.message)) } }) {
            val grown = catalog.page(source.scope, LibraryQuery(), soFar)
            _state.update { it.copy(grid = grown) }
            render()
        }
    }

    // Full library

    fun openBrowser(scope: LibraryScope, query: LibraryQuery = LibraryQuery()) {
        val opened = MediaItem(id = "browser${browsers++}", name = scope.title)
        val key = opened.key
        _state.update { it.copy(details = it.details + DetailsState(opened, loading = false, browser = BrowserState(scope, query))) }
        loadBrowser(key, reset = true)
        scope.person?.takeIf { it.isNotEmpty() }?.let { id ->
            attempt({ }) {
                val about = catalog.details(id)
                updateBrowser(key) { it.copy(about = about) }
            }
        }
        val hub = _state.value.content?.hub
        attempt({ }) {
            val facets = catalog.facets(scope, hub ?: HubDto())
            updateBrowser(key) { it.copy(facets = facets) }
        }
    }

    fun openGenre(genre: String) = openBrowser(LibraryScope(genre), LibraryQuery(genre = genre))

    /** Links on a title's page list the best rated first, as they do on the web. */
    fun openPerson(person: Person) = openBrowser(LibraryScope.person(person), LibraryQuery(sort = LibrarySort.Rating))

    fun openGenreLink(genre: String) =
        openBrowser(LibraryScope(genre, kicker = "GENRE"), LibraryQuery(sort = LibrarySort.Rating, genre = genre))

    fun refine(query: LibraryQuery) {
        val top = _state.value.details.lastOrNull() ?: return
        updateBrowser(top.opened.key) { it.copy(query = query) }
        loadBrowser(top.opened.key, reset = true)
    }

    fun loadMoreInBrowser() {
        val top = _state.value.details.lastOrNull() ?: return
        if (browsing?.isActive != true && top.browser?.list?.more == true) loadBrowser(top.opened.key, reset = false)
    }

    private fun loadBrowser(key: String, reset: Boolean) {
        val browser = _state.value.details.lastOrNull { it.opened.key == key }?.browser ?: return
        browsing?.cancel()
        val soFar = if (reset) PagedItems() else browser.list
        updateBrowser(key) { it.copy(list = soFar.copy(loading = true, error = null)) }
        browsing = attempt({ e -> updateBrowser(key) { it.copy(list = soFar.copy(error = e.message)) } }) {
            val grown = catalog.page(browser.scope, browser.query, soFar)
            updateBrowser(key) { it.copy(list = grown) }
        }
    }

    private fun updateBrowser(key: String, change: (BrowserState) -> BrowserState) =
        updateDetails(key) { it.copy(browser = it.browser?.let(change)) }

    // My List and Continue Watching

    fun filterList(filter: MyListFilter) = _state.update { it.copy(listFilter = filter) }

    fun surpriseFrom(items: List<MediaItem>) {
        val pick = items.filter { it.key != lastSurprise }.ifEmpty { items }.randomOrNull() ?: return
        lastSurprise = pick.key
        openDetails(pick, fromSurprise = true)
    }

    fun showSheet(sheet: Sheet?) = _state.update { it.copy(sheet = sheet) }

    fun removeFromResume(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val removed = items.map { Removed(it, _state.value.userData(it)) }
        _state.update { state ->
            state.copy(
                sheet = null, removed = state.removed + removed,
                changed = state.changed + removed.associate { it.item.key to it.before.copy(positionTicks = 0, playedPercentage = null) },
            )
        }
        attempt({ }) { render() }
        attempt({ e ->
            restore(removed, send = false)
            say(e.message.orEmpty())
        }) {
            for (one in removed) catalog.setPosition(one.item.id, 0)
            say(if (removed.size == 1) "Removed from Continue Watching" else "Removed ${removed.size} titles from Continue Watching")
            reload()
        }
    }

    /** Puts back what was removed during this visit. */
    fun undoRemoval() = restore(_state.value.removed, send = true)

    private fun restore(removed: List<Removed>, send: Boolean) {
        if (removed.isEmpty()) return
        val keys = removed.map { it.item.key }.toSet()
        _state.update { state ->
            state.copy(
                sheet = null, removed = state.removed.filter { it.item.key !in keys },
                changed = state.changed + removed.associate { it.item.key to it.before },
            )
        }
        attempt({ e -> say(e.message.orEmpty()) }) {
            render()
            if (!send) return@attempt
            for (one in removed) catalog.setPosition(one.item.id, one.before.positionTicks)
            say(if (removed.size == 1) "Put back in Continue Watching" else "Put ${removed.size} titles back in Continue Watching")
            loading?.join()
            reload()
        }
    }

    // Search

    fun openSearch() = _state.update { it.copy(search = it.search ?: SearchState(recent = history.searches)) }

    fun rememberSearch() {
        val query = _state.value.search?.query ?: return
        keepSearches(withSearch(history.searches, query))
    }

    fun forgetSearch(query: String?) = keepSearches(if (query == null) emptyList() else history.searches - query)

    private fun keepSearches(searches: List<String>) {
        history.searches = searches
        updateSearch { it.copy(recent = searches) }
    }

    fun chooseTab(tab: SearchTab) = updateSearch { it.copy(tab = tab) }

    fun closeSearch() {
        searching?.cancel()
        seerrSearch?.cancel()
        _state.update { it.copy(search = null) }
    }

    fun search(query: String) {
        searching?.cancel()
        seerrSearch?.cancel()
        val hub = _state.value.content?.hub ?: return
        val local = searchLocally(hub.allMovies + hub.allSeries + hub.collectionsItems, query)
        val term = query.trim()
        val genres = if (term.length < 2) emptyList() else
            commonGenres(hub.allMovies + hub.allSeries, 100).filter { it.contains(term, ignoreCase = true) }.take(8)
        _state.update {
            it.copy(search = SearchState(query, local, busy = term.isNotEmpty(), genres = genres, recent = it.search?.recent.orEmpty()))
        }
        if (term.isEmpty()) return
        // Kept apart, so a slow answer from Seerr doesn't hold up the library's.
        if (household.access.seerr && term.length >= 2) {
            updateSearch { it.copy(seerrBusy = true) }
            seerrSearch = attempt({ updateSearch { it.copy(seerrBusy = false) } }) {
                delay(600)
                val found = catalog.household.seerrSearch(term)
                updateSearch { it.copy(seerr = found, seerrBusy = false) }
            }
        }
        searching = attempt({ e -> updateSearch { it.copy(busy = false, error = e.message) } }) {
            delay(350)
            coroutineScope {
                launch {
                    val episodes = catalog.searchEpisodes(term)
                    updateSearch { it.copy(episodes = episodes) }
                }
                launch {
                    val people = catalog.searchPeople(term)
                    updateSearch { it.copy(people = people) }
                }
                launch {
                    val more = catalog.searchGenres(term)
                    updateSearch { it.copy(genres = (genres + more).distinctBy { genre -> genre.lowercase() }.take(8)) }
                }
                val found = catalog.search(term)
                updateSearch { it.copy(results = (local + found.items).distinctBy { item -> item.key }, found = found) }
            }
            updateSearch { it.copy(busy = false) }
        }
    }

    fun searchMore() {
        val search = _state.value.search ?: return
        if (!search.found.more || searching?.isActive == true) return
        updateSearch { it.copy(found = it.found.copy(loading = true, error = null)) }
        searching = attempt({ e -> updateSearch { it.copy(found = search.found.copy(error = e.message)) } }) {
            val found = catalog.search(search.query.trim(), search.found)
            updateSearch { it.copy(results = (it.results + found.items).distinctBy { item -> item.key }, found = found) }
        }
    }

    private fun updateSearch(change: (SearchState) -> SearchState) =
        _state.update { it.copy(search = it.search?.let(change)) }

    // Details

    fun openDetails(item: MediaItem, fromSurprise: Boolean = false) {
        if (_state.value.details.isEmpty()) rememberSearch()
        _state.update { it.copy(details = it.details + DetailsState(item, fromSurprise = fromSurprise)) }
        loadDetails(item)
    }

    /** Opens the series an upcoming episode belongs to, since the episode itself isn't available yet. */
    fun openSeriesOf(episode: MediaItem) {
        val id = episode.seriesId ?: return openDetails(episode)
        openDetails(MediaItem(id = id, name = episode.seriesName.orEmpty(), type = "Series"))
    }

    fun retryDetails() {
        val top = _state.value.details.lastOrNull() ?: return
        updateDetails(top.opened.key) { it.copy(loading = true, error = null) }
        loadDetails(top.opened)
    }

    fun closeDetails() {
        if (_state.value.details.lastOrNull()?.browser != null) browsing?.cancel()
        _state.update { it.copy(details = it.details.dropLast(1)) }
    }

    private fun loadDetails(item: MediaItem) {
        val key = item.key
        if (item.isPlaylist) {
            attempt({ e -> updateDetails(key) { it.copy(loading = false, error = e.message) } }) {
                val entries = catalog.playlistItems(item.id)
                updateDetails(key) { it.copy(entries = entries, loading = false) }
            }
            return
        }
        attempt({ e -> updateDetails(key) { it.copy(loading = false, error = e.message) } }) {
            coroutineScope {
                val seriesId = if (item.isSeries) item.id else item.seriesId?.takeIf { item.isEpisode }
                val episodes = async { seriesId?.let { catalog.episodes(it) }.orEmpty() }
                val collection = async { if (item.isCollection) catalog.collectionItems(item.id) else emptyList() }
                val similar = async { if (item.isCollection) emptyList() else catalog.similar(seriesId ?: item.id) }
                val trailer = async { catalog.trailer(seriesId ?: item.id) }
                if (item.isSeries) launch {
                    val soon = catalog.upcoming(item.id)
                    updateDetails(key) { it.copy(upcoming = soon) }
                }
                val full = catalog.details(item.id)
                updateDetails(key) { it.copy(full = full) }
                launch {
                    val extras = catalog.extras(full)
                    updateDetails(key) { it.copy(extras = extras) }
                }
                launch {
                    val parts = catalog.laterParts(full)
                    updateDetails(key) { it.copy(laterParts = parts) }
                }
                val all = episodes.await()
                updateDetails(key) { it.copy(episodes = all, collection = collection.await(), loading = false) }
                loadUpNext(key)
                updateDetails(key) { it.copy(similar = similar.await()) }
                updateDetails(key) { it.copy(trailer = trailer.await()) }
            }
        }
    }

    private inline fun updateDetails(key: String, change: (DetailsState) -> DetailsState) {
        val current = _state.value
        _state.value = current.copy(details = current.details.map { if (it.opened.key == key) change(it) else it })
    }

    /** Fetches the tracks of the episode each open series page would play. */
    private fun loadUpNext(only: String? = null) {
        val state = _state.value
        for (page in state.details) {
            if (!page.item.isSeries || (only != null && page.opened.key != only)) continue
            val next = nextEpisode(page.episodes.map { it.copy(userData = state.userData(it)) }) ?: continue
            if (page.upNext?.key == next.key) continue
            attempt({ }) {
                val full = catalog.details(next.id)
                updateDetails(page.opened.key) { it.copy(upNext = full) }
            }
        }
    }

    /** The tracks that will be used if [target] is played from [details]. */
    fun plannedTracks(details: DetailsState, target: MediaItem): PlannedTracks? = planTracks(
        target, details.choice, trackMemory().preferenceFor(target.seriesId?.takeIf { target.isEpisode }?.let(::normaliseId)),
    )

    fun choose(details: DetailsState, target: MediaItem, change: (PlayChoice) -> PlayChoice) {
        val plan = plannedTracks(details, target) ?: return
        val now = (details.choice?.takeIf { it.isFor(target) } ?: PlayChoice(target.id)).copy(sourceId = plan.source.id)
        updateDetails(details.opened.key) { it.copy(choice = change(now)) }
    }

    fun openMediaInfo(item: MediaItem) {
        val top = _state.value.details.lastOrNull()
        val sourceId = top?.choice?.takeIf { it.isFor(item) }?.sourceId
        attempt({ e -> say(e.message.orEmpty()) }) {
            val full = if (item.mediaSources.isNotEmpty()) item else catalog.details(item.id)
            showSheet(Sheet.MediaInfo(full, sourceId, catalog.isAdmin()))
        }
    }

    fun chooseSeason(season: Int) {
        val top = _state.value.details.lastOrNull() ?: return
        updateDetails(top.opened.key) { it.copy(season = season) }
    }

    fun surprise() {
        val state = _state.value
        val hub = state.content?.hub ?: return
        val all = hub.allMovies + hub.allSeries
        val pool = when (state.category) {
            "movies" -> hub.allMovies
            "series" -> hub.allSeries
            else -> libraries[state.category]?.recent ?: all
        }.takeIf { it.size >= 2 } ?: all
        val unwatched = pool.filter { !state.userData(it).played }.takeIf { it.size >= 2 } ?: pool
        val pick = unwatched.filter { it.key != lastSurprise }.ifEmpty { unwatched }.randomOrNull()
        if (pick == null) return say("Add a few movies or shows to use Surprise Me.")
        lastSurprise = pick.key
        openDetails(pick, fromSurprise = true)
    }

    // Playing

    val autoplayNext: Boolean get() = _state.value.content?.autoplayNextEpisode ?: true

    /** Plays a title, or the right part of it: a series' next episode, a collection's next film. */
    fun play(item: MediaItem, fromStart: Boolean = false, part: Int = 0) {
        if (starting?.isActive == true) return
        val choice = _state.value.details.lastOrNull()?.choice
        fun start(target: MediaItem) = onPlay(
            PlayRequest(
                target, if (fromStart || part > 0 || _state.value.userData(target).played) 0 else null,
                choice = choice?.takeIf { it.isFor(target) }, part = part,
            ),
        )
        if (!item.isSeries && !item.isCollection) return start(item)
        starting = attempt({ e -> say(e.message.orEmpty()) }) {
            val current = _state.value
            val parts = if (item.isSeries) catalog.episodes(item.id) else catalog.collectionItems(item.id)
            val known = parts.map { it.copy(userData = current.userData(it)) }
            var target = if (item.isSeries) nextEpisode(known) else collectionProgress(known).target
            if (target?.isSeries == true) {
                target = nextEpisode(catalog.episodes(target.id).map { it.copy(userData = current.userData(it)) })
            }
            if (target == null) say("There's nothing to play here yet.") else start(target)
        }
    }

    /** A random episode or film from the open page. A collection prefers films not yet watched. */
    fun shuffle(details: DetailsState) {
        val films = details.collection.filter { !it.isSeries }
        val fresh = films.filter { !_state.value.userData(it).played }.ifEmpty { films }
        val pick = details.episodes.ifEmpty { fresh }.randomOrNull() ?: return
        onPlay(PlayRequest(pick, 0))
    }

    fun playTrailer(trailer: TrailerDto) = onTrailer(trailer)

    /** Picks up new positions after watching something. */
    fun watched(ids: Set<String>) {
        val seen = ids.map(::normaliseId).toSet()
        _state.update { it.copy(removed = it.removed.filter { gone -> gone.item.key !in seen }) }
        attempt({ reload() }) {
            for (id in ids) {
                val saved = catalog.details(id)
                _state.update { it.copy(changed = it.changed + (saved.key to saved.userData)) }
            }
            loadUpNext()
            reload()
        }
    }

    // Changes

    fun toggleFavorite(item: MediaItem) {
        val before = _state.value.userData(item)
        change(item, before.copy(isFavorite = !before.isFavorite)) { catalog.setFavorite(item.id, !before.isFavorite) }
    }

    fun togglePlayed(item: MediaItem) {
        val before = _state.value.userData(item)
        val after = before.copy(played = !before.played, positionTicks = 0, playedPercentage = null, unplayedCount = null)
        change(item, after) {
            catalog.setPlayed(item.id, !before.played).also { if (item.isSeries) refreshEpisodes(item) }
        }
    }

    /** Marking a series changes all of its episodes on the server. */
    private fun refreshEpisodes(series: MediaItem) = attempt({ }) {
        val episodes = catalog.episodes(series.id)
        _state.update { it.copy(changed = it.changed - episodes.map { episode -> episode.key }.toSet()) }
        updateDetails(series.key) { it.copy(episodes = episodes) }
        loadUpNext()
    }

    fun setSeasonPlayed(episodes: List<MediaItem>, played: Boolean) {
        val seasonId = episodes.firstNotNullOfOrNull { it.seasonId } ?: return
        val before = _state.value.changed
        _state.update { state ->
            state.copy(changed = state.changed + episodes.associate {
                it.key to state.userData(it).copy(played = played, positionTicks = 0, playedPercentage = null)
            })
        }
        attempt({ e -> _state.update { it.copy(changed = before) }; say(e.message.orEmpty()) }) {
            catalog.setPlayed(seasonId, played)
            loadUpNext()
            reload()
        }
    }

    /** Shows the change at once, and undoes it if the server refuses. */
    private fun change(item: MediaItem, expected: UserData, send: suspend () -> UserData) {
        val before = _state.value.changed[item.key]
        _state.update { it.copy(changed = it.changed + (item.key to expected)) }
        attempt({ e ->
            _state.update { it.copy(changed = if (before == null) it.changed - item.key else it.changed + (item.key to before)) }
            say(e.message.orEmpty())
        }) {
            val saved = send()
            _state.update { it.copy(changed = it.changed + (item.key to saved)) }
            if (item.isEpisode) loadUpNext()
            reload()
        }
    }

    /** Closes every open page and returns to Home. */
    fun goHome() {
        while (_state.value.details.isNotEmpty()) closeDetails()
        showSheet(null)
        closeSearch()
        if (_state.value.category != "all") open("all")
    }

    fun say(message: String, durationMs: Long = 3500) {
        messageTimer?.cancel()
        _state.update { it.copy(message = message) }
        messageTimer = scope.launch {
            delay(durationMs)
            _state.update { it.copy(message = null) }
        }
    }

    private fun attempt(onError: (ApiException) -> Unit, block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
        } catch (e: ApiException) {
            when {
                e.status == 401 -> onExpired()
                e.bedtime != null && !catalog.bedtimeUnlocked() -> startBedtime(e.bedtime)
                else -> onError(e)
            }
        }
    }

    // Bedtime

    /** Closes a Kids profile on time, and opens it again. [window] is null if the profile has no bedtime. */
    suspend fun watchBedtime(window: Bedtime?, minuteOfDay: () -> Int) {
        while (true) {
            pastBedtime = window?.includes(minuteOfDay()) == true && !catalog.bedtimeUnlocked()
            // The server has the last word: after a refusal, keep asking until it answers again.
            if (pastBedtime) startBedtime(window!!) else if (_state.value.bedtime != null) reload()
            delay(20_000)
        }
    }

    /** Reopens the profile after an adult unlocked it for tonight. */
    fun bedtimeUnlocked() {
        pastBedtime = false
        loading?.cancel()
        _state.update { it.copy(bedtime = null) }
        reload()
        say("Bedtime unlocked for tonight.")
    }

    private fun startBedtime(bedtime: Bedtime) {
        if (_state.value.bedtime != null) return
        searching?.cancel()
        seerrSearch?.cancel()
        browsing?.cancel()
        _state.update { it.copy(bedtime = bedtime, search = null, details = emptyList(), sheet = null) }
        onBedtime()
    }
}
