package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.QuickConnectBeginDto
import app.hearthflix.firetv.data.api.QuickConnectPollDto
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

sealed interface QuickConnectState {
    data object Loading : QuickConnectState

    /** [reconnecting] is true while polls are failing but the code is still worth showing. */
    data class Ready(val code: String, val reconnecting: Boolean = false) : QuickConnectState

    data class Failed(val message: String) : QuickConnectState
}

/**
 * Shows a Jellyfin Quick Connect code and waits for it to be approved, using the same calls and
 * rules as the StreamFlix TV sign-in page: poll every 2.5 seconds, replace a code that expires, and
 * stop when the server denies the sign-in.
 */
class QuickConnectController(
    private val begin: suspend () -> QuickConnectBeginDto,
    private val poll: suspend (secret: String) -> QuickConnectPollDto,
) {
    private val _state = MutableStateFlow<QuickConnectState>(QuickConnectState.Loading)
    val state: StateFlow<QuickConnectState> = _state.asStateFlow()

    private class Active(val code: String, val secret: String)

    private var active: Active? = null
    private var restarts = 0
    private var stopped = false
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    fun refresh() {
        stopped = false
        restarts = 0
        active = null
        refreshRequests.trySend(Unit)
    }

    /**
     * Runs until the other device approves the code. Safe to cancel and call again: a code that is
     * still showing is kept, so leaving the screen briefly doesn't change it.
     */
    suspend fun awaitApproval(): QuickConnectPollDto {
        var beginFailures = 0
        while (true) {
            if (stopped) {
                refreshRequests.receive()
                continue
            }
            val current = active
            if (current == null) {
                _state.value = QuickConnectState.Loading
                try {
                    val dto = begin()
                    if (!dto.enabled) {
                        stopped = true
                        _state.value = QuickConnectState.Failed(
                            dto.message.ifEmpty { "Quick Connect is currently disabled." },
                        )
                        continue
                    }
                    if (dto.code.isEmpty() || dto.secret.isEmpty()) {
                        _state.value = QuickConnectState.Failed(
                            dto.message.ifEmpty { "Could not generate a Quick Connect code right now." },
                        )
                        waitOrRefresh(beginBackoff(++beginFailures, null))
                        continue
                    }
                    beginFailures = 0
                    active = Active(dto.code, dto.secret)
                    _state.value = QuickConnectState.Ready(dto.code)
                } catch (e: ApiException) {
                    beginFailures++
                    _state.value = QuickConnectState.Failed(e.message.orEmpty())
                    waitOrRefresh(beginBackoff(beginFailures, e.retryAfterSeconds))
                }
                continue
            }

            if (waitOrRefresh(POLL_INTERVAL_MS)) continue

            try {
                val result = poll(current.secret)
                when (result.status) {
                    "approved" -> {
                        active = null
                        // A code can only be redeemed once, so a reply without a token is unusable.
                        if (result.verified && !result.sessionToken.isNullOrEmpty()) {
                            restarts = 0
                            return result
                        }
                        replaceAfterFailure()
                    }
                    "pending", "" -> {
                        restarts = 0
                        _state.value = QuickConnectState.Ready(current.code)
                    }
                    "expired", "invalid" -> replaceAfterFailure()
                    "disabled", "denied" -> {
                        active = null
                        stopped = true
                        _state.value = QuickConnectState.Failed(
                            result.message?.ifEmpty { null } ?: "Quick Connect sign-in was denied.",
                        )
                    }
                    else -> _state.value = QuickConnectState.Ready(current.code)
                }
            } catch (e: ApiException) {
                when (e.status) {
                    403 -> {
                        active = null
                        stopped = true
                        _state.value = QuickConnectState.Failed(
                            e.message?.ifEmpty { null } ?: "Quick Connect sign-in was denied.",
                        )
                    }
                    400, 401, 404 -> replaceAfterFailure()
                    else -> {
                        _state.value = QuickConnectState.Ready(current.code, reconnecting = true)
                        val pause = (e.retryAfterSeconds ?: 0) * 1000L
                        if (pause > 0) waitOrRefresh(pause)
                    }
                }
            }
        }
    }

    private suspend fun replaceAfterFailure() {
        active = null
        restarts++
        if (restarts > MAX_RESTARTS) {
            stopped = true
            _state.value = QuickConnectState.Failed(
                "Quick Connect is unavailable right now. Use Refresh Quick Connect code to try again.",
            )
            return
        }
        _state.value = QuickConnectState.Loading
        waitOrRefresh(minOf(30_000L, 1_000L shl (restarts - 1)))
    }

    private fun beginBackoff(failures: Int, retryAfterSeconds: Int?): Long {
        val backoff = minOf(60_000L, 5_000L shl minOf(failures - 1, 4))
        return maxOf(backoff, (retryAfterSeconds ?: 0) * 1000L)
    }

    /** Returns true if a refresh was requested before the time ran out. */
    private suspend fun waitOrRefresh(millis: Long): Boolean =
        withTimeoutOrNull(millis) { refreshRequests.receive() } != null

    companion object {
        const val POLL_INTERVAL_MS = 2_500L
        const val MAX_RESTARTS = 5
    }
}
