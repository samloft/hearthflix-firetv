package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.BeginPairDto
import app.hearthflix.firetv.data.api.PollPairDto
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

sealed interface PairingState {
    data object Loading : PairingState

    /** [reconnecting] is true while polls are failing but the code is still worth showing. */
    data class Ready(val code: String, val pairUrl: String, val reconnecting: Boolean = false) : PairingState

    data class Failed(val message: String) : PairingState
}

/**
 * Shows a QR code and waits for it to be approved, using the same rules as the StreamFlix web app:
 * poll every two seconds, and replace the code when it is refused or runs out.
 */
class PairingController(
    private val begin: suspend () -> BeginPairDto,
    private val poll: suspend (pairId: String, pollSecret: String) -> PollPairDto,
    /** Must be monotonic. TV clocks are often wrong, so the server's `expiresAt` isn't compared. */
    private val nowMillis: () -> Long,
) {
    private val _state = MutableStateFlow<PairingState>(PairingState.Loading)
    val state: StateFlow<PairingState> = _state.asStateFlow()

    private class ActivePair(val dto: BeginPairDto, val startedAt: Long)

    private var pair: ActivePair? = null
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    fun refresh() {
        refreshRequests.trySend(Unit)
    }

    /**
     * Runs until a phone approves the code. Safe to cancel and call again: a code that is still valid
     * is kept, so leaving the app briefly doesn't change what is on screen.
     */
    suspend fun awaitApproval(): PollPairDto {
        var beginFailures = 0
        while (true) {
            val current = pair?.takeIf { nowMillis() - it.startedAt < PAIR_LIFETIME_MS }
            if (current == null) {
                pair = null
                _state.value = PairingState.Loading
                try {
                    val dto = begin()
                    pair = ActivePair(dto, nowMillis())
                    beginFailures = 0
                    _state.value = PairingState.Ready(dto.code, dto.pairUrl)
                } catch (e: ApiException) {
                    beginFailures++
                    _state.value = PairingState.Failed(e.message.orEmpty())
                    val backoff = minOf(60_000L, 5_000L shl minOf(beginFailures - 1, 4))
                    waitOrRefresh(maxOf(backoff, (e.retryAfterSeconds ?: 0) * 1000L))
                }
                continue
            }

            if (waitOrRefresh(POLL_INTERVAL_MS)) {
                pair = null
                continue
            }

            try {
                val result = poll(current.dto.pairId, current.dto.pollSecret)
                when (result.status) {
                    "complete" -> {
                        pair = null
                        // A code can only be redeemed once, so a completed reply without a token is unusable.
                        if (result.verified && !result.sessionToken.isNullOrEmpty()) return result
                    }
                    "expired", "invalid" -> pair = null
                    else -> _state.value = PairingState.Ready(current.dto.code, current.dto.pairUrl)
                }
            } catch (e: ApiException) {
                when {
                    e.status == 401 || e.status == 404 -> pair = null
                    else -> {
                        _state.value = PairingState.Ready(current.dto.code, current.dto.pairUrl, reconnecting = true)
                        val pause = (e.retryAfterSeconds ?: 0) * 1000L
                        if (pause > 0 && waitOrRefresh(pause)) pair = null
                    }
                }
            }
        }
    }

    /** Returns true if a refresh was requested before the time ran out. */
    private suspend fun waitOrRefresh(millis: Long): Boolean =
        withTimeoutOrNull(millis) { refreshRequests.receive() } != null

    companion object {
        const val POLL_INTERVAL_MS = 2_000L

        /** `StreamFlixTvPairService` keeps a pair for five minutes. */
        const val PAIR_LIFETIME_MS = 5 * 60_000L
    }
}
