package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.BeginPairDto
import app.hearthflix.firetv.data.api.PollPairDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PairingControllerTest {
    private var begins = 0
    private var polls = 0
    private val pending = PollPairDto(status = "pending")
    private val complete = PollPairDto(status = "complete", verified = true, sessionToken = "token")

    private fun TestScope.controller(
        begin: suspend () -> Unit = {},
        poll: suspend (Int) -> PollPairDto,
    ) = PairingController(
        begin = {
            begins++
            begin()
            BeginPairDto("p$begins", "CODE-$begins", "secret", "http://x/$begins")
        },
        poll = { _, _ -> poll(++polls) },
        nowMillis = { currentTime },
    )

    @Test fun returnsTokenOnceApproved() = runTest {
        val result = controller { if (it < 3) pending else complete }.awaitApproval()
        assertEquals("token", result.sessionToken)
        assertEquals(6_000L, currentTime)
        assertEquals(1, begins)
    }

    @Test fun replacesExpiredCode() = runTest {
        controller { if (it == 1) PollPairDto(status = "expired") else complete }.awaitApproval()
        assertEquals(2, begins)
    }

    @Test fun replacesCodeTheServerForgot() = runTest {
        controller { if (it == 1) throw ApiException(404, null, "gone") else complete }.awaitApproval()
        assertEquals(2, begins)
    }

    @Test fun replacesCodeAfterFiveMinutesWithoutAReply() = runTest {
        val controller = controller { throw ApiException(0, null, "offline") }
        val job = async { controller.awaitApproval() }
        advanceTimeBy(PairingController.PAIR_LIFETIME_MS + 3_000)
        assertEquals(2, begins)
        job.cancel()
    }

    @Test fun keepsCodeThroughNetworkFailure() = runTest {
        val controller = controller { if (it == 1) throw ApiException(0, null, "offline") else pending }
        val job = async { controller.awaitApproval() }
        advanceTimeBy(2_001)
        assertEquals(PairingState.Ready("CODE-1", "http://x/1", reconnecting = true), controller.state.value)
        advanceTimeBy(2_000)
        assertEquals(PairingState.Ready("CODE-1", "http://x/1"), controller.state.value)
        job.cancel()
    }

    @Test fun waitsAsLongAsTheServerAsks() = runTest {
        val controller = controller { if (it == 1) throw ApiException(429, "login_locked", "slow", 30) else complete }
        controller.awaitApproval()
        assertEquals(34_000L, currentTime)
    }

    @Test fun showsBeginFailureThenRecovers() = runTest {
        val controller = controller(begin = { if (begins == 1) throw ApiException(0, null, "Can't reach the server.") }) { complete }
        val job = async { controller.awaitApproval() }
        runCurrent()
        assertEquals(PairingState.Failed("Can't reach the server."), controller.state.value)
        controller.refresh()
        runCurrent()
        assertTrue(controller.state.value is PairingState.Ready)
        assertEquals("token", job.await().sessionToken)
    }

    @Test fun refreshReplacesCode() = runTest {
        val controller = controller { pending }
        val job = async { controller.awaitApproval() }
        runCurrent()
        controller.refresh()
        runCurrent()
        assertEquals(PairingState.Ready("CODE-2", "http://x/2"), controller.state.value)
        job.cancel()
    }

    @Test fun keepsCodeWhenRestarted() = runTest {
        val controller = controller { if (it < 2) pending else complete }
        val first = async { controller.awaitApproval() }
        advanceTimeBy(2_500)
        first.cancel()
        controller.awaitApproval()
        assertEquals(1, begins)
    }
}
