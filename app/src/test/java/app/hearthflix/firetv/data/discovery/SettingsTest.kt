package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.BootstrapDto
import app.hearthflix.firetv.data.api.ClientIdentity
import app.hearthflix.firetv.data.api.HomePreferencesDto
import app.hearthflix.firetv.data.api.HubDto
import app.hearthflix.firetv.data.api.LibraryLatestDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.PreferencesDto
import app.hearthflix.firetv.data.api.ProfileUiDto
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.SavePreferences
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.auth.ActiveProfile
import app.hearthflix.firetv.data.auth.HouseholdSession
import app.hearthflix.firetv.data.auth.Session
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    private fun title(id: String, type: String = "Movie") = MediaItem(id = id, name = id, type = type)
    private fun view(id: String, name: String, type: String) = MediaItem(id = id, name = name, type = "CollectionFolder", collectionType = type)

    private val hub = HubDto(
        views = listOf(view("aa", "Movies", "movies"), view("bb", "Anime", "tvshows"), view("cc", "Reading", "books")),
        allMovies = listOf(title("m1"), title("m2")), allSeries = listOf(title("s1", "Series")),
        resumeItems = listOf(title("m1")), favoriteItems = listOf(title("m2")),
    )

    private fun content(
        config: PublicConfigDto = PublicConfigDto(),
        layout: ProfileUiDto? = ProfileUiDto("p1"),
        prefs: PreferencesDto = PreferencesDto(),
        hub: HubDto = this.hub,
    ) = HomeContent(
        BootstrapDto(ok = true, profileId = "p1", preferences = prefs, hub = hub),
        config.copy(profiles = listOfNotNull(layout)), "StreamFlix", "Sam", "seed",
    )

    private fun HomeContent.saved(change: SettingsChange): HomeContent {
        var next = layout.after(change.preferences!!)
        change.layout?.let { next = next.after(it) }
        return with(preferences, next)
    }

    @Test
    fun `saving nothing sends nothing`() {
        val form = content().settings(SettingsAccess(), false)
        assertEquals(SettingsChange(null, null), form.change(form.initial))
        assertEquals(SettingsChange(null, null), form.change(form.initial.copy(sound = true)))
    }

    @Test
    fun `only changed playback settings are sent`() {
        val form = content().settings(SettingsAccess(), false)
        val change = form.change(form.initial.copy(autoplayNext = false, autoSkip = AutoSkip.IntroAndRecap))
        assertEquals(SavePreferences(autoplayNextEpisode = false, autoSkipIntroMode = "intro_recap"), change.preferences)
        assertNull(change.layout)
    }

    @Test
    fun `the first save keeps the rows the server hides`() {
        val home = content(PublicConfigDto(homeHiddenRows = listOf("gems")))
        val form = home.settings(SettingsAccess(), false)
        val change = form.change(form.initial.copy(previews = false))
        assertEquals(listOf("gems"), change.preferences!!.homeHiddenRows)
        assertEquals(home.rowPlan, home.saved(change).rowPlan)
    }

    @Test
    fun `choosing the server's badge style follows the server`() {
        val form = content(PublicConfigDto(cardBadgeStyle = "strip"), prefs = PreferencesDto(cardBadgeStyle = "strip"))
            .settings(SettingsAccess(), false)
        assertEquals("", form.initial.badge)
        assertEquals("", form.change(form.initial.copy(badge = "strip")).preferences!!.cardBadgeStyle)
        assertEquals("ribbon", form.change(form.initial.copy(badge = "ribbon")).preferences!!.cardBadgeStyle)
    }

    @Test
    fun `moving a row steps over rows the app doesn't have`() {
        val home = content()
        val form = home.settings(SettingsAccess(), false)
        val draft = form.initial.moveRow("personal", -1).moveRow("resume", -1).toggleRow("mylist")
        assertEquals(listOf("resume", "personal", "livetv", "nextup"), draft.rows.take(4))
        val after = home.saved(form.change(draft))
        assertEquals(draft.rows, after.rowPlan.order)
        assertEquals(setOf("mylist"), after.rowPlan.hidden)
    }

    @Test
    fun `rows replaced by library rows stay away after saving`() {
        val ordered = hub.copy(
            userHomePreferences = HomePreferencesDto(orderedViews = listOf("aa")),
            libraryLatest = listOf(LibraryLatestDto("aa", "Movies", "movies", hub.allMovies)),
        )
        val home = content(hub = ordered)
        val form = home.settings(SettingsAccess(), false)
        val after = home.saved(form.change(form.initial.toggleRow("gems")))
        assertEquals(home.rows("all").map { it.id }, after.rows("all").map { it.id })
    }

    @Test
    fun `changing one tab leaves the others as they were`() {
        val home = content()
        assertFalse(home.pills.any { it.id == "top10" })
        val form = home.settings(SettingsAccess(), false)
        val after = home.saved(form.change(form.initial.toggleTab("mylist")))
        assertEquals(home.pills.map { it.id } - "mylist", after.pills.map { it.id })
        val again = after.settings(SettingsAccess(), false)
        assertTrue(again.setup.customised)
        assertTrue(after.saved(again.change(again.initial.toggleTab("top10"))).pills.any { it.id == "top10" })
    }

    @Test
    fun `tabs the server left out stay out`() {
        val home = content(PublicConfigDto(navLibraryIds = listOf("bb", "cc")))
        assertFalse(home.pills.any { it.id == "movies" })
        val form = home.settings(SettingsAccess(), false)
        val change = form.change(form.initial.toggleTab("mylist"))
        assertEquals(listOf("bb", "cc"), change.layout!!.navLibraryIds)
        assertEquals(home.pills.map { it.id } - "mylist", home.saved(change).pills.map { it.id })
    }

    @Test
    fun `tabs can be reordered and put back`() {
        val home = content()
        val form = home.settings(SettingsAccess(), false)
        val draft = form.initial.moveTab(form.setup, "movies", -1)
        assertEquals(listOf("all", "movies", "series"), home.saved(form.change(draft)).pills.take(3).map { it.id })
        assertEquals(form.initial, draft.resetTabOrder(form.setup))
    }

    @Test
    fun `without household access only the tab order is saved`() {
        val form = content(layout = null).settings(SettingsAccess(hideTabs = false), false)
        val change = form.change(form.initial.moveTab(form.setup, "movies", -1))
        assertNull(change.layout)
        assertEquals("movies", change.preferences!!.navOrder!!.first())
    }

    @Test
    fun `previews follow the server and the profile`() {
        assertEquals(PreviewPlan(6000, true), PreviewPlan.of(PublicConfigDto(), true))
        assertEquals(PreviewPlan(30_000, false), PreviewPlan.of(PublicConfigDto(heroTrailerPreviewSeconds = 90, allowHeroTrailerAudio = false), true))
        assertNull(PreviewPlan.of(PublicConfigDto(), false))
        assertNull(PreviewPlan.of(PublicConfigDto(enableHeroTrailerPreview = false), true))
        assertNull(title("b", "BoxSet").previewId)
        assertEquals("s", MediaItem(id = "e", type = "Episode", seriesId = "s").previewId)
    }

    @Test
    fun `a slide waits for its trailer`() {
        val plain = SlideClock(9000, 0, false)
        plain.advance(9000)
        assertTrue(plain.done)

        val clock = SlideClock(9000, 6000, true)
        clock.advance(20_000)
        assertEquals(0.72f, clock.progress, 0.001f)
        clock.started()
        clock.advance(6000)
        assertFalse(clock.done)
        clock.advance(1600)
        assertTrue(clock.done)

        val none = SlideClock(9000, 6000, true)
        none.advance(1400)
        val before = none.progress
        none.unavailable()
        none.advance(100)
        assertTrue(none.progress > before)
        none.advance(7500)
        assertTrue(none.done)
    }

    private fun withServer(block: suspend (MockWebServer, Catalog) -> Unit) = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = StreamFlixApi(OkHttpClient(), server.url("/jf").toString(), ClientIdentity("d", "TV", "App", "1"))
            val session = Session("x", household = HouseholdSession("house"), active = ActiveProfile(id = "p1", name = "P", userId = "u", accessToken = "tok"))
            block(server, Catalog(api, session, "seed"))
        }
    }

    private fun MockWebServer.reply(body: String, code: Int = 200) = enqueue(MockResponse.Builder().code(code).body(body).build())

    @Test
    fun `settings go to the client API and tabs to the layout call`() = withServer { server, catalog ->
        val home = content()
        val form = home.settings(SettingsAccess(), false)
        server.reply("""{"ok":true,"preferences":{"autoplayNextEpisode":false}}""")
        server.reply("""{"ok":true,"profile":{"id":"p1"}}""")
        val saved = catalog.saveSettings(home, form.change(form.initial.copy(autoplayNext = false).toggleTab("mylist")))
        assertNull(saved.problem)
        assertFalse(saved.content.autoplayNextEpisode)
        assertFalse(saved.content.pills.any { it.id == "mylist" })
        val first = server.takeRequest()
        assertEquals("/jf/StreamFlix/Api/v1/Profiles/Me/Preferences", first.url.encodedPath)
        assertEquals("""{"autoplayNextEpisode":false}""", first.body!!.utf8())
        val second = server.takeRequest()
        assertEquals("/jf/StreamFlix/Profiles/p1/UiPreferences", second.url.encodedPath)
        assertEquals("house", second.headers["X-StreamFlix-Session"])
        assertTrue("Token=\"tok\"" in second.headers["Authorization"]!!)
    }

    @Test
    fun `a refused layout keeps the rest and is explained`() = withServer { server, catalog ->
        val home = content()
        val form = home.settings(SettingsAccess(), false)
        server.reply("""{"ok":true,"preferences":{"autoplayNextEpisode":false}}""")
        server.reply("""{"code":"google_required","message":"Please sign in to continue."}""", 401)
        val saved = catalog.saveSettings(home, form.change(form.initial.copy(autoplayNext = false).toggleTab("mylist")))
        assertNotNull(saved.problem)
        assertFalse(saved.content.autoplayNextEpisode)
        assertEquals(home.pills, saved.content.pills)
    }

    @Test
    fun `only local trailers preview and are looked up once`() = withServer { server, catalog ->
        server.reply("""[{"Id":"t1","Type":"Trailer"}]""")
        server.reply("[]")
        val expected = server.url("/jf/Videos/t1/stream?static=true").toString()
        assertEquals(expected, catalog.preview("m1")?.url)
        assertEquals(expected, catalog.preview("m1")?.url)
        assertNull(catalog.preview("m2"))
        assertNull(catalog.preview("m2"))
        assertFalse(catalog.mayHavePreview("m2"))
        assertEquals(2, server.requestCount)
        assertEquals("/jf/Items/m1/LocalTrailers", server.takeRequest().url.encodedPath)
        assertEquals("/jf/Items/m2/LocalTrailers", server.takeRequest().url.encodedPath)
        repeat(PREVIEW_GIVE_UP) { catalog.previewWorked(false) }
        assertFalse(catalog.mayHavePreview("m1"))
    }

    @Test
    fun `a trailer file comes before YouTube`() = withServer { server, catalog ->
        server.reply("""[{"Id":"t1","Name":"Film (2026)","Type":"Trailer"}]""")
        val local = catalog.trailer("m1")
        assertTrue(local.ok)
        assertEquals("t1", local.localTrailerId)
        assertEquals(1, server.requestCount)

        server.reply("[]")
        server.reply("""{"ok":true,"kind":"youtube","youtubeId":"abcdefghijk","embedPath":"/StreamFlix/Trailers/Embed/abcdefghijk"}""")
        val remote = catalog.trailer("m2")
        assertNull(remote.localTrailerId)
        assertEquals("abcdefghijk", remote.videoId)
        assertNull(remote.copy(youtubeId = "abc&list=xyz").videoId)

        server.reply("{}", 404)
        server.reply("""{"ok":false,"kind":"none"}""")
        assertFalse(catalog.trailer("m3").ok)
    }
}
