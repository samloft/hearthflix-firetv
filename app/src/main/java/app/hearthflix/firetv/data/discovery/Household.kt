package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.CancelSeerrRequest
import app.hearthflix.firetv.data.api.CapabilitiesDto
import app.hearthflix.firetv.data.api.DeviceDto
import app.hearthflix.firetv.data.api.GuestPass
import app.hearthflix.firetv.data.api.GuestPassesDto
import app.hearthflix.firetv.data.api.GuestProfile
import app.hearthflix.firetv.data.api.ManagedProfile
import app.hearthflix.firetv.data.api.ManagedProfiles
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.NewGuestPass
import app.hearthflix.firetv.data.api.NewRecommendation
import app.hearthflix.firetv.data.api.NewSeerrRequest
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.api.ProfilePin
import app.hearthflix.firetv.data.api.PublicConfigDto
import app.hearthflix.firetv.data.api.ReadRecommendations
import app.hearthflix.firetv.data.api.Recommendation
import app.hearthflix.firetv.data.api.RevokeDevice
import app.hearthflix.firetv.data.api.SaveProfile
import app.hearthflix.firetv.data.api.SeerrDetailsDto
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.SeerrSeason
import app.hearthflix.firetv.data.api.SeerrServer
import app.hearthflix.firetv.data.api.SeerrSubmitted
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.normaliseId
import app.hearthflix.firetv.data.api.parseIsoMillis
import app.hearthflix.firetv.data.auth.Session

// What members of a household do for and with each other. Rules and wording are ported from StreamFlix 1.0.3
// (GPL-3.0): 05-profile-picker-and-editor.js, 06a-header-brand-and-account-menu.js, 08b-search-and-hub-cards.js,
// 12-guest-passes-seerr-and-devices.js and 12e-discovery-social-and-downloads.js.

/** Which household features the open profile may use. The server checks each of them again. */
data class HouseholdAccess(
    val admin: Boolean = false,
    /** Receiving recommendations. */
    val recommendations: Boolean = false,
    /** Who this profile can recommend titles to. Empty when it can't. */
    val recipients: List<ProfileDto> = emptyList(),
    val notifications: Boolean = false,
    val stats: Boolean = false,
    val seerr: Boolean = false,
    val quickConnect: Boolean = false,
    val profiles: Boolean = false,
    val guestPasses: Boolean = false,
    val devices: Boolean = false,
) {
    companion object {
        fun of(profileId: String, kids: Boolean, config: PublicConfigDto, capabilities: CapabilitiesDto): HouseholdAccess {
            val me = config.profiles.firstOrNull { it.id == profileId }
            val adult = !kids && !config.isGuestPass
            val admin = adult && capabilities.user.isAdmin
            val recommendations = capabilities.scopes.profileSync && !config.isGuestPass
            val others = if (!recommendations || !adult || me == null || me.isExternalUser) emptyList() else
                config.profiles.filter { it.id.isNotEmpty() && it.id != profileId && !it.isExternalUser }.map {
                    ProfileDto(id = it.id, name = it.name, avatarEmoji = it.avatarEmoji, avatarColorHex = it.avatarColorHex, isKids = it.isKids)
                }
            return HouseholdAccess(
                admin = admin,
                recommendations = recommendations,
                recipients = others,
                notifications = adult,
                stats = adult,
                seerr = capabilities.scopes.seerr && (!kids || config.seerrAllowKids) && (admin || (me?.seerrRequestQuota ?: 0) >= 0),
                quickConnect = adult,
                profiles = adult && me != null,
                guestPasses = adult && config.enableGuestPasses && (admin || me?.canManageGuestPasses == true),
                devices = admin,
            )
        }
    }
}

/** Household calls for one signed-in profile. */
class Household(private val api: StreamFlixApi, session: Session) {
    private val profile = requireNotNull(session.active) { "A profile must be active" }
    private val token = profile.accessToken
    private val house = session.household?.token

    val profileId: String get() = profile.id
    val profileName: String get() = profile.name

    suspend fun access(config: PublicConfigDto): HouseholdAccess = try {
        HouseholdAccess.of(profile.id, profile.isKids, config, api.capabilities(token))
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        HouseholdAccess()
    }

