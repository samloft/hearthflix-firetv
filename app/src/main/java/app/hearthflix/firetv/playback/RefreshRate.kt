package app.hearthflix.firetv.playback

import app.hearthflix.firetv.data.playback.suits
import android.view.Display
import android.view.Window
import app.hearthflix.firetv.data.playback.DisplayMode
import app.hearthflix.firetv.data.playback.matchingMode
import kotlinx.coroutines.delay

/**
 * Switches the TV to a refresh rate that suits the video, and back again afterwards. Fire OS decides which
 * rates apps may use, and some models keep 24 Hz to themselves.
 */
class RefreshRate(private val window: Window) {
    @Suppress("DEPRECATION")
    private val display: Display = window.windowManager.defaultDisplay
    /** The mode the TV was in before this changed anything. */
    private var original: DisplayMode? = null

    private fun Display.Mode.describe() = DisplayMode(modeId, physicalWidth, physicalHeight, refreshRate)

    val current: Float get() = display.mode.refreshRate

    /** Whether there is any other rate at this resolution. */
    val possible: Boolean
        get() {
            val now = display.mode
            return display.supportedModes.any { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight && it.modeId != now.modeId }
        }

    private fun targetFor(fps: Float?, base: DisplayMode) =
        fps?.let { matchingMode(it, base, display.supportedModes.map { mode -> mode.describe() }) }

    /** Whether any rate on offer suits [fps]. */
    fun canMatch(fps: Float): Boolean {
        val base = original ?: display.mode.describe()
        return base.suits(fps) || targetFor(fps, base) != null
    }

    fun wouldChange(fps: Float?): Boolean =
        (targetFor(fps, original ?: display.mode.describe())?.id ?: 0) != window.attributes.preferredDisplayModeId

    /** Returns once the TV has changed over, which can take a few seconds. Null goes back to the usual rate. */
    suspend fun match(fps: Float?) {
        val base = original ?: display.mode.describe().also { original = it }
        val target = targetFor(fps, base)
        val wanted = target?.id ?: 0
        if (window.attributes.preferredDisplayModeId == wanted) return
        prefer(wanted)
        val expected = target?.id ?: base.id
        var waited = 0L
        while (display.mode.modeId != expected && waited < SWITCH_MS) {
            delay(100)
            waited += 100
        }
        // Many TVs stay black for a moment after the signal has changed.
        if (display.mode.modeId == expected) delay(SETTLE_MS)
    }

    fun restore() {
        original = null
        if (window.attributes.preferredDisplayModeId != 0) prefer(0)
    }

    private fun prefer(id: Int) {
        window.attributes = window.attributes.apply { preferredDisplayModeId = id }
    }

    private companion object {
        const val SWITCH_MS = 4_000L
        const val SETTLE_MS = 1_500L
    }
}
