package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.APP_NAME
import app.hearthflix.firetv.data.api.PreferencesDto
import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.SavePreferences
import app.hearthflix.firetv.data.api.SeerrDetailsDto
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.FiltersDto
import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.ItemsDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.TrailerDto
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.api.normaliseId
import app.hearthflix.firetv.data.api.parseIsoMillis
import app.hearthflix.firetv.data.auth.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class LibraryPage(val recent: List<MediaItem>, val rated: List<MediaItem>, val total: Int, val sent: Int = recent.size)

/** Loads titles for one signed-in profile. */
class Catalog(
    private val api: StreamFlixApi,
    private val session: Session,
    private val sessionSeed: String,
    /** Whether an adult has unlocked this Kids profile's bedtime for tonight. */
    val bedtimeUnlocked: () -> Boolean = { false },
) {
    val household = Household(api, session)

    private val profile = requireNotNull(session.active) { "A profile must be active" }
    private val token = profile.accessToken
    private val userId = profile.userId

    suspend fun home(): HomeContent = coroutineScope {
        val config = async {
            // The page still works without these settings, so only an expired sign-in is worth reporting.
            try {
                api.publicConfig(session.household?.token, token)
            } catch (e: ApiException) {
                if (e.status == 401) throw e
                PublicConfigDto()
            }
        }
        val boot = bootstrap().let { it.copy(hub = withWholeList(it.hub)) }
        val settings = config.await()
        withContext(Dispatchers.Default) {
            HomeContent(boot, settings, APP_NAME, profile.name, sessionSeed, settings.serverId)
        }
    }

    /**
     * The client API lets an adult open a Kids profile during bedtime, but then refuses to list its titles
     * unless the household signed in as an administrator. After an unlock, the same lists come from the
     * call the web app uses, which applies the same Kids filter.
     */
    private suspend fun bootstrap(): BootstrapDto = try {
        api.bootstrap(token)
    } catch (e: ApiException) {
        val house = session.household?.token
        if (e.bedtime == null || house == null || !bedtimeUnlocked()) throw e
        try {
            val hub = api.webHub(house, token, profile.id)
            val preferences = api.profiles(house).firstOrNull { it.id == profile.id }?.preferences ?: PreferencesDto()
            BootstrapDto(ok = true, profileId = profile.id, isKids = true, preferences = preferences, hub = hub)
        } catch (refused: ApiException) {
            if (refused.isNetworkFailure) throw refused
            throw e
        }
    }

    // Settings

    /** StreamFlix doesn't let Kids profiles change their settings. */
    val hasSettings get() = !profile.isKids

    /** Fetches the latest settings, which may have been changed on another device. */
    suspend fun settings(content: HomeContent, sound: Boolean): Pair<HomeContent, SettingsForm> = coroutineScope {
        val capabilities = api.capabilities(token)
        if (!capabilities.scopes.profileSync) {
            throw ApiException(403, "scope_disabled", "The server doesn't let apps change profile settings. An administrator can allow “Profile Sync & PIN Verification” in StreamFlix's client API settings.")
        }
        val config = async { api.publicConfig(session.household?.token, token) }
        val preferences = api.preferences(token)
        val latest = config.await()
        withContext(Dispatchers.Default) {
            val fresh = content.with(preferences, latest)
            val access = SettingsAccess(
                autoSkip = capabilities.features.skipIntro && capabilities.features.autoSkipAllowed,
                hideTabs = fresh.hasLayout,
            )
            fresh to fresh.settings(access, sound)
        }
    }

    /** Saves a change and returns the home page with it applied. */
    suspend fun saveSettings(content: HomeContent, change: SettingsChange): SavedSettings {
        val preferences = change.preferences ?: return SavedSettings(content)
        val saved = api.savePreferences(token, preferences)
        var layout = content.layout.after(preferences)
        var problem: String? = null
        change.layout?.let { wanted ->
            try {
                saveLayout(content, wanted)
                layout = layout.after(wanted)
            } catch (e: ApiException) {
                problem = "The menu tabs weren't saved. ${e.message.orEmpty()}".trim()
            }
        }
        return SavedSettings(withContext(Dispatchers.Default) { content.with(saved, layout) }, problem)
    }

    /** Puts badges, rows and tabs back to the server's defaults. Playback settings stay, as on the web. */
    suspend fun resetLayout(content: HomeContent): HomeContent {
        val reset = SavePreferences(resetToDefault = true)
        val saved = if (content.hasLayout) {
            saveLayout(content, reset)
            api.preferences(token)
        } else {
            val skip = content.preferences.autoSkipIntroMode
            val cleared = api.savePreferences(token, reset)
            // The client API's reset also clears auto-skip.
            if (AutoSkip.of(skip) == AutoSkip.Off) cleared else api.savePreferences(token, SavePreferences(autoSkipIntroMode = skip))
        }
        return withContext(Dispatchers.Default) { content.with(saved, content.layout.after(reset)) }
    }

    private suspend fun saveLayout(content: HomeContent, change: SavePreferences) {
        try {
            api.saveLayout(session.household?.token, token, content.profileId ?: profile.id, change)
        } catch (e: ApiException) {
            // Here a refusal means the household sign-in is missing. The profile itself is still signed in.
            if (e.status == 401) throw ApiException(403, e.code, "This needs a household sign-in. Switch profile or sign in again.", cause = e)
            throw e
        }
    }

    // Hero previews

    // The id of each title's trailer file, or an empty string when it has none.
    private val previews = mutableMapOf<String, String>()

    private var failedPreviews = 0

    fun mayHavePreview(id: String) = failedPreviews < PREVIEW_GIVE_UP && previews[normaliseId(id)] != ""

    /** Spares a slow device from loading trailers that never start. */
    fun previewWorked(worked: Boolean) {
        failedPreviews = if (worked) 0 else failedPreviews + 1
    }

    /**
     * Only trailer files stored on the server play in the hero. They are asked of Jellyfin, because
     * StreamFlix's own lookup finds YouTube trailers.
     */
    suspend fun preview(id: String): HeroPreview? {
        val key = normaliseId(id)
        val trailer = previews[key] ?: try {
            api.localTrailers(token, userId, id).firstOrNull()?.id.orEmpty().also { previews[key] = it }
        } catch (e: ApiException) {
            if (e.status == 401) throw e
            // Only a definite answer is remembered.
            if (e.status in 400..499 && e.status != 429) previews[key] = ""
            return null
        }
        if (trailer.isEmpty()) return null
        return api.serverUrl("Videos/$trailer/stream?static=true")?.let { HeroPreview(it, api.mediaHeaders(token)) }
    }

    /** The plugin sends the first 48 favourites. The rest come from Jellyfin. */
    private suspend fun withWholeList(hub: HubDto): HubDto {
        if (hub.favoriteItems.size < 48) return hub
        val all = mutableListOf<MediaItem>()
        var start = 0
        while (true) {
            val page = attempt {
                api.items(
                    token, userId,
                    "Recursive" to "true", "IncludeItemTypes" to "Movie,Series,Episode,BoxSet", "Filters" to "IsFavorite",
                    "SortBy" to "SortName", "SortOrder" to "Ascending", "StartIndex" to "$start", "Limit" to "200",
                    "Fields" to StreamFlixApi.CARD_FIELDS,
                )
            }
            all += page.items
            start += page.items.size
            if (page.items.isEmpty() || start >= page.total) break
        }
        return hub.copy(favoriteItems = (hub.favoriteItems + safe(all)).distinctBy { it.key }.sortedBy { it.name.lowercase() })
    }

    /** Ported from `loadPersonalRows` in StreamFlix's 10-personalized-rows-and-hover.js. */
    suspend fun personalRows(hub: HubDto): PersonalRows = coroutineScope {
        val playedCall = async { played("Movie,Episode", 30) }
        val againCall = async { played("Movie,Series", 18) }
        val played = safe(playedCall.await().items)
        val again = safe(againCall.await().items)
        val library = safe((hub.allMovies + hub.allSeries).distinctBy { it.key })

        val plan = withContext(Dispatchers.Default) { SeedPlan.create(played, again, hub, library) }

        val similarCalls = plan.seeds.map { seed ->
            async {
                val found = attempt { api.similar(token, userId, seed.id, 24) }.items.let(::safe)
                    .filter { it.key != seed.key && it.key !in plan.excluded && !it.userData.played }
                seed to if (found.size >= 6) found else (found + plan.similarFromLibrary(seed)).distinctBy { it.key }
            }
        }
        val topCall = async {
            if (plan.topGenre == null) return@async emptyList()
            attempt {
                api.items(
                    token, userId,
                    "Recursive" to "true", "IncludeItemTypes" to "Movie,Series", "Genres" to plan.topGenre,
                    "Filters" to "IsUnplayed", "SortBy" to "CommunityRating", "SortOrder" to "Descending",
                    "Limit" to "24", "Fields" to StreamFlixApi.CARD_FIELDS,
                )
            }.items.let(::safe)
        }

        val used = mutableSetOf<String>()
        val because = similarCalls.awaitAll().map { (seed, items) ->
            BecauseRow(seed.name, items.filter { it.key !in used }.take(18).onEach { used += it.key })
        }.filter { it.items.size >= 3 }.take(2)
        val top = topCall.await()
        PersonalRows(
            topPicks = if (top.size >= 4) top.take(18) else emptyList(),
            because = because,
            watchAgain = if (again.size >= 3) again else emptyList(),
        )
    }

    suspend fun library(view: MediaItem): LibraryPage = coroutineScope {
        val types = libraryTypes(view)
        suspend fun load(limit: Int, sort: String) = api.items(
            token, userId,
            "ParentId" to view.id, "Recursive" to "true", "IncludeItemTypes" to types, "Limit" to "$limit",
            "SortBy" to sort, "SortOrder" to "Descending", "Fields" to StreamFlixApi.CARD_FIELDS,
        )
        val rated = async { attempt { load(24, "CommunityRating,DateCreated") } }
        val recent = load(PAGE_SIZE, "DateCreated,SortName")
        LibraryPage(safe(recent.items), safe(rated.await().items), recent.total, recent.items.size)
    }

    /** More than the web's 18, so the calendar can show everything scheduled. */
    suspend fun upcoming(): List<MediaItem> = safe(api.upcoming(token, userId, 200).items)

    suspend fun upcoming(seriesId: String): List<MediaItem> = safe(attempt { api.upcoming(token, userId, 200, seriesId) }.items)

    /** Empty when Seerr isn't set up, isn't allowed for this profile, or can't be reached. */
    suspend fun pendingSeerr(): List<SeerrRequestDto> = try {
        if (api.capabilities(token).scopes.seerr) pendingRequests(api.seerrRequests(token).requests) else emptyList()
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        emptyList()
    }

    suspend fun seerrDetails(request: SeerrRequestDto): SeerrDetailsDto =
        known[request.requestKey] ?: api.seerrDetails(token, if (request.isTv) "tv" else "movie", request.tmdbId)
            .also { known[request.requestKey] = it }

    private val known = mutableMapOf<String, SeerrDetailsDto>()

    /** Looks up names StreamFlix left out, a few at a time. Gives up at the first failure. */
    suspend fun nameRequests(requests: List<SeerrRequestDto>, onNamed: (List<SeerrRequestDto>) -> Unit) {
        var named = requests
        for (batch in requests.filter { it.unnamed }.chunked(3)) {
            val found = try {
                coroutineScope { batch.map { async { it.requestKey to it.filledFrom(seerrDetails(it)) } }.awaitAll().toMap() }
            } catch (e: ApiException) {
                if (e.status == 401) throw e
                return
            }
            named = named.map { found[it.requestKey] ?: it }
            onNamed(named)
        }
    }

    /** Adds the next page of a list. */
    suspend fun page(scope: LibraryScope, query: LibraryQuery, soFar: PagedItems): PagedItems {
        val params = query.params(scope, soFar.next) + ("Fields" to StreamFlixApi.CARD_FIELDS)
        var page = api.items(token, userId, *params.toTypedArray())
        // As on the web, a person with nothing under their ID is looked up by name.
        if (page.total == 0 && soFar.next == 0 && !query.filtered && !scope.person.isNullOrEmpty()) {
            page = api.items(token, userId, *(query.params(scope.copy(person = ""), 0) + ("Fields" to StreamFlixApi.CARD_FIELDS)).toTypedArray())
        }
        return soFar.plus(page.items.size, safe(page.items), page.total)
    }

    suspend fun facets(scope: LibraryScope, hub: HubDto): LibraryFacets = coroutineScope {
        val types = scope.types.split(",")
        val known = (hub.allMovies + hub.allSeries + hub.collectionsItems).filter { it.type in types }
        val studios = async {
            attempt {
                api.named(
                    token, userId, "Studios", *scope.params().toTypedArray(),
                    "Recursive" to "true", "SortBy" to "SortName", "SortOrder" to "Ascending", "Limit" to "100",
                )
            }.items
        }
        // Jellyfin only answers for one library at a time.
        val parents = scope.parentId?.let(::listOf) ?: hub.views.filter { view ->
            when (view.collectionType) {
                "movies" -> "Movie" in types
                "tvshows" -> "Series" in types
                "boxsets" -> "BoxSet" in types
                else -> false
            }
        }.map { it.id }
        val found = parents.map { parent ->
            async {
                try {
                    api.filters(token, userId, "ParentId" to parent, "IncludeItemTypes" to scope.types)
                } catch (e: ApiException) {
                    if (e.status == 401) throw e
                    FiltersDto()
                }
            }
        }.awaitAll()
        val filters = FiltersDto(
            found.flatMap { it.genres }.distinct().sorted(),
            found.flatMap { it.ratings }.ifEmpty { known.mapNotNull { it.officialRating } }.distinct().sorted(),
            found.flatMap { it.years }.ifEmpty { known.mapNotNull { it.year } },
        )
        LibraryFacets.of(filters, studios.await(), commonGenres(known, 100).sorted(), profile.isKids)
    }

    suspend fun search(term: String, soFar: PagedItems = PagedItems()): PagedItems {
        val page = api.items(
            token, userId,
            "searchTerm" to term, "Recursive" to "true", "IncludeItemTypes" to "Movie,Series,BoxSet",
            "StartIndex" to "${soFar.next}", "Limit" to "$PAGE_SIZE", "Fields" to StreamFlixApi.CARD_FIELDS,
        )
        return soFar.plus(page.items.size, safe(page.items), page.total)
    }

    suspend fun searchEpisodes(term: String): List<MediaItem> = safe(
        attempt {
            api.items(
                token, userId,
                "searchTerm" to term, "Recursive" to "true", "IncludeItemTypes" to "Episode", "IsMissing" to "false",
                "Limit" to "30", "Fields" to "Overview,Genres,PrimaryImageAspectRatio",
            )
        }.items,
    )

    /** As on the web, Kids profiles don't search for people. */
    suspend fun searchPeople(term: String): List<MediaItem> = if (profile.isKids || term.length < 2) emptyList() else
        attempt { api.named(token, userId, "Persons", "searchTerm" to term, "limit" to "8") }.items

    suspend fun searchGenres(term: String): List<String> = if (term.length < 2) emptyList() else HomeContent.genresFor(
        attempt {
            api.named(token, userId, "Genres", "searchTerm" to term, "limit" to "8", "IncludeItemTypes" to "Movie,Series")
        }.items.map { it.name }.filter { it.isNotBlank() },
        profile.isKids,
    )

    /** Zero takes a title out of Continue Watching. */
    suspend fun setPosition(id: String, ticks: Long): UserData = api.setPosition(token, userId, id, ticks)

    suspend fun details(id: String): MediaItem = api.item(token, userId, id)

    suspend fun episodes(seriesId: String): List<MediaItem> = api.episodes(token, userId, seriesId).items

    suspend fun similar(id: String): List<MediaItem> = safe(attempt { api.similar(token, userId, id, 8) }.items)

    suspend fun collectionItems(id: String): List<MediaItem> = safe(
        api.items(
            token, userId,
            "ParentId" to id, "Recursive" to "true", "IncludeItemTypes" to "Movie,Series,Video",
            "SortBy" to "PremiereDate,ProductionYear,SortName", "SortOrder" to "Ascending",
            "Fields" to StreamFlixApi.CARD_FIELDS,
        ).items,
    )

    suspend fun extras(item: MediaItem): List<MediaItem> {
        if (item.specialFeatureCount == 0 || item.isCollection) return emptyList()
        return bonusFeatures(safe(attempt { ItemsDto(api.specialFeatures(token, userId, item.id)) }.items))
    }

    /** The later files of a split film. */
    suspend fun laterParts(item: MediaItem): List<MediaItem> =
        if (item.hasParts) attempt { api.additionalParts(token, userId, item.id) }.items else emptyList()

    // Playlists

    /** As on the web, Kids profiles don't have playlists. */
    val hasPlaylists get() = !profile.isKids

    private var admin: Boolean? = null

    /** Whether the Jellyfin account behind this profile is an administrator. */
    suspend fun isAdmin(): Boolean = admin ?: try {
        (api.capabilities(token).user.isAdmin && !profile.isKids).also { admin = it }
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        false
    }

    suspend fun playlists(): List<MediaItem> = if (!hasPlaylists) emptyList() else videoPlaylists(
        api.items(
            token, userId,
            "Recursive" to "true", "IncludeItemTypes" to "Playlist", "SortBy" to "SortName", "SortOrder" to "Ascending",
            "Fields" to "Overview,PrimaryImageAspectRatio,ChildCount,DateCreated",
        ).items,
    )

    suspend fun playlistItems(id: String): List<MediaItem> = api.playlistItems(token, userId, id).items

    suspend fun createPlaylist(name: String, ids: List<String>) { api.createPlaylist(token, userId, name, ids) }

    suspend fun addToPlaylist(id: String, ids: List<String>) = api.addToPlaylist(token, userId, id, ids)

    suspend fun movePlaylistEntry(id: String, entry: String, index: Int) = api.movePlaylistEntry(token, id, entry, index)

    suspend fun removePlaylistEntry(id: String, entry: String) = api.removePlaylistEntry(token, id, entry)

    suspend fun deletePlaylist(playlist: MediaItem) {
        require(playlist.isPlaylist) { "Only playlists can be deleted" }
        api.deletePlaylist(token, playlist.id)
    }

    /**
     * A trailer file on the server if there is one, otherwise the YouTube trailer StreamFlix finds. A failed
     * lookup counts as no trailer.
     */
    suspend fun trailer(id: String): TrailerDto {
        val local = orNone(null) { api.localTrailers(token, userId, id).firstOrNull() }
        if (local != null) {
            // The hero may have looked before the file arrived.
            previews[normaliseId(id)] = local.id
            return TrailerDto(ok = true, kind = "local", title = local.name, localTrailerId = local.id)
        }
        return orNone(TrailerDto()) { api.trailer(token, id) }
    }

    private inline fun <T> orNone(none: T, call: () -> T): T = try {
        call()
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        none
    }

    suspend fun setFavorite(id: String, favorite: Boolean): UserData = api.setFavorite(token, userId, id, favorite)

    suspend fun setPlayed(id: String, played: Boolean): UserData = api.setPlayed(token, userId, id, played)

    private suspend fun played(types: String, limit: Int) = api.items(
        token, userId,
        "Recursive" to "true", "IncludeItemTypes" to types, "Filters" to "IsPlayed", "SortBy" to "DatePlayed",
        "SortOrder" to "Descending", "Limit" to "$limit", "Fields" to StreamFlixApi.CARD_FIELDS,
    )

    private fun safe(items: List<MediaItem>) = HomeContent.kidsSafe(items, profile.isKids)

    /** For rows the page can do without. An expired sign-in still surfaces. */
    private inline fun attempt(call: () -> ItemsDto): ItemsDto = try {
        call()
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        ItemsDto()
    }
}