    // Recommendations

    suspend fun recommendations(): List<Recommendation> =
        api.recommendations(house, token, profile.id).recommendations.filter { it.id.isNotEmpty() && it.itemId.isNotEmpty() }

    suspend fun recommend(itemId: String, to: String, note: String) {
        api.recommend(house, token, NewRecommendation(profile.id, to, itemId, note.trim().take(MAX_NOTE)))
    }

    /** Marks one recommendation as read, or all of them. */
    suspend fun markRead(id: String? = null) {
        api.readRecommendations(house, token, ReadRecommendations(profile.id, id, markAll = if (id == null) true else null))
    }

    suspend fun dismiss(id: String) = api.dismissRecommendation(house, token, profile.id, id)

    // Watch stats

    /** Everything this profile has finished, newest first. */
    suspend fun history(): List<MediaItem> {
        val all = mutableListOf<MediaItem>()
        while (true) {
            val page = api.items(
                token, profile.userId,
                "Filters" to "IsPlayed", "Recursive" to "true", "IncludeItemTypes" to "Movie,Episode",
                "Fields" to "Genres,People", "SortBy" to "DatePlayed", "SortOrder" to "Descending",
                "StartIndex" to "${all.size}", "Limit" to "500",
            )
            // Only the first few names count, and a long history is heavy for a small device.
            all += page.items.map { it.copy(people = it.people.take(6)) }
            if (page.items.isEmpty() || all.size >= page.total) return all
        }
    }

    // Seerr

    suspend fun seerrSearch(query: String): List<SeerrRequestDto> =
        if (query.trim().length < 2) emptyList() else api.seerrSearch(token, query.trim()).results

    suspend fun seerrRequests(): List<SeerrRequestDto> = api.seerrRequests(token).requests

    suspend fun seerrDetails(title: SeerrRequestDto): SeerrDetailsDto =
        api.seerrDetails(token, if (title.isTv) "tv" else "movie", title.tmdbId)

    suspend fun request(wanted: NewSeerrRequest): SeerrSubmitted {
        val reply = api.seerrRequest(token, wanted)
        if (!reply.ok) throw ApiException(200, "seerr_request_failed", reply.message.ifEmpty { "Seerr didn't accept the request." })
        return reply
    }

    suspend fun cancelRequest(id: Int): String = web {
        val reply = api.seerrCancel(house, token, CancelSeerrRequest(id, profile.id))
        if (!reply.ok) throw ApiException(200, "seerr_cancel_failed", reply.message.ifEmpty { "Could not cancel request in Seerr." })
        reply.message.ifEmpty { "Request cancelled." }
    }

    // Quick Connect

    suspend fun quickConnectEnabled(): Boolean = try {
        api.quickConnectEnabled(token)
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        true
    }

    /** Signs in the device showing [code] as this profile. */
    suspend fun approve(code: String) = try {
        api.approveQuickConnect(token, profile.userId, code)
    } catch (e: ApiException) {
        throw when (e.status) {
            400, 404 -> ApiException(e.status, e.code, "That code wasn't found or has expired.", cause = e)
            // Jellyfin answers 401 when Quick Connect is off. This profile is still signed in.
            401, 403 -> ApiException(403, e.code, "Quick Connect isn't available on this server.", cause = e)
            else -> e
        }
    }

    // Profiles

    suspend fun profiles(): ManagedProfiles = web { api.managedProfiles(house, token) }.let { found ->
        if (found.isAdmin) found else found.copy(profiles = found.profiles.filter { it.id == profile.id && !it.isAdmin && !it.isOwner && !it.isKids })
    }

    suspend fun checkPin(id: String, pin: String) {
        web { api.verifyPin(house, token, ProfilePin(id, pin)) }
    }

    suspend fun saveProfile(change: SaveProfile) {
        web { api.saveProfile(house, token, change) }
    }

    suspend fun deleteProfile(id: String) {
        web { api.deleteProfile(house, token, id) }
    }

    fun avatarUrl(profile: ManagedProfile): String? = api.avatarUrl(profile.shown())

    // Guest passes and devices

    suspend fun guestPasses(): GuestPassesDto = web { api.guestPasses(house, token) }

