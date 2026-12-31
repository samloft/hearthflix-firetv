package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.SeerrDetailsDto
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.SeerrRequestsDto
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.parseIsoMillis
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComingSoonTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val now = parseIsoMillis("2026-12-30T12:00:00Z")

    private fun episode(id: String, date: String?) = MediaItem(
        id = id, name = "Pilot", type = "Episode", seriesName = "Show", seasonNumber = 1, episodeNumber = 2,
        premiereDate = date?.let { "${it}T00:00:00.0000000Z" },
    )

    @Test
    fun `episodes are grouped by how soon they air`() {
        val soon = ComingSoon(
            listOf(
                episode("f", null), episode("e", "2027-01-13"), episode("d", "2027-01-06"), episode("c", "2027-01-05"),
                episode("b", "2026-12-31"), episode("a", "2026-12-30"), episode("z", "2026-12-29"),
            ),
            listOf(SeerrRequestDto(tmdbId = 7, mediaType = "tv", title = "Wanted")),
        )
        val groups = comingSoonCalendar(soon, now, utc)
        assertEquals(listOf("Recently Released", "Today", "Tomorrow", "This Week", "Next Week", "Later"), groups.map { it.label })
        assertEquals(listOf("e", "f", "tv:7"), groups.last().entries.map { it.key })
        assertEquals(listOf(null, "Today", "Tomorrow", "In 6d", "In 7d", "In 14d"), groups.map { it.entries.first().countdown })
        assertEquals("S1E2 · Pilot", groups[0].entries[0].subtitle)
        assertEquals("Requested Series", groups.last().entries.last().subtitle)
    }

    @Test
    fun `an air date stays on its day in every time zone`() {
        val west = TimeZone.getTimeZone("America/Los_Angeles")
        val day = CalendarDay.parse("2027-01-04T00:00:00.0000000Z", west)!!
        assertEquals("JAN", day.monthName)
        assertEquals(4, day.day)
        assertEquals(day, CalendarDay.parse("2027-01-04", west))
        assertEquals(3, CalendarDay.parse("2027-01-04T03:00:00Z", west)!!.day)
        assertNull(CalendarDay.parse("soon", west))
        assertNull(CalendarDay.parse("2027-13-04", west))
    }

    @Test
    fun `only requests still on their way are kept`() {
        val reply = StreamFlixApi.json.decodeFromString<SeerrRequestsDto>(
            """{"requests":[
            {"requestId":1,"tmdbId":1,"mediaType":"movie","title":"A","year":"2027","posterUrl":"https://img/a.jpg","mediaStatus":2,"statusLabel":"","downloadProgress":null,"seasons":[],"jellyfinMediaId":null},
            {"tmdbId":2,"title":"B","mediaStatus":5},
            {"tmdbId":3,"title":"C","mediaStatus":4,"jellyfinMediaId":"abc"},
            {"tmdbId":4,"title":"D","mediaStatus":3,"posterUrl":"http://img/d.jpg","downloadProgress":40}]}""",
        )
        val kept = pendingRequests(reply.requests)
        assertEquals(listOf(1, 4), kept.map { it.tmdbId })
        assertEquals("https://img/a.jpg", kept[0].poster?.external)
        assertEquals("Requested in Seerr", kept[0].status)
        assertNull(kept[1].poster)
        assertEquals("Downloading · 40%", kept[1].status)
    }

    @Test
    fun `placeholder names are filled in and declined requests dropped`() {
        val unnamed = SeerrRequestDto(tmdbId = 9, mediaType = "tv", title = "Series #9")
        assertTrue(unnamed.unnamed)
        val named = unnamed.filledFrom(SeerrDetailsDto(title = "Real", year = "2027"))
        assertEquals("Real" to "2027", named.title to named.year)
        assertTrue(pendingRequests(listOf(named.copy(requestStatus = 3))).isEmpty())
    }

    @Test
    fun `each tab has its own rows`() {
        val film = MediaItem(id = "m", type = "Movie", dateCreated = "2026-12-29T00:00:00Z")
        val content = HomeContent(BootstrapDto(hub = HubDto(allMovies = listOf(film))), PublicConfigDto(), "StreamFlix", "Sam", "s", now = now)
        val soon = ComingSoon(List(25) { episode("e$it", "2027-01-01") }, listOf(SeerrRequestDto(tmdbId = 1, title = "A")))
        val all = content.hotRows(HotTab.All, soon)
        assertEquals(listOf("top10", "hot-upcoming", "hot-seerr-soon", "hot-movies"), all.map { it.id })
        assertEquals(18, all[1].items.size)
        assertEquals(listOf("top10"), content.hotRows(HotTab.Trending, soon).map { it.id })
        assertEquals(listOf("hot-week", "hot-movies"), content.hotRows(HotTab.New, soon).map { it.id })
        assertTrue(content.hotRows(HotTab.ComingSoon, soon).isEmpty())
        assertEquals(25, content.hotRows(HotTab.ComingSoon, soon, calendar = false)[0].items.size)
        assertEquals(26, content.hotCount(HotTab.ComingSoon, soon))
    }
}
