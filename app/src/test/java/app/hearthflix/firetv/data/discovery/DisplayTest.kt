package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSpecs
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.UserData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayTest {
    private val minute = 600_000_000L

    private fun episode(season: Int, number: Int, data: UserData = UserData()) = MediaItem(
        id = "$season$number", name = "Name", type = "Episode", seasonNumber = season, episodeNumber = number,
        seriesId = "series", seriesName = "Show", runTimeTicks = 40 * minute, userData = data,
    )

    @Test
    fun `runtimes read naturally`() {
        assertEquals("1h 42m", formatRuntime(102 * minute))
        assertEquals("2h", formatRuntime(120 * minute))
        assertEquals("45m", formatRuntime(45 * minute))
        assertNull(formatRuntime(0))
        assertNull(formatRuntime(null))
    }

    @Test
    fun `an episode uses its series poster and falls back to its parent's backdrop`() {
        val item = episode(1, 2).copy(
            seriesPrimaryImageTag = "p", parentBackdropItemId = "series", parentBackdropImageTags = listOf("b"),
            imageTags = mapOf("Primary" to "still"),
        )
        assertEquals(ImageRef("series", "Primary", "p"), item.posterImage())
        assertEquals(ImageRef("series", "Backdrop/0", "b"), item.wideImage())
        assertEquals(ImageRef("12", "Primary", "still"), item.stillImage())
        assertNull(MediaItem(id = "x").posterImage())
    }

    @Test
    fun `wide cards show the episode, or the time left in a film`() {
        assertEquals("S1 E2 · Name", episode(1, 2).wideSubtitle)
        val film = MediaItem(id = "f", type = "Movie", runTimeTicks = 100 * minute, userData = UserData(positionTicks = 40 * minute))
        assertEquals("1h left", film.wideSubtitle)
        assertEquals(0.4f, film.progress, 0.001f)
    }

    @Test
    fun `upcoming episodes show their air date`() {
        assertEquals(
            "Airs Jan 4 · S1:E2 · Name",
            episode(1, 2).copy(premiereDate = "2027-01-04T00:00:00.0000000Z").upcomingSubtitle,
        )
    }

    @Test
    fun `play picks the episode in progress, then the first unwatched, and skips specials`() {
        val watched = UserData(played = true)
        val started = UserData(positionTicks = minute)
        assertEquals("S1:E2", nextEpisode(listOf(episode(0, 1), episode(1, 1, watched), episode(1, 2)))?.episodeCode)
        assertEquals("S1:E3", nextEpisode(listOf(episode(1, 1), episode(1, 2), episode(1, 3, started)))?.episodeCode)
        assertEquals("S1:E1", nextEpisode(listOf(episode(1, 1, watched), episode(1, 2, watched)))?.episodeCode)
        assertNull(nextEpisode(emptyList()))
    }

    @Test
    fun `badges follow the server's settings`() {
        val item = MediaItem(id = "f", mediaSpecs = MediaSpecs("HD", "HDR10", "5.1"))
        assertEquals(listOf("HDR10"), item.specBadges(PublicConfigDto()).map { it.label })
        assertEquals(
            listOf("HD", "5.1"),
            item.specBadges(
                PublicConfigDto(cardBadgeIncludeHd = true, cardBadgeIncludeSurround = true, cardBadgeShowVideoRange = false),
            ).map { it.label },
        )
    }

    @Test
    fun `badges are worked out from streams when the server sends no summary`() {
        val streams = listOf(
            MediaStream(type = "Video", width = 3840, height = 1600, videoRangeType = "DOVIWithHDR10"),
            MediaStream(type = "Audio", codec = "ac3", channels = 6),
            MediaStream(type = "Audio", codec = "truehd", channels = 8, displayTitle = "English - TrueHD Atmos 7.1"),
            MediaStream(type = "Subtitle"),
        )
        assertEquals(MediaSpecs("4K", "DV", "ATMOS"), readSpecs(streams))
        assertEquals(
            listOf("91% Critics", "4K UHD", "Dolby Vision", "Dolby Atmos", "CC"),
            MediaItem(id = "f", mediaStreams = streams, criticRating = 91.0).detailBadges(),
        )
    }

    @Test
    fun `search puts exact and leading matches first`() {
        val items = listOf("The Alien", "Alienoid", "Alien", "Heat").mapIndexed { i, name -> MediaItem(id = "$i", name = name) }
        assertEquals(listOf("Alien", "Alienoid", "The Alien"), searchLocally(items, "alien ").map { it.name })
        assertEquals(emptyList<MediaItem>(), searchLocally(items, " "))
    }
}
