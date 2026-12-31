package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.MediaStream
import kotlin.math.abs
import kotlin.math.roundToInt

// How the picture fills the screen, which refresh rate suits it, and when it will finish. StreamFlix's web
// player has none of these, so they follow what other TV players do. Contains no Android code.

enum class PictureFit(val label: String) {
    Fit("Fit"), Zoom("Zoom"), Stretch("Stretch");

    /** The size to draw a picture of [ratio] at on a screen. When zoomed it is larger than the screen. */
    fun size(ratio: Float, width: Int, height: Int): Pair<Int, Int> {
        if (this == Stretch || ratio <= 0f || width <= 0 || height <= 0) return width to height
        val wider = ratio > width.toFloat() / height
        return if (wider == (this == Fit)) width to (width / ratio).roundToInt() else (height * ratio).roundToInt() to height
    }
}

/**
 * Width and height Android will accept for a picture-in-picture window.
 * The ratio has to sit between 1:2.39 and 2.39:1.
 */
fun pipWindowAspect(ratio: Float): Pair<Int, Int> {
    val safe = (if (ratio > 0f) ratio else 16f / 9f).coerceIn(1f / 2.39f, 2.39f)
    return (safe * 1000).roundToInt().coerceAtLeast(1) to 1000
}

/** When playback will finish, on the same clock as [nowMs]. Null when the length isn't known. */
fun endsAt(nowMs: Long, positionMs: Long, durationMs: Long, speed: Float, laterMs: Long = 0): Long? {
    if (durationMs <= 0) return null
    val left = maxOf(0, durationMs - positionMs) + maxOf(0, laterMs)
    return nowMs + (left / (if (speed > 0) speed else 1f).toDouble()).toLong()
}

/** The time still to come in the later files of a split film. */
val FilmParts.laterMs: Long get() = parts.drop(index + 1).sumOf { (it.runTimeTicks ?: 0) / TICKS_PER_MS }

/** One way a TV can show a picture. */
data class DisplayMode(val id: Int, val width: Int, val height: Int, val hz: Float)

/** Frames a second in the video among [streams], or null if the server doesn't know. */
fun frameRateOf(streams: List<MediaStream>): Float? {
    val video = streams.firstOrNull { it.type == "Video" } ?: return null
    // The average is the truer of the two. The other can be a time base such as 1000.
    return listOfNotNull(video.averageFrameRate, video.frameRate).firstOrNull { it in 10.0..121.0 }?.toFloat()
}

/**
 * The mode that shows every frame of [fps] video for the same length of time, keeping the resolution of
 * [current]. Null when [current] already does, or nothing does. The fastest suitable mode wins, so 25 fps
 * plays at 50 Hz where it can, which keeps the controls smooth.
 */
fun matchingMode(fps: Float, current: DisplayMode, modes: List<DisplayMode>): DisplayMode? {
    if (current.suits(fps)) return null
    return modes.filter { it.width == current.width && it.height == current.height && it.suits(fps) }.maxByOrNull { it.hz }
}

fun DisplayMode.suits(fps: Float): Boolean {
    if (fps <= 0f) return false
    val times = (hz / fps).roundToInt()
    // Tight enough to tell 23.976 from 24, which are 0.1% apart.
    return times in 1..5 && abs(hz / (fps * times) - 1) < 0.0005f
}

/** "23.976", "25". */
fun formatRate(rate: Float): String = String.format(java.util.Locale.ROOT, "%.3f", rate).trimEnd('0').trimEnd('.')
