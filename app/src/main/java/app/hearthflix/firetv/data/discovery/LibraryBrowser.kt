package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.Person
import app.hearthflix.firetv.data.api.FiltersDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.UserData

// The full library browser, My List filters and search helpers. Ported from StreamFlix 1.0.3 (GPL-3.0):
// 09a-smart-collections-and-catalog.js, 09b-livetv-and-hub-render.js and 08b-search-and-hub-cards.js.

/** Titles fetched at a time. A multiple of the six posters on a line. */
const val PAGE_SIZE = 60

/** [sortBy] must use names from Jellyfin's `ItemSortBy`. The web's `RunTimeTicks` isn't one of them. */
enum class LibrarySort(val label: String, val sortBy: String, val order: String) {
    Newest("Date Added (Newest)", "DateCreated,SortName", "Descending"),
    Oldest("Date Added (Oldest)", "DateCreated,SortName", "Ascending"),
    AToZ("Alphabetical (A–Z)", "SortName", "Ascending"),
    ZToA("Alphabetical (Z–A)", "SortName", "Descending"),
    YearNewest("Release Year (Newest)", "ProductionYear,PremiereDate,SortName", "Descending"),
    YearOldest("Release Year (Oldest)", "ProductionYear,PremiereDate,SortName", "Ascending"),
    Rating("Community Rating", "CommunityRating,SortName", "Descending"),
    Critics("Critic Rating", "CriticRating,CommunityRating,SortName", "Descending"),
    Longest("Runtime (Longest)", "Runtime,SortName", "Descending"),
    Shortest("Runtime (Shortest)", "Runtime,SortName", "Ascending"),
    Random("Random Shuffle", "Random", "Descending"),
}

enum class WatchState(val label: String, val filter: String?) {
    All("All Watch States", null),
    Unwatched("Unwatched", "IsUnplayed"),
    Watched("Watched", "IsPlayed"),
    Favorites("Favorites (My List)", "IsFavorite"),
    Resumable("Continue Watching", "IsResumable"),
}

/** One year, or the ten years from [first]. */
data class YearFilter(val first: Int, val decade: Boolean = false) {
    val label get() = if (decade) "${first}s" else "$first"
    val years get() = if (decade) (first until first + 10).joinToString(",") else "$first"
}

/** What a browser page covers. [person] and [image] are set for an actor's or director's titles. */
data class LibraryScope(
    val title: String,
    val types: String = "Movie,Series",
    val parentId: String? = null,
    val person: String? = null,
    val image: ImageRef? = null,
    /** The heading above the title. */
    val kicker: String? = null,
) {
    fun params(): List<Pair<String, String>> =
        listOfNotNull("IncludeItemTypes" to types, parentId?.let { "ParentId" to it })

    companion object {
        fun of(view: MediaItem) = LibraryScope(view.name, libraryTypes(view), view.id)
        fun person(item: MediaItem) = LibraryScope(item.name, person = item.id, image = item.posterImage())
        fun person(person: Person) = LibraryScope(
            person.name, person = person.id ?: "", image = person.image,
            kicker = if (person.type == "Director") "DIRECTOR" else "CAST & CREW",
        )
    }
}

fun libraryTypes(view: MediaItem): String = when (view.collectionType) {
    "movies" -> "Movie"
    "tvshows" -> "Series"
    "boxsets" -> "BoxSet"
    else -> "Movie,Series,BoxSet,Video"
}

data class Studio(val id: String, val name: String)

data class LibraryQuery(
    val sort: LibrarySort = LibrarySort.Newest,
    val genre: String? = null,
    val year: YearFilter? = null,
    val watch: WatchState = WatchState.All,
    val rating: String? = null,
    val studio: Studio? = null,
    /** "A" to "Z", or "#" for names that sort before A. */
    val letter: String? = null,
) {
    val filtered get() = this != cleared()

    fun cleared() = LibraryQuery(sort = sort)

    fun params(scope: LibraryScope, start: Int, limit: Int = PAGE_SIZE): List<Pair<String, String>> =
        scope.params() + listOfNotNull(
            "Recursive" to "true",
            "StartIndex" to "$start",
            "Limit" to "$limit",
            "SortBy" to sort.sortBy,
            "SortOrder" to sort.order,
            scope.person?.let { if (it.isEmpty()) "Person" to scope.title else "PersonIds" to it },
            genre?.let { "Genres" to it },
            year?.let { "Years" to it.years },
            watch.filter?.let { "Filters" to it },
            rating?.let { "OfficialRatings" to it },
            studio?.let { "StudioIds" to it.id },
            letter?.let { if (it == "#") "NameLessThan" to "A" else "NameStartsWith" to it },
        )
}