    suspend fun createGuestPass(pass: NewGuestPass): GuestPass = web {
        val made = api.createGuestPass(house, token, pass)
        made.pass.copy(code = made.code.ifEmpty { made.pass.code }, shareUrl = made.shareUrl.ifEmpty { made.pass.shareUrl })
    }

    suspend fun revokeGuestPass(id: String): List<GuestPass> = web { api.revokeGuestPass(house, token, id).passes }

    suspend fun devices(): List<DeviceDto> = web { api.devices(house, token).devices }

    /** True when the device signed out was this one. */
    suspend fun revokeDevice(device: DeviceDto): Boolean =
        web { api.revokeDevice(house, token, RevokeDevice(device.deviceId, device.userId)).wasCurrentDevice } || device.isCurrentDevice

    suspend fun revokeAllDevices() = web { api.revokeAllDevices(house, token) }

    /** The web app's calls answer 401 when the household sign-in is missing, which leaves the profile signed in. */
    private inline fun <T> web(call: () -> T): T = try {
        call()
    } catch (e: ApiException) {
        if (e.status == 401 && e.code == "google_required") {
            throw ApiException(403, e.code, "This needs a household sign-in. Switch profile or sign in again.", cause = e)
        }
        throw e
    }
}

// Recommendations and notifications

const val MAX_NOTE = 180

private val RECOMMENDABLE = setOf("Movie", "Series", "Season", "Episode", "Video")

val MediaItem.canBeRecommended get() = type in RECOMMENDABLE && !isMissing

val Recommendation.sender get() = fromProfileName.ifEmpty { "Household" }
val Recommendation.senderFace get() = ProfileDto(id = "", avatarEmoji = fromAvatarEmoji, avatarColorHex = fromAvatarColorHex)
val Recommendation.item get() = MediaItem(id = itemId, name = itemName, type = itemType)
val Recommendation.poster get() = ImageRef(itemId, "Primary", null)

enum class NoticeKind { Recommendation, Arrival }

data class Notice(
    val key: String,
    val kind: NoticeKind,
    val title: String,
    val text: String,
    val time: Long,
    val unread: Boolean,
    val recommendation: Recommendation? = null,
    val item: MediaItem? = null,
    val request: SeerrRequestDto? = null,
)

/** Where this device remembers which arrivals have been seen. */
interface SeenNotices {
    var seen: List<String>
}

class MemorySeenNotices(override var seen: List<String> = emptyList()) : SeenNotices

/** The newest entries are kept. Anything older has long left the list. */
fun rememberSeen(seen: List<String>, keys: Collection<String>): List<String> = (seen.filter { it !in keys } + keys).takeLast(300)

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/** Titles added in the last week. */
fun recentArrivals(items: List<MediaItem>, now: Long): List<MediaItem> =
    items.distinctBy { it.key }.filter { it.createdAt >= now - 7 * DAY }.sortedByDescending { it.createdAt }.take(12)

fun readyRequests(requests: List<SeerrRequestDto>): List<SeerrRequestDto> = requests.filter {
    it.mediaStatus == 5 || it.mediaStatus == 4 || it.statusLabel.contains("available", ignoreCase = true) &&
        !it.statusLabel.contains("unavailable", ignoreCase = true)
}.take(12)

/** Unread first, then newest first. */
fun notices(
    recommendations: List<Recommendation>,
    arrivals: List<MediaItem>,
    ready: List<SeerrRequestDto>,
    seen: Set<String>,
): List<Notice> = buildList {
    recommendations.forEach {
        add(
            Notice(
                "rec:${it.id}", NoticeKind.Recommendation, "${it.sender} recommended ${it.itemName.ifEmpty { "a title" }}",
                it.note.ifEmpty { "Select to open details" }, parseIsoMillis(it.createdAtUtc), !it.read, recommendation = it,
            ),
        )
    }
    ready.forEach {
        val key = "seerr:${if (it.requestId > 0) it.requestId else it.tmdbId}"
        add(
            Notice(
                key, NoticeKind.Arrival, "Ready to Watch: ${it.title.ifEmpty { "Requested Title" }}",
                "Your Seerr request is now available in your library.", parseIsoMillis(it.createdAt), key !in seen, request = it,
            ),
        )
    }
    arrivals.forEach {
        val key = "new:${it.key}"
        val about = listOfNotNull(if (it.isSeries) "Series" else "Movie", it.year?.toString()).joinToString(" · ")
        add(Notice(key, NoticeKind.Arrival, "Newly Added: ${it.name.ifEmpty { "Title" }}", about, it.createdAt, key !in seen, item = it))
    }
}.sortedWith(compareByDescending<Notice> { it.unread }.thenByDescending { it.time })

