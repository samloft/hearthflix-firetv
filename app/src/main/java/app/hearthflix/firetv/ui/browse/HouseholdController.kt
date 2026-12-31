package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.data.discovery.SeerrDraft
import app.hearthflix.firetv.data.discovery.isTv
import app.hearthflix.firetv.data.discovery.libraryId
import app.hearthflix.firetv.data.discovery.filledFrom
import app.hearthflix.firetv.data.discovery.rememberSeen
import app.hearthflix.firetv.data.discovery.item
import app.hearthflix.firetv.data.discovery.notices
import app.hearthflix.firetv.data.api.NewGuestPass
import app.hearthflix.firetv.data.discovery.watchStats
import androidx.compose.foundation.layout.size
import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.DeviceDto
import app.hearthflix.firetv.data.api.GuestPass
import app.hearthflix.firetv.data.api.GuestPassesDto
import app.hearthflix.firetv.data.api.ManagedProfile
import app.hearthflix.firetv.data.api.ManagedProfiles
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.api.Recommendation
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.discovery.Catalog
import app.hearthflix.firetv.data.discovery.HomeContent
import app.hearthflix.firetv.data.discovery.HouseholdAccess
import app.hearthflix.firetv.data.discovery.Notice
import app.hearthflix.firetv.data.discovery.ProfileDraft
import app.hearthflix.firetv.data.discovery.RequestFilter
import app.hearthflix.firetv.data.discovery.SeenNotices
import app.hearthflix.firetv.data.discovery.StatsPeriod
import app.hearthflix.firetv.data.discovery.WatchStats
import app.hearthflix.firetv.data.discovery.canBeRecommended
import app.hearthflix.firetv.data.discovery.newProfile
import app.hearthflix.firetv.data.discovery.readyRequests
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** A code being typed: a Quick Connect code or a PIN. */
data class CodePrompt(
    val busy: Boolean = false,
    val error: String? = null,
    /** Changes after each wrong code, which clears the boxes. */
    val attempt: Int = 0,
    val lockedUntil: Long = 0,
)

/** The household's windows. */
sealed interface HouseholdSheet : Sheet {
    data class Recommend(val item: MediaItem, val busy: Boolean = false, val error: String? = null) : HouseholdSheet
    data object Notifications : HouseholdSheet
    data class Stats(
        val periods: List<StatsPeriod>,
        val period: StatsPeriod = periods.first(),
        val stats: WatchStats? = null,
        val error: String? = null,
    ) : HouseholdSheet
    data class Requests(val filter: RequestFilter = RequestFilter.All, val error: String? = null, val cancelling: Int? = null) : HouseholdSheet
    data class QuickConnect(val prompt: CodePrompt = CodePrompt(), val done: Boolean = false) : HouseholdSheet
    data class Profiles(val found: ManagedProfiles? = null, val error: String? = null) : HouseholdSheet
    data class EditProfile(
        val draft: ProfileDraft,
        val admin: Boolean,
        val canDelete: Boolean,
        /** Asked for before someone who isn't an administrator edits a locked profile. */
        val check: CodePrompt? = null,
        val currentPin: String? = null,
        val saving: Boolean = false,
        val error: String? = null,
    ) : HouseholdSheet
    data class GuestPasses(
        val found: GuestPassesDto? = null,
        /** The pass whose QR code is showing. */
        val shown: GuestPass? = null,
        val busy: Boolean = false,
        val error: String? = null,
    ) : HouseholdSheet
    data class Devices(val devices: List<DeviceDto>? = null, val busy: Boolean = false, val error: String? = null) : HouseholdSheet
}

data class HouseholdState(
    val access: HouseholdAccess = HouseholdAccess(),
    val recommendations: List<Recommendation> = emptyList(),
    /** Null until Seerr has answered. */
    val requests: List<SeerrRequestDto>? = null,
    val notices: List<Notice> = emptyList(),
) {
    val unread get() = recommendations.filter { !it.read }
    val unreadNotices get() = notices.count { it.unread }
}

