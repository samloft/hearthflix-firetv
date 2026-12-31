package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.ClientIdentity
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.auth.ActiveProfile
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerExtrasTest {
    // Night mode

    /** The change in loudness, in dB, once the compressor has settled. */
    private fun gainAt(levelDb: Double, hz: Double = 300.0): Double {
        val amplitude = 32767 * Math.pow(10.0, levelDb / 20)
        val input = ShortArray(96_000) { (amplitude * sin(2 * PI * hz * (it / 2) / 48_000)).toInt().toShort() }
        val output = input.copyOf()
        NightMode(48_000, 2).process(output)
        fun rms(s: ShortArray) = sqrt(s.drop(48_000).sumOf { it.toDouble() * it } / 48_000)
        return 20 * log10(rms(output) / rms(input))
    }

    @Test
    fun `night mode lifts quiet sound and holds back loud sound`() {
        val quiet = gainAt(-45.0)
        val loud = gainAt(-3.0)
        assertTrue("quiet $quiet", quiet > 6)
        assertTrue("loud $loud", loud < 0)
        assertEquals(0f, NightMode.reductionFor(-40f))
        assertEquals(12.5f, NightMode.reductionFor(0f), 0.01f)
    }

    @Test
    fun `night mode favours the range of speech and never wraps around`() {
        assertTrue(gainAt(-45.0, 2200.0) - gainAt(-45.0, 300.0) > 2.5)
        val square = ShortArray(4_800) { if (it / 50 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val output = square.copyOf()
        NightMode(48_000, 1).process(output)
        assertTrue(output[10] > 0 && output[60] < 0)
    }

    // Picture

    @Test
    fun `picture sizes`() {
        assertEquals(1920 to 800, PictureFit.Fit.size(2.4f, 1920, 1080))
        assertEquals(2592 to 1080, PictureFit.Zoom.size(2.4f, 1920, 1080))
        assertEquals(1440 to 1080, PictureFit.Fit.size(4f / 3, 1920, 1080))
        assertEquals(1920 to 1440, PictureFit.Zoom.size(4f / 3, 1920, 1080))
        assertEquals(1920 to 1080, PictureFit.Stretch.size(2.4f, 1920, 1080))
    }

    @Test
    fun `picture-in-picture keeps the window inside Android's aspect limits`() {
        assertEquals(1778 to 1000, pipWindowAspect(16f / 9f))
        assertEquals(2390 to 1000, pipWindowAspect(4f))
        assertEquals(418 to 1000, pipWindowAspect(0.1f))
        assertEquals(1778 to 1000, pipWindowAspect(0f))
        assertEquals(1778 to 1000, pipWindowAspect(-1f))
    }

    @Test
    fun `the finishing time allows for speed and later parts`() {
        assertEquals(61_000L, endsAt(1_000, 30_000, 90_000, 1f))
        assertEquals(31_000L, endsAt(1_000, 30_000, 90_000, 2f))
        assertEquals(71_000L, endsAt(1_000, 30_000, 90_000, 1f, 10_000))
        assertNull(endsAt(1_000, 0, 0, 1f))
        val parts = FilmParts(listOf(1L, 2L, 3L).map { MediaItem("$it", runTimeTicks = it * 10 * TICKS_PER_MS) })
        assertEquals(50L, parts.laterMs)
    }

    @Test
    fun `refresh rates match whole multiples of the frame rate`() {
        val modes = listOf(60.000004f, 59.94f, 50f, 29.97f, 23.976f, 24f, 25f, 30f).mapIndexed { i, hz -> DisplayMode(i + 1, 1920, 1080, hz) } +
            DisplayMode(20, 1280, 720, 48f)
        val usual = modes[1]
        fun pick(fps: Float) = matchingMode(fps, usual, modes)?.hz
        assertEquals(23.976f, pick(23.976025f))
        assertEquals(24f, pick(24f))
        assertEquals(50f, pick(25f))
        assertEquals(60.000004f, pick(30f))
        assertNull(pick(29.97003f))
        assertNull(pick(17f))
        assertNull(pick(0f))
    }

    @Test
    fun `unlikely frame rates are ignored`() {
        assertEquals(25f, frameRateOf(listOf(MediaStream("Video", frameRate = 1000.0, averageFrameRate = 25.0))))
        assertEquals(24f, frameRateOf(listOf(MediaStream("Video", frameRate = 24.0))))
        assertNull(frameRateOf(listOf(MediaStream("Audio"))))
        assertEquals("23.976", formatRate(23.976f))
        assertEquals("50", formatRate(50f))
    }

    @Test
    fun `decoding here drops sound only the TV can take`() {
        val device = DeviceCapabilities(emptyMap(), setOf("aac", "ac3", "dts"), true, setOf("SDR"), setOf("aac"))
        val profile = deviceProfile(device.decodingHere(), 1)
        assertEquals("aac", profile.directPlay.single().audioCodec)
        assertEquals("aac", profile.transcoding.single().audioCodec)
    }

    // Remote control

    private fun message(type: String, data: String) = """{"MessageType":"$type","MessageId":"m","Data":$data}"""
    private fun general(name: String, args: String = "{}") = parseCommand(message("GeneralCommand", """{"Name":"$name","Arguments":$args}"""))

    @Test
    fun `remote messages are understood`() {
        assertEquals(
            RemoteCommand.Play(listOf("a", "b"), RemoteCommand.Order.Now, 1, 500, "s", 2, -1),
            parseCommand(message("Play", """{"ItemIds":["a","b"],"PlayCommand":"PlayNow","StartIndex":1,"StartPositionTicks":500,
                "MediaSourceId":"s","AudioStreamIndex":2,"SubtitleStreamIndex":-1,"ControllingUserId":"u"}""")),
        )
        assertEquals(RemoteCommand.Transport.Pause, parseCommand(message("Playstate", """{"Command":"Pause"}""")))
        assertEquals(RemoteCommand.Seek(2_000), parseCommand(message("Playstate", """{"Command":"Seek","SeekPositionTicks":20000000}""")))
        assertEquals(RemoteCommand.Key.Down, general("MoveDown"))
        assertEquals(RemoteCommand.Subtitle(-1), general("SetSubtitleStreamIndex", """{"Index":"-1"}"""))
        assertEquals(RemoteCommand.Message("Hi: Dinner", 5000), general("DisplayMessage", """{"Header":"Hi","Text":"Dinner","TimeoutMs":"5000"}"""))
        assertEquals(RemoteCommand.Show("x"), general("DisplayContent", """{"ItemId":"x","ItemType":"Movie"}"""))
    }

    @Test
    fun `other or broken messages are ignored`() {
        assertNull(parseCommand("nonsense"))
        assertNull(parseCommand(message("UserDataChanged", "{}")))
        assertNull(parseCommand(message("Play", """{"ItemIds":[],"PlayCommand":"PlayNow"}""")))
        assertNull(parseCommand(message("Play", """{"ItemIds":["a"],"PlayCommand":"PlayInstantMix"}""")))
        assertNull(parseCommand(message("Playstate", "7")))
        assertNull(general("TakeScreenshot"))
        assertNull(general("SetAudioStreamIndex", """{"Index":null}"""))
    }

    @Test
    fun `one remote title plays alone and several make a queue`() {
        val a = MediaItem("a", type = "Movie")
        val b = MediaItem("b", type = "Movie")
        val one = remoteStart(RemoteCommand.Play(listOf("a"), RemoteCommand.Order.Now, audioIndex = 3), listOf(a))!!
        assertNull(one.queue)
        assertNull(one.positionTicks)
        assertEquals(3, one.choice?.audioIndex)

        val two = remoteStart(RemoteCommand.Play(listOf("a", "b"), RemoteCommand.Order.Now, 1, 90), listOf(a, b))!!
        assertEquals(b, two.item)
        assertEquals(1, two.queue?.index)
        assertEquals(90L, two.positionTicks)
        assertNull(two.choice)

        val shuffled = remoteStart(RemoteCommand.Play(listOf("a", "b"), RemoteCommand.Order.Shuffle), listOf(a, b)) { it.reversed() }!!
        assertEquals(b, shuffled.item)
        assertNull(remoteStart(RemoteCommand.Play(listOf("a"), RemoteCommand.Order.Now), emptyList()))
    }

    @Test
    fun `titles join a queue next or last`() {
        val (a, b, c) = listOf("a", "b", "c").map { MediaItem(it) }
        val queue = (null as PlayQueue?).adding(a, listOf(b), next = false)
        assertEquals(listOf(a, b), queue.items)
        assertEquals(listOf(a, c, b), queue.adding(a, listOf(c), next = true).items)
        assertEquals(listOf(a, b, c), queue.adding(a, listOf(c), next = false).items)
    }

    private fun <T> withServer(kids: Boolean = false, block: suspend (MockWebServer, RemoteControl) -> T): T = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = StreamFlixApi(OkHttpClient(), server.url("/jf").toString(), ClientIdentity("d", "TV", "App", "1"))
            withTimeout(10_000) { block(server, RemoteControl(api, ActiveProfile("p", "P", isKids = kids, userId = "u", accessToken = "tok"), 10)) }
        }
    }

    @Test
    fun `the connection announces itself, stays alive and passes commands on`() = withServer { server, remote ->
        val ping = CompletableDeferred<String>()
        server.enqueue(MockResponse.Builder().code(204).build())
        server.enqueue(
            MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(message("ForceKeepAlive", "60"))
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    ping.complete(text)
                    webSocket.send(message("Playstate", """{"Command":"Pause"}"""))
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }
            }).build(),
        )
        val got = CompletableDeferred<RemoteCommand>()
        coroutineScope {
            val listening = launch { remote.listen { got.complete(it) } }
            assertEquals(RemoteCommand.Transport.Pause, got.await())
            listening.cancel()
        }
        assertTrue("KeepAlive" in ping.await())
        val announce = server.takeRequest()
        assertEquals("/jf/Sessions/Capabilities/Full", announce.url.encodedPath)
        assertTrue("\"SupportsMediaControl\":true" in announce.body!!.utf8())
        val socket = server.takeRequest()
        assertEquals("/jf/socket", socket.url.encodedPath)
        assertTrue("tok" in socket.headers["Authorization"]!!)
        assertFalse("tok" in socket.url.toString())
    }

    @Test
    fun `a refused sign-in ends listening`() = withServer { server, remote ->
        server.enqueue(MockResponse.Builder().code(401).build())
        remote.listen { }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `remote titles keep their order and respect Kids mode`() = withServer(kids = true) { server, remote ->
        server.enqueue(
            MockResponse.Builder().body(
                """{"Items":[{"Id":"a","Type":"Movie","MediaType":"Video","OfficialRating":"PG"},
                {"Id":"b","Type":"Movie","MediaType":"Video","OfficialRating":"R"},
                {"Id":"c","Type":"Audio","MediaType":"Audio"},{"Id":"d","Type":"Movie","MediaType":"Video"}]}""",
            ).build(),
        )
        assertEquals(listOf("d", "a"), remote.titles(listOf("d", "b", "c", "a")).map { it.id })
    }
}
