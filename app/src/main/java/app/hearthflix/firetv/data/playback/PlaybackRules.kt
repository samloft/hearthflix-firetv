package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.Chapter
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.SegmentDto
import app.hearthflix.firetv.data.api.SegmentsDto
import app.hearthflix.firetv.data.api.TrickplayInfo
import app.hearthflix.firetv.data.api.normaliseId

// Ported from StreamFlix 1.0.3 (GPL-3.0), 07b-video-player-drawers-and-skip.js. The timings and rules are
// the same, so skipping and Up Next behave as they do on the web. Times are in seconds.

const val TICKS_PER_SECOND = 10_000_000L
const val TICKS_PER_MS = 10_000L

enum class SegmentKind(val label: String) {
    Intro("Skip Intro"), Recap("Skip Recap"), Preview("Skip Preview"), Commercial("Skip Ad"), Credits("Skip Credits"),
}

data class Segment(val kind: SegmentKind, val start: Double, val end: Double)

fun SegmentsDto.toSegments(): List<Segment> {
    fun SegmentDto?.of(kind: SegmentKind) =
        this?.takeIf { it.startSeconds >= 0 && it.endSeconds > it.startSeconds + 2.5 }?.let { Segment(kind, it.startSeconds, it.endSeconds) }
    return listOfNotNull(
        segments.intro.of(SegmentKind.Intro),
        segments.recap.of(SegmentKind.Recap),
        segments.preview.of(SegmentKind.Preview),
        segments.commercial.of(SegmentKind.Commercial),
        segments.credits.of(SegmentKind.Credits),
    ).sortedBy { it.start }
}

/** The part to offer skipping at [position], or null. */
fun segmentAt(position: Double, duration: Double, segments: List<Segment>, dismissed: Set<Segment>): Segment? =
    segments.firstOrNull { segment ->
        segment !in dismissed && position >= segment.start && position < segment.end - 0.8 &&
            // Up Next covers the credits, unless there is a scene after them.
            (segment.kind != SegmentKind.Credits || segment.end < duration - 8)
    }

/** True near the start of a part the profile wants skipped without asking. */
fun skipsAutomatically(segment: Segment, position: Double, mode: String): Boolean {
    val wanted = when (mode) {
        "intro" -> segment.kind == SegmentKind.Intro
        "intro_recap" -> segment.kind == SegmentKind.Intro || segment.kind == SegmentKind.Recap
        else -> false
    }
    return wanted && position < minOf(segment.end - 1.2, segment.start + 6)
}

/** Where the final credits start, or null when that isn't known or a scene follows them. */
fun creditsStart(duration: Double, segments: List<Segment>): Double? {
    val earliest = if (duration > 180) duration * 0.52 else 0.0
    return segments.firstOrNull { it.kind == SegmentKind.Credits && it.start >= earliest && it.end >= duration - 8 }?.start
}

fun isUpNextTime(position: Double, duration: Double, creditsStart: Double?): Boolean {
    if (duration < 60) return false
    val left = duration - position
    if (left <= 0.3) return false
    return if (creditsStart != null) position >= creditsStart && left <= 300 else left <= 35
}

fun upNextCountdown(position: Double, duration: Double): Int =
    minOf(12, maxOf(4, kotlin.math.ceil(duration - position).toInt()))

/** The episode after [current] in the series, across seasons. */
fun episodeAfter(current: MediaItem, episodes: List<MediaItem>): MediaItem? {
    val index = episodes.indexOfFirst { it.key == current.key }.takeIf { it >= 0 } ?: episodes.indexOfFirst {
        current.episodeNumber != null && (it.seasonNumber ?: 1) == (current.seasonNumber ?: 1) && it.episodeNumber == current.episodeNumber
    }
    return if (index < 0) null else episodes.getOrNull(index + 1)
}

/** What to suggest after a film: the first similar one that hasn't been watched. */
fun filmAfter(current: MediaItem, similar: List<MediaItem>): MediaItem? {
    val others = similar.filter { it.key != current.key && it.isMovie }
    return others.firstOrNull { !it.userData.played } ?: others.firstOrNull()
}

data class ChapterSpan(val index: Int, val name: String, val start: Double, val end: Double, val imageTag: String?)

/** Chapters with their lengths. A single chapter isn't worth listing. */
fun chapterSpans(chapters: List<Chapter>, duration: Double): List<ChapterSpan> {
    if (chapters.size < 2) return emptyList()
    return chapters.mapIndexed { i, chapter ->
        val start = maxOf(0.0, chapter.startTicks.toDouble() / TICKS_PER_SECOND)
        val next = chapters.getOrNull(i + 1)?.let { it.startTicks.toDouble() / TICKS_PER_SECOND } ?: duration
        ChapterSpan(i, chapter.name?.trim().orEmpty().ifEmpty { "Chapter ${i + 1}" }, start, maxOf(start, next), chapter.imageTag)
    }
}

/** "1:02:09" or "2:09". */
fun clock(seconds: Double): String {
    val total = maxOf(0L, seconds.toLong())
    val hours = total / 3600
    val minutes = total / 60 % 60
    val secs = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$secs" else "$minutes:$secs"
}

/** One preview picture: which sheet it is on, and where. */
data class PreviewTile(val sheet: Int, val column: Int, val row: Int)

fun TrickplayInfo.tileAt(positionMs: Long): PreviewTile? {
    val perSheet = tileWidth * tileHeight
    if (intervalMs <= 0 || perSheet <= 0 || count <= 0 || width <= 0 || height <= 0) return null
    val picture = (positionMs / intervalMs).toInt().coerceIn(0, count - 1)
    val place = picture % perSheet
    return PreviewTile(picture / perSheet, place % tileWidth, place / tileWidth)
}

/** The preview pictures for a media source, preferring about 320 pixels wide. */
fun MediaItem.previews(mediaSourceId: String?): TrickplayInfo? {
    val sizes = trickplay.entries.firstOrNull { normaliseId(it.key) == normaliseId(mediaSourceId) }?.value ?: trickplay.values.firstOrNull()
    return sizes?.values?.minByOrNull { kotlin.math.abs(it.width - 320) }
}
