package app.hearthflix.firetv.ui.pairing

import app.hearthflix.firetv.ui.components.FormField
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.ButtonKind
import app.hearthflix.firetv.LoginState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.activity.compose.BackHandler
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.hearthflix.firetv.data.auth.PairingController
import app.hearthflix.firetv.data.auth.PairingState
import app.hearthflix.firetv.data.auth.QuickConnectController
import app.hearthflix.firetv.data.auth.QuickConnectState
import app.hearthflix.firetv.ui.components.GateScaffold
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

@Composable
fun PairingScreen(
    brandName: String,
    notice: String?,
    controller: PairingController,
    awaitApproval: suspend () -> Unit,
    onChangeServer: () -> Unit,
    login: LoginState = LoginState(),
    onSignIn: (String, String) -> Unit = { _, _ -> },
    onCancelSignIn: () -> Unit = {},
    quickConnect: QuickConnectController? = null,
    awaitQuickConnect: suspend () -> Unit = {},
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val refreshFocus = remember { FocusRequester() }

    var typing by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    LaunchedEffect(typing, linking) { if (!typing && !linking) refreshFocus.requestFocus() }
    // Polling stops while the app is in the background, and while Quick Connect is open.
    LaunchedEffect(controller, lifecycle, linking) {
        if (linking) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { awaitApproval() }
    }
    LaunchedEffect(quickConnect, lifecycle, linking) {
        if (!linking || quickConnect == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { awaitQuickConnect() }
    }

    GateScaffold(
        brandName,
        actions = { SfButton("Switch Server", onChangeServer, icon = SfIcons.Server) },
    ) {
        if (typing) return@GateScaffold LoginForm(brandName, notice, login, onSignIn) {
            onCancelSignIn()
            typing = false
        }
        if (linking && quickConnect != null) return@GateScaffold QuickConnectForm(quickConnect) { linking = false }
        GateCard {
            BasicText("INSTANT SIGN-IN", style = sfText(14.cssText, 800, Sf.Red, letterSpacing = 2.cssText))
            Spacer(Modifier.height(4.css))
            BasicText("Scan with Phone", style = sfText(26.cssText, 800))
            Spacer(Modifier.height(16.css))

            val ready = state as? PairingState.Ready
            QrBox(ready?.pairUrl)
            Spacer(Modifier.height(16.css))
            CodePill(ready?.code ?: "•••-•••")
            Spacer(Modifier.height(12.css))

            val failed = state as? PairingState.Failed
            BasicText(
                when {
                    failed != null -> failed.message
                    ready?.reconnecting == true -> "Connection lost. Trying again…"
                    notice != null -> notice
                    else -> "Point your phone camera at the QR code to unlock $brandName without typing."
                },
                modifier = Modifier.height(46.css),
                style = sfText(
                    16.cssText,
                    color = if (failed != null) Sf.Error else Sf.white(0.68f),
                    lineHeight = 23.cssText,
                ).copy(textAlign = TextAlign.Center),
                maxLines = 2,
            )
            Spacer(Modifier.height(14.css))
            SfButton(
                if (failed != null) "Try again" else "Refresh QR code",
                controller::refresh,
                Modifier.focusRequester(refreshFocus),
                icon = SfIcons.Refresh,
            )
            if (login.quickConnect && quickConnect != null) {
                Spacer(Modifier.height(14.css))
                SfButton("Quick Connect", { linking = true }, icon = SfIcons.Link)
            }
            if (login.adminOnly != null) {
                Spacer(Modifier.height(14.css))
                SfButton(if (login.adminOnly) "Admin Sign-In" else "Sign in with password", { typing = true }, icon = SfIcons.Lock)
            }
        }
    }
}

@Composable
private fun GateCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.css)
    Column(
        Modifier
            .padding(bottom = 48.css)
            .width(400.css)
            .background(Color(0xE00C0C10), shape)
            .border(1.css, Sf.white(0.12f), shape)
            .drawWithContent {
                drawContent()
                val inset = 16.css.toPx()
                drawLine(
                    Sf.Red.copy(alpha = 0.72f),
                    Offset(inset, 1.css.toPx()),
                    Offset(size.width - inset, 1.css.toPx()),
                    2.css.toPx(),
                )
            }
            .padding(horizontal = 24.css, vertical = 26.css),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** The TV Quick Connect screen from StreamFlix's sign-in page. */
@Composable
private fun QuickConnectForm(controller: QuickConnectController, onBack: () -> Unit) {
    val state by controller.state.collectAsStateWithLifecycle()
    val refreshFocus = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { refreshFocus.requestFocus() }
    val ready = state as? QuickConnectState.Ready
    val failed = state as? QuickConnectState.Failed
    GateCard {
        BasicText("QUICK CONNECT", style = sfText(14.cssText, 800, Sf.Red, letterSpacing = 2.cssText))
        Spacer(Modifier.height(4.css))
        BasicText("Quick Connect", style = sfText(26.cssText, 800))
        Spacer(Modifier.height(16.css))
        CodePill(ready?.code ?: if (failed != null) "---" else "••••••")
        Spacer(Modifier.height(12.css))
        BasicText(
            when {
                failed != null -> failed.message
                ready?.reconnecting == true -> "Connection lost. Trying again…"
                ready != null -> "Enter this code under Quick Connect on your phone or browser to sign in."
                else -> "Requesting Quick Connect code…"
            },
            modifier = Modifier.height(69.css),
            style = sfText(
                16.cssText,
                color = if (failed != null) Sf.Error else Sf.white(0.68f),
                lineHeight = 23.cssText,
            ).copy(textAlign = TextAlign.Center),
            maxLines = 3,
        )
        Spacer(Modifier.height(14.css))
        SfButton("Refresh Quick Connect code", controller::refresh, Modifier.focusRequester(refreshFocus), icon = SfIcons.Refresh)
        Spacer(Modifier.height(14.css))
        SfButton("Back to Sign-In", onBack, icon = SfIcons.Qr)
    }
}

@Composable
internal fun QrBox(url: String?, label: String = "Sign-in QR code") {
    Box(
        Modifier.size(224.css).background(Color.White, RoundedCornerShape(14.css)).padding(10.css),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null) {
            Spinner(36.css, color = Sf.Red)
        } else {
            val code = remember(url) { qrBitmap(url) }
            // Unfiltered scaling keeps the squares sharp enough to scan from across a room.
            Image(code, label, Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
        }
    }
}

@Composable
internal fun CodePill(code: String) {
    val shape = RoundedCornerShape(9.css)
    Box(
        Modifier
            .background(Sf.white(0.08f), shape)
            .border(1.css, Sf.white(0.16f), shape)
            .padding(horizontal = 16.css, vertical = 7.css),
    ) {
        BasicText(code, style = sfText(24.cssText, 900, letterSpacing = 0.16.em).copy(fontFamily = FontFamily.Monospace))
    }
}

private fun qrBitmap(text: String): ImageBitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
    val pixels = IntArray(matrix.width * matrix.height) { index ->
        if (matrix[index % matrix.width, index / matrix.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Signing in with a Jellyfin account. The password is only held while this form is open. */
@Composable
private fun LoginForm(brandName: String, notice: String?, state: LoginState, onSignIn: (String, String) -> Unit, onBack: () -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    val submit = remember { FocusRequester() }
    val admin = state.adminOnly == true
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { first.requestFocus() }
    val shape = RoundedCornerShape(14.css)
    Column(
        Modifier.padding(bottom = 48.css).width(520.css).background(Color(0xE00C0C0C), shape)
            .border(1.css, Sf.white(0.14f), shape).padding(horizontal = 38.css, vertical = 34.css),
        verticalArrangement = Arrangement.spacedBy(16.css),
    ) {
        BasicText(if (admin) "SERVER OWNER" else "SIGN IN", style = sfText(14.cssText, 800, Sf.Red, letterSpacing = 2.cssText))
        BasicText(if (admin) "Admin Sign-In" else "Sign in to $brandName", style = sfText(30.cssText, 800), maxLines = 1)
        BasicText(
            if (admin) "This server only accepts a password from a Jellyfin administrator. Everyone else can use the QR code."
            else "Use your Jellyfin username and password.",
            style = sfText(16.cssText, color = Sf.Muted, lineHeight = 24.cssText),
        )
        (state.error ?: notice)?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
        FormField(username, if (admin) "Administrator username" else "Jellyfin username", Modifier.focusRequester(first), literal = true, limit = 128, onDone = { second.requestFocus() }) { username = it }
        FormField(password, "Password", Modifier.focusRequester(second), password = true, limit = 512, onDone = { submit.requestFocus() }) { password = it }
        SfButton(
            if (state.busy) "Signing in…" else if (admin) "Sign in as Administrator" else "Sign In",
            { onSignIn(username, password) }, Modifier.fillMaxWidth().padding(top = 6.css).focusRequester(submit),
            kind = ButtonKind.Primary, busy = state.busy,
        )
        SfButton("Use QR code instead", onBack, Modifier.fillMaxWidth(), icon = SfIcons.Qr)
    }
}