// Seerr

/** Seerr's media status. 7 means deleted, which can be requested again. */
fun seerrStatus(raw: Int): Int = if (raw == 7 || raw <= 0) 1 else raw

enum class Tone { Plain, Waiting, Working, Ready, Failed }

data class StatusPill(val text: String, val tone: Tone)

fun seerrPill(raw: Int, label: String = "", progress: Int? = null): StatusPill {
    val status = seerrStatus(raw)
    val custom = label.trim()
    val downloading = progress != null || custom.startsWith("downloading", ignoreCase = true)
    return when {
        downloading && (status == 2 || status == 3) ->
            StatusPill(custom.ifEmpty { if ((progress ?: 0) > 0) "Downloading · $progress%" else "Downloading" }, Tone.Working)
        status == 5 -> StatusPill(custom.ifEmpty { "In Library" }, Tone.Ready)
        status == 4 -> StatusPill(custom.ifEmpty { "Partially Available" }, Tone.Ready)
        status == 3 -> StatusPill(custom.ifEmpty { "Processing" }, Tone.Working)
        status == 2 -> StatusPill(custom.ifEmpty { "Requested" }, Tone.Waiting)
        status == 6 -> StatusPill("Unavailable", Tone.Failed)
        else -> StatusPill(custom.ifEmpty { "Available to Request" }, Tone.Plain)
    }
}

val SeerrRequestDto.trackerPill: StatusPill
    get() {
        fun pill(fallback: String, tone: Tone) = StatusPill(statusLabel.ifEmpty { fallback }, tone)
        return when (statusKey.lowercase()) {
            "downloading" -> pill("Downloading", Tone.Working)
            "available" -> pill("Available", Tone.Ready)
            "partial" -> pill("Partially Available", Tone.Ready)
            "declined" -> pill("Declined", Tone.Failed)
            "failed" -> pill("Failed", Tone.Failed)
            "processing", "approved" -> pill("Processing", Tone.Working)
            else -> pill("Pending Approval", Tone.Waiting)
        }
    }

val SeerrRequestDto.cancellable get() = requestId > 0 && canCancel && statusKey.equals("pending", ignoreCase = true)

/** The library's ID for this title, once it has arrived. */
fun libraryId(id: String?): String? = id?.trim()?.takeIf { it.length == 32 && it.all { c -> c.isLetterOrDigit() } }

enum class RequestFilter(val label: String, private val keys: Set<String>?) {
    All("All", null),
    Active("In Progress", setOf("pending", "approved", "processing", "downloading")),
    Available("Available", setOf("available", "partial"));

    fun apply(requests: List<SeerrRequestDto>) = if (keys == null) requests else requests.filter { it.statusKey.lowercase() in keys }
}

/** Leaves out what the library already has. Partly available series stay, so more seasons can be asked for. */
fun requestable(found: List<SeerrRequestDto>, library: List<MediaItem>): List<SeerrRequestDto> {
    val ids = library.mapTo(HashSet()) { it.key }
    val titles = library.mapTo(HashSet()) { "${it.name.trim().lowercase()}|${it.year ?: ""}" }
    val films = library.filter { it.isMovie }.mapTo(HashSet()) { it.name.trim().lowercase() }
    return found.filter {
        val status = seerrStatus(it.mediaStatus)
        val name = it.title.trim().lowercase()
        when {
            it.tmdbId <= 0 || name.isEmpty() -> false
            it.isTv && status == 4 -> true
            status == 5 || status == 6 -> false
            !it.jellyfinMediaId.isNullOrEmpty() && normaliseId(it.jellyfinMediaId) in ids -> false
            "$name|${it.year}" in titles -> false
            else -> !(!it.isTv && it.year.isEmpty() && name in films)
        }
    }.distinctBy { it.requestKey }
}

