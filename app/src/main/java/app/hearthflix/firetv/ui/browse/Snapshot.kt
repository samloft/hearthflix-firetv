package app.hearthflix.firetv.ui.browse

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val WIDTH = 240
private const val HEIGHT = 135

/**
 * The blurred, darkened page behind a window. Live blur needs Android 12, so this blurs one small
 * picture of the screen, taken as the window opens. Without it the backdrop is only darkened.
 */
@Composable
internal fun BlurredBackdrop(shade: Color) {
    val activity = LocalActivity.current
    val picture by produceState<ImageBitmap?>(null) {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            value = copyScreen(activity)?.let { withContext(Dispatchers.Default) { blur(it) } }
        }
    }
    Box(Modifier.fillMaxSize()) {
        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        Box(Modifier.fillMaxSize().background(shade))
    }
}

@RequiresApi(Build.VERSION_CODES.O)
private suspend fun copyScreen(activity: Activity): Bitmap? = suspendCancellableCoroutine { waiting ->
    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    try {
        PixelCopy.request(
            activity.window, bitmap,
            { result -> waiting.resume(bitmap.takeIf { result == PixelCopy.SUCCESS }) },
            Handler(Looper.getMainLooper()),
        )
    } catch (_: IllegalArgumentException) {
        // The window has nothing drawn yet.
        waiting.resume(null)
    }
}

private fun blur(bitmap: Bitmap): ImageBitmap {
    val pixels = IntArray(WIDTH * HEIGHT)
    bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
    val scratch = IntArray(pixels.size)
    repeat(2) {
        boxBlur(pixels, scratch, WIDTH, HEIGHT, radius = 4)
        boxBlur(scratch, pixels, HEIGHT, WIDTH, radius = 4)
    }
    bitmap.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
    return bitmap.asImageBitmap()
}

/** Blurs along each line and writes the result turned on its side, so a second call blurs the other way. */
internal fun boxBlur(from: IntArray, to: IntArray, width: Int, height: Int, radius: Int) {
    val span = radius * 2 + 1
    for (y in 0 until height) {
        var red = 0
        var green = 0
        var blue = 0
        fun add(x: Int, sign: Int) {
            val pixel = from[y * width + x.coerceIn(0, width - 1)]
            red += sign * (pixel shr 16 and 0xFF)
            green += sign * (pixel shr 8 and 0xFF)
            blue += sign * (pixel and 0xFF)
        }
        for (x in -radius..radius) add(x, 1)
        for (x in 0 until width) {
            to[x * height + y] = (0xFF shl 24) or (red / span shl 16) or (green / span shl 8) or (blue / span)
            add(x + radius + 1, 1)
            add(x - radius, -1)
        }
    }
}
