package app.hearthflix.firetv

import app.hearthflix.firetv.playback.RefreshRate
import app.hearthflix.firetv.playback.enterPictureInPicture
import app.hearthflix.firetv.playback.pictureInPictureSupported
import app.hearthflix.firetv.data.playback.RemoteCommand
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.content.res.Configuration
import android.os.Build
import android.view.KeyEvent
import android.os.SystemClock
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hearthflix.firetv.ui.browse.BedtimeScreen
import app.hearthflix.firetv.ui.browse.BrowseScreen
import app.hearthflix.firetv.ui.pairing.PairingScreen
import app.hearthflix.firetv.ui.player.PlayerScreen
import app.hearthflix.firetv.ui.player.TrailerScreen
import app.hearthflix.firetv.ui.profiles.ExitKidsDialog
import app.hearthflix.firetv.ui.profiles.ProfilesScreen
import app.hearthflix.firetv.ui.server.ServerScreen
import java.util.Calendar

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()
    private var inPip by mutableStateOf(false)
    /** True from the moment picture-in-picture is asked for until the small window is gone. */
    private var keepPip = false
    private var pipGoneChecks = 0
    private val stopIfPipGone = Runnable { stopUnlessPip() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.refreshRate = RefreshRate(window)
        inPip = pipMode()
        keepPip = inPip
        setContent { App(viewModel, ::press, inPip, pictureInPictureSupported(), ::popOut) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Home while a film is playing keeps it in the corner, as other TV players do.
        if (!pipMode() && viewModel.pictureInPictureReady(requirePlaying = true)) popOut()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        Log.i(PIP_LOG, "mode=$isInPictureInPictureMode keep=$keepPip pip=${pipMode()} shown=${window.decorView.isShown} small=${smallWindow()}")
        // Fire TV can report false while the small window is still up. Keep playback until
        // the window is actually gone, or until the full player comes back.
        if (isInPictureInPictureMode) {
            keepPip = true
            pipGoneChecks = 0
            viewModel.keepSoundInPip(true)
        } else {
            viewModel.keepSoundInPip(false)
            schedulePipCheck()
        }
    }

    override fun onResume() {
        super.onResume()
        window.decorView.removeCallbacks(stopIfPipGone)
        pipGoneChecks = 0
        if (!pipMode()) {
            keepPip = false
            viewModel.keepSoundInPip(false)
        }
        Log.i(PIP_LOG, "resume pip=${pipMode()} keep=$keepPip")
    }

    override fun onStop() {
        super.onStop()
        Log.i(PIP_LOG, "stop pip=${pipMode()} keep=$keepPip shown=${window.decorView.isShown} small=${smallWindow()}")
        // Fire TV stops the activity for the small window. Stopping playback here closes it.
        if (pipMode() || keepPip || smallWindow()) schedulePipCheck()
        else viewModel.stopPlaying()
    }

    private fun popOut() {
        if (pipMode()) {
            keepPip = true
            return
        }
        if (!viewModel.pictureInPictureReady(requirePlaying = false)) return
        keepPip = true
        viewModel.keepSoundInPip(true)
        val entered = enterPictureInPicture(viewModel.pictureAspectRatio())
        Log.i(PIP_LOG, "enter returned $entered")
        // A false return can still mean the pinned window is starting, so keep playback
        // until a later check sees that it never appeared.
        if (!entered) schedulePipCheck()
    }

    private fun schedulePipCheck() {
        window.decorView.removeCallbacks(stopIfPipGone)
        window.decorView.postDelayed(stopIfPipGone, 1_200)
    }

    private fun stopUnlessPip() {
        val pip = pipMode()
        val shown = window.decorView.isShown
        val small = smallWindow()
        Log.i(PIP_LOG, "check pip=$pip keep=$keepPip shown=$shown small=$small state=${lifecycle.currentState} gone=$pipGoneChecks")
        if (pip || (keepPip && shown && small)) {
            pipGoneChecks = 0
            return
        }
        if (!isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            keepPip = false
            pipGoneChecks = 0
            return
        }
        // Give Fire TV a few seconds. A stopped activity can still be showing the small window.
        if (keepPip) {
            pipGoneChecks++
            if (pipGoneChecks < 5) {
                schedulePipCheck()
                return
            }
        }
        keepPip = false
        pipGoneChecks = 0
        Log.i(PIP_LOG, "stopping playback")
        viewModel.stopPlaying()
    }

    private fun smallWindow(): Boolean {
        val width = window.decorView.width
        return width in 1 until resources.displayMetrics.widthPixels * 3 / 4
    }

    private fun pipMode() = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode

    override fun onDestroy() {
        window.decorView.removeCallbacks(stopIfPipGone)
        viewModel.refreshRate = null
        super.onDestroy()
    }

    /** Acts as if the same key had been pressed on the TV's own remote. */
    private fun press(key: RemoteCommand.Key) {
        val code = when (key) {
            RemoteCommand.Key.Up -> KeyEvent.KEYCODE_DPAD_UP
            RemoteCommand.Key.Down -> KeyEvent.KEYCODE_DPAD_DOWN
            RemoteCommand.Key.Left -> KeyEvent.KEYCODE_DPAD_LEFT
            RemoteCommand.Key.Right -> KeyEvent.KEYCODE_DPAD_RIGHT
            RemoteCommand.Key.Select -> KeyEvent.KEYCODE_DPAD_CENTER
            RemoteCommand.Key.Menu -> KeyEvent.KEYCODE_MENU
            RemoteCommand.Key.Back -> {
                // Back from Home would leave the app, and with it the connection.
                if (onBackPressedDispatcher.hasEnabledCallbacks()) onBackPressedDispatcher.onBackPressed()
                return
            }
        }
        val now = SystemClock.uptimeMillis()
        dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }
}

