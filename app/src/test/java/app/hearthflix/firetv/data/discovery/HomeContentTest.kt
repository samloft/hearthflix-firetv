package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.HomePreferencesDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.LibraryLatestDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.ProfileUiDto
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.api.parseIsoMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeContentTest {
    private val now = parseIsoMillis("2026-12-29T12:00:00.0000000Z")

    private fun movie(n: Int, rating: Double = 6.0, type: String = "Movie", day: Int = 1, genres: List<String> = emptyList()) =
        MediaItem(
            id = "%032d".format(n), name = "Title $n", type = type, communityRating = rating, genres = genres,
            dateCreated = "2026-01-%02dT00:00:00.0000000Z".format(day), backdropImageTags = listOf("tag"),
        )

    private fun view(id: String, name: String, type: String?) =
        MediaItem(id = id, name = name, type = "CollectionFolder", collectionType = type)

    private fun content(hub: HubDto, config: PublicConfigDto = PublicConfigDto(), profileId: String? = "p1") =
        HomeContent(BootstrapDto(ok = true, profileId = profileId, hub = hub), config, "StreamFlix", "Sam", "seed", "server", now)

    @Test
    fun `dates are read as UTC`() {
        assertEquals(0L, parseIsoMillis("1970-01-01T00:00:00Z"))
        assertEquals(951_782_400_000L, parseIsoMillis("2000-02-29T00:00:00.0000000Z"))
        assertEquals(1_798_545_600_000L, now)
        assertEquals(0L, parseIsoMillis("nonsense"))
    }

    @Test
    fun `default rows follow StreamFlix's order and leave out empty rows`() {
        val movies = (1..8).map { movie(it, rating = 8.0) }
        val hub = HubDto(allMovies = movies, resumeItems = movies.take(1), favoriteItems = movies.take(2))
        val personal = PersonalRows(
            topPicks = movies, because = listOf(BecauseRow("A", movies), BecauseRow("B", movies)), watchAgain = movies,
        )
        assertEquals(
            listOf(
                "resume", "toppicks", "because-0", "top10", "mylist", "smart-acclaimed", "movies", "because-1",
                "smart-gems", "watchagain",
            ),
            content(hub).rows("all", personal).map { it.id },
        )
    }

    @Test
    fun `hidden rows stay hidden and a custom order moves the second because row`() {
        val movies = (1..3).map { movie(it) }
        val hub = HubDto(allMovies = movies, favoriteItems = movies)
        val config = PublicConfigDto(homeRowOrder = listOf("mylist"), homeHiddenRows = listOf("top10"))
        val personal = PersonalRows(because = listOf(BecauseRow("A", movies), BecauseRow("B", movies)))
        assertEquals(
            listOf("mylist", "because-0", "because-1", "movies"),
            content(hub, config).rows("all", personal).map { it.id },
        )
    }

    @Test
    fun `a profile's own row order wins over the server's`() {
        val movies = (1..3).map { movie(it) }
        val config = PublicConfigDto(
            homeRowOrder = listOf("top10"),
            profiles = listOf(ProfileUiDto(id = "p1", uiPrefsCustomized = true, customHomeRowOrder = listOf("movies"))),
        )
        assertEquals(listOf("movies", "top10"), content(HubDto(allMovies = movies), config).rows("all").map { it.id })
    }

    @Test
    fun `Jellyfin home sections come first when the user has set them`() {
        val movies = (1..3).map { movie(it) }
        val hub = HubDto(
            allMovies = movies, resumeItems = movies,
            views = listOf(view("a", "Movies", "movies"), view("b", "Music", "music")),
            libraryLatest = listOf(LibraryLatestDto("a", "Movies", "movies", movies)),
            userHomePreferences = HomePreferencesDto(
                hasCustomHomeSections = true, homeSections = listOf("latestmedia", "none", "resume", "smalllibrarytiles"),
            ),
        )
        val rows = content(hub).rows("all")
        assertEquals(listOf("latest-a", "resume", "mymedia", "top10"), rows.map { it.id })
        assertEquals("Music isn't supported yet", listOf("Movies"), rows[2].items.map { it.name })
    }

    @Test
    fun `top 10 uses popularity, then plays, then rating`() {
        val popular = movie(1, rating = 1.0)
        val watched = movie(2, rating = 2.0).copy(userData = UserData(playCount = 5))
        val rated = movie(3, rating = 9.0)
        val content = content(HubDto(allMovies = listOf(rated, watched, popular), popularScores = mapOf(popular.key to 4.0)))
        assertEquals(listOf(popular, watched, rated), content.top10)
        assertEquals(1, content.rankOf(popular))
    }

    @Test
    fun `hero shows the newest titles that have artwork`() {
        val plain = movie(9, day = 28).copy(backdropImageTags = emptyList())
        val hub = HubDto(allMovies = (1..4).map { movie(it, day = it) } + plain)
        assertEquals(
            listOf("Title 4", "Title 3", "Title 2"),
            content(hub, PublicConfigDto(heroSlideCount = 3)).hero("all").map { it.name },
        )
        assertTrue(content(hub).hero("mylist").isEmpty())
    }

    @Test
    fun `hero rotation can be turned off`() {
        assertEquals(0L, content(HubDto(), PublicConfigDto(heroRotationSeconds = 0)).heroIntervalMs)
        assertEquals(3000L, content(HubDto(), PublicConfigDto(heroRotationSeconds = 1)).heroIntervalMs)
    }

    @Test
    fun `navigation shows extra libraries but not a second Movies pill`() {
        val hub = HubDto(
            allMovies = listOf(movie(1)), allSeries = listOf(movie(2, type = "Series")),
            views = listOf(view("m", "Movies", "movies"), view("a", "Anime", "tvshows"), view("b", "Books", "books")),
        )
        assertEquals(
            listOf("Home", "Shows", "Movies", "New & Popular", "Anime", "My List"),
            content(hub).pills.map { it.label },
        )
    }

    @Test
    fun `navigation follows the server's hidden items and order`() {
        val hub = HubDto(allMovies = listOf(movie(1)), allSeries = listOf(movie(2, type = "Series")))
        val config = PublicConfigDto(navHiddenBuiltIns = listOf("hot"), navOrder = listOf("mylist", "movies"))
        assertEquals(listOf("all", "mylist", "movies", "series", "top10"), content(hub, config).pills.map { it.id })
    }

    @Test
    fun `shuffles match the web app's generator`() {
        val items = (1..6).map { movie(it) }
        val shuffled = HomeContent.seededShuffle(items, "daily:2026-12-29:server")
        assertEquals(SHUFFLED_BY_WEB_APP, shuffled.map { it.id.trimStart('0') }.joinToString(","))
    }

    @Test
    fun `kids lists leave out adult ratings and genres`() {
        val items = listOf(
            movie(1).copy(officialRating = "PG"), movie(2).copy(officialRating = "R"), movie(3, genres = listOf("Horror")),
        )
        assertEquals(listOf("Title 1"), HomeContent.kidsSafe(items, isKids = true).map { it.name })
        assertEquals(3, HomeContent.kidsSafe(items, isKids = false).size)
    }

    @Test
    fun `because rows start from recent plays and never suggest them back`() {
        val watched = movie(1, genres = listOf("Drama"))
        val library = listOf(watched, movie(2, genres = listOf("Drama")), movie(3, genres = listOf("Comedy")))
        val plan = SeedPlan.create(listOf(watched), emptyList(), HubDto(), library)
        assertEquals("Drama", plan.topGenre)
        assertEquals(listOf("Title 2"), plan.similarFromLibrary(plan.seeds.single()).map { it.name })
        assertFalse(plan.excluded.isEmpty())
    }

    @Test
    fun `a bootstrap reply is read, including nulls and unknown fields`() {
        val boot = StreamFlixApi.json.decodeFromString<BootstrapDto>(
            """{"ok":true,"profileId":"p1","isKids":false,"preferences":{"cardBadgeStyle":"pills","future":1},
            "hub":{"serverId":"s","views":[{"Id":"v","Name":"Movies","Type":"CollectionFolder","CollectionType":"movies","ImageTags":{},"BackdropImageTags":[]}],
            "allMovies":[{"Id":"AB-CD","Name":"Film","Type":"Movie","MediaSpecs":null,"ChildCount":null,"Studios":null,"CommunityRating":7.25,
            "RunTimeTicks":54000000000,"DateCreated":"2026-12-28T00:00:00.0000000Z","ImageTags":{"Primary":"x"},"ParentBackdropItemId":null,
            "UserData":{"PlaybackPositionTicks":10,"PlayCount":0,"IsFavorite":true,"Played":false,"PlayedPercentage":null,"UnplayedItemCount":null}}],
            "popularScores":{"abcd":3.5}}}""",
        )
        val film = boot.hub.allMovies.single()
        assertEquals("abcd", film.key)
        assertTrue(film.userData.isFavorite)
        assertTrue(film.studios.isEmpty())
        assertTrue(HomeContent(boot, PublicConfigDto(), "StreamFlix", "Sam", "s", now = now).isRecentlyAdded(film))
    }

    private companion object {
        const val SHUFFLED_BY_WEB_APP = "6,3,5,4,1,2"
    }
}
