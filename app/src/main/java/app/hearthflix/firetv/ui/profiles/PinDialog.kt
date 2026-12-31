package app.hearthflix.firetv.ui.profiles

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.hearthflix.firetv.PinPrompt
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val SHORTEST_PIN = 4
private const val LONGEST_PIN = 8

@Composable
fun PinDialog(prompt: PinPrompt, imageUrl: String?, onSubmit: (String) -> Unit, onClose: () -> Unit) = CodeDialog(
    // The adult PIN can belong to any adult profile, so its length isn't known in advance.
    length = prompt.length,
    attempt = prompt.attempt,
    error = prompt.error,
    busy = prompt.busy,
    lockedUntil = prompt.lockedUntil,
    onSubmit = onSubmit,
    onClose = onClose,
) {
    Avatar(prompt.profile, imageUrl, Modifier.size(84.css), corner = 10, emojiSize = 40)
    Spacer(Modifier.height(14.css))
    CodeTitle(prompt.title, prompt.message)
}

@Composable
internal fun CodeTitle(title: String, message: String) {
    BasicText(title, style = sfText(24.cssText, 800))
    Spacer(Modifier.height(6.css))
    BasicText(
        message,
        style = sfText(16.cssText, color = Sf.Muted, lineHeight = 24.cssText).copy(textAlign = TextAlign.Center),
    )
}

/**
 * StreamFlix's PIN box with a number pad added, because the web version relies on a keyboard.
 * A dialog has its own window, so focus can't wander to whatever is behind it.
 *
 * @param length how many digits are wanted, or null for a PIN of 4 to 8 that has to be confirmed.
 * @param attempt changes after each wrong code, which clears the boxes.
 * @param lockedUntil when typing is allowed again, as `SystemClock.elapsedRealtime()`, or 0.
 */
@Composable
internal fun CodeDialog(
    length: Int?,
    attempt: Int,
    error: String?,
    busy: Boolean,
    lockedUntil: Long,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
    footer: @Composable ColumnScope.() -> Unit = {},
    /** Shows the digits, for a code that isn't secret. */
    visible: Boolean = false,
    header: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var pin by remember(attempt) { mutableStateOf("") }
        var lockedOut by remember(lockedUntil) { mutableStateOf(lockedUntil > SystemClock.elapsedRealtime()) }
        val shake = remember { Animatable(0f) }
        val firstKey = remember { FocusRequester() }

        val maxLength = length ?: LONGEST_PIN

        LaunchedEffect(Unit) { firstKey.requestFocus() }
        LaunchedEffect(lockedUntil) {
            delay((lockedUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            lockedOut = false
        }
        LaunchedEffect(attempt) {
            if (error != null) shake.animateTo(0f, keyframes {
                durationMillis = 450
                -2f at 45; 4f at 90; -8f at 135; 8f at 180; -8f at 225; 8f at 270; -8f at 315; 4f at 360; -2f at 405
            })
        }

        fun submit() {
            if (!busy && !lockedOut && pin.length >= (length ?: SHORTEST_PIN)) onSubmit(pin)
        }

        fun type(digit: Char) {
            if (busy || lockedOut || pin.length >= maxLength) return
            pin += digit
            if (pin.length == length) submit()
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xD606070A))
                .onPreviewKeyEvent { event ->
                    val digit = event.nativeKeyEvent.number.takeIf { it in '0'..'9' } ?: return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) type(digit)
                    true
                },
            contentAlignment = Alignment.Center,
        ) {
            val shape = RoundedCornerShape(16.css)
            Column(
                Modifier
                    .offset { IntOffset(shake.value.css2px(density), 0) }
                    .width(460.css)
                    .background(Brush.verticalGradient(listOf(Color(0xFF191A21), Color(0xFF13141A))), shape)
                    .border(1.css, Sf.white(0.13f), shape)
                    .padding(26.css),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                header()
                Spacer(Modifier.height(16.css))
                PinBoxes(entered = pin.length, total = length ?: maxOf(SHORTEST_PIN, pin.length), busy = busy, shown = pin.takeIf { visible })
                Spacer(Modifier.height(12.css))
                BasicText(
                    // "Too many wrong PINs" is no longer true once the wait is over.
                    error.takeIf { lockedOut || lockedUntil == 0L }.orEmpty(),
                    Modifier.height(24.css),
                    style = sfText(15.cssText, color = Sf.Error),
                    maxLines = 1,
                )
                Spacer(Modifier.height(10.css))
                NumberPad(
                    firstKey = firstKey,
                    canConfirm = length == null,
                    onDigit = ::type,
                    onDelete = { if (!busy) pin = pin.dropLast(1) },
                    onConfirm = ::submit,
                )
                footer()
            }
        }
    }
}

private fun Float.css2px(density: Float): Int = (this * 2f / 3f * density).roundToInt()

@Composable
private fun PinBoxes(entered: Int, total: Int, busy: Boolean, shown: String?) {
    // Up to eight boxes have to fit in the dialog.
    val width = if (total > 5) 42 else 54
    Row(horizontalArrangement = Arrangement.spacedBy(if (total > 5) 8.css else 12.css)) {
        repeat(total) { index ->
            val filled = index < entered
            val shape = RoundedCornerShape(10.css)
            Box(
                Modifier
                    .size(width.css, 62.css)
                    .background(Sf.white(if (filled) 0.1f else 0.04f), shape)
                    .border(2.css, if (index == entered) Color.White else Sf.white(if (busy) 0.5f else 0.28f), shape),
                contentAlignment = Alignment.Center,
            ) {
                if (busy && index == total / 2) Spinner(22.css)
                else if (filled && shown != null) BasicText(shown[index].toString(), style = sfText(26.cssText, 800))
                else if (filled) Box(Modifier.size(14.css).background(Color.White, CircleShape))
            }
        }
    }
}

@Composable
private fun NumberPad(
    firstKey: FocusRequester,
    canConfirm: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onConfirm: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.css)) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.css)) {
                row.forEach { digit ->
                    PadKey({ onDigit(digit) }, if (digit == '1') Modifier.focusRequester(firstKey) else Modifier) {
                        BasicText(digit.toString(), style = sfText(24.cssText, 700))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.css)) {
            PadKey(onDelete) { SfIcon(SfIcons.ChevronLeft, 24.css) }
            PadKey({ onDigit('0') }) { BasicText("0", style = sfText(24.cssText, 700)) }
            if (canConfirm) PadKey(onConfirm) { SfIcon(SfIcons.Check, 24.css) }
            else Spacer(Modifier.width(92.css))
        }
    }
}

@Composable
private fun PadKey(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.css)
    Box(
        modifier
            .focusOutline(focused, 10.css)
            .size(92.css, 54.css)
            .background(Sf.white(if (focused) 0.16f else 0.06f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