internal data class Seed(val id: String, val key: String, val name: String, val genres: List<String>, val type: String)

/** Which titles "Because you watched" starts from, and what those rows must leave out. */
internal class SeedPlan(
    val seeds: List<Seed>,
    val excluded: Set<String>,
    val topGenre: String?,
    private val library: List<MediaItem>,
) {
    fun similarFromLibrary(seed: Seed): List<MediaItem> {
        val wanted = seed.genres.map { it.lowercase() }.toSet()
        return library
            .filter { it.key != seed.key && it.key !in excluded && !it.userData.played }
            .mapNotNull { item ->
                val shared = item.genres.count { it.lowercase() in wanted }
                if (shared == 0) return@mapNotNull null
                val rating = minOf(10.0, item.communityRating?.takeIf { it > 0 } ?: 6.5)
                item to shared * 3 + (if (item.type == seed.type) 0.6 else 0.0) + rating * 0.35
            }
            .sortedByDescending { it.second }.take(18).map { it.first }
    }

    companion object {
        fun create(played: List<MediaItem>, again: List<MediaItem>, hub: HubDto, library: List<MediaItem>): SeedPlan {
            val started = hub.resumeItems.filter {
                (it.userData.playedPercentage ?: 0.0) >= 8 || it.userData.positionTicks >= 2_400_000_000L
            }
            val genresByKey = library.associate { it.key to it.genres }
            val seeds = LinkedHashMap<String, Seed>()
            fun add(item: MediaItem) {
                val id = item.seriesId?.takeIf { item.isEpisode } ?: item.id
                val name = item.seriesName?.takeIf { item.isEpisode } ?: item.name
                val key = normaliseId(id)
                if (name.isEmpty() || key in seeds) return
                val genres = item.genres.ifEmpty { genresByKey[key].orEmpty() }
                seeds[key] = Seed(id, key, name, genres, if (item.isEpisode) "Series" else item.type)
            }
            (played.take(4) + started.take(4)).sortedByDescending { parseIsoMillis(it.userData.lastPlayedDate) }.forEach(::add)
            played.forEach(::add)
            started.forEach(::add)
            if (seeds.size < 2) hub.favoriteItems.forEach(::add)

            val tally = LinkedHashMap<String, Int>()
            fun count(items: List<MediaItem>, weight: Int) =
                items.forEach { item -> item.genres.forEach { tally[it] = (tally[it] ?: 0) + weight } }
            count(played, 1)
            count(started, 2)
            count(again, 2)
            count(hub.favoriteItems, 2)

            return SeedPlan(
                seeds = seeds.values.take(3),
                excluded = seeds.keys + again.map { it.key },
                topGenre = tally.entries.maxByOrNull { it.value }?.key,
                library = library,
            )
        }
    }
}
