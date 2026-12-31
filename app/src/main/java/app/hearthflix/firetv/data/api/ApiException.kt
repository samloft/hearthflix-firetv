package app.hearthflix.firetv.data.api

import java.io.IOException

/**
 * Any failed call to the server.
 *
 * [status] is 0 when no HTTP response arrived. [code] is the machine-readable `code` field that
 * StreamFlix puts in its error bodies, such as `pin_invalid` or `client_api_disabled`.
 */
class ApiException(
    val status: Int,
    val code: String?,
    message: String,
    val retryAfterSeconds: Int? = null,
    /** Set when a Kids profile was refused because of its bedtime. */
    val bedtime: Bedtime? = null,
    cause: Throwable? = null,
) : IOException(message, cause) {
    val isNetworkFailure: Boolean get() = status == 0
}
