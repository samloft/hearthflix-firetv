package app.hearthflix.firetv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

/**
 * A one-line text field for forms. The remote passes over it like any button, and the keyboard only opens
 * when it is selected. [modifier] applies to that button. [onDone] runs after typing is finished.
 */
@Composable
fun FormField(
    text: String,
    hint: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    /** No capitals or corrections, for user names. */
    literal: Boolean = false,
    limit: Int = 120,
    onDone: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    val button = remember { FocusRequester() }
    val shape = RoundedCornerShape(12.css)

    Box(Modifier.fillMaxWidth()) {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        Box(
            modifier
                .focusRequester(button)
                .fillMaxWidth()
                .height(54.css)
                .background(Color(0xEB18181C), shape)
                .border(if (focused || editing) 3.css else 1.css, if (focused || editing) Color.White else Sf.white(0.18f), shape)
                .clickable(interaction, indication = null, role = Role.Button) { editing = true }
                .padding(horizontal = 18.css),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) BasicText(hint, style = sfText(18.cssText, 500, Sf.white(0.45f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            else if (!editing) BasicText(
                if (password) "•".repeat(text.length.coerceAtMost(24)) else text,
                style = sfText(18.cssText, 500), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (editing) {
            val field = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
            var entered by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                field.requestFocus()
                keyboard?.show()
            }
            fun finish(done: Boolean) {
                if (!editing) return
                keyboard?.hide()
                // The button underneath never left, so the focus has somewhere to go.
                button.requestFocus()
                editing = false
                if (done) onDone()
            }
            BasicTextField(
                value = value,
                onValueChange = {
                    if (it.text.length <= limit) {
                        value = it
                        if (it.text != text) onChange(it.text)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.css)
                    .focusRequester(field)
                    .onFocusChanged {
                        if (it.isFocused) entered = true else if (entered) editing = false
                    }
                    .onPreviewKeyEvent { event ->
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown, Key.Back -> {
                                if (event.type == KeyEventType.KeyUp) finish(false)
                                true
                            }
                            Key.DirectionCenter -> {
                                if (event.type == KeyEventType.KeyDown) keyboard?.show()
                                true
                            }
                            else -> false
                        }
                    },
                textStyle = sfText(18.cssText, 500),
                singleLine = true,
                cursorBrush = SolidColor(Sf.Red),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    capitalization = if (password || literal) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = !(password || literal),
                    keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { finish(true) },
                    onNext = { finish(true) },
                    onGo = { finish(true) },
                    // Fire TV's keyboard sends this for Back and leaves closing the keyboard to the app.
                    onPrevious = { finish(false) },
                ),
                decorationBox = { inner ->
                    Box(Modifier.padding(horizontal = 18.css), contentAlignment = Alignment.CenterStart) { inner() }
                },
            )
        }
    }
}
