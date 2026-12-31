package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.*
import app.hearthflix.firetv.data.auth.ActiveProfile
import app.hearthflix.firetv.data.auth.HouseholdSession
import app.hearthflix.firetv.data.auth.Session
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val now = parseIsoMillis("2026-06-15T12:00:00Z")
    private val caps = CapabilitiesDto(scopes = ScopesDto(profileSync = true, seerr = true))
    private val adminCaps = caps.copy(user = CapabilityUserDto(isAdmin = true))
    private val config = PublicConfigDto(
        enableGuestPasses = true,
        profiles = listOf(
            ProfileUiDto(id = "me", name = "Me"), ProfileUiDto(id = "kid", name = "Kid", isKids = true),
            ProfileUiDto(id = "out", name = "Out", isExternalUser = true),
        ),
    )

    private fun withServer(kids: Boolean = false, unlocked: Boolean = false, block: suspend (MockWebServer, Catalog, StreamFlixApi) -> Unit) = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = StreamFlixApi(OkHttpClient(), server.url("/").toString().trimEnd('/'), ClientIdentity("d", "TV", "App", "1"))
            val session = Session("x", household = HouseholdSession("house"), active = ActiveProfile(id = "me", name = "Me", isKids = kids, userId = "u", accessToken = "tok"))
            block(server, Catalog(api, session, "seed") { unlocked }, api)
        }
    }

    private fun response(body: String, code: Int = 200) = MockResponse.Builder().code(code).body(body).build()
    private fun MockWebServer.reply(body: String, code: Int = 200) = enqueue(response(body, code))

    @Test
    fun `each profile gets its own household features`() {
        val adult = HouseholdAccess.of("me", false, config, caps)
        assertEquals(listOf("kid"), adult.recipients.map { it.id })
        assertTrue(adult.stats && adult.seerr && adult.profiles)
        assertFalse(adult.guestPasses || adult.devices)

        val admin = HouseholdAccess.of("me", false, config, adminCaps)
        assertTrue(admin.guestPasses && admin.devices)

        val kid = HouseholdAccess.of("kid", true, config, caps)
        assertTrue(kid.recommendations && kid.recipients.isEmpty())
        assertFalse(kid.stats || kid.seerr || kid.notifications || kid.quickConnect || kid.profiles)
        assertTrue(HouseholdAccess.of("kid", true, config.copy(seerrAllowKids = true), caps).seerr)

        val guest = HouseholdAccess.of("me", false, config.copy(isGuestPass = true), caps)
        assertFalse(guest.recommendations || guest.stats || guest.profiles)
    }

    @Test
    fun `unread notices come first`() {
        val old = Recommendation(id = "1", itemId = "a", itemName = "A", createdAtUtc = "2026-06-01T00:00:00Z")
        val read = Recommendation(id = "2", itemId = "b", itemName = "B", createdAtUtc = "2026-06-14T00:00:00Z", read = true)
        val fresh = MediaItem(id = "c", name = "C", type = "Movie", dateCreated = "2026-06-13T00:00:00Z")
        val stale = MediaItem(id = "d", name = "D", type = "Movie", dateCreated = "2026-05-01T00:00:00Z")
        assertEquals(listOf(fresh), recentArrivals(listOf(stale, fresh, fresh), now))
        val list = notices(listOf(read, old), listOf(fresh), emptyList(), emptySet())
        assertEquals(listOf("new:c", "rec:1", "rec:2"), list.map { it.key })
        assertFalse(notices(emptyList(), listOf(fresh), emptyList(), setOf("new:c")).single().unread)
        assertEquals(listOf("b", "a"), rememberSeen(listOf("a", "b"), listOf("a")))
    }

    private fun watched(id: String, at: String, type: String = "Movie", plays: Int = 1, minutes: Long = 60) = MediaItem(
        id = id, name = id, type = type, year = 1994, runTimeTicks = minutes * 600_000_000L, genres = listOf("Drama"),
        seriesId = "s".takeIf { type == "Episode" }, seriesName = "Show".takeIf { type == "Episode" },
        people = listOf(Person("p", "Ann", "Actor"), Person("q", "Wes", "Writer")),
        userData = UserData(played = true, playCount = plays, lastPlayedDate = at),
    )

    @Test
    fun `watch stats count by period`() {
        val history = listOf(
            watched("e2", "2026-06-10T10:00:00Z", "Episode", minutes = 30),
            watched("e1", "2026-02-10T10:00:00Z", "Episode", minutes = 30),
            watched("m", "2025-05-10T10:00:00Z", plays = 3),
        )
        val (all, year, before, month) = StatsPeriod.choices(now, utc)
        assertEquals("2026 Year in Review", year.label)
        val total = watchStats(history, all, now, utc)
        assertEquals("4h 0m", total.time)
        assertEquals(2, total.episodes)
        assertEquals("1 unique show", total.showsHint)
        assertEquals(listOf(Tally("Show", 2, "s")), total.series)
        assertEquals(listOf(Tally("1990s", 3)), total.decades)
        assertEquals(listOf(Tally("Ann", 3, "p")), total.people)
        assertEquals(listOf("e2", "m"), total.recent.map { it.id })
        assertEquals(2, watchStats(history, year, now, utc).count)
        assertEquals("1h 0m", watchStats(history, before, now, utc).time)
        assertEquals("30m", watchStats(history, month, now, utc).time)
    }

    @Test
    fun `history is read in full`() = withServer { server, catalog, _ ->
        server.reply("""{"Items":[{"Id":"a"}],"TotalRecordCount":2}""")
        server.reply("""{"Items":[{"Id":"b"}],"TotalRecordCount":2}""")
        assertEquals(listOf("a", "b"), catalog.household.history().map { it.id })
        server.takeRequest()
        assertEquals("1", server.takeRequest().url.queryParameter("StartIndex"))
    }

    @Test
    fun `search offers only what the library lacks`() {
        val library = listOf(MediaItem(id = "a", name = "Dune", type = "Movie", year = 2021))
        val found = listOf(
            SeerrRequestDto(1, title = "Dune", year = "2021", mediaStatus = 1),
            SeerrRequestDto(2, title = "Dune", year = "1984", mediaStatus = 7),
            SeerrRequestDto(3, title = "Here", mediaStatus = 5),
            SeerrRequestDto(4, "tv", title = "Part", mediaStatus = 4, jellyfinMediaId = "a"),
        )
        assertEquals(listOf(2, 4), requestable(found, library).map { it.tmdbId })
    }

    @Test
    fun `a series request carries the chosen seasons`() {
        val details = SeerrDetailsDto(
            mediaStatus = 4,
            seasons = listOf(SeerrSeason(1, episodeCount = 8, status = 5), SeerrSeason(2, episodeCount = 8), SeerrSeason(3, episodeCount = 6), SeerrSeason(4)),
            servers = listOf(SeerrServer(7, "4K", is4k = true), SeerrServer(3, "HD", isDefault = true)),
        )
        val draft = SeerrDraft(SeerrRequestDto(9, "tv"), details, admin = true)
        assertEquals(setOf(2, 3), draft.seasons)
        assertEquals("Request 2 Seasons", draft.submitLabel)
        assertEquals(draft, draft.toggle(1))
        assertEquals(NewSeerrRequest(9, "tv", listOf(3), false, 3), draft.toggle(2).request())
        assertEquals(setOf(2, 3, 4), draft.toggleAll().seasons)
        assertFalse(draft.toggleAll().toggleAll().canSubmit)
        val whole = SeerrDraft(SeerrRequestDto(9, "tv"), details.copy(partialRequestsEnabled = false))
        assertEquals(setOf(2, 3, 4), whole.toggle(2).seasons)
    }

    @Test
    fun `a refused request is an error`() = withServer { server, catalog, _ ->
        server.reply("""{"ok":false,"message":"Quota reached"}""")
        val e = runCatching { catalog.household.request(NewSeerrRequest(1, "movie")) }.exceptionOrNull()
        assertEquals("Quota reached", e?.message)
        assertEquals("""{"tmdbId":1,"mediaType":"movie"}""", server.takeRequest().body!!.utf8())
    }

    @Test
    fun `a refused Quick Connect code keeps the profile signed in`() = withServer { server, catalog, _ ->
        server.reply("", 401)
        val e = runCatching { catalog.household.approve("123456") }.exceptionOrNull() as ApiException
        assertEquals(403, e.status)
        assertEquals("123456", server.takeRequest().url.queryParameter("code"))
    }

    @Test
    fun `saving a profile keeps what wasn't edited`() {
        val original = ManagedProfile(id = "p", name = "P", avatarColorIndex = 3, autoplayPreviews = false, showInHouseholdPicker = false, hasPin = true, useCustomAvatarImage = true)
        val draft = ProfileDraft(original)
        assertFalse(draft.changed)
        val body = StreamFlixApi.json.encodeToString(SaveProfile.serializer(), draft.copy(name = " Q ").request(true, null))
        for (part in listOf("\"name\":\"Q\"", "\"avatarColorIndex\":3", "\"autoplayPreviews\":false", "\"showInHouseholdPicker\":false", "\"isKids\":false")) {
            assertTrue(part, part in body)
        }
        assertFalse("\"pin\"" in body || "clearCustomAvatar" in body)
        val own = draft.withEmoji("🦊").copy(pin = SaveProfile.CLEAR_PIN)
        assertTrue(own.signsOutOthers && !own.hasPin && !own.hasPhoto)
        val sent = own.request(false, "1234")
        assertNull(sent.maturityRating)
        assertEquals("1234", sent.currentPin)
        assertEquals(true, sent.clearCustomAvatar)
        assertEquals(SaveProfile.NEW_ACCOUNT, newProfile(0).copy(name = "N").request(true, null).jellyfinUserId)
        assertTrue("20:15" in bedtimeChoices("20:15"))
    }

    @Test
    fun `guest passes suggest the default profile`() {
        val passes = GuestPassesDto(eligibleProfiles = listOf(GuestProfile("a", "A"), GuestProfile("b", "B", isKids = true)), defaultGuestProfileId = "b", canUseAutoGuest = true)
        assertEquals(listOf("b" to "B (Kids)", "a" to "A"), passes.choices())
        assertEquals(AUTO_GUEST, passes.copy(defaultGuestProfileId = null).choices().first().first)
        assertEquals("Expires in 3h", expiry("2026-06-15T15:00:00Z", now))
        assertEquals("5m ago", ago("2026-06-15T11:55:00Z", now))
    }

    @Test
    fun `password sign-in returns a household session`() = withServer { server, _, api ->
        server.reply("""{"verified":true,"authKind":"jellyfin","sessionToken":"s"}""")
        assertEquals("s", api.login("sam", "pw").sessionToken)
        val sent = server.takeRequest()
        assertEquals("/StreamFlix/Api/v1/Auth/Login", sent.url.encodedPath)
        assertTrue("\"deviceId\":\"d\"" in sent.body!!.utf8())
    }

    private fun MockWebServer.bedtime() {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.url.encodedPath) {
                "/StreamFlix/Api/v1/Discovery/Bootstrap" -> response("""{"code":"bedtime_locked","bedtimeStart":"20:00","bedtimeEnd":"07:00"}""", 403)
                "/StreamFlix/Hub/Bootstrap" -> response("""{"allMovies":[{"Id":"m","Name":"M","Type":"Movie"}]}""")
                "/StreamFlix/Api/v1/Profiles" -> response("""{"profiles":[{"id":"me","preferences":{"autoplayNextEpisode":false}}]}""")
                else -> response("{}")
            }
        }
    }

    @Test
    fun `bedtime stays closed until an adult unlocks it`() {
        withServer(kids = true) { server, catalog, _ ->
            server.bedtime()
            val e = runCatching { catalog.home() }.exceptionOrNull() as ApiException
            assertEquals(Bedtime("20:00", "07:00"), e.bedtime)
        }
        withServer(kids = true, unlocked = true) { server, catalog, _ ->
            server.bedtime()
            val home = catalog.home()
            assertTrue(home.isKids)
            assertFalse(home.autoplayNextEpisode)
        }
        assertEquals(540, Bedtime("20:00", "07:00").unlockMinutes(22 * 60))
        assertEquals(600, Bedtime("", "").unlockMinutes(0))
    }
}
