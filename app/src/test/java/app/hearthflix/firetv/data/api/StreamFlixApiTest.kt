package app.hearthflix.firetv.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Checks requests and parsing against a local fake server. Response bodies follow the StreamFlix
 * 1.0.3.0 source. They are not recordings of a real server.
 */
class StreamFlixApiTest {
    private val server = MockWebServer()
    private lateinit var api: StreamFlixApi

    @Before fun start() {
        server.start()
        api = StreamFlixApi(
            OkHttpClient(),
            server.url("/jf").toString(),
            ClientIdentity("sf-client-test", "Sam's \"TV\"", "HearthFlix for Fire TV", "0.1.0"),
        )
    }

    @After fun stop() = server.close()

    private fun reply(body: String, code: Int = 200, vararg headers: Pair<String, String>) {
        server.enqueue(
            MockResponse.Builder().code(code).body(body)
                .apply { headers.forEach { (name, value) -> addHeader(name, value) } }.build(),
        )
    }

    private fun failureOf(block: suspend () -> Unit): ApiException = runBlocking {
        try {
            block()
        } catch (e: ApiException) {
            return@runBlocking e
        }
        throw AssertionError("Expected an ApiException")
    }

    @Test fun readsAuthConfigAndKeepsBasePath() = runBlocking {
        reply(
            """{"ok":true,"apiVersion":"1.0","brandName":"StreamFlix","accentColor":"#E50914","isLocalLan":true,
               "lanBypassActive":false,"methods":{"deviceQr":true,"google":false,"oidc":false,"oidcProviderName":null,
               "jellyfinPassword":true,"adminFallback":false,"guestPass":true}}""",
        )
        val config = api.authConfig()
        assertTrue(config.methods.deviceQr)
        assertEquals("/jf/StreamFlix/Api/v1/Auth/Config", server.takeRequest().url.encodedPath)
    }

    @Test fun beginQuickConnectSendsAnonymousIdentity() = runBlocking {
        reply("""{"enabled":true,"code":"123456","secret":"qc-secret"}""")
        assertEquals("123456", api.beginQuickConnect().code)
        val request = server.takeRequest()
        assertEquals("/jf/StreamFlix/Auth/QuickConnect/Begin", request.url.encodedPath)
        assertEquals("{}", request.body!!.utf8())
        val header = request.headers["Authorization"]!!
        assertTrue(header, header.contains("DeviceId=\"sf-client-test\"") && !header.contains("Token="))
        assertNull(request.headers["X-StreamFlix-Session"])
    }

    @Test fun pollQuickConnectSendsSecret() = runBlocking {
        reply("""{"status":"approved","verified":true,"authKind":"quickconnect","username":"sam","name":"sam","isAdmin":false,"sessionToken":"house"}""")
        val poll = api.pollQuickConnect("qc-secret")
        assertEquals("house", poll.sessionToken)
        assertEquals("house", poll.household().sessionToken)
        val request = server.takeRequest()
        assertEquals("/jf/StreamFlix/Auth/QuickConnect/Poll", request.url.encodedPath)
        assertEquals("""{"secret":"qc-secret"}""", request.body!!.utf8())
    }

    @Test fun publicConfigReadsQuickConnectOffer() = runBlocking {
        reply("""{"quickConnectEnabled":true,"allowTvQuickConnect":true}""")
        val config = api.publicConfig(null, null)
        assertTrue(config.quickConnectEnabled)
        assertTrue(config.allowTvQuickConnect)
        assertEquals("/jf/StreamFlix/PublicConfig", server.takeRequest().url.encodedPath)
    }

    @Test fun beginPairSendsClientOrigin() = runBlocking {
        reply("""{"pairId":"p1","code":"ABC-234","pollSecret":"s1","pairUrl":"http://x/StreamFlix/Auth/TvPair/ABC-234","qrSvg":"<svg/>","expiresAt":"2026-12-29T17:00:00Z"}""")
        assertEquals("ABC-234", api.beginPair().code)
        val sent = StreamFlixApi.json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertEquals(api.baseUrl, sent["clientOrigin"]!!.jsonPrimitive.content)
    }

