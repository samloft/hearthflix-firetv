package app.hearthflix.firetv.playback

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** YouTube's apps on Fire TV, Android TV and phones. Each is also listed under `queries` in the manifest. */
private val YOUTUBE_APPS = listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.google.android.youtube")

/**
 * Opens a video in the YouTube app, which plays far more smoothly than YouTube's web player on a streaming
 * stick. Returns false when there is no such app. Only those apps are asked, so a browser never opens.
 */
fun openInYouTube(context: Context, videoId: String): Boolean {
    val address = Uri.parse("https://www.youtube.com/watch?v=$videoId")
    return YOUTUBE_APPS.any { app ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, address).setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}