val SeerrSeason.requestable get() = seasonNumber > 0 && seerrStatus(status).let { it == 1 || it == 4 }

/** A request being put together. */
data class SeerrDraft(
    val title: SeerrRequestDto,
    val details: SeerrDetailsDto,
    val admin: Boolean = false,
    val serverId: Int? = (details.servers.firstOrNull { it.isDefault && !it.is4k }
        ?: details.servers.firstOrNull { it.isDefault } ?: details.servers.firstOrNull())?.id,
    val seasons: Set<Int> = defaultSeasons(details),
) {
    val server: SeerrServer? get() = details.servers.firstOrNull { it.id == serverId }
    private val uhd get() = server?.is4k == true
    val status get() = seerrStatus(if (uhd) details.mediaStatus4k else details.mediaStatus)
    val open: List<Int> get() = details.seasons.filter { it.requestable }.map { it.seasonNumber }
    val canChooseSeasons get() = details.partialRequestsEnabled
    val canChooseServer get() = admin && details.servers.size > 1
    private val bySeason get() = title.isTv && details.seasons.isNotEmpty()

    val pill: StatusPill
        get() = seerrPill(status, if (uhd) (if (status == 1) "4K Available to Request" else "") else details.statusLabel, details.downloadProgress)

    val offersRequest: Boolean
        get() = when {
            !title.isTv -> status == 1
            bySeason -> open.isNotEmpty()
            else -> status == 1 || status == 4
        }
    val canSubmit get() = offersRequest && (!bySeason || seasons.isNotEmpty())

    val submitLabel: String
        get() {
            val quality = if (uhd) " 4K" else ""
            return when {
                !title.isTv -> "Request$quality Movie"
                !bySeason -> "Request$quality Series"
                seasons.isEmpty() -> "Select Seasons"
                else -> "Request ${seasons.size}$quality Season${if (seasons.size == 1) "" else "s"}"
            }
        }

    val canCancel: Boolean
        get() = (details.activeRequestId ?: 0) > 0 && (admin || title.canCancel) &&
            (status == 2 || title.statusLabel.startsWith("pending", ignoreCase = true))

    fun toggle(season: Int): SeerrDraft = if (!canChooseSeasons || season !in open) this
    else copy(seasons = if (season in seasons) seasons - season else seasons + season)

    fun toggleAll(): SeerrDraft = if (!canChooseSeasons) this
    else copy(seasons = if (seasons.size == open.size) emptySet() else open.toSet())

    fun request() = NewSeerrRequest(
        tmdbId = title.tmdbId,
        mediaType = if (title.isTv) "tv" else "movie",
        seasons = if (title.isTv) seasons.sorted() else null,
        is4k = server?.is4k,
        serverId = server?.id?.takeIf { details.servers.size > 1 },
    )
}

/** Every season that has started airing, or all of them when Seerr only takes whole series. */
private fun defaultSeasons(details: SeerrDetailsDto): Set<Int> {
    val open = details.seasons.filter { it.requestable }
    val aired = open.filter { it.episodeCount > 0 }
    return (if (!details.partialRequestsEnabled || aired.isEmpty()) open else aired).map { it.seasonNumber }.toSet()
}

// Profiles

val AVATAR_COLORS = listOf(
    "#E50914", "#1E88E5", "#43A047", "#FB8C00", "#8E24AA", "#00ACC1", "#D81B60",
    "#3949AB", "#00897B", "#F4511E", "#5E35B1", "#EC407A", "#26A69A", "#546E7A",
)

val AVATAR_GROUPS: List<Pair<String, List<String>>> = listOf(
    "Classic" to "👑 🎬 🍿 🦊 🐼 🚀 🎮 🎧 ⚡ 🔥 🦁 🦄 🐉 🌟 🕶️ 🛸",
    "Animals" to "🐺 🐯 🐻 🐨 🦉 🦅 🦈 🐙 🦋 🐧 🦖 🐈 🐕 🦦 🦩 🐝",
    "Sci-Fi & Fantasy" to "🧙 🧛 🧜 🧝 🤖 👾 👻 🎭 🔮 ⚔️ 🛡️ 🪐 ☄️ 🌙 ❄️ 🌈",
    "Fun & Food" to "🍕 🍔 🌮 🍣 🍩 🍦 ☕ 🧋 🎸 🎹 🎨 🏀 ⚽ 🏎️ 🛹 🏆",
).map { (name, icons) -> name to icons.split(" ") }

