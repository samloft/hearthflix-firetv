package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSource
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.Person
import app.hearthflix.firetv.data.api.UserData
import app.hearthflix.firetv.data.api.parseIsoMillis
import app.hearthflix.firetv.data.playback.FilmParts
import app.hearthflix.firetv.data.playback.PlayChoice
import app.hearthflix.firetv.data.playback.PlayQueue
import app.hearthflix.firetv.data.playback.SUBTITLES_OFF
import app.hearthflix.firetv.data.playback.TrackPreference
import app.hearthflix.firetv.data.playback.planTracks
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitlePageTest {
    private val hour = 36_000_000_000L
    private val utc = TimeZone.getTimeZone("UTC")
    private val now = parseIsoMillis("2026-12-30T12:00:00Z")

    private fun film(id: String, year: Int = 2000, rating: Double = 5.0, played: Boolean = false, at: Long = 0) = MediaItem(
        id, name = id, type = "Movie", year = year, communityRating = rating, runTimeTicks = hour,
        userData = UserData(played = played, positionTicks = at),
    )

    private val streams = listOf(
        MediaStream("Video", 0, codec = "hevc", width = 1920, height = 1080, bitDepth = 10, frameRate = 23.976, bitRate = 8_000_000),
        MediaStream("Audio", 1, codec = "aac", language = "eng", isDefault = true, channels = 2, bitRate = 192_000),
        MediaStream("Audio", 2, codec = "aac", language = "fre"),
        MediaStream("Subtitle", 3, codec = "subrip", language = "eng", isForced = true),
    )
    private val source = MediaSource(
        id = "v1", name = "Main", container = "mkv", size = 2_147_483_648, path = "/media/a.mkv",
        mediaStreams = streams, defaultAudioStreamIndex = 1,
    )
    private val movie = MediaItem("m", type = "Movie", mediaSources = listOf(source, source.copy(id = "v2", name = "Other")))

    @Test
    fun `a collection reports progress and what to play`() {
        val progress = collectionProgress(listOf(film("a", played = true), film("b"), film("c")))
        assertEquals("Watched 1 of 3 (33%) · 3h total", progress.summary)
        assertEquals("Continue: b", progress.playLabel)
        assertEquals("Resume c", collectionProgress(listOf(film("b"), film("c", at = 5))).playLabel)
        assertEquals("Rewatch a", collectionProgress(listOf(film("a", played = true))).playLabel)
        assertEquals("Play a", collectionProgress(listOf(film("a"))).playLabel)
        assertEquals(0, collectionProgress(emptyList()).percent)
    }

    @Test
    fun `collections sort by year and rating`() {
        val items = listOf(film("a", 1990, 9.0), film("b", 2000, 6.0), film("c", 2010, 7.0))
        assertEquals(listOf("c", "b", "a"), CollectionSort.Newest.apply(items).map { it.id })
        assertEquals(listOf("a", "c", "b"), CollectionSort.Rating.apply(items).map { it.id })
    }

    @Test
    fun `chosen tracks win over remembered ones, which win over the server's`() {
        val remembered = TrackPreference(audioLanguage = "fre", subtitleLanguage = "eng", subtitleForced = true)
        assertEquals(1, planTracks(movie, null, null)!!.audioIndex)
        assertEquals(SUBTITLES_OFF, planTracks(movie, null, null)!!.subtitleIndex)
        assertEquals(2, planTracks(movie, null, remembered)!!.audioIndex)
        assertEquals(3, planTracks(movie, null, remembered)!!.subtitleIndex)
        val chosen = planTracks(movie, PlayChoice("m", "v2", 1, SUBTITLES_OFF), remembered)!!
        assertEquals("v2", chosen.source.id)
        assertEquals(1, chosen.audioIndex)
        assertEquals(SUBTITLES_OFF, chosen.subtitleIndex)
        // A choice made for another episode doesn't apply.
        assertEquals(2, planTracks(movie, PlayChoice("other", audioIndex = 1), remembered)!!.audioIndex)
        assertNull(planTracks(MediaItem("x"), null, null))
    }

    @Test
    fun `media info describes each stream and hides the path unless allowed`() {
        val info = mediaInfo(movie)
        assertEquals(listOf("General", "Video #0", "Audio #1", "Audio #2", "Subtitle #3"), info.map { it.title })
        assertEquals(mapOf("Container" to "MKV", "Size" to "2.00 GB"), info[0].rows.toMap())
        assertEquals("23.98 fps", info[1].rows.toMap()["Frame rate"])
        assertEquals("192 kbps", info[2].rows.toMap()["Bitrate"])
        assertEquals("French", info[3].rows.toMap()["Language"])
        assertEquals("/media/a.mkv", mediaInfo(movie, showPath = true)[0].rows.toMap()["Path"])
        assertTrue(mediaInfo(MediaItem("x")).isEmpty())
    }

    @Test
    fun `versions and extras are labelled`() {
        assertTrue(source.versionLabel(0).startsWith("Main · "))
        assertTrue(source.versionLabel(0).endsWith("2.00 GB"))
        assertEquals("Version 2", MediaSource().versionLabel(1))
        val extra = MediaItem("e", extraType = "BehindTheScenes", runTimeTicks = hour)
        assertEquals("Behind the Scenes · 1h", extra.extraSubtitle)
        assertEquals(listOf(extra), bonusFeatures(listOf(extra, MediaItem("t", extraType = "ThemeVideo"))))
    }

    @Test
    fun `queues and split films keep their order`() {
        val queue = PlayQueue("q", listOf(film("a"), film("b")))
        assertEquals("b", queue.next?.id)
        assertNull(queue.at(1).next)
        val parts = FilmParts(listOf(film("a").copy(backdropImageTags = listOf("t")), MediaItem("p2", name = "a-cd2", type = "Video")))
        assertEquals("a", parts.part(1).name)
        assertEquals("p2", parts.part(1).id)
        assertEquals("a", parts.part(1).parentBackdropItemId)
        assertEquals("Part 2 of 2", parts.copy(index = 1).label)
    }

    @Test
    fun `playlists only offer video`() {
        val lists = listOf(MediaItem("v", mediaType = "Video"), MediaItem("a", mediaType = "Audio"))
        assertEquals(listOf("v"), videoPlaylists(lists).map { it.id })
        assertTrue(film("a").isPlayableVideo)
        assertFalse(MediaItem("s", type = "Audio", mediaType = "Audio").isPlayableVideo)
        assertFalse(MediaItem("c", type = "BoxSet").canJoinPlaylist)
        assertEquals(listOf(2, 3, 1), listOf(1, 2, 3).moved(0, 2))
        assertEquals(listOf(1, 2), listOf(1, 2).moved(0, -1))
    }

    @Test
    fun `a series lists only its own episodes still to come`() {
        fun ep(id: String, date: String, series: String = "s") =
            MediaItem(id, type = "Episode", seriesId = series, premiereDate = "${date}T00:00:00.0000000Z")
        val list = upcomingFor(
            "s",
            listOf(ep("late", "2027-01-06"), ep("old", "2026-12-29"), ep("now", "2026-12-30"), ep("have", "2026-12-31"), ep("x", "2027-01-01", "other")),
            listOf(ep("have", "2026-12-31")), now, utc,
        )
        assertEquals(listOf("now", "late"), list.map { it.episode.id })
        assertEquals("Today", list[0].countdown)
        assertEquals("Wed, Dec 30", list[0].airDate(2026))
        assertEquals("In 7 days", list[1].countdown)
        assertEquals("Wed, Jan 6, 2027", list[1].airDate(2026))
    }

    @Test
    fun `people link to their titles`() {
        val person = MediaItem("p", premiereDate = "1960-03-04T00:00:00.0000000Z", productionLocations = listOf("London"))
        assertEquals("Born Mar 4, 1960 · London", person.personFacts)
        val byId = LibraryScope.person(Person("p", "Ann", "Director"))
        assertEquals("DIRECTOR", byId.kicker)
        assertTrue("PersonIds" to "p" in LibraryQuery().params(byId, 0))
        assertTrue("Person" to "Ann" in LibraryQuery().params(LibraryScope.person(Person(null, "Ann")), 0))
    }
}
