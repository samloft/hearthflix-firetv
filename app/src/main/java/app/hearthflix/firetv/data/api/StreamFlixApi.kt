package app.hearthflix.firetv.data.api

import java.util.concurrent.TimeUnit
import okhttp3.WebSocketListener
import okhttp3.WebSocket
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CompletableDeferred
import app.hearthflix.firetv.data.playback.RemoteSocket
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Identifies this app to Jellyfin. Shown in the server's device list. */
data class ClientIdentity(
    val deviceId: String,
    val deviceName: String,
    val appName: String,
    val appVersion: String,
)

/**
 * The StreamFlix Custom Client API, plus the Jellyfin calls for the library, playback and signing out.
 *
 * Redirects are not followed, so a token can never be forwarded to a different host.
 */
class StreamFlixApi(
    client: OkHttpClient,
    val baseUrl: String,
    private val identity: ClientIdentity,
) {
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    /** Seerr can take half a minute to answer. */
    private val patient by lazy { http.newBuilder().readTimeout(40, TimeUnit.SECONDS).build() }
    private val base: HttpUrl = "$baseUrl/".toHttpUrl()

    suspend fun authConfig(): AuthConfigDto = get("StreamFlix/Api/v1/Auth/Config")

    suspend fun beginPair(): BeginPairDto =
        post("StreamFlix/Api/v1/Auth/DeviceCode/Begin", BeginPairRequest(clientOrigin = baseUrl))

    suspend fun pollPair(pairId: String, pollSecret: String): PollPairDto =
        post("StreamFlix/Api/v1/Auth/DeviceCode/Poll", PollPairRequest(pairId, pollSecret))

    /**
     * Starts a TV Quick Connect sign-in. Not part of the client API; the web TV page uses these calls.
     * The reply has `enabled` false when StreamFlix or Jellyfin has Quick Connect turned off.
     */
    suspend fun beginQuickConnect(): QuickConnectBeginDto =
        post("StreamFlix/Auth/QuickConnect/Begin", EmptyBody(), anonymous = true)

    suspend fun pollQuickConnect(secret: String): QuickConnectPollDto =
        post("StreamFlix/Auth/QuickConnect/Poll", QuickConnectPollRequest(secret))

    /** Signs in with a Jellyfin account. The password isn't kept. */
    suspend fun login(username: String, password: String): PollPairDto = post(
        "StreamFlix/Api/v1/Auth/Login",
        PasswordLogin(username, password, identity.deviceId, identity.deviceName, identity.appName, identity.appVersion),
    )

    suspend fun profiles(sessionToken: String): List<ProfileDto> =
        get<ProfilesDto>("StreamFlix/Api/v1/Profiles", session = sessionToken).profiles

    suspend fun activateProfile(
        sessionToken: String,
        profileId: String,
        pin: String?,
        adultPin: String?,
        exitingKidsProfileId: String?,
    ): ActivateDto = post(
        "StreamFlix/Api/v1/Profiles/$profileId/Activate",
        ActivateRequest(
            pin = pin,
            adultExitPin = adultPin,
            exitingKidsProfileId = exitingKidsProfileId,
            deviceId = identity.deviceId,
            deviceName = identity.deviceName,
            appName = identity.appName,
            appVersion = identity.appVersion,
        ),
        session = sessionToken,
    )

    /** Not part of the client API. The web app uses it to check an adult before leaving a Kids profile. */
    suspend fun verifyAdultPin(sessionToken: String, pin: String): AdultPinDto =
        post("StreamFlix/Profiles/VerifyAdultPin", AdultPinRequest(pin), session = sessionToken)

    suspend fun capabilities(accessToken: String): CapabilitiesDto =
        get("StreamFlix/Api/v1/Capabilities", jellyfin = accessToken)

    // Discovery (StreamFlix)

    suspend fun bootstrap(accessToken: String): BootstrapDto =
        get("StreamFlix/Api/v1/Discovery/Bootstrap", jellyfin = accessToken)

    /** Not part of the client API. The web app loads the same lists from here. */
    suspend fun webHub(sessionToken: String?, accessToken: String, profileId: String): HubDto =
        get(withQuery("StreamFlix/Hub/Bootstrap", "profileId" to profileId), session = sessionToken, jellyfin = accessToken)

    /** Not part of the client API, but the only source for the hero, navigation and badge settings. */
    suspend fun publicConfig(sessionToken: String?, accessToken: String?): PublicConfigDto =
        get("StreamFlix/PublicConfig", session = sessionToken, jellyfin = accessToken)

    // Preferences (StreamFlix)

    suspend fun preferences(accessToken: String): PreferencesDto =
        get<PreferencesReply>("StreamFlix/Api/v1/Profiles/Me/Preferences", jellyfin = accessToken).preferences

    /** Ignores which navigation tabs are hidden, and its reset also turns auto-skip off. */
    suspend fun savePreferences(accessToken: String, change: SavePreferences): PreferencesDto =
        post<SavePreferences, PreferencesReply>("StreamFlix/Api/v1/Profiles/Me/Preferences", change, jellyfin = accessToken).preferences

    /**
     * Not part of the client API. The web app saves its layout here, and only this call stores which
     * navigation tabs are hidden. It needs household access as well as the profile's own token.
     */
    suspend fun saveLayout(sessionToken: String?, accessToken: String, profileId: String, change: SavePreferences): ProfileUiDto =
        post<SavePreferences, LayoutReply>(
            "StreamFlix/Profiles/$profileId/UiPreferences", change, session = sessionToken, jellyfin = accessToken,
        ).profile

    // Library (Jellyfin)

    suspend fun items(accessToken: String, userId: String, vararg query: Pair<String, String>): ItemsDto =
        get(withQuery("Items", "userId" to userId, *query), jellyfin = accessToken)

    suspend fun item(accessToken: String, userId: String, id: String): MediaItem = get(
        withQuery("Items/$id", "userId" to userId, "Fields" to "Overview,Genres,MediaSources,MediaStreams,People,Studios,Taglines"),
        jellyfin = accessToken,
    )

    suspend fun similar(accessToken: String, userId: String, id: String, limit: Int): ItemsDto = get(
        withQuery("Items/$id/Similar", "userId" to userId, "Limit" to "$limit", "Fields" to CARD_FIELDS),
        jellyfin = accessToken,
    )

    /** Leaves out episodes with no file, which Jellyfin includes when "Display missing episodes" is on. */
    suspend fun episodes(accessToken: String, userId: String, seriesId: String): ItemsDto = get<ItemsDto>(
        withQuery("Shows/$seriesId/Episodes", "userId" to userId, "Fields" to "Overview,PrimaryImageAspectRatio"),
        jellyfin = accessToken,
    ).let { reply -> reply.copy(items = reply.items.filterNot { it.isMissing }) }

    suspend fun seerrRequests(accessToken: String): SeerrRequestsDto =
        decode(execute(request("StreamFlix/Api/v1/Seerr/Requests", null, accessToken).get().build(), patient), serializer())

    suspend fun seerrSearch(accessToken: String, query: String): SeerrSearchDto =
        get(withQuery("StreamFlix/Api/v1/Seerr/Search", "query" to query), jellyfin = accessToken)

    suspend fun seerrRequest(accessToken: String, wanted: NewSeerrRequest): SeerrSubmitted {
        val payload = json.encodeToString(NewSeerrRequest.serializer(), wanted).toRequestBody(JSON_TYPE)
        return decode(execute(request("StreamFlix/Api/v1/Seerr/Request", null, accessToken).post(payload).build(), patient), serializer())
    }

    /** Not part of the client API, which can make requests but not withdraw them. */
    suspend fun seerrCancel(sessionToken: String?, accessToken: String, cancel: CancelSeerrRequest): OkReply =
        post("StreamFlix/Seerr/Cancel", cancel, session = sessionToken, jellyfin = accessToken)

    // Recommendations (StreamFlix)

    suspend fun recommendations(sessionToken: String?, accessToken: String, profileId: String): RecommendationsDto =
        get(withQuery("StreamFlix/Api/v1/Recommendations", "profileId" to profileId), session = sessionToken, jellyfin = accessToken)

    suspend fun recommend(sessionToken: String?, accessToken: String, recommendation: NewRecommendation): OkReply =
        post("StreamFlix/Api/v1/Recommendations", recommendation, session = sessionToken, jellyfin = accessToken)

    suspend fun readRecommendations(sessionToken: String?, accessToken: String, read: ReadRecommendations): OkReply =
        post("StreamFlix/Api/v1/Recommendations/Read", read, session = sessionToken, jellyfin = accessToken)

    suspend fun dismissRecommendation(sessionToken: String?, accessToken: String, profileId: String, id: String) {
        val path = withQuery("StreamFlix/Api/v1/Recommendations/$id", "profileId" to profileId)
        execute(request(path, sessionToken, accessToken).delete().build())
    }

    // Household. Apart from Quick Connect, which is Jellyfin's, these are the web app's calls.

    suspend fun quickConnectEnabled(accessToken: String): Boolean = get("QuickConnect/Enabled", jellyfin = accessToken)

    suspend fun approveQuickConnect(accessToken: String, userId: String, code: String) =
        command("POST", withQuery("QuickConnect/Authorize", "code" to code, "userId" to userId), accessToken)

    suspend fun managedProfiles(sessionToken: String?, accessToken: String): ManagedProfiles =
        get("StreamFlix/PublicConfig", session = sessionToken, jellyfin = accessToken)

    suspend fun verifyPin(sessionToken: String?, accessToken: String, check: ProfilePin): OkReply =
        post("StreamFlix/Profiles/VerifyPin", check, session = sessionToken, jellyfin = accessToken)

    suspend fun saveProfile(sessionToken: String?, accessToken: String, profile: SaveProfile): ManagedProfiles =
        post("StreamFlix/Profiles/Save", profile, session = sessionToken, jellyfin = accessToken)

    suspend fun deleteProfile(sessionToken: String?, accessToken: String, id: String): ManagedProfiles =
        post("StreamFlix/Profiles/Delete", DeleteProfile(id, deleteJellyfinUser = false), session = sessionToken, jellyfin = accessToken)

    suspend fun guestPasses(sessionToken: String?, accessToken: String): GuestPassesDto =
        get("StreamFlix/GuestPasses", session = sessionToken, jellyfin = accessToken)

    suspend fun createGuestPass(sessionToken: String?, accessToken: String, pass: NewGuestPass): GuestPassCreated =
        post("StreamFlix/GuestPasses/Create", pass, session = sessionToken, jellyfin = accessToken)

    suspend fun revokeGuestPass(sessionToken: String?, accessToken: String, id: String): GuestPassesDto =
        post("StreamFlix/GuestPasses/Revoke", RevokeGuestPass(id), session = sessionToken, jellyfin = accessToken)

    suspend fun devices(sessionToken: String?, accessToken: String): DevicesDto = get(
        withQuery("StreamFlix/Devices", "currentDeviceId" to identity.deviceId), session = sessionToken, jellyfin = accessToken,
    )

    suspend fun revokeDevice(sessionToken: String?, accessToken: String, device: RevokeDevice): DeviceRevoked =
        post("StreamFlix/Devices/Revoke", device, session = sessionToken, jellyfin = accessToken)

    suspend fun revokeAllDevices(sessionToken: String?, accessToken: String) {
        post<EmptyBody, OkReply>("StreamFlix/Sessions/RevokeAll", EmptyBody(), session = sessionToken, jellyfin = accessToken)
    }

    suspend fun seerrDetails(accessToken: String, mediaType: String, tmdbId: Int): SeerrDetailsDto =
        get("StreamFlix/Api/v1/Seerr/Details/$mediaType/$tmdbId", jellyfin = accessToken)

    /** Episodes airing from yesterday onwards, in every series or only in [seriesId]. */
    suspend fun upcoming(accessToken: String, userId: String, limit: Int, seriesId: String? = null): ItemsDto = get(
        withQuery(
            "Shows/Upcoming",
            *listOfNotNull(
                "userId" to userId, "Limit" to "$limit", "Fields" to "Overview,Genres,PrimaryImageAspectRatio",
                seriesId?.let { "parentId" to it },
            ).toTypedArray(),
        ),
        jellyfin = accessToken,
    )

    /** Bonus features. Unlike most lists, this one comes back as a bare array. */
    suspend fun specialFeatures(accessToken: String, userId: String, id: String): List<MediaItem> =
        get(withQuery("Items/$id/SpecialFeatures", "userId" to userId), jellyfin = accessToken)

    /** Trailer files kept beside a title. */
    suspend fun localTrailers(accessToken: String, userId: String, id: String): List<MediaItem> =
        get(withQuery("Items/$id/LocalTrailers", "userId" to userId), jellyfin = accessToken)

    /** The second and later files of a film split across several. */
    suspend fun additionalParts(accessToken: String, userId: String, id: String): ItemsDto =
        get(withQuery("Videos/$id/AdditionalParts", "userId" to userId), jellyfin = accessToken)

    // Playlists (Jellyfin)

    suspend fun playlistItems(accessToken: String, userId: String, id: String): ItemsDto = get(
        withQuery("Playlists/$id/Items", "userId" to userId, "Fields" to "Overview,Genres,PrimaryImageAspectRatio"),
        jellyfin = accessToken,
    )

    suspend fun createPlaylist(accessToken: String, userId: String, name: String, ids: List<String>): PlaylistCreated =
        post("Playlists", NewPlaylist(name, ids, userId, "Video", isPublic = false), jellyfin = accessToken)

    suspend fun addToPlaylist(accessToken: String, userId: String, id: String, ids: List<String>) =
        command("POST", withQuery("Playlists/$id/Items", "ids" to ids.joinToString(","), "userId" to userId), accessToken)

    suspend fun movePlaylistEntry(accessToken: String, id: String, entry: String, index: Int) =
        command("POST", "Playlists/$id/Items/$entry/Move/$index", accessToken)

    suspend fun removePlaylistEntry(accessToken: String, id: String, entry: String) =
        command("DELETE", withQuery("Playlists/$id/Items", "entryIds" to entry), accessToken)

    /** Only ever used for playlists. Deleting one leaves the titles in it alone. */
    suspend fun deletePlaylist(accessToken: String, id: String) = command("DELETE", "Items/$id", accessToken)

    private suspend fun command(method: String, path: String, accessToken: String) {
        val body = if (method == "POST") ByteArray(0).toRequestBody(null) else null
        execute(request(path, null, accessToken).method(method, body).build())
    }

    suspend fun setFavorite(accessToken: String, userId: String, id: String, favorite: Boolean): UserData =
        toggle("UserFavoriteItems/$id", accessToken, userId, favorite)

    suspend fun setPlayed(accessToken: String, userId: String, id: String, played: Boolean): UserData =
        toggle("UserPlayedItems/$id", accessToken, userId, played)

    suspend fun setPosition(accessToken: String, userId: String, id: String, ticks: Long): UserData =
        post(withQuery("UserItems/$id/UserData", "userId" to userId), PositionUpdate(ticks), jellyfin = accessToken)

    suspend fun filters(accessToken: String, userId: String, vararg query: Pair<String, String>): FiltersDto =
        get(withQuery("Items/Filters", "userId" to userId, *query), jellyfin = accessToken)

    /** A list of people, genres or studios. [kind] is `Persons`, `Genres` or `Studios`. */
    suspend fun named(accessToken: String, userId: String, kind: String, vararg query: Pair<String, String>): ItemsDto =
        get(withQuery(kind, "userId" to userId, *query), jellyfin = accessToken)

    // Playback

    /** The item with everything the player shows: chapters, preview pictures and tracks. */
    suspend fun playable(accessToken: String, userId: String, id: String): MediaItem = get(
        withQuery("Items/$id", "userId" to userId, "Fields" to "Overview,MediaStreams,Chapters,Trickplay"),
        jellyfin = accessToken,
    )

    suspend fun playbackInfo(accessToken: String, id: String, request: PlaybackInfoRequest): PlaybackInfoDto =
        post("Items/$id/PlaybackInfo", request, jellyfin = accessToken)

    suspend fun reportStart(accessToken: String, report: PlaybackReport) = send("Sessions/Playing", report, accessToken)

    suspend fun reportProgress(accessToken: String, report: PlaybackReport) =
        send("Sessions/Playing/Progress", report, accessToken)

    suspend fun reportStopped(accessToken: String, report: PlaybackStop) =
        send("Sessions/Playing/Stopped", report, accessToken)

    // Remote control

    /** Tells the server that other devices may control this one. */
    suspend fun announceRemote(accessToken: String, capabilities: RemoteCapabilities) =
        send("Sessions/Capabilities/Full", capabilities, accessToken)

    /** Opens Jellyfin's session socket. The token travels in a header, which keeps it out of logs. */
    suspend fun openSocket(accessToken: String): RemoteSocket {
        val inbox = Channel<String>(Channel.UNLIMITED)
        val opened = CompletableDeferred<Unit>()
        val socket = http.newWebSocket(
            Request.Builder().url(resolve("socket")).header("Authorization", mediaBrowserHeader(accessToken)).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened.complete(Unit)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    inbox.trySend(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    inbox.close()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val status = response?.code?.takeIf { it >= 400 } ?: 0
                    opened.completeExceptionally(ApiException(status, null, "Can't connect for remote control.", cause = t))
                    inbox.close()
                }
            },
        )
        try {
            opened.await()
        } catch (e: Throwable) {
            socket.cancel()
            throw e
        }
        return object : RemoteSocket {
            override suspend fun receive(): String? = inbox.receiveCatching().getOrNull()
            override fun send(text: String) {
                socket.send(text)
            }
            override fun close() {
                if (!socket.close(1000, null)) socket.cancel()
            }
        }
    }

    suspend fun segments(accessToken: String, id: String): SegmentsDto =
        get("StreamFlix/Api/v1/Items/$id/Segments", jellyfin = accessToken)

    suspend fun trailer(accessToken: String, id: String): TrailerDto =
        get("StreamFlix/Api/v1/Items/$id/Trailer", jellyfin = accessToken)

    /** The original file, unconverted. */
    fun directPlayUrl(id: String, source: MediaSource, playSessionId: String?): String = withQuery(
        "Videos/$id/stream",
        *listOfNotNull(
            "static" to "true",
            source.id?.let { "mediaSourceId" to it },
            source.eTag?.let { "tag" to it },
            playSessionId?.let { "playSessionId" to it },
        ).toTypedArray(),
    )

    fun trickplayUrl(id: String, width: Int, sheet: Int, mediaSourceId: String): String =
        withQuery("Videos/$id/Trickplay/$width/$sheet.jpg", "mediaSourceId" to mediaSourceId)

    /** Turns a path from the server into a full address, keeping any base path. Refuses other hosts. */
    fun serverUrl(path: String): String? =
        resolve(path.trimStart('/')).takeIf { it.host == base.host && it.port == base.port }?.toString()

    /** The header that authorises media requests, which the player makes itself. */
    fun mediaHeaders(accessToken: String): Map<String, String> = mapOf("Authorization" to mediaBrowserHeader(accessToken))

    private suspend inline fun <reified B> send(path: String, body: B, accessToken: String) {
        val payload = json.encodeToString(serializer<B>(), body).toRequestBody(JSON_TYPE)
        execute(request(path, null, accessToken).post(payload).build())
    }

    private suspend fun toggle(path: String, accessToken: String, userId: String, on: Boolean): UserData {
        val request = request(withQuery(path, "userId" to userId), null, accessToken)
        val body = if (on) request.post(ByteArray(0).toRequestBody(null)) else request.delete()
        return decode(execute(body.build()), serializer())
    }

    private fun withQuery(path: String, vararg query: Pair<String, String>): String =
        resolve(path).newBuilder().apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build().toString()

    /** [kind] is an image path such as `Primary` or `Backdrop/0`. The tag changes when the artwork does. */
    fun imageUrl(id: String, kind: String, maxWidth: Int, tag: String?): String = withQuery(
        "Items/$id/Images/$kind",
        *listOfNotNull("maxWidth" to "$maxWidth", "quality" to "85", tag?.let { "tag" to it }).toTypedArray(),
    )

    /** Revokes a Jellyfin access token. This is a standard Jellyfin endpoint, not a StreamFlix one. */
    suspend fun revokeJellyfinToken(accessToken: String) {
        val request = Request.Builder()
            .url(resolve("Sessions/Logout"))
            .header("Authorization", mediaBrowserHeader(accessToken))
            .post(ByteArray(0).toRequestBody(null))
            .build()
        execute(request)
    }

    fun avatarUrl(profile: ProfileDto): String? {
        if (!profile.useCustomAvatarImage) return null
        return resolve("StreamFlix/Profiles/${profile.id}/Avatar").newBuilder().apply {
            profile.avatarToken?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("t", it) }
            // The tag only changes the cache key, so a new photo replaces the old one.
            profile.avatarImageTag?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("v", it) }
        }.build().toString()
    }

    private suspend inline fun <reified T> get(
        path: String,
        session: String? = null,
        jellyfin: String? = null,
    ): T = decode(execute(request(path, session, jellyfin).get().build()), serializer())

    private suspend inline fun <reified B, reified T> post(
        path: String,
        body: B,
        session: String? = null,
        jellyfin: String? = null,
        anonymous: Boolean = false,
    ): T {
        val payload = json.encodeToString(serializer<B>(), body).toRequestBody(JSON_TYPE)
        return decode(execute(request(path, session, jellyfin, anonymous).post(payload).build()), serializer())
    }

    private fun request(path: String, session: String?, jellyfin: String?, anonymous: Boolean = false): Request.Builder =
        Request.Builder().url(resolve(path)).header("Accept", "application/json").apply {
            session?.let { header("X-StreamFlix-Session", it) }
            when {
                jellyfin != null -> header("Authorization", mediaBrowserHeader(jellyfin))
                anonymous -> header("Authorization", mediaBrowserHeader(""))
            }
        }

    private fun resolve(path: String): HttpUrl =
        requireNotNull(base.resolve(path)) { "Invalid API path: $path" }

    private fun mediaBrowserHeader(token: String): String {
        fun clean(value: String) = value.filter { it.code in 32..126 && it != '"' }
        val header = "MediaBrowser Client=\"${clean(identity.appName)}\", " +
            "Device=\"${clean(identity.deviceName)}\", " +
            "DeviceId=\"${clean(identity.deviceId)}\", " +
            "Version=\"${clean(identity.appVersion)}\""
        return if (token.isEmpty()) header else "$header, Token=\"${clean(token)}\""
    }

    private suspend fun execute(request: Request, client: OkHttpClient = http): String = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).await().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) throw failure(response, text)
                text
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw ApiException(0, null, "Can't reach the server.", cause = e)
        }
    }

    private fun failure(response: Response, text: String): ApiException {
        val error = runCatching { json.decodeFromString<ErrorDto>(text) }.getOrNull()
        val retryAfter = error?.retryAfterSeconds ?: response.header("Retry-After")?.toIntOrNull()
        val message = error?.message ?: "The server returned an error (HTTP ${response.code})."
        val bedtime = if (error?.code == "bedtime_locked") Bedtime(error.bedtimeStart.orEmpty(), error.bedtimeEnd.orEmpty()) else null
        return ApiException(response.code, error?.code, message, retryAfter, bedtime)
    }

    private suspend fun <T> decode(text: String, serializer: KSerializer<T>): T =
        withContext(Dispatchers.Default) {
            try {
                json.decodeFromString(serializer, text)
            } catch (e: SerializationException) {
                throw ApiException(200, "unexpected_response", "The server sent a response this app doesn't understand.", cause = e)
            }
        }

    companion object {
        const val CARD_FIELDS = "Overview,Genres,PrimaryImageAspectRatio,DateCreated,ChildCount,MediaStreams"
        private val JSON_TYPE = "application/json".toMediaType()

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
        }
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { _, late, _ -> late.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
    })
}