/** StreamFlix's maturity levels, as stored and as shown. */
val MATURITY_LEVELS = listOf(
    "TV-MA / R (All Maturity Levels)" to "All Maturity Levels (TV-MA / R / NC-17)",
    "Teens (TV-14 / PG-13)" to "Teens & Older (TV-14 / PG-13)",
    "Older Kids (TV-Y7 / PG)" to "Older Kids (TV-Y7 / PG)",
    "Little Kids (TV-Y / G)" to "Little Kids (TV-Y / G)",
)

fun maturityLabel(value: String) = MATURITY_LEVELS.firstOrNull { it.first == value }?.second ?: value.ifEmpty { MATURITY_LEVELS[0].second }

/** Half hours through the day, plus [current] if it falls between them. */
fun bedtimeChoices(current: String): List<String> =
    ((0 until 48).map { "%02d:%02d".format(java.util.Locale.US, it / 2, it % 2 * 30) } + listOf(current).filter { it.isNotEmpty() })
        .distinct().sorted()

/** A profile being edited. An empty [original] ID means a new one. */
data class ProfileDraft(
    val original: ManagedProfile,
    val name: String = original.name,
    val emoji: String = original.avatarEmoji.ifEmpty { "🎬" },
    val color: String = original.avatarColorHex.ifEmpty { AVATAR_COLORS[0] },
    val dropPhoto: Boolean = false,
    val kids: Boolean = original.isKids,
    val exitPin: Boolean = if (original.isKids) original.kidsExitPinRequired else true,
    val maturity: String = original.maturityRating.ifEmpty { MATURITY_LEVELS[if (original.isKids) 2 else 0].first },
    val bedtimeStart: String = original.bedtimeStart,
    val bedtimeEnd: String = original.bedtimeEnd,
    /** A new PIN, [SaveProfile.CLEAR_PIN], or null to leave it. */
    val pin: String? = null,
) {
    val isNew get() = original.id.isEmpty()
    val hasPin get() = if (pin == null) original.hasPin else pin != SaveProfile.CLEAR_PIN
    val hasPhoto get() = original.useCustomAvatarImage && !dropPhoto
    val hasBedtime get() = bedtimeStart.isNotEmpty() && bedtimeEnd.isNotEmpty()
    val changed get() = this != ProfileDraft(original)

    /** StreamFlix signs out the profile's other devices after changes like these. */
    val signsOutOthers get() = !isNew && (pin != null || kids != original.isKids)

    /** An administrator's profile can't be a Kids one. */
    val canBeKids get() = !original.isAdmin && !original.isOwner

    val face get() = original.shown().copy(name = name, avatarEmoji = emoji, avatarColorHex = color, useCustomAvatarImage = hasPhoto)

    fun withEmoji(icon: String) = copy(emoji = icon, dropPhoto = original.useCustomAvatarImage)

    fun withKids(on: Boolean) = copy(
        kids = on,
        maturity = when {
            on == original.isKids && original.maturityRating.isNotEmpty() -> original.maturityRating
            on -> MATURITY_LEVELS[2].first
            else -> MATURITY_LEVELS[0].first
        },
    )

    fun withBedtime(start: String, end: String) = copy(bedtimeStart = start, bedtimeEnd = end)

    val problem: String?
        get() = when {
            name.isBlank() -> "Give the profile a name."
            name.trim().length > 40 -> "Profile names can be at most 40 characters."
            kids && bedtimeStart.isNotEmpty() && bedtimeStart == bedtimeEnd -> "Bedtime has to start and end at different times."
            else -> null
        }

    fun request(admin: Boolean, currentPin: String?): SaveProfile {
        val manages = admin && kids
        return SaveProfile(
            id = original.id,
            name = name.trim(),
            avatarColorIndex = original.avatarColorIndex,
            avatarIconIndex = original.avatarIconIndex,
            avatarEmoji = emoji,
            avatarColorHex = color,
            isKids = if (admin) kids else original.isKids,
            autoplayNextEpisode = original.autoplayNextEpisode,
            autoplayPreviews = original.autoplayPreviews,
            maturityRating = if (admin) maturity else null,
            kidsExitPinRequired = if (manages) exitPin else null,
            bedtimeStart = if (manages) bedtimeStart else null,
            bedtimeEnd = if (manages) bedtimeEnd else null,
            pin = pin,
            currentPin = currentPin,
            clearCustomAvatar = if (dropPhoto) true else null,
            // Left out, the server would put a hidden profile back on the picker.
            showInHouseholdPicker = if (admin && !isNew) original.showInHouseholdPicker else null,
            jellyfinUserId = if (isNew) SaveProfile.NEW_ACCOUNT else null,
            jellyfinUsername = if (isNew) name.trim() else null,
        )
    }
}

