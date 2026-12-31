package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.ClientIdentity
import app.hearthflix.firetv.data.api.PlaybackStop
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.auth.ActiveProfile
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Field names follow the OpenAPI document of a Jellyfin 12.4.0 server. The replies are made up. */
class PlaybackSourceTest {
    private val server = MockWebServer()
    private lateinit var source: PlaybackSource
    private val device = DeviceCapabilities(
        video = mapOf("h264" to VideoDecoder(1920, 1080, 42, listOf("high", "main")), "hevc" to VideoDecoder(1920, 1080, 123, listOf("main", "main 10"), true)),
        audio = setOf("aac", "ac3", "eac3"),
        dolbyPassthrough = true,
        videoRanges = setOf("SDR", "HDR10"),
    )

    @Before fun start() {
        server.start()
        val api = StreamFlixApi(OkHttpClient(), server.url("/jf").toString(), ClientIdentity("d", "TV", "App", "1"))
        source = PlaybackSource(api, ActiveProfile(id = "p", name = "P", userId = "u", accessToken = "tok"), device)
    }

    @After fun stop() = server.close()

    private fun reply(body: String, code: Int = 200) = server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun sentJson() = StreamFlixApi.json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject

    @Test
    fun `the original file is used when the server allows it`() = runBlocking {
        reply("""{"PlaySessionId":"ps","MediaSources":[{"Id":"m1","ETag":"e","SupportsDirectPlay":true,"DefaultAudioStreamIndex":1,
            "MediaStreams":[{"Type":"Audio","Index":1},{"Type":"Subtitle","Index":2,"DeliveryMethod":"External","DeliveryUrl":"/Videos/i/m1/Subtitles/2/0/Stream.vtt?ApiKey=k"}]}]}""")
        val stream = source.resolve(StreamRequest("i", 50))
        assertTrue(stream.isDirect)
        assertEquals(server.url("/jf/Videos/i/stream?static=true&mediaSourceId=m1&tag=e&playSessionId=ps").toString(), stream.url)
        assertEquals(1, stream.audioIndex)
        assertEquals(SUBTITLES_OFF, stream.subtitleIndex)
        assertEquals(mapOf(2 to server.url("/jf/Videos/i/m1/Subtitles/2/0/Stream.vtt?ApiKey=k").toString()), stream.subtitleUrls)
    }

    @Test
    fun `the request describes the device and carries no conversion limits by default`() = runBlocking {
        reply("""{"MediaSources":[{"Id":"m","SupportsDirectPlay":true}]}""")
        source.resolve(StreamRequest("i", 50, subtitleIndex = SUBTITLES_OFF))
        val sent = sentJson()
        assertEquals("50", sent["StartTimeTicks"]!!.jsonPrimitive.content)
        assertEquals("-1", sent["SubtitleStreamIndex"]!!.jsonPrimitive.content)
        assertEquals("true", sent["EnableDirectPlay"]!!.jsonPrimitive.content)
        assertFalse("AudioStreamIndex" in sent)
        val profile = sent["DeviceProfile"]!!.jsonObject
        assertEquals("h264,hevc", profile["DirectPlayProfiles"]!!.jsonArray[0].jsonObject["VideoCodec"]!!.jsonPrimitive.content)
        val converted = profile["TranscodingProfiles"]!!.jsonArray[0].jsonObject
        assertEquals("hls", converted["Protocol"]!!.jsonPrimitive.content)
        assertEquals("ac3,aac,eac3", converted["AudioCodec"]!!.jsonPrimitive.content)
        assertTrue("dts" !in profile.toString())
    }

    @Test
    fun `a converted stream uses the server's address`() = runBlocking {
        reply("""{"PlaySessionId":"ps","MediaSources":[{"Id":"m1","SupportsDirectPlay":false,"SupportsTranscoding":true,
            "TranscodingUrl":"/videos/i/master.m3u8?a=b","TranscodingSubProtocol":"hls"}]}""")
        val stream = source.resolve(StreamRequest("i", 0))
        assertTrue(stream.isHls)
        assertEquals("Transcode", stream.playMethod)
        assertEquals(server.url("/jf/videos/i/master.m3u8?a=b").toString(), stream.url)
    }

    @Test
    fun `streams on another host are refused, as they would be sent the sign-in`() {
        assertEquals(null, source.serverUrl("http://elsewhere.example/x"))
    }

    @Test
    fun `a refusal explains itself`() = runBlocking {
        reply("""{"ErrorCode":"NotAllowed","MediaSources":[]}""")
        val error = try {
            source.resolve(StreamRequest("i", 0))
            null
        } catch (e: ApiException) {
            e
        }
        assertEquals("This profile isn't allowed to play that title.", error?.message)
    }

    @Test
    fun `stopping sends the position with the profile's token`() = runBlocking {
        reply("", 204)
        source.reportStopped(PlaybackStop("i", "m", "ps", 1234, failed = false))
        val request = server.takeRequest()
        assertEquals("/jf/Sessions/Playing/Stopped", request.url.encodedPath)
        assertTrue(request.headers["Authorization"]!!.contains("Token=\"tok\""))
        val sent = StreamFlixApi.json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("1234", sent["PositionTicks"]!!.jsonPrimitive.content)
        assertEquals("false", sent["Failed"]!!.jsonPrimitive.content)
    }

    @Test
    fun `missing segments and trailers just aren't offered`() = runBlocking {
        reply("{}", 403)
        reply("{}", 404)
        assertTrue(source.segments("i").toSegments().isEmpty())
        assertFalse(source.trailer("i").ok)
    }
}
