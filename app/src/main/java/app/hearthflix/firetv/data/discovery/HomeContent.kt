package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.PreferencesDto
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.ProfileUiDto
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.normaliseId

// Ported from StreamFlix 1.0.3 (GPL-3.0): 08a-playback-and-hub-data.js, 09a-smart-collections-and-
// catalog.js and 09b-livetv-and-hub-render.js. Row IDs, order, thresholds and titles are the same.

enum class RowStyle { Poster, Wide, Top10, Library, Grid, Seerr }

data class HomeRow(
    val id: String,
    val title: String,
    val items: List<MediaItem>,
    val style: RowStyle = RowStyle.Poster,
    /** The seed title in "Because you watched ...". */
    val emphasis: String? = null,
    val count: Int? = null,
    /** The category that "Explore All" opens. */
    val link: String? = null,
    val requests: List<SeerrRequestDto> = emptyList(),
)

/** A grid that carries on past the titles the home page was given. */
data class GridSource(val rowId: String, val scope: LibraryScope, val loaded: Int, val total: Int) {
    val hasMore get() = loaded > 0 && total > loaded
}

data class NavPill(val id: String, val label: String)

data class BecauseRow(val seedName: String, val items: List<MediaItem>)

data class PersonalRows(
    val topPicks: List<MediaItem> = emptyList(),
    val because: List<BecauseRow> = emptyList(),
    val watchAgain: List<MediaItem> = emptyList(),
)

data class RowPlan(val order: List<String>, val hidden: Set<String>, val isDefaultOrder: Boolean)

