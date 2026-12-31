package app.hearthflix.firetv

import app.hearthflix.firetv.playback.openInYouTube
import app.hearthflix.firetv.playback.SavedSeenNotices
import app.hearthflix.firetv.playback.BedtimeUnlocks
import app.hearthflix.firetv.data.api.PollPairDto
import app.hearthflix.firetv.data.api.Bedtime
import java.util.Calendar
import app.hearthflix.firetv.playback.SavedPreviewSound
import kotlinx.coroutines.coroutineScope
import app.hearthflix.firetv.playback.RefreshRate
import app.hearthflix.firetv.data.playback.remoteStart
import app.hearthflix.firetv.data.playback.RemoteControl
import app.hearthflix.firetv.data.playback.RemoteCommand
import app.hearthflix.firetv.playback.SavedSearches
import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.hearthflix.firetv.core.ServerAddress
import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.TrailerDto
import app.hearthflix.firetv.data.auth.PairingController
import app.hearthflix.firetv.data.auth.QuickConnectController
import app.hearthflix.firetv.data.auth.Session
import app.hearthflix.firetv.data.discovery.Catalog
import app.hearthflix.firetv.data.discovery.ImageRef
import app.hearthflix.firetv.data.playback.PlaybackSource
import app.hearthflix.firetv.playback.PlayRequest
import app.hearthflix.firetv.playback.PlayerController
import app.hearthflix.firetv.playback.PlayerSettings
import app.hearthflix.firetv.ui.browse.BrowseController
import app.hearthflix.firetv.ui.components.WallTile
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class Screen { Server, Pairing, Profiles, Browse }

data class ServerState(val busy: Boolean = false, val error: String? = null)

data class ProfilesState(
    val loading: Boolean = false,
    val profiles: List<ProfileDto> = emptyList(),
    val error: String? = null,
    val activatingId: String? = null,
    val pin: PinPrompt? = null,
    val wall: List<WallTile> = emptyList(),
    /** Set when the profile just chosen is closed for the night and an adult could open it. */
    val closed: ClosedProfile? = null,
)

data class ClosedProfile(val profile: ProfileDto, val pin: String?, val bedtime: Bedtime)

/** Signing in with a Jellyfin account instead of the QR code. */
data class LoginState(
    /** Null when the server doesn't offer it. True when only administrators may. */
    val adminOnly: Boolean? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** True when StreamFlix and Jellyfin both have TV Quick Connect turned on. */
    val quickConnect: Boolean = false,
)

data class PinPrompt(
    val profile: ProfileDto,
    /** True when the server wants an adult's PIN rather than the profile's own. */
    val adult: Boolean,
    val title: String,
    val message: String,
    /** Null when the length isn't known. */
    val length: Int?,
    /** The profile's own PIN, kept while an adult PIN is also being asked for. */
    val profilePin: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** Changes after each wrong PIN, which clears the boxes. */
    val attempt: Int = 0,
    /** `SystemClock.elapsedRealtime()` value, or 0. */
    val lockedUntil: Long = 0,
)

/** What has to be answered before a locked Kids profile can be left. */
data class ExitCheck(
    /** The four digits to type, for a household without an adult PIN. Null when an adult PIN is wanted. */
    val digits: List<Int>?,
    val busy: Boolean = false,
    val error: String? = null,
    /** Changes after each wrong answer, which clears the boxes. */
    val attempt: Int = 0,
    /** `SystemClock.elapsedRealtime()` value, or 0. */
    val lockedUntil: Long = 0,
    /** True when this unlocks bedtime for tonight. */
    val bedtime: Boolean = false,
)