val LETTERS: List<String> = listOf("#") + ('A'..'Z').map { "$it" }

/** The choices in the filter menus. */
data class LibraryFacets(
    val genres: List<String> = emptyList(),
    val years: List<YearFilter> = emptyList(),
    val ratings: List<String> = emptyList(),
    val studios: List<Studio> = emptyList(),
) {
    companion object {
        fun of(filters: FiltersDto, studios: List<MediaItem>, fallbackGenres: List<String>, kids: Boolean): LibraryFacets {
            val years = filters.years.filter { it in 1881..2099 }.distinct().sortedDescending()
            val decades = years.map { it / 10 * 10 }.distinct()
            val genres = filters.genres.filter { it.isNotBlank() }.ifEmpty { fallbackGenres }
            val ratings = filters.ratings.filter { it.isNotBlank() }
            return LibraryFacets(
                genres = HomeContent.genresFor(genres, kids),
                years = decades.map { YearFilter(it, decade = true) } + years.map { YearFilter(it) },
                ratings = ratings.filter { HomeContent.kidsSafe(listOf(MediaItem("", officialRating = it)), kids).isNotEmpty() },
                studios = studios.filter { it.name.isNotBlank() }.map { Studio(it.id, it.name) },
            )
        }
    }
}

/** A list that grows a page at a time. [next] counts what the server sent, including anything hidden here. */
data class PagedItems(
    val items: List<MediaItem> = emptyList(),
    val next: Int = 0,
    val total: Int = 0,
    val more: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
) {
    fun plus(sent: Int, kept: List<MediaItem>, total: Int): PagedItems {
        val reached = next + sent
        return PagedItems((items + kept).distinctBy { it.key }, reached, total, more = sent > 0 && reached < total)
    }
}

enum class MyListFilter(val label: String) {
    All("All"), Movies("Movies"), Shows("Shows"), Unwatched("Unwatched");

    fun apply(items: List<MediaItem>, userData: (MediaItem) -> UserData = { it.userData }) = items.filter {
        when (this) {
            All -> true
            Movies -> it.isMovie
            Shows -> it.isSeries
            Unwatched -> !userData(it).played
        }
    }
}

enum class SearchTab(val label: String, private val type: String?) {
    All("All", null), Movies("Movies", "Movie"), Shows("Shows", "Series"),
    Episodes("Episodes", "Episode"), Collections("Collections", "BoxSet"),
    /** Seerr titles. None of the library's own match it. */
    Request("Request", "Seerr");

    fun apply(items: List<MediaItem>) = if (type == null) items else items.filter { it.type == type }

    companion object {
        fun available(items: List<MediaItem>, chosen: SearchTab) =
            entries.filter { it == All || it == chosen || items.any { item -> item.type == it.type } }
    }
}

/** The genres used most often, commonest first. */
fun commonGenres(items: List<MediaItem>, limit: Int = 14): List<String> = items.distinctBy { it.key }
    .flatMap { item -> item.genres.map { it.trim() }.filter { it.isNotEmpty() } }
    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(limit).map { it.key }

/** Where recent searches are kept between visits. */
interface SearchHistory {
    var searches: List<String>
}

class MemorySearchHistory(override var searches: List<String> = emptyList()) : SearchHistory

/** [searches] with [query] moved to the front. Very short and very long ones aren't kept. */
fun withSearch(searches: List<String>, query: String): List<String> {
    val clean = query.trim()
    if (clean.length !in 2..60) return searches
    return (listOf(clean) + searches.filterNot { it.equals(clean, ignoreCase = true) }).take(8)
}
