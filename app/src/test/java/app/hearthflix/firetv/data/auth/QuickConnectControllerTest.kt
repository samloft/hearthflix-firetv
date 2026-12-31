package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.QuickConnectBeginDto
import app.hearthflix.firetv.data.api.QuickConnectPollDto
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
class QuickConnectControllerTest {
    private var begins = 0
    private var polls = 0
    private val pending = QuickConnectPollDto(status = "pending")
    private val approved = QuickConnectPollDto(status = "approved", verified = true, sessionToken = "token")

    private fun TestScope.controller(
        begin: suspend () -> QuickConnectBeginDto = { QuickConnectBeginDto(code = "123456", secret = "s$begins") },
        poll: suspend (Int) -> QuickConnectPollDto,
    ) = QuickConnectController(
        begin = {
            begins++
            begin()
        },
        poll = { poll(++polls) },
    )

    @Test fun returnsTokenOnceApproved() = runTest {
        val result = controller { if (it < 3) pending else approved }.awaitApproval()
        assertEquals("token", result.sessionToken)
        assertEquals(7_500L, currentTime)
        assertEquals(1, begins)
    }

    @Test fun replacesExpiredCode() = runTest {
        controller { if (it == 1) QuickConnectPollDto(status = "expired") else approved }.awaitApproval()
        assertEquals(2, begins)
    }

    @Test fun replacesCodeTheServerForgot() = runTest {
        controller { if (it == 1) throw ApiException(404, null, "gone") else approved }.awaitApproval()
        assertEquals(2, begins)
    }

    @Test fun keepsCodeThroughNetworkFailure() = runTest {
        val controller = controller { if (it == 1) throw ApiException(0, null, "offline") else pending }
        val job = async { controller.awaitApproval() }
        advanceTimeBy(2_501)
        assertEquals(QuickConnectState.Ready("123456", reconnecting = true), controller.state.value)
        advanceTimeBy(2_500)
        assertEquals(QuickConnectState.Ready("123456"), controller.state.value)
        job.cancel()
    }

    @Test fun stopsWhenTheServerDeniesSignIn() = runTest {
        val controller = controller {
            throw ApiException(403, "kids_forbidden", "Kids profiles cannot sign in a TV with Quick Connect.")
        }
        val job = async { controller.awaitApproval() }
        advanceTimeBy(2_501)
        assertEquals(
            QuickConnectState.Failed("Kids profiles cannot sign in a TV with Quick Connect."),
            controller.state.value,
        )
        advanceTimeBy(10_000)
        assertEquals(1, polls)
        controller.refresh()
        runCurrent()
        assertEquals(QuickConnectState.Ready("123456"), controller.state.value)
        job.cancel()
    }

    @Test fun showsDisabledBeginThenWaitsForRefresh() = runTest {
        val controller = controller(
            begin = {
                if (begins == 1) QuickConnectBeginDto(enabled = false, message = "TV Quick Connect is disabled in StreamFlix settings.")
                else QuickConnectBeginDto(code = "123456", secret = "s")
            },
        ) { approved }
        val job = async { controller.awaitApproval() }
        runCurrent()
        assertEquals(
            QuickConnectState.Failed("TV Quick Connect is disabled in StreamFlix settings."),
            controller.state.value,
        )
        controller.refresh()
        assertEquals("token", job.await().sessionToken)
    }

    @Test fun refreshReplacesCode() = runTest {
        var n = 0
        val controller = QuickConnectController(
            begin = {
                n++
                QuickConnectBeginDto(code = "CODE$n", secret = "s$n")
            },
            poll = { pending },
        )
        val job = async { controller.awaitApproval() }
        runCurrent()
        controller.refresh()
        runCurrent()
        assertEquals(QuickConnectState.Ready("CODE2"), controller.state.value)
        job.cancel()
    }

    @Test fun keepsCodeWhenRestarted() = runTest {
        val controller = controller { if (it < 2) pending else approved }
        val first = async { controller.awaitApproval() }
        advanceTimeBy(3_000)
        first.cancel()
        controller.awaitApproval()
        assertEquals(1, begins)
    }

    @Test fun stopsAfterRepeatedExpiredCodes() = runTest {
        val controller = controller { QuickConnectPollDto(status = "expired") }
        val job = async { controller.awaitApproval() }
        advanceTimeBy(120_000)
        assertTrue(controller.state.value is QuickConnectState.Failed)
        assertEquals(QuickConnectController.MAX_RESTARTS + 1, begins)
        job.cancel()
    }
}