/** An answered [ExitCheck]. It covers choosing a profile straight afterwards, but not a remote left lying about. */
private class ExitPass(val profileId: String, val token: String?, val until: Long)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as HearthFlixApp
    private val sessions = app.sessions

    val session: StateFlow<Session?> = sessions.session

    /** A screen the user asked for that the stored session alone wouldn't lead to. */
    private val requested = MutableStateFlow<Screen?>(null)

    val screen: StateFlow<Screen> = combine(session, requested) { session, requested ->
        requested ?: screenFor(session)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, screenFor(session.value))

    private val _server = MutableStateFlow(ServerState())
    val server = _server.asStateFlow()

    private val _profiles = MutableStateFlow(ProfilesState())
    val profiles = _profiles.asStateFlow()

    private val _exitCheck = MutableStateFlow<ExitCheck?>(null)
    val exitCheck = _exitCheck.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    private var api: StreamFlixApi? = null
    private var pairing: PairingController? = null
    private var quickConnect: QuickConnectController? = null
    private var activation: Job? = null
    private var exitJob: Job? = null
    private var exitPass: ExitPass? = null
    private var afterExit: (() -> Unit)? = null
    /** Set while an adult is unlocking bedtime. Gets the token that proves it to the server. */
    private var afterUnlock: ((String) -> Unit)? = null
    private val unlocks = BedtimeUnlocks(app.playerPrefs)
    private var loginJob: Job? = null

    private val _login = MutableStateFlow(LoginState())
    val login = _login.asStateFlow()
    private var browse: BrowseController? = null
    private var browseToken: String? = null
    private var browseJob: Job? = null

    /** Keeps "random" rows the same until the app restarts. */
    private val sessionSeed = UUID.randomUUID().toString()

    private fun screenFor(session: Session?) = when {
        session == null -> Screen.Server
        session.household == null -> Screen.Pairing
        session.active == null -> Screen.Profiles
        else -> Screen.Browse
    }

    private fun apiFor(url: String): StreamFlixApi =
        api?.takeIf { it.baseUrl == url } ?: app.api(url).also {
            api = it
            pairing = null
            quickConnect = null
        }

    private fun currentApi(): StreamFlixApi? = session.value?.let { apiFor(it.serverUrl) }

    // Server address

    fun connect(address: String) {
        if (_server.value.busy) return
        val url = ServerAddress.normalise(address)
        if (url == null) {
            _server.value = ServerState(error = "That doesn't look like a server address.")
            return
        }
        _server.value = ServerState(busy = true)
        viewModelScope.launch {
            val error = try {
                val config = app.api(url).authConfig()
                when {
                    !config.ok -> "That server isn't running the StreamFlix client API."
                    !config.methods.deviceQr -> "QR sign-in isn't available on this server."
                    else -> {
                        if (session.value?.serverUrl != url) _profiles.value = ProfilesState()
                        sessions.setServer(url, APP_NAME)
                        requested.value = null
                        null
                    }
                }
            } catch (e: ApiException) {
                connectError(e)
            }
            _server.value = ServerState(error = error)
        }
    }

    private fun connectError(e: ApiException): String = when {
        e.isNetworkFailure -> "Can't reach that address. Check it, and check that the TV is on the same network."
        e.status in 300..399 -> "That address redirects somewhere else. Enter the final address instead."
        e.code == "client_api_disabled" -> "Turn on the Custom Client API in the StreamFlix plugin settings, then try again."
        e.code == "unexpected_response" || e.status == 404 -> "Found a server, but not the StreamFlix client API."
        else -> e.message.orEmpty()
    }

    fun changeServer() = leavingKids {
        _server.value = ServerState()
        requested.value = Screen.Server
    }

    fun cancelRequestedScreen() {
        requested.value = null
    }

    // Pairing

    fun pairingController(): PairingController? {
        val api = currentApi() ?: return null
        return pairing ?: PairingController(api::beginPair, api::pollPair, SystemClock::elapsedRealtime)
            .also { pairing = it }
    }

    suspend fun awaitPairing() {
        val controller = pairingController() ?: return
        signedIn(controller.awaitApproval())
    }

    private fun signedIn(result: PollPairDto) {
        _notice.value = null
        _profiles.value = ProfilesState()
        _login.value = LoginState()
        sessions.setHousehold(result)
    }

    fun quickConnectController(): QuickConnectController? {
        val api = currentApi() ?: return null
        return quickConnect ?: QuickConnectController(api::beginQuickConnect, api::pollQuickConnect)
            .also { quickConnect = it }
    }

    suspend fun awaitQuickConnect() {
        val controller = quickConnectController() ?: return
        signedIn(controller.awaitApproval().household())
    }

    suspend fun loadLoginOptions() {
        val api = currentApi() ?: return
        val methods = try {
            api.authConfig().methods
        } catch (_: ApiException) {
            return
        }
        val offered = try {
            api.publicConfig(null, null).quickConnectEnabled
        } catch (_: ApiException) {
            false
        }
        _login.update {
            it.copy(
                adminOnly = if (methods.jellyfinPassword) false else if (methods.adminFallback) true else null,
                quickConnect = offered,
            )
        }
    }

    fun signIn(username: String, password: String) {
        val api = currentApi() ?: return
        if (loginJob?.isActive == true) return
        if (username.isBlank()) return _login.update { it.copy(error = "Enter your Jellyfin username.") }
        _login.update { it.copy(busy = true, error = null) }
        loginJob = viewModelScope.launch {
            try {
                val result = api.login(username.trim(), password)
                if (result.sessionToken.isNullOrEmpty()) {
                    _login.update { it.copy(busy = false, error = "The server didn't sign this TV in.") }
                } else signedIn(result)
            } catch (e: ApiException) {
                _login.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun cancelSignIn() {
        loginJob?.cancel()
        _login.update { it.copy(busy = false, error = null) }
    }

    // Profiles

    fun loadProfiles() {
        val token = session.value?.household?.token ?: return
        val api = currentApi() ?: return
        if (_profiles.value.loading) return
        _profiles.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val all = api.profiles(token)
                // The web picker hides external users unless they are all there is.
                val shown = all.filter { it.showInHouseholdPicker }.ifEmpty { all }
                _profiles.update { it.copy(loading = false, profiles = shown) }
                // It may have been renamed on another device.
                all.firstOrNull { it.id == session.value?.active?.id && it.name.isNotEmpty() }?.let { sessions.renameActiveProfile(it.id, it.name) }

                // Like the web app, skip the picker when a personal account can only open one profile.
                val household = session.value?.household
                val personal = household?.authKind in setOf("jellyfin", "quickconnect") && household?.isAdmin == false
                if (personal && shown.size == 1 && requested.value == null && session.value?.active == null) select(shown.single())
            } catch (e: ApiException) {
                if (e.status == 401) householdExpired()
                else _profiles.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    /** Artwork for the wall behind the picker. Plain tiles stay if the server has none to offer. */
    fun loadWall() {
        val token = session.value?.household?.token ?: return
        val api = currentApi() ?: return
        if (_profiles.value.wall.isNotEmpty()) return
        viewModelScope.launch {
            val items = try {
                api.publicConfig(token, accessToken = null).showcaseItems
            } catch (_: ApiException) {
                return@launch
            }
            val tiles = items.filter { it.id.isNotEmpty() && (it.hasBackdrop || it.hasPrimary) }
                .sortedByDescending { it.hasBackdrop }
                .map { WallTile(it.name, api.imageUrl(it.id, if (it.hasBackdrop) "Backdrop/0" else "Primary", 400, null)) }
            _profiles.update { it.copy(wall = tiles) }
        }
    }

    fun avatarUrl(profile: ProfileDto): String? = currentApi()?.avatarUrl(profile)

    fun select(profile: ProfileDto) {
        if (activation?.isActive == true) return
        _profiles.update { it.copy(closed = null) }
        when {
            profile.accountLocked && !profile.accountLockSatisfied -> _profiles.update {
                it.copy(error = "\"${profile.name}\" is locked to the account ${profile.accountLockHint.orEmpty()}".trim() + ".")
            }
            profile.hasPin -> _profiles.update { it.copy(error = null, pin = profilePinPrompt(profile)) }
            session.value?.active?.needsAdultToOpen(profile) == true -> leavingKids { activate(profile, null, null) }
            else -> activate(profile, pin = null, adultPin = null)
        }
    }

    fun submitPin(value: String) {
        val prompt = _profiles.value.pin ?: return
        if (activation?.isActive == true) return
        _profiles.update { it.copy(pin = prompt.copy(busy = true, error = null)) }
        if (prompt.adult) activate(prompt.profile, prompt.profilePin, value)
        else activate(prompt.profile, value, null)
    }

    fun closePin() {
        activation?.cancel()
        _profiles.update { it.copy(pin = null, activatingId = null) }
    }

    /** [unlocking] is the bedtime an adult has just agreed to lift. */
    private fun activate(profile: ProfileDto, pin: String?, adultPin: String?, unlocking: Bedtime? = null) {
        val current = session.value ?: return
        val household = current.household ?: return
        val api = currentApi() ?: return
        _profiles.update { it.copy(error = null, closed = null, activatingId = profile.id) }
        activation = viewModelScope.launch {
            try {
                val leaving = current.active?.takeIf { it.isKids && it.kidsExitPinRequired && it.id != profile.id }
                val exitToken = leaving?.let { validPass(it.id) }?.token
                val result = api.activateProfile(household.token, profile.id, pin, adultPin ?: exitToken, leaving?.id)
                exitPass = null
                _profiles.update { it.copy(pin = null, activatingId = null) }
                if (unlocking != null) unlocks.unlock(profile.id, unlocking.unlockMinutes(minuteOfDay()))
                sessions.setActiveProfile(profile, result)
                requested.value = null
            } catch (e: ApiException) {
                val bedtime = e.bedtime?.takeIf { !household.isGuest }
                _profiles.update {
                    val failed = activationFailed(it, profile, pin, e)
                    if (bedtime == null) failed else failed.copy(
                        closed = ClosedProfile(profile, pin, bedtime),
                        error = "\"${profile.name}\" is in Kids Bedtime (${bedtime.start}–${bedtime.end}).",
                    )
                }
                if (e.status == 401) householdExpired()
            }
        }
    }

    private fun activationFailed(state: ProfilesState, profile: ProfileDto, pin: String?, e: ApiException): ProfilesState {
        val open = state.pin
        val idle = state.copy(activatingId = null)
        return when (e.code) {
            "pin_required" -> idle.copy(pin = profilePinPrompt(profile))
            "adult_pin_required" -> idle.copy(
                pin = PinPrompt(
                    profile = profile,
                    adult = true,
                    title = "Adult PIN",
                    message = e.message.orEmpty(),
                    length = null,
                    profilePin = pin,
                ),
            )
            "pin_invalid", "pin_locked" -> if (open == null) idle.copy(error = e.message) else idle.copy(
                pin = open.copy(
                    busy = false,
                    error = e.message,
                    attempt = open.attempt + 1,
                    lockedUntil = if (e.code == "pin_locked") {
                        SystemClock.elapsedRealtime() + (e.retryAfterSeconds ?: 60) * 1000L
                    } else 0,
                ),
            )
            else -> idle.copy(pin = null, error = e.message)
        }
    }

    private fun profilePinPrompt(profile: ProfileDto) = PinPrompt(
        profile = profile,
        adult = false,
        title = "Profile Lock",
        message = "Enter your PIN to open ${profile.name}.",
        length = profile.pinLength.takeIf { it > 0 }?.coerceAtMost(8) ?: 4,
    )

    fun switchProfile() = leavingKids {
        _profiles.update { it.copy(error = null, closed = null, pin = null) }
        requested.value = Screen.Profiles
    }

    // Leaving Kids

    private fun validPass(profileId: String): ExitPass? =
        exitPass?.takeIf { it.profileId == profileId && SystemClock.elapsedRealtime() < it.until }

    /**
     * Runs [action] at once, unless a locked Kids profile is open. Then an adult has to answer first.
     * The server also insists on the adult PIN when there is one, so this can't be skipped by losing the connection.
     */
    private fun leavingKids(action: () -> Unit) {
        val current = session.value
        val active = current?.active
        if (active == null || !active.isKids || !active.kidsExitPinRequired || validPass(active.id) != null) return action()
        if (exitJob?.isActive == true || _exitCheck.value != null) return
        val api = currentApi() ?: return
        exitJob = viewModelScope.launch {
            val hasPin = withTimeoutOrNull(4000) {
                try {
                    api.publicConfig(current.household?.token, active.accessToken).hasAnyAdultPin
                } catch (_: ApiException) {
                    null
                }
            } ?: browse?.state?.value?.content?.config?.hasAnyAdultPin ?: false
            afterExit = action
            _exitCheck.value = ExitCheck(if (hasPin) null else List(4) { (1..9).random() })
        }
    }

    fun answerExitCheck(answer: String) {
        val check = _exitCheck.value ?: return
        val active = session.value?.active
        if (active == null && afterUnlock == null) return closeExitCheck()
        if (exitJob?.isActive == true) return
        fun passed(token: String?) {
            val unlock = afterUnlock
            if (unlock != null) {
                afterUnlock = null
                _exitCheck.value = null
                // With no adult PIN in the household the server accepts any answer, but wants one.
                unlock(token ?: answer)
            } else if (active != null) allowExit(active.id, token)
        }
        if (check.digits != null) {
            if (answer == check.digits.joinToString("")) passed(null)
            else _exitCheck.value = check.copy(error = "Those digits didn't match. Try again.", attempt = check.attempt + 1)
            return
        }
        val household = session.value?.household ?: return
        val api = currentApi() ?: return
        _exitCheck.value = check.copy(busy = true, error = null)
        exitJob = viewModelScope.launch {
            try {
                passed(api.verifyAdultPin(household.token, answer).kidsExitToken)
            } catch (e: ApiException) {
                if (e.status == 401) {
                    closeExitCheck()
                    return@launch householdExpired()
                }
                val wait = if (e.code == "pin_locked") SystemClock.elapsedRealtime() + (e.retryAfterSeconds ?: 60) * 1000L else 0
                _exitCheck.value = check.copy(busy = false, error = e.message, attempt = check.attempt + 1, lockedUntil = wait)
            }
        }
    }

    private fun allowExit(profileId: String, token: String?) {
        exitPass = ExitPass(profileId, token, SystemClock.elapsedRealtime() + 90_000)
        val action = afterExit
        _exitCheck.value = null
        afterExit = null
        action?.invoke()
    }

    fun closeExitCheck() {
        exitJob?.cancel()
        _exitCheck.value = null
        afterExit = null
        afterUnlock = null
    }

    // Bedtime

    /** Lifts the open profile's bedtime for tonight, once an adult has answered. */
    fun unlockBedtime() {
        val active = session.value?.active ?: return
        val controller = browse ?: return
        val bedtime = controller.state.value.bedtime ?: return
        askAdult { _ ->
            unlocks.unlock(active.id, bedtime.unlockMinutes(minuteOfDay()))
            controller.bedtimeUnlocked()
        }
    }

    /** The same for a profile the server refused to open from the picker. */
    fun unlockClosedProfile() {
        val closed = _profiles.value.closed ?: return
        askAdult { token -> activate(closed.profile, closed.pin, token, closed.bedtime) }
    }

    /** Unlike leaving Kids, this always needs an answer, and the server has to say which kind. */
    private fun askAdult(then: (String) -> Unit) {
        val current = session.value ?: return
        val household = current.household?.takeIf { !it.isGuest } ?: return
        if (exitJob?.isActive == true || _exitCheck.value != null) return
        val api = currentApi() ?: return
        exitJob = viewModelScope.launch {
            val hasPin = try {
                api.publicConfig(household.token, current.active?.accessToken).hasAnyAdultPin
            } catch (e: ApiException) {
                if (e.status == 401 && current.active == null) return@launch householdExpired()
                _profiles.update { it.copy(error = e.message) }
                _unlockError.value = e.message
                return@launch
            }
            _unlockError.value = null
            afterUnlock = then
            _exitCheck.value = ExitCheck(if (hasPin) null else List(4) { (1..9).random() }, bedtime = true)
        }
    }

    private val _unlockError = MutableStateFlow<String?>(null)
    val unlockError = _unlockError.asStateFlow()

    private fun minuteOfDay(): Int = Calendar.getInstance().let { it[Calendar.HOUR_OF_DAY] * 60 + it[Calendar.MINUTE] }

    // Signed in

    /** The browsing screens' data. A new profile or sign-in gets a new one. */
    fun browse(): BrowseController? {
        val current = session.value ?: return null
        val token = current.active?.accessToken ?: return null
        val api = currentApi() ?: return null
        browse?.takeIf { browseToken == token }?.let { return it }
        browseJob?.cancel()
        val job = SupervisorJob(viewModelScope.coroutineContext[Job]).also { browseJob = it }
        browseToken = token
        return BrowseController(
            catalog = Catalog(api, current, sessionSeed) { unlocks.isUnlocked(current.active?.id.orEmpty()) },
            scope = CoroutineScope(viewModelScope.coroutineContext + job),
            clock = SystemClock::elapsedRealtime,
            // Only the profile's token was refused, so the household can still pick a profile.
            onExpired = ::profileExpired,
            onPlay = ::play,
            onTrailer = ::playTrailer,
            onBedtime = ::stopPlaying,
            history = SavedSearches(app.playerPrefs, current.active?.id.orEmpty()),
            sound = SavedPreviewSound(app.playerPrefs, current.active?.id.orEmpty()),
            trackMemory = PlayerSettings(app.playerPrefs, current.active?.id.orEmpty()).let { settings -> { settings.tracks } },
            seen = SavedSeenNotices(app.playerPrefs, current.active?.id.orEmpty()),
            onProfilesChanged = { id, name ->
                if (name != null) sessions.renameActiveProfile(id, name)
                loadProfiles()
            },
            onSignedOut = {
                stopPlaying()
                clearSignIn("This TV was signed out. Sign in again to keep watching.")
            },
        ).also { browse = it }
    }

    private fun profileExpired() {
        stopPlaying()
        sessions.clearActiveProfile()
    }

    // Playing

    private val _player = MutableStateFlow<PlayerController?>(null)
    val player = _player.asStateFlow()

    /** The address of a YouTube trailer that is showing, or null. */
    private val _trailer = MutableStateFlow<String?>(null)
    val trailer = _trailer.asStateFlow()

    private fun play(request: PlayRequest) {
        if (_player.value != null) return
        val active = session.value?.active ?: return
        val api = currentApi() ?: return
        val controller = browse ?: return
        _player.value = PlayerController(
            context = app,
            http = app.http,
            source = PlaybackSource(api, active, app.capabilities()),
            request = request,
            settings = PlayerSettings(app.playerPrefs, active.id),
            autoplayNext = controller.autoplayNext,
            scope = viewModelScope,
            reports = app.background,
            onExpired = ::profileExpired,
            onClosed = { _player.value = null },
            // Watching a trailer changes nothing on the pages behind it.
            onSaved = if (request.item.type == "Trailer") ({}) else controller::watched,
            refreshRate = refreshRate,
        )
    }

    /** Belongs to the window on screen, so the activity lends it. */
    var refreshRate: RefreshRate? = null

    // Control from another device

    /**
     * Obeys other Jellyfin apps for as long as this runs. It only runs while a profile is open on screen, so
     * nothing can be started behind the profile picker or a PIN prompt.
     */
    suspend fun listenForRemote(press: (RemoteCommand.Key) -> Unit) {
        val active = session.value?.active ?: return
        val api = currentApi() ?: return
        val controller = browse() ?: return
        val remote = RemoteControl(api, active)
        coroutineScope {
            var loading: Job? = null
            fun tell(text: String, durationMs: Long? = null) {
                val player = _player.value
                if (player != null) player.obey(RemoteCommand.Message(text, durationMs))
                else if (durationMs != null) controller.say(text, durationMs) else controller.say(text)
            }
            fun load(block: suspend () -> Unit) {
                val before = loading
                loading = launch {
                    before?.join()
                    try {
                        block()
                    } catch (e: ApiException) {
                        if (e.status == 401) profileExpired() else tell(e.message.orEmpty())
                    }
                }
            }
            remote.listen { command ->
                if (controller.state.value.bedtime != null || _exitCheck.value != null) return@listen
                when (command) {
                    is RemoteCommand.Play -> load {
                        val items = remote.titles(command.ids)
                        val start = remoteStart(command, items) ?: return@load tell("That can't be played on this TV.")
                        val player = _player.value
                        val adds = command.order == RemoteCommand.Order.Next || command.order == RemoteCommand.Order.Last
                        if (adds && player != null) return@load player.enqueue(items, command.order == RemoteCommand.Order.Next)
                        stopPlaying()
                        controller.showSheet(null)
                        play(PlayRequest(start.item, start.positionTicks, start.choice, start.queue))
                    }
                    is RemoteCommand.Show -> load {
                        val item = remote.title(command.id) ?: return@load
                        stopPlaying()
                        controller.showSheet(null)
                        controller.openDetails(item)
                    }
                    is RemoteCommand.Key -> press(command)
                    is RemoteCommand.Message -> tell(command.text, command.durationMs)
                    RemoteCommand.Home -> {
                        stopPlaying()
                        controller.goHome()
                    }
                    RemoteCommand.Search -> {
                        stopPlaying()
                        controller.goHome()
                        controller.openSearch()
                    }
                    RemoteCommand.Settings -> if (controller.hasSettings) {
                        stopPlaying()
                        controller.goHome()
                        controller.openSettings()
                    }
                    else -> _player.value?.obey(command)
                }
            }
        }
    }

    /**
     * Trailer files play here. YouTube trailers open in the YouTube app. The web player is kept for devices
     * without that app, and for Kids profiles, which must not be let out into YouTube.
     */
    private fun playTrailer(trailer: TrailerDto) {
        val local = trailer.localTrailerId?.takeIf { it.isNotEmpty() }
        if (local != null) return play(PlayRequest(MediaItem(id = local, name = trailer.title.ifEmpty { "Trailer" }, type = "Trailer"), 0))
        val video = trailer.videoId
        if (video != null && session.value?.active?.isKids == false && openInYouTube(app, video)) return
        _trailer.value = trailer.embedPath?.let { currentApi()?.serverUrl("$it?autoplay=1&mute=0&controls=0") }
    }

    fun closeTrailer() {
        _trailer.value = null
    }

    /**
     * True when a picture is on screen and can move into a small window.
     * [requirePlaying] is for leaving with Home, which should not pin a paused film.
     */
    fun pictureInPictureReady(requirePlaying: Boolean): Boolean {
        if (_trailer.value != null) return false
        val state = _player.value?.state?.value ?: return false
        if (!state.started || state.error != null) return false
        return !requirePlaying || state.playing
    }

    fun pictureAspectRatio(): Float =
        _player.value?.state?.value?.aspectRatio?.takeIf { it > 0f } ?: (16f / 9f)

    fun keepSoundInPip(keep: Boolean) {
        _player.value?.keepSoundInPip(keep)
    }

    /** Also called when the app leaves the screen, so the position is saved and memory is freed. */
    fun stopPlaying() {
        closeTrailer()
        _player.value?.close()
    }

    override fun onCleared() = stopPlaying()

    fun imageUrl(image: ImageRef, maxWidth: Int): String? =
        image.external ?: currentApi()?.imageUrl(image.itemId, image.kind, maxWidth, image.tag)

    fun signOut() = leavingKids {
        val token = session.value?.active?.accessToken
        val api = currentApi()
        clearSignIn(notice = null)
        if (token != null && api != null) viewModelScope.launch {
            // Best effort. The token has already been deleted from this device.
            try {
                api.revokeJellyfinToken(token)
            } catch (_: ApiException) {
            }
        }
    }

    private fun householdExpired() = clearSignIn("Your sign-in has expired. Please sign in again.")

    private fun clearSignIn(notice: String?) {
        _notice.value = notice
        _profiles.value = ProfilesState()
        exitPass = null
        _unlockError.value = null
        sessions.signOut()
        requested.value = null
    }
}
