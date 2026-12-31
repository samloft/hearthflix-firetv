package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSpecs
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.PreferencesDto
import app.hearthflix.firetv.data.api.PublicConfigDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CardBadgesTest {
    private val film = MediaItem(id = "a", type = "Movie", mediaSpecs = MediaSpecs("4K", "DV", "ATMOS"))

    private fun content(style: String, config: PublicConfigDto = PublicConfigDto()) = HomeContent(
        BootstrapDto(preferences = PreferencesDto(cardBadgeStyle = style), hub = HubDto(allMovies = listOf(film))),
        config, "StreamFlix", "Sam", "seed",
    )

    @Test
    fun `the look follows the settings`() {
        val look = badgeLook(PublicConfigDto(cardBadgeIconMode = "text", cardBadgeTone = "subtle_tint"), "strip")
        assertEquals(BadgeLook(BadgeStyle.Strip, icons = false, tone = BadgeTone.Tint), look)
        assertEquals(BadgeTone.Accent, badgeLook(PublicConfigDto(cardBadgeTone = "accent"), "pills").tone)
        assertFalse(badgeLook(PublicConfigDto(cardBadgeShowStatus = false), "pills").status)
        assertEquals(BadgeLook(), badgeLook(PublicConfigDto(cardBadgeTone = "new"), "unknown"))
    }

    @Test
    fun `turning badges off hides quality and status`() {
        val off = content("off")
        assertEquals(emptyList<SpecBadge>(), off.badgesOf(film))
        assertFalse(off.badgeLook.status)
    }

    @Test
    fun `a title without details borrows them from the home page`() {
        assertEquals(listOf("4K", "DV", "ATMOS"), content("pills").badgesOf(MediaItem(id = "a", type = "Movie")).map { it.label })
        assertEquals(emptyList<SpecBadge>(), film.copy(type = "BoxSet").specBadges(PublicConfigDto()))
    }

    @Test
    fun `ribbons hold two badges and become pills on wide cards`() {
        val badges = film.specBadges(PublicConfigDto())
        assertEquals("4K · DV", ribbonText(badges))
        assertEquals("DV ATMOS", ribbonText(badges.drop(1)))
        assertEquals(BadgeStyle.Pills, BadgeLook(BadgeStyle.Ribbon).styleFor(wide = true))
    }

    @Test
    fun `streams are read the way the plugin reads them`() {
        val streams = listOf(
            MediaStream(type = "Video", codec = "mjpeg", width = 4000, height = 4000),
            MediaStream(type = "Video", codec = "hevc", width = 1920, height = 800, videoRangeType = "HLG"),
            MediaStream(type = "Audio", codec = "eac3", channels = 6, spatialFormat = "DolbyAtmos"),
        )
        assertEquals(MediaSpecs("HD", "HLG", "ATMOS"), readSpecs(streams))
        assertEquals(
            MediaSpecs(null, null, "DTS-HD"),
            readSpecs(listOf(MediaStream(type = "Video", width = 1280, height = 720), MediaStream(type = "Audio", codec = "dts", profile = "MA"))),
        )
    }
}
