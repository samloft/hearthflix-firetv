package app.hearthflix.firetv.ui.server

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import app.hearthflix.firetv.ServerState
import app.hearthflix.firetv.ui.components.ButtonKind
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.GateScaffold
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

@Composable
fun ServerScreen(
    brandName: String,
    initialAddress: String,
    state: ServerState,
    onConnect: (String) -> Unit,
    onCancel: (() -> Unit)?,
) {
    var address by rememberSaveable { mutableStateOf(initialAddress) }
    val fieldFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    if (onCancel != null) BackHandler(onBack = onCancel)

    // Starting on the button keeps the on-screen keyboard closed when the address is already filled in.
    LaunchedEffect(Unit) {
        if (initialAddress.isBlank()) fieldFocus.requestFocus() else buttonFocus.requestFocus()
    }

    GateScaffold(brandName) {
        val shape = RoundedCornerShape(14.css)
        Column(
            Modifier
                .padding(bottom = 68.css)
                .width(560.css)
                .background(Color(0xE00C0C0C), shape)
                .border(1.css, Sf.white(0.14f), shape)
                .padding(horizontal = 38.css, vertical = 36.css),
        ) {
            BasicText("CONNECT", style = sfText(14.cssText, 800, Sf.Red, letterSpacing = 2.cssText))
            Spacer(Modifier.height(8.css))
            BasicText("Your Jellyfin server", style = sfText(30.cssText, 900))
            Spacer(Modifier.height(10.css))
            BasicText(
                "Enter the address of the Jellyfin server this TV should use.",
                style = sfText(17.cssText, color = Sf.Muted, lineHeight = 26.cssText),
            )
            Spacer(Modifier.height(22.css))
            state.error?.let {
                ErrorBox(it, Modifier.fillMaxWidth())
                Spacer(Modifier.height(18.css))
            }

            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val fieldShape = RoundedCornerShape(8.css)
            BasicTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus)
                    // Single-line text fields swallow up and down, which would trap a remote user here.
                    .onPreviewKeyEvent { event ->
                        val direction = when (event.key) {
                            Key.DirectionDown -> FocusDirection.Down
                            Key.DirectionUp -> FocusDirection.Up
                            else -> return@onPreviewKeyEvent false
                        }
                        if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                        true
                    },
                textStyle = sfText(19.cssText, 500),
                singleLine = true,
                cursorBrush = SolidColor(Sf.Red),
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = {
                    buttonFocus.requestFocus()
                    onConnect(address)
                }),
                decorationBox = { field ->
                    Box(
                        Modifier
                            .height(54.css)
                            .background(Color(0xEB18181C), fieldShape)
                            .border(if (focused) 3.css else 1.css, if (focused) Color.White else Sf.white(0.22f), fieldShape)
                            .padding(horizontal = 16.css),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (address.isEmpty()) {
                            BasicText("http://192.168.1.10:8096", style = sfText(19.cssText, 500, Sf.white(0.4f)))
                        }
                        field()
                    }
                },
            )
            Spacer(Modifier.height(18.css))
            SfButton(
                text = if (state.busy) "Connecting…" else "Connect",
                onClick = { onConnect(address) },
                modifier = Modifier.fillMaxWidth().focusRequester(buttonFocus),
                kind = ButtonKind.Primary,
                busy = state.busy,
            )
        }
    }
}
