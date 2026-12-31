package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.Chapter
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.SegmentDto
import app.hearthflix.firetv.data.api.SegmentSetDto
import app.hearthflix.firetv.data.api.SegmentsDto
import app.hearthflix.firetv.data.api.TrickplayInfo
import app.hearthflix.firetv.data.api.UserData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {
    private val hour = 3600.0
    private val intro = Segment(SegmentKind.Intro, 60.0, 120.0)

    private fun credits(start: Double, end: Double) = Segment(SegmentKind.Credits, start, end)
    private fun offered(at: Double, segment: Segment, dismissed: Set<Segment> = emptySet()) =
        segmentAt(at, hour, listOf(segment), dismissed)

    @Test
    fun `segments too short to matter are ignored, and the rest are in order`() {
        val dto = SegmentsDto(
            segments = SegmentSetDto(intro = SegmentDto(60.0, 120.0), recap = SegmentDto(5.0, 40.0), preview = SegmentDto(200.0, 202.0)),
        )
        assertEquals(listOf(SegmentKind.Recap, SegmentKind.Intro), dto.toSegments().map { it.kind })
    }

    @Test
    fun `skipping is offered only inside a segment that hasn't been dismissed`() {
        assertNull(offered(59.9, intro))
        assertEquals(intro, offered(60.0, intro))
        assertNull(offered(119.3, intro))
        assertNull(offered(70.0, intro, setOf(intro)))
    }

    @Test
    fun `credits can only be skipped when a scene follows them`() {
        assertNull(offered(3450.0, credits(3400.0, 3600.0)))
        assertEquals(SegmentKind.Credits, offered(3450.0, credits(3400.0, 3500.0))?.kind)
    }

    @Test
    fun `automatic skipping follows the profile and only happens near the start`() {
        val recap = Segment(SegmentKind.Recap, 0.0, 40.0)
        assertFalse(skipsAutomatically(intro, 61.0, "off"))
        assertTrue(skipsAutomatically(intro, 61.0, "intro"))
        assertFalse(skipsAutomatically(recap, 1.0, "intro"))
        assertTrue(skipsAutomatically(recap, 1.0, "intro_recap"))
        assertFalse("after seeking into the middle", skipsAutomatically(intro, 90.0, "intro"))
    }

    @Test
    fun `up next appears at the credits, or near the end without them`() {
        assertEquals(3400.0, creditsStart(hour, listOf(credits(3400.0, 3600.0)))!!, 0.0)
        assertNull("a scene follows", creditsStart(hour, listOf(credits(3400.0, 3500.0))))
        assertNull("too early to be the end", creditsStart(hour, listOf(credits(600.0, 3600.0))))
        assertTrue(isUpNextTime(3401.0, hour, 3400.0))
        assertFalse(isUpNextTime(3401.0, hour, null))
        assertTrue(isUpNextTime(3566.0, hour, null))
        assertFalse("clips are too short", isUpNextTime(40.0, 50.0, null))
        assertEquals(12, upNextCountdown(3400.0, hour))
        assertEquals(4, upNextCountdown(3599.0, hour))
    }

    @Test
    fun `the next episode crosses into the next season`() {
        fun episode(id: String, season: Int, number: Int) = MediaItem(id = id, type = "Episode", seasonNumber = season, episodeNumber = number)
        val all = listOf(episode("a", 1, 1), episode("b", 1, 2), episode("c", 2, 1))
        assertEquals("c", episodeAfter(all[1], all)?.id)
        assertNull(episodeAfter(all[2], all))
        assertEquals("matched by number", "b", episodeAfter(episode("z", 1, 1), all)?.id)
    }

    @Test
    fun `a film is followed by a similar one that hasn't been watched`() {
        val current = MediaItem(id = "x", type = "Movie")
        val seen = MediaItem(id = "a", type = "Movie", userData = UserData(played = true))
        val fresh = MediaItem(id = "b", type = "Movie")
        assertEquals("b", filmAfter(current, listOf(current, seen, fresh, MediaItem(id = "s", type = "Series")))?.id)
        assertEquals("a", filmAfter(current, listOf(seen))?.id)
    }

    @Test
    fun `chapters get lengths and missing names`() {
        val spans = chapterSpans(listOf(Chapter("Start", 0), Chapter(null, 600 * TICKS_PER_SECOND)), hour)
        assertEquals(600.0, spans[0].end, 0.0)
        assertEquals("Chapter 2", spans[1].name)
        assertEquals(hour, spans[1].end, 0.0)
        assertTrue(chapterSpans(listOf(Chapter("Only", 0)), hour).isEmpty())
    }

    @Test
    fun `preview pictures are found on their sheet`() {
        val info = TrickplayInfo(width = 320, height = 180, tileWidth = 10, tileHeight = 10, count = 250, intervalMs = 10_000)
        assertEquals(PreviewTile(0, 0, 0), info.tileAt(0))
        assertEquals(PreviewTile(1, 3, 2), info.tileAt(1_230_000))
        assertEquals("past the end", PreviewTile(2, 9, 4), info.tileAt(99_000_000))
        assertNull(TrickplayInfo().tileAt(0))
    }

    @Test
    fun `clock shows hours only when needed`() {
        assertEquals("2:09", clock(129.9))
        assertEquals("1:02:09", clock(3729.0))
        assertEquals("0:00", clock(-1.0))
    }

    @Test
    fun `remembered tracks are matched by language`() {
        fun track(index: Int, type: String, language: String, title: String? = null, forced: Boolean = false, sdh: Boolean = false) =
            MediaStream(index = index, type = type, language = language, title = title, isForced = forced, isHearingImpaired = sdh)
        val streams = listOf(
            track(1, "Audio", "eng", "Commentary"), track(2, "Audio", "eng", "Surround"), track(3, "Audio", "fre"),
            track(4, "Subtitle", "eng", forced = true), track(5, "Subtitle", "eng", sdh = true), track(6, "Subtitle", "eng"),
        )
        assertEquals(6, describeTracks(streams[1], streams[5]).subtitleIndexIn(streams))
        assertEquals(5, describeTracks(streams[1], streams[4]).subtitleIndexIn(streams))
        assertEquals("avoids commentary", 2, TrackPreference(audioLanguage = "eng").audioIndexIn(streams))
        assertEquals(SUBTITLES_OFF, describeTracks(streams[1], null).subtitleIndexIn(streams))
        assertNull(TrackPreference(audioLanguage = "jpn", subtitleLanguage = "jpn").audioIndexIn(streams))
        assertNull("forced lines don't stand in for full subtitles", TrackPreference(subtitleLanguage = "eng").subtitleIndexIn(streams.take(4)))
    }

    @Test
    fun `a series' own tracks win over the default`() {
        val german = TrackPreference(audioLanguage = "ger")
        val english = TrackPreference(audioLanguage = "eng")
        val memory = TrackMemory(rememberSeries = true, bySeries = mapOf("s" to german), default = english)
        assertEquals(german, memory.preferenceFor("s"))
        assertEquals(english, memory.preferenceFor("other"))
        assertEquals(english, memory.copy(rememberSeries = false).preferenceFor("s"))
    }
}
