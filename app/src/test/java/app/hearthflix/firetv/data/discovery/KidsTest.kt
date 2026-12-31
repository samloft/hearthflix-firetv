package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.PublicConfigDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KidsTest {
    private fun title(n: Int, vararg genres: String, minutes: Long = 90) = MediaItem(
        id = "%032d".format(n), name = "Title $n", type = "Movie", genres = genres.toList(), runTimeTicks = minutes * 600_000_000,
    )

    private fun content(titles: List<MediaItem>, isKids: Boolean = true) = HomeContent(
        BootstrapDto(ok = true, profileId = "p1", isKids = isKids, hub = HubDto(allMovies = titles)),
        PublicConfigDto(), "StreamFlix", "Kids", "seed",
    )

    @Test
    fun `only worlds with titles are offered`() {
        val titles = listOf(title(1, "Animation"), title(2, "Family Comedy"), title(3, "Drama", minutes = 20))
        assertEquals(
            listOf(KidsWorld.All, KidsWorld.Animation, KidsWorld.Family, KidsWorld.Comedy, KidsWorld.Short),
            content(titles).worlds,
        )
    }

    @Test
    fun `worlds are left out when there is nothing to choose between`() {
        assertEquals(emptyList<KidsWorld>(), content(listOf(title(1, "Animation"))).worlds)
        assertEquals(emptyList<KidsWorld>(), content(listOf(title(1, "Drama"), title(2, "Drama"))).worlds)
        assertEquals(emptyList<KidsWorld>(), content(listOf(title(1, "Animation"), title(2, "Animation")), isKids = false).worlds)
    }

    @Test
    fun `an unknown running time is not a quick watch`() {
        val titles = listOf(title(1, "Animation"), title(2, minutes = 0), title(3, minutes = 35), title(4, minutes = 36))
        assertEquals(listOf("Title 3"), titles.filter { it in KidsWorld.Short }.map { it.name })
    }

    @Test
    fun `a chosen world replaces the rows with one grid`() {
        val content = content(listOf(title(1, "Animation"), title(2, "Drama"), title(3, "Anime")))
        val row = content.worldRows(KidsWorld.Animation)!!.single()
        assertEquals("kids-world-animation", row.id)
        assertEquals("🎨 Animation", row.title)
        assertEquals(RowStyle.Grid, row.style)
        assertEquals(2, row.count)
        assertNull(content.worldRows(KidsWorld.All))
        assertNull("nothing matches", content.worldRows(KidsWorld.Fantasy))
    }
}
