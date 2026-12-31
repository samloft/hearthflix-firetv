package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.PublicConfigDto

// Timings from StreamFlix 1.0.3 (GPL-3.0): 09c-hero-billboard-and-trailers.js.

/** How long the artwork shows before a trailer starts loading. */
const val PREVIEW_LEAD_IN_MS = 1400L
const val PREVIEW_FADE_IN_MS = 850
const val PREVIEW_FADE_OUT_MS = 650L
private const val PREVIEW_SETTLE_MS = 950L

/**
 * How long a trailer may take to start. The web app allows 3.5 seconds. A streaming stick gets a little
 * longer, because opening a large file can take that long on its own.
 */
const val PREVIEW_PATIENCE_MS = 6_000L

/** After this many trailers in a row fail to start, the hero sticks to artwork until the profile is reopened. */
const val PREVIEW_GIVE_UP = 3

/** The trailers that play behind the hero's text. */
data class PreviewPlan(val durationMs: Long, val soundAllowed: Boolean) {
    companion object {
        fun of(config: PublicConfigDto, wanted: Boolean): PreviewPlan? {
            if (!wanted || !config.enableHeroTrailerPreview) return null
            val seconds = config.heroTrailerPreviewSeconds.let { if (it <= 0) 6 else it }.coerceIn(3, 30)
            return PreviewPlan(seconds * 1000L, config.allowHeroTrailerAudio)
        }
    }
}

/** The title whose trailer previews this slide, or null when the slide never has one. */
val MediaItem.previewId: String?
    get() = when (type) {
        "TvChannel", "Program", "BoxSet" -> null
        "Episode" -> seriesId?.ifEmpty { null } ?: id
        else -> id.ifEmpty { null }
    }

/** A trailer file on the server, ready to play in the hero. [headers] carry the sign-in. */
class HeroPreview(val url: String, val headers: Map<String, String>)

/** Whether this profile wants sound with previews. Like the web app, it is kept on the device. */
interface PreviewSound {
    var on: Boolean
}

class MemoryPreviewSound(override var on: Boolean = false) : PreviewSound

/**
 * The progress bar of one hero slide. It slows down while a trailer loads and stretches so that the
 * trailer can finish, and never runs backwards.
 */
class SlideClock(private val intervalMs: Long, private val previewMs: Long, expectsPreview: Boolean) {
    var progress = 0f
        private set

    private var elapsed = 0L
    private var waiting = expectsPreview
    private var anchor = 0f
    private var phase = 0L
    private var budget = 0L
    private val planned = maxOf(intervalMs, PREVIEW_LEAD_IN_MS + previewMs + PREVIEW_FADE_OUT_MS + PREVIEW_SETTLE_MS)

    val done get() = progress >= 1f

    /** Moves time on. */
    fun advance(ms: Long) {
        elapsed += ms
        phase += ms
        val next = when {
            budget > 0 -> anchor + (1 - anchor) * phase / budget
            waiting -> minOf(0.72f, elapsed.toFloat() / planned)
            else -> elapsed.toFloat() / intervalMs
        }
        progress = maxOf(progress, minOf(1f, next))
    }

    fun started() = stretch(maxOf(previewMs + PREVIEW_FADE_OUT_MS + PREVIEW_SETTLE_MS, intervalMs - elapsed))

    fun unavailable() {
        if (waiting) stretch(maxOf(1800, intervalMs - elapsed))
    }

    fun endedEarly() = stretch((budget - phase).coerceIn(1100, 2200))

    private fun stretch(ms: Long) {
        waiting = false
        anchor = progress
        phase = 0
        budget = ms
    }
}