/** Recommendations, notifications, stats, requests, profiles, guest passes and devices for one profile. */
class HouseholdController(
    private val catalog: Catalog,
    private val browse: () -> BrowseState,
    private val show: (Sheet?) -> Unit,
    private val attempt: ((ApiException) -> Unit, suspend () -> Unit) -> Job,
    private val say: (String) -> Unit,
    private val open: (MediaItem) -> Unit,
    private val clock: () -> Long,
    private val seen: SeenNotices,
    /** Called after profiles were added, changed or removed. */
    private val onProfilesChanged: (id: String, name: String?) -> Unit,
    private val onSignedOut: () -> Unit,
    private val onRequestsChanged: (SeerrRequestDto) -> Unit,
) {
    private val api = catalog.household
    private val _state = MutableStateFlow(HouseholdState())
    val state = _state.asStateFlow()

    val profileId get() = api.profileId
    val profileName get() = browse().content?.config?.profiles?.firstOrNull { it.id == profileId }?.name?.ifEmpty { null } ?: api.profileName
    val access get() = _state.value.access

    private var arrivals = emptyList<MediaItem>()
    private var loading: Job? = null
    private var loadingRequests: Job? = null
    private var requestsAt = 0L
    private var history = emptyList<MediaItem>()

    private val sheet get() = browse().sheet

    fun close() = show(null)

    private inline fun <reified T : HouseholdSheet> edit(change: (T) -> T) {
        (sheet as? T)?.let { show(change(it)) }
    }

    fun canRecommend(item: MediaItem) = access.recipients.isNotEmpty() && item.canBeRecommended

    // Loading

    /** Runs after each load of the home page. None of this is needed to watch something, so failures stay quiet. */
    fun load(content: HomeContent) {
        arrivals = content.arrivals
        if (loading?.isActive == true) return
        loading = attempt({ }) {
            var found = api.access(content.config)
            if (found.quickConnect) found = found.copy(quickConnect = api.quickConnectEnabled())
            change { it.copy(access = found) }
            if (found.seerr && found.notifications && (requestsAt == 0L || clock() - requestsAt > 10 * 60_000)) loadRequests()
            if (found.recommendations) {
                val recommendations = api.recommendations()
                change { it.copy(recommendations = recommendations) }
            }
        }
    }

    private fun change(edit: (HouseholdState) -> HouseholdState) = _state.update {
        val next = edit(it)
        next.copy(
            notices = if (!next.access.notifications) emptyList()
            else notices(next.recommendations, arrivals, readyRequests(next.requests.orEmpty()), seen.seen.toSet()),
        )
    }

    // Recommendations and notifications

    fun recommend(item: MediaItem) = show(HouseholdSheet.Recommend(item))

    fun sendRecommendation(to: ProfileDto, note: String) {
        val form = (sheet as? HouseholdSheet.Recommend)?.takeIf { !it.busy } ?: return
        val busy = form.copy(busy = true, error = null)
        show(busy)
        attempt({ e -> if (sheet === busy) show(form.copy(error = e.message)) else say(e.message.orEmpty()) }) {
            api.recommend(form.item.id, to.id, note)
            if (sheet === busy) close()
            say("Recommended to ${to.name.ifEmpty { "profile" }}.")
        }
    }

    fun openRecommendation(recommendation: Recommendation) {
        if (!recommendation.read) markRead(recommendation.id)
        close()
        open(recommendation.item)
    }

    /** Takes one recommendation off the home page, or all of them. They stay under Notifications. */
    fun markRead(id: String? = null) {
        val before = _state.value.recommendations
        change { s -> s.copy(recommendations = before.map { if (id == null || it.id == id) it.copy(read = true) else it }) }
        attempt({ e ->
            change { it.copy(recommendations = before) }
            say(e.message.orEmpty())
        }) { api.markRead(id) }
    }

    fun dismiss(recommendation: Recommendation) {
        val before = _state.value.recommendations
        change { s -> s.copy(recommendations = before.filter { it.id != recommendation.id }) }
        attempt({ e ->
            change { it.copy(recommendations = before) }
            say(e.message.orEmpty())
        }) { api.dismiss(recommendation.id) }
    }

    fun openNotifications() {
        show(HouseholdSheet.Notifications)
        browse().content?.let(::load)
    }

    fun openNotice(notice: Notice) {
        notice.recommendation?.let { return openRecommendation(it) }
        seen.seen = rememberSeen(seen.seen, listOf(notice.key))
        change { it }
        close()
        notice.item?.let(open)
        notice.request?.let { openRequest(it, fromList = false) }
    }

    fun markAllRead() {
        seen.seen = rememberSeen(seen.seen, _state.value.notices.filter { it.recommendation == null }.map { it.key })
        if (_state.value.unread.isNotEmpty()) markRead() else change { it }
        say("All notifications marked as read.")
    }

    // Watch stats

    fun openStats() {
        if (!access.stats) return
        val opened = HouseholdSheet.Stats(StatsPeriod.choices(System.currentTimeMillis()))
        show(opened)
        attempt({ e -> if (sheet === opened) show(opened.copy(error = e.message ?: "Could not load watch statistics.")) }) {
            history = api.history()
            countStats(opened.period)
        }
    }

    fun chooseStats(period: StatsPeriod) {
        edit<HouseholdSheet.Stats> { it.copy(period = period) }
        attempt({ }) { countStats(period) }
    }

    private suspend fun countStats(period: StatsPeriod) {
        val all = history
        val stats = withContext(Dispatchers.Default) { watchStats(all, period, System.currentTimeMillis()) }
        edit<HouseholdSheet.Stats> { if (it.period == period) it.copy(stats = stats) else it }
    }

    fun leaveFor(item: MediaItem) {
        close()
        open(item)
    }

    // Seerr

    fun openRequests() {
        if (!access.seerr) return
        show(HouseholdSheet.Requests())
        loadRequests()
    }

    fun loadRequests() {
        edit<HouseholdSheet.Requests> { it.copy(error = null) }
        if (loadingRequests?.isActive == true) return
        loadingRequests = attempt({ e -> edit<HouseholdSheet.Requests> { it.copy(error = e.message ?: "Could not load requests from Seerr.") } }) {
            val requests = api.seerrRequests()
            requestsAt = clock()
            change { it.copy(requests = requests) }
            catalog.nameRequests(requests) { named -> change { it.copy(requests = named) } }
        }
    }

    fun filterRequests(filter: RequestFilter) = edit<HouseholdSheet.Requests> { it.copy(filter = filter) }

    /** Opens a title in the library once it has fully arrived, and its Seerr details until then. */
    fun openRequest(request: SeerrRequestDto, fromList: Boolean = true) {
        val id = libraryId(request.jellyfinMediaId)
        if (id != null && (request.mediaStatus == 5 || request.statusKey == "available")) {
            leaveFor(MediaItem(id = id, name = request.title, type = if (request.isTv) "Series" else "Movie"))
        } else openSeerr(request, if (fromList) sheet else null)
    }

    fun openSeerr(request: SeerrRequestDto, back: Sheet? = null) {
        val opened = Sheet.Requested(request, back = back)
        show(opened)
        fun loaded(result: Sheet.Requested) { if (sheet === opened) show(result) }
        attempt({ e -> loaded(opened.copy(loading = false, error = e.message)) }) {
            // Statuses change, so these are always fetched again.
            val details = api.seerrDetails(request)
            val title = request.filledFrom(details)
            loaded(opened.copy(request = title, details = details, loading = false, draft = SeerrDraft(title, details, access.admin)))
        }
    }

    fun closeSeerr(from: Sheet.Requested) = show(from.back)

    fun editSeerr(edit: (SeerrDraft) -> SeerrDraft) {
        val open = sheet as? Sheet.Requested ?: return
        if (!open.busy && open.draft != null) show(open.copy(draft = edit(open.draft), error = null))
    }

    fun submitSeerr() {
        val open = (sheet as? Sheet.Requested)?.takeIf { !it.busy } ?: return
        val draft = open.draft ?: return
        if (!draft.canSubmit) return say("Select at least one season to request.")
        seerrAction(open) {
            val reply = api.request(draft.request())
            onRequestsChanged(open.request.copy(mediaStatus = reply.mediaStatus.takeIf { it > 1 } ?: 2, statusLabel = reply.statusLabel.ifEmpty { "Requested" }))
            reply.message.ifEmpty { "Requested \"${open.request.title}\"." }
        }
    }

    fun cancelSeerr() {
        val open = (sheet as? Sheet.Requested)?.takeIf { !it.busy } ?: return
        val id = open.details?.activeRequestId ?: return
        seerrAction(open) {
            val message = api.cancelRequest(id)
            onRequestsChanged(open.request.copy(mediaStatus = 1, statusLabel = "", downloadProgress = null))
            message
        }
    }

    private fun seerrAction(open: Sheet.Requested, action: suspend () -> String) {
        val busy = open.copy(busy = true, error = null)
        show(busy)
        attempt({ e -> if (sheet === busy) show(open.copy(error = e.message)) else say(e.message.orEmpty()) }) {
            val message = action()
            if (sheet === busy) show(open.back)
            say(message)
            requestsChanged()
        }
    }

    fun cancelListed(request: SeerrRequestDto) {
        val list = (sheet as? HouseholdSheet.Requests)?.takeIf { it.cancelling == null } ?: return
        show(list.copy(cancelling = request.requestId))
        attempt({ e ->
            edit<HouseholdSheet.Requests> { it.copy(cancelling = null) }
            say(e.message ?: "Could not cancel request.")
        }) {
            api.cancelRequest(request.requestId)
            change { s -> s.copy(requests = s.requests?.filter { it.requestId != request.requestId }) }
            edit<HouseholdSheet.Requests> { it.copy(cancelling = null) }
            onRequestsChanged(request.copy(mediaStatus = 1, statusLabel = "", downloadProgress = null))
            say("Cancelled request for \"${request.title}\".")
        }
    }

    private fun requestsChanged() {
        requestsAt = 0
        loadingRequests?.cancel()
        if (sheet is HouseholdSheet.Requests) loadRequests()
    }

    // Quick Connect

    fun openQuickConnect() {
        if (access.quickConnect) show(HouseholdSheet.QuickConnect())
    }

    fun approve(code: String) {
        val open = (sheet as? HouseholdSheet.QuickConnect)?.takeIf { !it.prompt.busy } ?: return
        val busy = open.copy(prompt = open.prompt.copy(busy = true, error = null))
        show(busy)
        attempt({ e -> if (sheet === busy) show(open.copy(prompt = open.prompt.failed(e))) }) {
            api.approve(code)
            if (sheet === busy) show(open.copy(done = true)) else say("Device connected.")
        }
    }

    private fun CodePrompt.failed(e: ApiException) = CodePrompt(
        error = e.message, attempt = attempt + 1,
        lockedUntil = if (e.code == "pin_locked") clock() + (e.retryAfterSeconds ?: 60) * 1000L else 0,
    )

    // Profiles

    fun avatarUrl(profile: ManagedProfile) = api.avatarUrl(profile)

    fun openProfiles() {
        if (!access.profiles) return
        val opened = HouseholdSheet.Profiles()
        show(opened)
        attempt({ e -> if (sheet === opened) show(opened.copy(error = e.message)) }) {
            val found = api.profiles()
            if (sheet !== opened) return@attempt
            when {
                found.isAdmin -> show(HouseholdSheet.Profiles(found))
                // Everyone else can only edit their own.
                found.profiles.isNotEmpty() -> editProfile(found.profiles.first(), found)
                else -> show(opened.copy(error = "Only an administrator can edit this profile."))
            }
        }
    }

    fun editProfile(profile: ManagedProfile?, found: ManagedProfiles) = show(
        HouseholdSheet.EditProfile(
            draft = profile?.let { ProfileDraft(it) } ?: newProfile(found.profiles.size),
            admin = found.isAdmin,
            canDelete = found.isAdmin && profile != null && !profile.isOwner && profile.id != profileId && found.profiles.size > 1,
            check = if (!found.isAdmin && profile?.hasPin == true) CodePrompt() else null,
        ),
    )

    fun checkPin(pin: String) {
        val form = sheet as? HouseholdSheet.EditProfile ?: return
        val check = form.check?.takeIf { !it.busy } ?: return
        val busy = form.copy(check = check.copy(busy = true, error = null))
        show(busy)
        attempt({ e -> if (sheet === busy) show(form.copy(check = check.failed(e))) }) {
            api.checkPin(form.draft.original.id, pin)
            if (sheet === busy) show(form.copy(check = null, currentPin = pin))
        }
    }

    fun changeProfile(edit: (ProfileDraft) -> ProfileDraft) =
        edit<HouseholdSheet.EditProfile> { if (it.saving) it else it.copy(draft = edit(it.draft), error = null) }

    fun leaveEditor() {
        val form = sheet as? HouseholdSheet.EditProfile ?: return
        if (form.saving) return
        if (form.admin) openProfiles() else close()
    }

    fun saveProfile() {
        val form = (sheet as? HouseholdSheet.EditProfile)?.takeIf { !it.saving } ?: return
        form.draft.problem?.let { return show(form.copy(error = it)) }
        val name = form.draft.name.trim()
        storeProfile(form, name, if (form.draft.isNew) "Created profile “$name”." else "Profile saved.") {
            api.saveProfile(form.draft.request(form.admin, form.currentPin))
        }
    }

    fun deleteProfile() {
        val form = (sheet as? HouseholdSheet.EditProfile)?.takeIf { !it.saving && it.canDelete } ?: return
        storeProfile(form, null, "Deleted profile “${form.draft.original.name}”.") { api.deleteProfile(form.draft.original.id) }
    }

    private fun storeProfile(form: HouseholdSheet.EditProfile, name: String?, done: String, store: suspend () -> Unit) {
        val busy = form.copy(saving = true, error = null)
        show(busy)
        attempt({ e -> if (sheet === busy) show(form.copy(error = e.message)) else say(e.message.orEmpty()) }) {
            store()
            onProfilesChanged(form.draft.original.id, name)
            if (sheet === busy) if (form.admin) openProfiles() else close()
            say(done)
        }
    }

    // Guest passes

    fun openGuestPasses() {
        if (!access.guestPasses) return
        val opened = HouseholdSheet.GuestPasses()
        show(opened)
        attempt({ e -> if (sheet === opened) show(opened.copy(error = e.message)) }) {
            val found = api.guestPasses()
            if (sheet === opened) show(HouseholdSheet.GuestPasses(found))
        }
    }

    fun showPass(pass: GuestPass?) = edit<HouseholdSheet.GuestPasses> { it.copy(shown = pass) }

    fun createPass(label: String, profile: String?, hours: Int, devices: Int) {
        if (profile == null) return say("No eligible profile is available for a Guest Pass.")
        changePasses { found ->
            val made = api.createGuestPass(NewGuestPass(label.trim().ifEmpty { "Guest Pass" }, profile, hours, devices))
            say("Guest Pass ready to share!")
            found.copy(passes = listOf(made) + found.passes.filter { it.id != made.id }) to made
        }
    }

    fun revokePass(pass: GuestPass) = changePasses { found ->
        val left = api.revokeGuestPass(pass.id)
        say("Guest Pass deleted.")
        found.copy(passes = left) to null
    }

    private fun changePasses(work: suspend (GuestPassesDto) -> Pair<GuestPassesDto, GuestPass?>) {
        val open = (sheet as? HouseholdSheet.GuestPasses)?.takeIf { !it.busy } ?: return
        val found = open.found ?: return
        show(open.copy(busy = true, error = null))
        attempt({ e -> edit<HouseholdSheet.GuestPasses> { it.copy(busy = false, error = e.message) } }) {
            val (next, shown) = work(found)
            edit<HouseholdSheet.GuestPasses> { HouseholdSheet.GuestPasses(next, shown) }
        }
    }

    // Devices

    fun openDevices() {
        if (!access.devices) return
        show(HouseholdSheet.Devices())
        attempt({ e -> edit<HouseholdSheet.Devices> { it.copy(error = e.message) } }) {
            val devices = api.devices()
            edit<HouseholdSheet.Devices> { it.copy(devices = devices) }
        }
    }

    fun revokeDevice(device: DeviceDto) = changeDevices {
        if (api.revokeDevice(device)) onSignedOut()
        else {
            say("Signed out ${device.deviceName.ifEmpty { "that device" }}.")
            edit<HouseholdSheet.Devices> { s -> s.copy(devices = s.devices?.filter { it != device }) }
        }
    }

    fun revokeAllDevices() = changeDevices {
        api.revokeAllDevices()
        onSignedOut()
    }

    private fun changeDevices(work: suspend () -> Unit) {
        val open = (sheet as? HouseholdSheet.Devices)?.takeIf { !it.busy } ?: return
        show(open.copy(busy = true, error = null))
        attempt({ e -> edit<HouseholdSheet.Devices> { it.copy(busy = false, error = e.message) } }) {
            work()
            edit<HouseholdSheet.Devices> { it.copy(busy = false) }
        }
    }
}
