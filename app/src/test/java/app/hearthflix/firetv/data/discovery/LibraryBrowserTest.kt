package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.FiltersDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.UserData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBrowserTest {
    private val film = MediaItem(id = "a", type = "Movie", genres = listOf("Drama", "Horror"))
    private val show = MediaItem(id = "b", type = "Series", genres = listOf("Drama"), userData = UserData(played = true))
    private val episode = MediaItem(id = "c", type = "Episode")

    @Test
    fun `filters become Jellyfin parameters`() {
        val query = LibraryQuery(LibrarySort.AToZ, "Drama", YearFilter(1990, true), WatchState.Unwatched, "PG", Studio("s", "S"), "B")
        val params = query.params(LibraryScope("Films", "Movie", "lib"), 60).toMap()
        assertEquals("lib", params["ParentId"])
        assertEquals("60", params["StartIndex"])
        assertEquals("SortName", params["SortBy"])
        assertEquals("IsUnplayed", params["Filters"])
        assertEquals("1990,1991,1992,1993,1994,1995,1996,1997,1998,1999", params["Years"])
        assertEquals("B", params["NameStartsWith"])
        assertEquals("s", params["StudioIds"])
        assertEquals("A", LibraryQuery(letter = "#").params(LibraryScope("x"), 0).toMap()["NameLessThan"])
        assertEquals("p", LibraryQuery().params(LibraryScope("x", person = "p"), 0).toMap()["PersonIds"])
    }

    @Test
    fun `resetting keeps the sort order`() {
        val query = LibraryQuery(LibrarySort.Rating, genre = "Drama")
        assertTrue(query.filtered)
        assertFalse(query.cleared().filtered)
        assertEquals(LibrarySort.Rating, query.cleared().sort)
    }

    @Test
    fun `pages carry on past hidden and repeated titles`() {
        val first = PagedItems().plus(sent = 3, kept = listOf(film), total = 5)
        assertEquals(3, first.next)
        assertTrue(first.more)
        val second = first.plus(2, listOf(film, show), 5)
        assertEquals(listOf(film, show), second.items)
        assertFalse(second.more)
        assertFalse(PagedItems().plus(0, emptyList(), 10).more)
    }

    @Test
    fun `filter choices list decades first and suit kids`() {
        val filters = FiltersDto(listOf("Drama", "Horror"), listOf("PG", "R"), listOf(1995, 2004, 2001))
        val adult = LibraryFacets.of(filters, emptyList(), emptyList(), kids = false)
        assertEquals(listOf("2000s", "1990s", "2004", "2001", "1995"), adult.years.map { it.label })
        val kids = LibraryFacets.of(filters, emptyList(), emptyList(), kids = true)
        assertEquals(listOf("Drama"), kids.genres)
        assertEquals(listOf("PG"), kids.ratings)
    }

    @Test
    fun `grids know when there is more`() {
        val content = HomeContent(
            BootstrapDto(hub = HubDto(allMovies = listOf(film), totalMoviesCount = 300, allSeries = listOf(show), totalSeriesCount = 1)),
            PublicConfigDto(), "StreamFlix", "Sam", "seed",
        )
        assertTrue(content.gridSource("movies", null, null)!!.hasMore)
        assertFalse(content.gridSource("series", null, null)!!.hasMore)
        assertEquals(null, content.gridSource("all", null, null))
    }

    @Test
    fun `my list and search filters`() {
        val all = listOf(film, show, episode)
        assertEquals(listOf(film), MyListFilter.Movies.apply(all))
        assertEquals(listOf(film, episode), MyListFilter.Unwatched.apply(all))
        assertEquals(listOf(SearchTab.All, SearchTab.Movies, SearchTab.Episodes), SearchTab.available(listOf(film, episode), SearchTab.All))
        assertEquals(listOf("Drama", "Horror"), commonGenres(all))
    }

    @Test
    fun `recent searches`() {
        assertEquals(listOf("Dune", "Alien"), withSearch(listOf("Alien", "dune"), " Dune "))
        assertEquals(listOf("Alien"), withSearch(listOf("Alien"), "x"))
        assertEquals(8, withSearch((1..8).map { "q$it" }, "new").size)
    }
}
