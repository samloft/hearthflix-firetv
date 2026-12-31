package app.hearthflix.firetv.core

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Turns what someone types with a TV remote into a usable Jellyfin base URL. */
object ServerAddress {
    private const val JELLYFIN_HTTP_PORT = 8096

    /** Returns a base URL without a trailing slash, or null if the text is not a valid address. */
    fun normalise(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null

        val hasScheme = text.contains("://")
        val url = (if (hasScheme) text else "http://$text").toHttpUrlOrNull() ?: return null

        val builder = url.newBuilder().query(null).fragment(null).username("").password("")
        if (!hasScheme && !hasExplicitPort(text)) builder.port(JELLYFIN_HTTP_PORT)

        // People often paste the browser address, which ends in /web/ or /web/index.html.
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        val webIndex = segments.indexOf("web")
        val kept = if (webIndex >= 0) segments.take(webIndex) else segments
        builder.encodedPath("/")
        kept.forEach { builder.addPathSegment(it) }

        return builder.build().toString().trimEnd('/')
    }

    private fun hasExplicitPort(text: String): Boolean =
        text.substringBefore('/').substringAfterLast(']').contains(':')
}
