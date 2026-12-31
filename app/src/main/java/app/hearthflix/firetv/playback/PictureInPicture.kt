package app.hearthflix.firetv.playback

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import app.hearthflix.firetv.data.playback.pipWindowAspect

/** Picture-in-picture arrived in Android 8. Fire OS 6 is older, so this is checked at run time. */
fun Context.pictureInPictureSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** Puts this activity in a small window of [aspectRatio]. False when the device refuses. */
fun Activity.enterPictureInPicture(aspectRatio: Float): Boolean {
    if (!pictureInPictureSupported()) return false
    val (width, height) = pipWindowAspect(aspectRatio)
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(width, height))
        .build()
    return try {
        enterPictureInPictureMode(params)
    } catch (_: IllegalStateException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