fun newProfile(existing: Int) = ProfileDraft(ManagedProfile(avatarEmoji = "🎬", avatarColorHex = AVATAR_COLORS[existing % AVATAR_COLORS.size]))

// Guest passes and devices

const val AUTO_GUEST = "auto_guest"

val PASS_DURATIONS = listOf(
    4 to "4 hours", 12 to "12 hours", 24 to "24 hours", 48 to "48 hours", 72 to "3 days", 168 to "7 days", 336 to "14 days", 720 to "30 days",
)
val PASS_DEVICES = listOf(1, 2, 3, 5, 10, 0).map { it to if (it == 0) "Unlimited" else if (it == 1) "1 device" else "$it devices" }

/** The profiles a pass can open, the suggested one first. */
fun GuestPassesDto.choices(): List<Pair<String, String>> {
    val listed = eligibleProfiles.sortedByDescending { it.id == defaultGuestProfileId }.map { it.id to it.label }
    val hasDefault = eligibleProfiles.any { it.id == defaultGuestProfileId }
    return if (canUseAutoGuest && !hasDefault) listOf(AUTO_GUEST to "🎟️ Guest (External — Auto)") + listed else listed
}

private val GuestProfile.label
    get() = listOf(avatarEmoji, name).filter { it.isNotEmpty() }.joinToString(" ") +
        if (isKids) " (Kids)" else if (isExternalUser) " (External)" else ""

val GuestPass.pill: StatusPill
    get() = when (status) {
        "active" -> StatusPill("Active", Tone.Ready)
        "expired" -> StatusPill("Expired", Tone.Plain)
        "exhausted" -> StatusPill("Max Devices", Tone.Waiting)
        else -> StatusPill("Revoked", Tone.Failed)
    }

val GuestPass.devices get() = if (maxRedemptions > 0) "Devices: $redemptionCount / $maxRedemptions" else "Devices: $redemptionCount (unlimited)"
val GuestPass.shareable get() = status == "active" && shareUrl.isNotEmpty()

val DeviceDto.owner: String
    get() = (if (isGuestPass) guestPassLabel else null)?.ifEmpty { null } ?: profileName?.ifEmpty { null } ?: jellyfinUsername

val DeviceDto.app get() = listOf(appName, appVersion).filter { it.isNotEmpty() }.joinToString(" ")

val DeviceDto.face: ProfileDto?
    get() = profileEmoji?.ifEmpty { null }?.let { ProfileDto(id = "", avatarEmoji = it, avatarColorHex = profileColorHex) }

private fun span(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 60 -> "${maxOf(1, minutes)}m"
        minutes < 48 * 60 -> "${minutes / 60}h"
        else -> "${minutes / (24 * 60)}d"
    }
}

/** "5m ago", or an empty string for an unknown time. */
fun ago(time: String, now: Long = System.currentTimeMillis()): String {
    val at = parseIsoMillis(time)
    return when {
        at == 0L -> ""
        now - at < 60_000 -> "just now"
        else -> "${span(now - at)} ago"
    }
}

fun expiry(time: String, now: Long = System.currentTimeMillis()): String {
    val at = parseIsoMillis(time)
    return when {
        at == 0L -> ""
        at <= now -> "Expired"
        else -> "Expires in ${span(at - now)}"
    }
}
