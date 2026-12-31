package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/** Remembers what was focused on one layer, so focus can go back there when a window above it closes. */
class FocusMemory {
    var last: FocusRequester? = null

    private var held: FocusRequester? = null

    /**
     * Holds the focused control while [covered] by a window and returns to it afterwards. Closing a
     * window briefly focuses whatever comes first underneath, so [last] can't be trusted by then.
     */
    @Composable
    fun ReturnWhenUncovered(covered: Boolean, fallback: FocusRequester? = null) = LaunchedEffect(covered) {
        if (covered) held = last else held?.let {
            held = null
            // The control may be gone, as when its card was removed.
            if (!it.focusWhenReady()) fallback?.focusWhenReady()
        }
    }
}

val LocalFocusMemory = staticCompositionLocalOf { FocusMemory() }

/** Waits for a control to be laid out before focusing it. */
internal suspend fun FocusRequester.focusWhenReady(): Boolean {
    repeat(30) {
        withFrameNanos { }
        if (tryFocus()) return true
    }
    return false
}

/** Requesting focus on a control that has left the screen throws, which here just means "no". */
fun FocusRequester.tryFocus(): Boolean = try {
    requestFocus(FocusDirection.Enter)
} catch (_: IllegalStateException) {
    false
}

@Composable
fun Modifier.remembersFocus(): Modifier {
    val memory = LocalFocusMemory.current
    val requester = remember { FocusRequester() }
    return focusRequester(requester).onFocusChanged { if (it.isFocused) memory.last = requester }
}

/** Left and right stop at the ends of a row instead of jumping to another one. */
fun Modifier.horizontalFocusStop(): Modifier = focusProperties {
    onExit = {
        if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
            cancelFocusChange()
        }
    }
}.focusGroup()

/** Keeps the remote inside a window until it closes. The app itself can still move the focus to one on top. */
fun Modifier.focusTrap(): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection != FocusDirection.Enter) cancelFocusChange() }
}.focusGroup()

/** Scrolls the focused item to the middle, as StreamFlix does in TV mode. */
@OptIn(ExperimentalFoundationApi::class)
object Centred : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
        offset + size / 2 - containerSize / 2
}

/** Centres rows, but shows the very top of the page while the hero or navigation has focus. */
@OptIn(ExperimentalFoundationApi::class)
class PageScroll(private val list: LazyListState) : BringIntoViewSpec {
    var topFocused = false

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (topFocused && list.firstVisibleItemIndex == 0) -list.firstVisibleItemScrollOffset.toFloat()
        else Centred.calculateScrollDistance(offset, size, containerSize)
}