    @Test fun profilesUseHouseholdHeaderOnly() = runBlocking {
        reply("""{"ok":true,"count":1,"profiles":[{"id":"a","name":"Sam","avatarEmoji":null,"hasPin":true,"pinLength":4,"preferences":{"uiScale":1}}]}""")
        val profile = api.profiles("house").single()
        assertTrue(profile.hasPin)
        assertNull(profile.avatarEmoji)
        val request = server.takeRequest()
        assertEquals("house", request.headers["X-StreamFlix-Session"])
        assertNull(request.headers["Authorization"])
    }

    @Test fun activateOmitsUnusedPins() = runBlocking {
        reply("""{"userId":"u","userName":"sam","accessToken":"jf","serverId":"s","serverName":"NAS","user":{},"sessionInfo":{}}""")
        assertEquals("jf", api.activateProfile("house", "a", pin = "1234", adultPin = null, exitingKidsProfileId = null).accessToken)
        val request = server.takeRequest()
        assertEquals("/jf/StreamFlix/Api/v1/Profiles/a/Activate", request.url.encodedPath)
        val sent = StreamFlixApi.json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("1234", sent["pin"]!!.jsonPrimitive.content)
        assertFalse("adultExitPin" in sent)
    }

    @Test fun jellyfinHeaderStripsQuotes() = runBlocking {
        reply("""{"apiVersion":"1.0","pluginVersion":"1.0.3.0","serverName":"NAS"}""")
        assertEquals("1.0.3.0", api.capabilities("tok").pluginVersion)
        val header = server.takeRequest().headers["Authorization"]!!
        assertTrue(header, header.contains("Device=\"Sam's TV\"") && header.contains("Token=\"tok\""))
    }

    @Test fun readsErrorCodeAndRetryAfter() {
        reply("""{"code":"pin_locked","retryAfterSeconds":90,"message":"Too many wrong PINs."}""", 429)
        val error = failureOf { api.activateProfile("h", "a", "1", null, null) }
        assertEquals("pin_locked", error.code)
        assertEquals(90, error.retryAfterSeconds)
        assertEquals("Too many wrong PINs.", error.message)
    }

    @Test fun adultPinReturnsAnExitToken() = runBlocking {
        reply("""{"ok":true,"kidsExitToken":"exit"}""")
        assertEquals("exit", api.verifyAdultPin("house", "4321").kidsExitToken)
        val request = server.takeRequest()
        assertEquals("/jf/StreamFlix/Profiles/VerifyAdultPin", request.url.encodedPath)
        assertEquals("house", request.headers["X-StreamFlix-Session"])
        assertEquals("""{"pin":"4321"}""", request.body!!.utf8())
    }

    @Test fun readsBedtimeFromARefusal() {
        reply("""{"code":"bedtime_locked","bedtimeStart":"19:30","bedtimeEnd":"07:00","message":"Bedtime."}""", 403)
        assertEquals(Bedtime("19:30", "07:00"), failureOf { api.bootstrap("tok") }.bedtime)
    }

    @Test fun handlesErrorsThatAreNotJson() {
        reply("<html>Bad gateway</html>", 502, "Retry-After" to "5")
        val error = failureOf { api.authConfig() }
        assertEquals(502, error.status)
        assertNull(error.code)
        assertEquals(5, error.retryAfterSeconds)
    }

    @Test fun neverFollowsRedirectsWithAToken() {
        reply("", 302, "Location" to server.url("/elsewhere").toString())
        assertEquals(302, failureOf { api.profiles("house") }.status)
        assertEquals(1, server.requestCount)
    }

    @Test fun reportsUnreachableServer() {
        server.close()
        assertTrue(failureOf { api.authConfig() }.isNetworkFailure)
    }

    @Test fun avatarUrlOnlyForCustomImages() {
        assertNull(api.avatarUrl(ProfileDto(id = "a")))
        val url = api.avatarUrl(ProfileDto(id = "a", useCustomAvatarImage = true, avatarToken = "t+1", avatarImageTag = "v1"))!!
        assertTrue(url, url.endsWith("/jf/StreamFlix/Profiles/a/Avatar?t=t%2B1&v=v1"))
    }
}