@Composable
private fun App(
    viewModel: AppViewModel,
    press: (RemoteCommand.Key) -> Unit,
    inPip: Boolean,
    pipAvailable: Boolean,
    onEnterPip: () -> Unit,
) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val exitCheck by viewModel.exitCheck.collectAsStateWithLifecycle()
    val brand = APP_NAME

    // Has a window of its own, so it shows above whichever screen asked for it.
    exitCheck?.let { ExitKidsDialog(it, viewModel::answerExitCheck, viewModel::closeExitCheck) }

    when (screen) {
        Screen.Server -> {
            val state by viewModel.server.collectAsStateWithLifecycle()
            ServerScreen(
                brandName = brand,
                initialAddress = session?.serverUrl ?: BuildConfig.DEFAULT_SERVER_URL,
                state = state,
                onConnect = viewModel::connect,
                onCancel = if (session != null) viewModel::cancelRequestedScreen else null,
            )
        }

        Screen.Pairing -> {
            val notice by viewModel.notice.collectAsStateWithLifecycle()
            val controller = remember(session?.serverUrl) { viewModel.pairingController() } ?: return
            val quickConnect = remember(session?.serverUrl) { viewModel.quickConnectController() }
            val login by viewModel.login.collectAsStateWithLifecycle()
            LaunchedEffect(controller) { viewModel.loadLoginOptions() }
            PairingScreen(
                brandName = brand,
                notice = notice,
                controller = controller,
                awaitApproval = viewModel::awaitPairing,
                onChangeServer = viewModel::changeServer,
                login = login,
                onSignIn = viewModel::signIn,
                onCancelSignIn = viewModel::cancelSignIn,
                quickConnect = quickConnect,
                awaitQuickConnect = viewModel::awaitQuickConnect,
            )
        }

        Screen.Profiles -> {
            val state by viewModel.profiles.collectAsStateWithLifecycle()
            LaunchedEffect(session?.household?.token) {
                viewModel.loadProfiles()
                viewModel.loadWall()
            }
            ProfilesScreen(
                brandName = brand,
                accountName = session?.household?.displayName.orEmpty(),
                activeProfileId = session?.active?.id,
                state = state,
                avatarUrl = viewModel::avatarUrl,
                onSelect = viewModel::select,
                onPin = viewModel::submitPin,
                onClosePin = viewModel::closePin,
                onRetry = viewModel::loadProfiles,
                onChangeServer = viewModel::changeServer,
                onSignOut = viewModel::signOut,
                onBack = if (session?.active != null) viewModel::cancelRequestedScreen else null,
                onUnlock = viewModel::unlockClosedProfile,
            )
        }

        Screen.Browse -> {
            val active = session?.active ?: return
            val controller = remember(active.accessToken) { viewModel.browse() } ?: return
            val profiles by viewModel.profiles.collectAsStateWithLifecycle()
            val profile = profiles.profiles.firstOrNull { it.id == active.id }
            if (active.isKids) LaunchedEffect(controller, profile?.bedtime) { controller.watchBedtime(profile?.bedtime, ::minuteOfDay) }
            val state by controller.state.collectAsStateWithLifecycle()
            // For the picture in the corner and the bedtime. Asked again once the page loads, in case the TV started offline.
            LaunchedEffect(active.id, state.content != null) { if (profile == null) viewModel.loadProfiles() }
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            if (state.bedtime == null) LaunchedEffect(controller, lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.listenForRemote(press) }
            }
            state.bedtime?.let {
                val problem by viewModel.unlockError.collectAsStateWithLifecycle()
                val guest = session?.household?.isGuest == true
                BedtimeScreen(brand, active.name, it, viewModel::switchProfile, viewModel::unlockBedtime.takeUnless { guest }, problem)
                return
            }
            val player by viewModel.player.collectAsStateWithLifecycle()
            val trailer by viewModel.trailer.collectAsStateWithLifecycle()
            // Browsing stays in place underneath, so closing the player returns to the same spot.
            BrowseScreen(
                brandName = brand,
                profileName = active.name,
                profile = profile,
                avatarUrl = profile?.let(viewModel::avatarUrl),
                controller = controller,
                imageUrl = viewModel::imageUrl,
                kids = active.isKids,
                kidsLocked = active.kidsExitPinRequired,
                onSwitchProfile = viewModel::switchProfile,
                onChangeServer = viewModel::changeServer,
                onSignOut = viewModel::signOut,
                playing = player != null || trailer != null,
            )
            player?.let { key(it) { PlayerScreen(it, viewModel::imageUrl, inPip, pipAvailable, onEnterPip) } }
            trailer?.let { TrailerScreen(it, viewModel::closeTrailer) }
        }
    }
}

private fun minuteOfDay(): Int = Calendar.getInstance().let { it[Calendar.HOUR_OF_DAY] * 60 + it[Calendar.MINUTE] }

private const val PIP_LOG = "HearthFlixPip"
