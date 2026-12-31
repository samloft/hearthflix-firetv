package app.hearthflix.firetv.ui.player

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.viewinterop.AndroidView
import app.hearthflix.firetv.ui.browse.focusWhenReady
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css

/**
 * Plays a YouTube trailer. YouTube only allows its own web player, so this is the one place the app uses a
 * web view: it shows StreamFlix's trailer page, just the clip, and can't go anywhere else.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerScreen(url: String, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    var loading by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(true) }
    var web by remember { mutableStateOf<WebView?>(null) }

    fun send(command: String) = web?.evaluateJavascript("window.postMessage({target:'streamflix-yt',cmd:'$command'},'*')", null)

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.Back -> false
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            playing = !playing
                            send(if (playing) "playVideo" else "pauseVideo")
                        }
                        true
                    }
                    else -> true
                }
            }
            .focusRequester(focus).focusable(),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    // Without this the page is told its window has no height.
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(Color.BLACK)
                    // The remote stays with the app, so it can't wander into YouTube's links.
                    isFocusable = false
                    isFocusableInTouchMode = false
                    keepScreenOn = true
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                            if (message.message() == ENDED) onClose()
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame
                        override fun onPageFinished(view: WebView, address: String) {
                            loading = false
                            view.evaluateJavascript(REPORT_END, null)
                        }
                    }
                    loadUrl(url)
                    web = this
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = {
                it.loadUrl("about:blank")
                it.destroy()
            },
        )
        if (loading) Spinner(52.css, color = Sf.Red)
    }
}

private const val ENDED = "streamflix-trailer-ended"

/** YouTube's player posts its state to the page. State 0 means the clip has finished. */
private const val REPORT_END = """
    window.addEventListener('message', function (event) {
        try {
            var data = typeof event.data === 'string' ? JSON.parse(event.data) : event.data;
            var state = data.event === 'onStateChange' ? data.info : (data.info || {}).playerState;
            if (state === 0) console.log('$ENDED');
        } catch (e) { }
    });
"""