/** Everything the home page shows, worked out from one bootstrap reply. Contains no Android code. */
class HomeContent(
    private val boot: BootstrapDto,
    val config: PublicConfigDto,
    private val brandName: String,
    private val profileName: String,
    private val sessionSeed: String,
    private val serverId: String = "",
    private val now: Long = System.currentTimeMillis(),
) {
    val hub: HubDto = boot.hub
    val isKids: Boolean = boot.isKids
    val autoplayNextEpisode: Boolean = boot.preferences.autoplayNextEpisode
    val profileId: String? = boot.profileId?.ifEmpty { null }
    val previews: PreviewPlan? = PreviewPlan.of(config, boot.preferences.autoplayPreviews)

    private val record: ProfileUiDto? = config.profiles.firstOrNull { normaliseId(it.id) == normaliseId(boot.profileId) }
    private val profile: ProfileUiDto? = record?.takeIf { it.uiPrefsCustomized }

    /** Whether the server described this profile's saved layout. Only then can it safely be changed. */
    val hasLayout: Boolean get() = profileId != null && record != null

    /** The same titles with changed settings. */
    fun with(preferences: PreferencesDto, layout: ProfileUiDto): HomeContent {
        val others = config.profiles.filter { normaliseId(it.id) != normaliseId(layout.id) }
        return HomeContent(
            boot.copy(preferences = preferences), config.copy(profiles = others + layout),
            brandName, profileName, sessionSeed, serverId, now,
        )
    }

    fun with(preferences: PreferencesDto, config: PublicConfigDto) =
        HomeContent(boot.copy(preferences = preferences), config, brandName, profileName, sessionSeed, serverId, now)

    val layout: ProfileUiDto get() = record ?: ProfileUiDto(profileId.orEmpty())
    val preferences: PreferencesDto get() = boot.preferences

    private val titles: List<MediaItem> = (hub.allMovies + hub.allSeries).distinctBy { it.key }
    private val recentMovies = recent(hub.allMovies)
    private val recentSeries = recent(hub.allSeries)

    val top10: List<MediaItem> = computeTop10()
    private val ranks: Map<String, Int> = top10.withIndex().associate { (index, item) -> item.key to index + 1 }
    private val heroItems: List<MediaItem> = computeHero()
    private val smartRows: List<HomeRow> = computeSmartRows()
    val worlds: List<KidsWorld> = if (isKids) KidsWorld.available(titles) else emptyList()

    val pills: List<NavPill> = computePills()
    val rowPlan: RowPlan = computeRowPlan()

    /** For notifications. */
    val arrivals: List<MediaItem> by lazy { recentArrivals(recentMovies + recentSeries, now) }

    private fun recent(items: List<MediaItem>) = items
        .filterNot { hub.userHomePreferences.hidePlayedInLatest && it.userData.played }.take(RECENT_LIMIT)

    val badgeLook: BadgeLook = badgeLook(config, boot.preferences.cardBadgeStyle)
    private val knownSpecs = (titles + hub.resumeItems + hub.nextUpItems + hub.favoriteItems)
        .mapNotNull { item -> item.mediaSpecs?.let { item.key to it } }.toMap()

    fun badgesOf(item: MediaItem): List<SpecBadge> =
        if (badgeLook.style == BadgeStyle.Off) emptyList() else item.specBadges(config, knownSpecs[item.key])

    fun rankOf(item: MediaItem): Int? = ranks[item.key]

    fun isRecentlyAdded(item: MediaItem): Boolean = item.createdAt > 0 && now - item.createdAt < 14 * DAY

    /** Hero slides for a category. Most categories have none. */
    fun hero(category: String): List<MediaItem> {
        val limit = config.heroSlideCount.coerceIn(1, 15)
        return when (category) {
            "all" -> heroItems.ifEmpty { recentMovies + recentSeries }
            "movies" -> recentMovies.ifEmpty { heroItems }
            "series" -> recentSeries.ifEmpty { heroItems }
            else -> emptyList()
        }.take(limit)
    }

    /** Milliseconds per hero slide, or 0 when the server has turned rotation off. */
    val heroIntervalMs: Long =
        if (config.heroRotationSeconds <= 0) 0 else config.heroRotationSeconds.coerceIn(3, 120) * 1000L

    fun rows(
        category: String,
        personal: PersonalRows = PersonalRows(),
        upcoming: List<MediaItem> = emptyList(),
    ): List<HomeRow> = when (category) {
        "all" -> homeRows(personal)
        "movies" -> buildList {
            addRow("movies-recent", "New on $brandName", recentMovies)
            addAll(smart("smart-acclaimed-movies", "smart-short", "smart-decade", "smart-family"))
            addAll(genreRows(hub.allMovies))
            addGrid("movies-all", "All Movies", hub.allMovies, maxOf(hub.totalMoviesCount, hub.allMovies.size))
        }
        "series" -> buildList {
            addRow("nextup", "Next Up", hub.nextUpItems, RowStyle.Wide)
            addRow("series-recent", "New Episodes & Series", recentSeries)
            addAll(smart("smart-binge", "smart-acclaimed-shows"))
            addAll(genreRows(hub.allSeries))
            addGrid("series-all", "All Shows", hub.allSeries, maxOf(hub.totalSeriesCount, hub.allSeries.size))
        }
        "hot" -> hotRows(HotTab.All, ComingSoon(upcoming, emptyList()))
        "collections" -> buildList {
            addAll(smart("smart-acclaimed", "smart-gems", "smart-binge", "smart-short", "smart-decade", "smart-family"))
            addGrid(
                "collections-boxsets", "Collections", hub.collectionsItems,
                maxOf(hub.totalCollectionsCount, hub.collectionsItems.size),
            )
            addAll(genreRows(hub.allMovies + hub.allSeries))
        }
        "top10" -> buildList {
            addRow("top10", top10Title(), top10, RowStyle.Top10)
            addGrid("top10-grid", "Top 10 Lineup", top10, top10.size)
        }
        "mylist" -> buildList {
            addGrid("mylist-grid", "My List", hub.favoriteItems.filter { it.type != "Book" }, null)
        }
        else -> emptyList()
    }

    /** The number on a New & Popular tab. */
    fun hotCount(tab: HotTab, soon: ComingSoon): Int = when (tab) {
        HotTab.All -> 0
        HotTab.Trending -> top10.size
        HotTab.ComingSoon -> soon.count
        HotTab.New -> recentMovies.size + recentSeries.size
    }

    /** The rows under one New & Popular tab. Coming Soon has none while it is shown as a calendar. */
    fun hotRows(tab: HotTab, soon: ComingSoon, calendar: Boolean = true): List<HomeRow> = buildList {
        val upcoming = soon.episodes.orEmpty().distinctBy { it.key }
        val requests = soon.requests.orEmpty()
        val week = (recentMovies + recentSeries).distinctBy { it.key }.filter { it.createdAt >= now - 7 * DAY }.take(20)
        fun counted(id: String, title: String, items: List<MediaItem>, style: RowStyle = RowStyle.Poster) {
            if (items.isNotEmpty()) add(HomeRow(id, title, items, style, count = items.size))
        }
        fun seerr(title: String) {
            if (requests.isNotEmpty()) {
                add(HomeRow("hot-seerr-soon", title, emptyList(), RowStyle.Seerr, count = requests.size, requests = requests))
            }
        }
        fun newest() {
            addRow("hot-movies", "New Movies on $brandName", recentMovies)
            addRow("hot-series", "New Episodes & Series", recentSeries)
        }
        when (tab) {
            HotTab.All -> {
                addRow("top10", top10Title(), top10, RowStyle.Top10)
                counted("hot-upcoming", "Coming Soon · Upcoming Episodes", upcoming.take(RECENT_LIMIT), RowStyle.Wide)
                seerr("Coming Soon via Seerr")
                if (week.size >= 3) counted("hot-week", "Worth the Wait · Added This Week", week)
                newest()
                addAll(smart("smart-acclaimed", "smart-gems"))
            }
            HotTab.Trending -> {
                addRow("top10", top10Title(), top10, RowStyle.Top10)
                addAll(smart("smart-acclaimed", "smart-gems", "smart-binge"))
            }
            HotTab.ComingSoon -> if (!calendar) {
                counted("hot-upcoming", "Upcoming TV Episodes", byAirDate(upcoming), RowStyle.Wide)
                seerr("Coming Soon · Requested via Seerr")
            }
            HotTab.New -> {
                counted("hot-week", "Added in the Last 7 Days", week)
                newest()
            }
        }
    }

    /** What replaces the home rows while a Kids World is chosen. Null when the ordinary rows should show. */
    fun worldRows(world: KidsWorld): List<HomeRow>? {
        if (world == KidsWorld.All || world !in worlds) return null
        return buildList { addGrid("kids-world-${world.id}", "${world.emoji} ${world.label}", titles.filter { it in world }, null) }
    }

    /** The rows on a library's own page. [recent] and [rated] are the server's newest and best rated titles. */
    fun libraryRows(view: MediaItem, recent: List<MediaItem>, rated: List<MediaItem>, total: Int): List<HomeRow> = buildList {
        val good = rated.filter { (it.communityRating ?: 0.0) >= 6.8 }
        addRow("lib-recent-${view.id}", "Recently Added in ${view.name}", recent.take(20))
        if (good.size >= 4) addRow("lib-rated-${view.id}", "Top Rated in ${view.name}", good.take(20))
        addAll(genreRows((recent + good).distinctBy { it.key }))
        addGrid("lib-all-${view.id}", "All ${view.name}", recent, if (isKids) recent.size else maxOf(total, recent.size))
    }

    /** What the "All ..." grid on a page draws from, and how many of the server's titles it already holds. */
    fun gridSource(category: String, view: MediaItem?, library: LibraryPage?): GridSource? = when {
        view != null -> library?.let { GridSource("lib-all-${view.id}", LibraryScope.of(view), it.sent, it.total) }
        category == "movies" -> GridSource("movies-all", LibraryScope("All Movies", "Movie"), hub.allMovies.size, hub.totalMoviesCount)
        category == "series" -> GridSource("series-all", LibraryScope("All Shows", "Series"), hub.allSeries.size, hub.totalSeriesCount)
        category == "collections" -> GridSource(
            "collections-boxsets", LibraryScope("Collections", "BoxSet"), hub.collectionsItems.size, hub.totalCollectionsCount,
        )
        else -> null
    }

    fun libraryHero(recent: List<MediaItem>): List<MediaItem> = recent
        .filter { it.backdropImageTags.isNotEmpty() || "Primary" in it.imageTags }
        .take(minOf(12, config.heroSlideCount.coerceIn(1, 15)))

    private fun homeRows(personal: PersonalRows): List<HomeRow> = buildList {
        fun because(index: Int) = personal.because.getOrNull(index)?.let {
            add(HomeRow("because-$index", "Because you watched", it.items, emphasis = it.seedName))
        }
        for (id in rowPlan.order) {
            if (id in rowPlan.hidden) continue
            when (id) {
                "mymedia" -> addRow("mymedia", "My Media", myMediaViews(), RowStyle.Library)
                "resume" -> addRow("resume", "Continue Watching for $profileName", hub.resumeItems, RowStyle.Wide)
                "nextup" -> addRow("nextup", "Next Up", hub.nextUpItems, RowStyle.Wide, "series")
                "latestmedia" -> hub.libraryLatest.forEach {
                    addRow("latest-${it.id}", "Recently Added in ${it.name}", it.items, link = "lib:${it.id}")
                }
                "personal" -> addRow("toppicks", "Top Picks for $profileName", personal.topPicks)
                "because" -> {
                    because(0)
                    if (!rowPlan.isDefaultOrder) because(1)
                }
                "top10" -> addRow("top10", top10Title(), top10, RowStyle.Top10, "top10")
                "mylist" -> addRow("mylist", "My List", hub.favoriteItems.filter { it.type != "Book" }, link = "mylist")
                "acclaimed" -> addAll(smart("smart-acclaimed"))
                "movies" -> {
                    addRow("movies", "New Movies", recentMovies, link = "movies")
                    if (rowPlan.isDefaultOrder && "because" !in rowPlan.hidden) because(1)
                }
                "series" -> addRow("series", "New Shows", recentSeries, link = "series")
                "gems" -> addAll(smart("smart-gems"))
                "collections" -> addRow("collections", "Collections", hub.collectionsItems, link = "collections")
                "watchagain" -> addRow("watchagain", "Watch It Again", personal.watchAgain)
            }
        }
    }

    private fun MutableList<HomeRow>.addRow(
        id: String,
        title: String,
        items: List<MediaItem>,
        style: RowStyle = RowStyle.Poster,
        link: String? = null,
    ) {
        if (items.isNotEmpty()) add(HomeRow(id, title, items.distinctBy { it.key }, style, link = link))
    }

    private fun MutableList<HomeRow>.addGrid(id: String, title: String, items: List<MediaItem>, count: Int?) {
        if (items.isNotEmpty()) {
            val unique = items.distinctBy { it.key }
            add(HomeRow(id, title, unique, RowStyle.Grid, count = count ?: unique.size))
        }
    }

    private fun myMediaViews(): List<MediaItem> {
        val excluded = hub.userHomePreferences.myMediaExcludes.map(::normaliseId).toSet()
        return hub.views.filter {
            it.name.isNotEmpty() && it.key !in excluded && it.collectionType.orEmpty() !in UNSUPPORTED_LIBRARIES
        }
    }

    // Top 10

    private fun computeTop10(): List<MediaItem> = when (config.top10SelectionMode) {
        "daily_random", "session_random" -> {
            val seed = if (config.top10SelectionMode == "daily_random") {
                val today = java.util.Calendar.getInstance().apply { timeInMillis = now }
                "daily:${today[java.util.Calendar.YEAR]}-${today[java.util.Calendar.MONTH] + 1}-${today[java.util.Calendar.DAY_OF_MONTH]}"
            } else {
                "session:$sessionSeed"
            }
            val withArt = titles.filter { "Primary" in it.imageTags || it.hasBackdrop }
            seededShuffle(if (withArt.size >= 10) withArt else titles, "$seed:$serverId")
        }
        "recently_added" -> titles.sortedWith(NEWEST.then(BEST_RATED))
        "community_rating" -> titles.sortedWith(BEST_RATED.then(NEWEST))
        else -> titles.sortedWith(
            compareByDescending<MediaItem> { hub.popularScores[it.key] ?: 0.0 }
                .thenByDescending {
                    it.userData.playCount * 3 + (if (it.userData.played) 2.0 else 0.0) +
                        (if (it.userData.isFavorite) 1.5 else 0.0)
                }
                .then(BEST_RATED).then(NEWEST),
        )
    }.take(10)

    private fun top10Title(): String = when {
        isKids -> "Top 10 Kids Favorites Today"
        config.top10SelectionMode == "community_rating" -> "Top 10 Highest Rated"
        config.top10SelectionMode == "recently_added" -> "Top 10 Recently Added"
        config.top10SelectionMode == "daily_random" -> "Top 10 Daily Spotlight"
        config.top10SelectionMode == "session_random" -> "Top 10 Spotlight Picks"
        else -> "Top 10 in $brandName Today"
    }

    // Hero

    private fun computeHero(): List<MediaItem> {
        val limit = config.heroSlideCount.coerceIn(1, 15)
        val base = if (config.heroLibraryIds.isNotEmpty() && hub.filteredHeroPool.isNotEmpty()) {
            hub.filteredHeroPool.distinctBy { it.key }
        } else {
            titles
        }
        val typed = when (config.heroContentType) {
            "movies" -> base.filter { it.isMovie }
            "series" -> base.filter { it.isSeries }
            else -> base
        }.ifEmpty { base }
        val withArt = typed.filter { it.hasBackdrop }
        val candidates = if (withArt.size >= minOf(limit, 3)) withArt else typed
        return when (config.heroSelectionMode) {
            "top10" -> {
                val byKey = candidates.associateBy { it.key }
                (top10.mapNotNull { byKey[it.key] } + candidates.sortedWith(BEST_RATED)).distinctBy { it.key }
            }
            "top_rated" -> candidates.sortedWith(BEST_RATED.then(NEWEST))
            "random" -> seededShuffle(candidates, "hero:$sessionSeed:$serverId")
            else -> candidates.sortedWith(NEWEST)
        }.take(limit)
    }

    // Smart collections

    private fun computeSmartRows(): List<HomeRow> = buildList {
        fun addSmart(id: String, title: String, items: List<MediaItem>) {
            if (items.size >= SMART_MIN_ITEMS) {
                add(HomeRow(id, title, items.sortedWith(BEST_RATED).distinctBy { it.key }.take(24)))
            }
        }
        fun MediaItem.rated(min: Double) = (communityRating ?: 0.0) >= min
        val all = hub.allMovies + hub.allSeries

        addSmart("smart-acclaimed", "Critically Acclaimed", all.filter { it.rated(7.5) })
        addSmart("smart-acclaimed-movies", "Critically Acclaimed Movies", hub.allMovies.filter { it.rated(7.5) })
        addSmart("smart-acclaimed-shows", "Critically Acclaimed Shows", hub.allSeries.filter { it.rated(7.5) })
        addSmart("smart-gems", "Hidden Gems", all.filter {
            !it.userData.played && it.rated(7.0) && (it.createdAt == 0L || now - it.createdAt > 60 * DAY)
        })
        addSmart("smart-short", "Under 90 Minutes", hub.allMovies.filter { (it.runTimeTicks ?: 0) in 1..95 * TICKS_PER_MINUTE })

        val thisDecade = java.util.Calendar.getInstance().apply { timeInMillis = now }[java.util.Calendar.YEAR] / 10 * 10
        hub.allMovies.filter { (it.year ?: 0) > 0 }
            .groupBy { if (it.year!! < 1970) 1900 else it.year / 10 * 10 }
            .filter { (decade, items) -> decade < thisDecade && items.size >= SMART_MIN_ITEMS }
            .entries.sortedByDescending { it.value.size }.take(2).sortedBy { it.key }
            .forEach { (decade, items) ->
                val title = when {
                    decade == 1900 -> "Classics"
                    decade < 2000 -> "’${decade % 100}s Favourites"
                    else -> "${decade}s Favourites"
                }
                addSmart("smart-decade-$decade", title, items)
            }

        addSmart("smart-family", "Family Night", all.filter { it.officialRating.orEmpty().uppercase() in FAMILY_RATINGS })
        val ended = hub.allSeries.filter { it.status == "Ended" && (it.childCount ?: 0) >= 2 }
        addSmart(
            "smart-binge", "Binge-Worthy Series",
            if (ended.size >= SMART_MIN_ITEMS) ended else hub.allSeries.filter { (it.childCount ?: 0) >= 3 },
        )
    }

    /** Like the web app, rows come back in the order they were built, not the order asked for. */
    private fun smart(vararg ids: String): List<HomeRow> =
        smartRows.filter { it.id in ids || ("smart-decade" in ids && it.id.startsWith("smart-decade-")) }

    private fun genreRows(items: List<MediaItem>): List<HomeRow> {
        val buckets = LinkedHashMap<String, MutableList<MediaItem>>()
        for (item in items) for (genre in item.genres) {
            val name = genre.trim()
            if (name.isEmpty()) continue
            val bucket = buckets.getOrPut(name) { mutableListOf() }
            if (bucket.size < 20) bucket += item
        }
        return buckets.entries.sortedByDescending { it.value.size }.take(6)
            .filterNot { it.value.size < 2 && buckets.size > 3 }
            .mapIndexed { index, (name, bucket) -> HomeRow("genre-$index", name, bucket.distinctBy { it.key }) }
    }

    // Row order

    private fun computeRowPlan(): RowPlan {
        val custom = profile?.takeIf { it.customHomeRowOrder.isNotEmpty() || it.customHomeHiddenRows.isNotEmpty() }
        val prefs = hub.userHomePreferences
        fun clean(ids: List<String>) = ids.map { it.trim().lowercase() }

        val hidden = clean(custom?.customHomeHiddenRows ?: config.homeHiddenRows).toSet()

        if (custom == null && prefs.hasCustomHomeSections && prefs.homeSections.isNotEmpty()) {
            val order = LinkedHashSet<String>()
            clean(prefs.homeSections).mapNotNullTo(order) { JELLYFIN_SECTIONS[it] }
            clean(config.homeRowOrder).filterTo(order) { it in CURATED_ROWS }
            order += CURATED_ROWS
            return RowPlan(order.toList(), hidden, isDefaultOrder = false)
        }

        val requested = clean(custom?.customHomeRowOrder ?: config.homeRowOrder)
        val order = LinkedHashSet<String>()
        requested.filterTo(order) { it in DEFAULT_ROWS || it in OPTIONAL_ROWS }
        order += DEFAULT_ROWS
        var result = order.toList()

        // With a library order set in Jellyfin, "Recently Added in ..." rows replace New Movies and New Shows.
        val byLibrary = custom == null && requested.isEmpty() && prefs.orderedViews.isNotEmpty() &&
            hub.libraryLatest.isNotEmpty() && "movies" !in hidden && "series" !in hidden
        if (byLibrary) {
            result = result.map { if (it == "movies" || it == "series") "latestmedia" else it }.distinct()
        }
        return RowPlan(result, hidden, isDefaultOrder = result == DEFAULT_ROWS)
    }

    // Navigation

    private val customNav: ProfileUiDto?
        get() = profile?.takeIf {
            it.customNavLibrariesConfigured || it.customNavHiddenBuiltIns.isNotEmpty() || it.customNavOrder.isNotEmpty()
        }

    private fun hiddenTabs(): Set<String> = (customNav?.customNavHiddenBuiltIns ?: config.navHiddenBuiltIns)
        .map { it.trim().lowercase() }.filter { it.isNotEmpty() && it != "all" }.toSet()

    private fun navLibraries() = hub.views.filter { it.name.isNotEmpty() && it.collectionType.orEmpty() !in UNSUPPORTED_LIBRARIES }

    private fun chosenLibraries(): Set<String>? = when {
        customNav?.customNavLibrariesConfigured == true -> customNav?.customNavLibraryIds
        config.navLibraryIds.isNotEmpty() -> config.navLibraryIds
        else -> null
    }?.map(::normaliseId)?.toSet()

    private fun visibleLibraries(libraries: List<MediaItem>, hidden: Set<String>): List<MediaItem> {
        val chosen = chosenLibraries()
        return when {
            !config.showLibrariesInNav -> emptyList()
            chosen != null -> libraries.filter { it.key in chosen }
            else -> libraries.filter { val kind = builtInName(it.name); kind == null || kind in hidden }
        }
    }

    private fun computePills(): List<NavPill> {
        val custom = customNav
        val hidden = hiddenTabs()
        val libraries = navLibraries()
        val visible = visibleLibraries(libraries, hidden)

        // A library pill replaces the built-in pill that would show the same thing.
        val explicit = config.showLibrariesInNav && custom == null && config.navLibraryIds.isNotEmpty()
        val replaced = if (visible.isEmpty() && !explicit) emptySet() else libraries
            .filter { it in visible || explicit }.mapNotNull(::builtInKind).toSet()
        fun shows(id: String) = id !in hidden && id !in replaced

        val movies = NavPill("movies", "Movies").takeIf { shows("movies") && hub.allMovies.isNotEmpty() }
        val series = NavPill("series", "Shows").takeIf { shows("series") && hub.allSeries.isNotEmpty() }
        val pills = buildList {
            if (moviesComeFirst(libraries)) { add(movies); add(series) } else { add(series); add(movies) }
            if ("hot" !in hidden && titles.isNotEmpty()) add(NavPill("hot", "New & Popular"))
            visible.forEach { add(NavPill("lib:${it.id}", it.name)) }
            if (shows("collections") && hub.collectionsItems.isNotEmpty()) add(NavPill("collections", "Collections"))
            if ("top10" !in hidden && ("hot" in hidden || custom != null) && top10.isNotEmpty()) add(NavPill("top10", "Top 10"))
            if ("mylist" !in hidden) add(NavPill("mylist", "My List"))
        }.filterNotNull()

        val order = (custom?.customNavOrder?.ifEmpty { null } ?: config.navOrder)
            .map { it.trim() }
            .map { if (it.startsWith("lib:", ignoreCase = true)) "lib:" + normaliseId(it.drop(4)) else it.lowercase() }
            .filter { it.isNotEmpty() && it != "all" }.distinct()
        fun rank(pill: NavPill): Int {
            val key = if (pill.id.startsWith("lib:")) "lib:" + normaliseId(pill.id.drop(4)) else pill.id
            return order.indexOf(key).let { if (it < 0) Int.MAX_VALUE else it }
        }
        return listOf(NavPill("all", "Home")) + pills.sortedBy(::rank)
    }

    // Settings

    /** The settings screen's starting point. [sound] is kept on this device. */
    fun settings(access: SettingsAccess, sound: Boolean): SettingsForm {
        // Rows left out of a saved order come back at the end once it is saved again, so show them hidden.
        val customRows = profile?.takeIf { it.customHomeRowOrder.isNotEmpty() || it.customHomeHiddenRows.isNotEmpty() }
        val savedRows = (customRows?.customHomeRowOrder ?: config.homeRowOrder).map { it.trim().lowercase() }
        val rows = (rowPlan.order + savedRows.filter { it in WEB_ONLY_ROWS }).distinct()
        val missing = DEFAULT_ROWS.filter { it !in rows }

        val libraries = navLibraries()
        val offered = if (config.showLibrariesInNav) libraries else emptyList()
        val hidden = hiddenTabs()
        val custom = customNav
        val visible = visibleLibraries(libraries, hidden).map { it.key }.toSet()
        val explicit = config.showLibrariesInNav && custom == null && config.navLibraryIds.isNotEmpty()
        val top10Shown = "hot" in hidden || custom != null

        val pair = listOf(
            NavChoice("series", "Shows", empty = hub.allSeries.isEmpty()),
            NavChoice("movies", "Movies", empty = hub.allMovies.isEmpty()),
        ).let { if (moviesComeFirst(libraries)) it.reversed() else it }
        val choices = pair + NavChoice("hot", "New & Popular", empty = titles.isEmpty()) +
            offered.map { NavChoice("lib:${it.key}", it.name, replaces = builtInKind(it)) } +
            listOf(
                NavChoice("collections", "Collections", empty = hub.collectionsItems.isEmpty()),
                NavChoice("top10", "Top 10", empty = top10.isEmpty()),
                NavChoice("mylist", "My List"),
            )

        // Start from what is on screen, so that saving one change doesn't alter anything else.
        val startHidden = if (!access.hideTabs) hidden else hidden +
            (if (top10Shown) emptyList() else listOf("top10")) +
            (if (explicit) libraries.filter { it.key !in visible }.mapNotNull(::builtInKind) else emptyList())

        fun clean(order: List<String>) = order.map(::navKey).filter { it.isNotEmpty() && it != "all" && it != "lib:" }.distinct()
        val base = choices.map { it.id }
        val serverOrder = clean(config.navOrder)
        val defaultTabs = serverOrder + base.filter { it !in serverOrder }
        val saved = clean(custom?.customNavOrder.orEmpty())
        val tabs = if (saved.isEmpty()) defaultTabs else saved.toMutableList().apply {
            for (id in defaultTabs) if (id !in this) {
                val before = indexOf("collections")
                if (id.startsWith("lib:") && before >= 0) add(before, id) else add(id)
            }
        }

        val serverBadge = config.cardBadgeStyle.trim().lowercase().ifEmpty { "pills" }
        val effective = boot.preferences.cardBadgeStyle.trim().lowercase()
        val badge = (profile?.cardBadgeStyleOverride?.trim()?.lowercase().orEmpty())
            .ifEmpty { if (effective != serverBadge) effective else "" }
            .takeIf { id -> BADGE_CHOICES.any { it.first == id } }.orEmpty()

        val setup = LayoutSetup(
            access = access,
            rows = rows + missing,
            hiddenRows = rowPlan.hidden + missing,
            tabs = tabs,
            defaultTabs = defaultTabs,
            choices = choices,
            hiddenTabs = startHidden,
            libraries = visible,
            libraryIds = offered.associate { it.key to it.id },
            otherLibraries = (custom?.takeIf { it.customNavLibrariesConfigured }?.customNavLibraryIds ?: config.navLibraryIds)
                .filter { id -> id != "__NONE__" && offered.none { it.key == normaliseId(id) } },
            offersLibraries = config.showLibrariesInNav,
            customised = profile != null,
            serverBadge = serverBadge,
            previewsAllowed = config.enableHeroTrailerPreview,
            soundAllowed = config.enableHeroTrailerPreview && config.allowHeroTrailerAudio,
        )
        return SettingsForm(
            setup,
            SettingsDraft(
                autoplayNext = boot.preferences.autoplayNextEpisode,
                previews = boot.preferences.autoplayPreviews,
                sound = sound && setup.soundAllowed,
                autoSkip = AutoSkip.of(boot.preferences.autoSkipIntroMode),
                badge = badge,
                rows = setup.rows,
                hiddenRows = setup.hiddenRows,
                tabs = setup.tabs,
                hiddenTabs = setup.hiddenTabs,
                libraries = setup.libraries,
            ),
        )
    }

    private fun moviesComeFirst(libraries: List<MediaItem>): Boolean {
        if (hub.userHomePreferences.orderedViews.isEmpty()) return false
        val movies = libraries.indexOfFirst { builtInKind(it) == "movies" }
        val series = libraries.indexOfFirst { builtInKind(it) == "series" }
        return movies >= 0 && (series < 0 || movies < series)
    }

    companion object {
        private const val DAY = 24 * 3600 * 1000L
        private const val TICKS_PER_MINUTE = 600_000_000L
        private const val SMART_MIN_ITEMS = 6
        private const val RECENT_LIMIT = 18

        /** Live TV, books and music are outside this app's first release. */
        private val UNSUPPORTED_LIBRARIES =
            setOf("music", "audiobooks", "photos", "homevideos", "playlists", "livetv", "books")
        private val FAMILY_RATINGS =
            setOf("G", "PG", "TV-G", "TV-Y", "TV-Y7", "TV-Y7-FV", "TV-PG", "U", "PG-8", "ALL")

        val DEFAULT_ROWS = listOf(
            "resume", "nextup", "livetv", "personal", "because", "top10", "mylist", "acclaimed", "movies",
            "series", "gems", "collections", "watchagain",
        )
        private val OPTIONAL_ROWS = setOf("mymedia", "latestmedia")
        private val WEB_ONLY_ROWS = setOf("resumeaudio", "resumebook", "activerecordings")
        private val CURATED_ROWS =
            listOf("personal", "because", "top10", "mylist", "acclaimed", "gems", "collections", "watchagain")
        private val JELLYFIN_SECTIONS = mapOf(
            "smalllibrarytiles" to "mymedia", "librarybuttons" to "mymedia", "resume" to "resume",
            "nextup" to "nextup", "latestmedia" to "latestmedia",
        )

        private val BEST_RATED = compareByDescending<MediaItem> { it.communityRating ?: 0.0 }
        private val NEWEST = compareByDescending<MediaItem> { it.createdAt }

        private fun builtInName(name: String): String? = when (name.trim().lowercase()) {
            "movies", "films" -> "movies"
            "shows", "tv shows", "tv", "series" -> "series"
            "collections", "boxsets", "box sets" -> "collections"
            else -> null
        }

        private fun builtInKind(view: MediaItem): String? =
            builtInName(view.name) ?: "collections".takeIf { view.collectionType == "boxsets" }

        /** The same generator as the web app, so both show the same "random" picks. */
        internal fun seededShuffle(items: List<MediaItem>, seed: String): List<MediaItem> {
            val list = items.sortedBy { it.key }.toMutableList()
            var state = seed.fold(-2128831035) { hash, char -> (hash xor char.code) * 16777619 }
            if (state == 0) state = 1
            fun next(): Double {
                state += 0x6D2B79F5
                var t = (state xor (state ushr 15)) * (1 or state)
                t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
                return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
            }
            for (i in list.lastIndex downTo 1) {
                val j = (next() * (i + 1)).toInt()
                val swap = list[i]
                list[i] = list[j]
                list[j] = swap
            }
            return list
        }

        fun genresFor(genres: List<String>, isKids: Boolean) =
            if (isKids) genres.filter { it.trim().lowercase() !in ADULT_GENRES } else genres

        /** The client-side half of the Kids filter, for lists that come straight from Jellyfin. */
        fun kidsSafe(items: List<MediaItem>, isKids: Boolean): List<MediaItem> = if (!isKids) items else items.filter {
            !ADULT_RATING.matches(it.officialRating.orEmpty().trim()) &&
                it.genres.none { genre -> genre.trim().lowercase() in ADULT_GENRES } && it.type != "Book"
        }

        private val ADULT_RATING = Regex(
            """R|NC-17|TV-MA|18\+|18|16\+|MA\s*15\+|R18\+|FSK[\s-]*18|BBFC[\s-]*18|X|XXX|ADULT""",
            RegexOption.IGNORE_CASE,
        )
        private val ADULT_GENRES = setOf("horror", "erotica", "adult")
    }
}
