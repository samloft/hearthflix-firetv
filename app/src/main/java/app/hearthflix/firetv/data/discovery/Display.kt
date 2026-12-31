package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSpecs
import java.util.Locale

// How a title is described on screen: artwork choice, wording and badges. Contains no Android code.

private const val TICKS_PER_MINUTE = 600_000_000L

data class ImageRef(val itemId: String, val kind: String, val tag: String?) {
    /** The address of artwork held outside the server. */
    val external: String? get() = itemId.takeIf { kind == EXTERNAL }
}

private const val EXTERNAL = "external"

fun externalImage(url: String) = ImageRef(url, EXTERNAL, null)

fun MediaItem.posterImage(): ImageRef? {
    if (isEpisode && seriesId != null && seriesPrimaryImageTag != null) {
        return ImageRef(seriesId, "Primary", seriesPrimaryImageTag)
    }
    return ownImage("Primary") ?: ownImage("Thumb") ?: ownBackdrop()
}

fun MediaItem.wideImage(): ImageRef? {
    ownBackdrop()?.let { return it }
    if (parentBackdropItemId != null && parentBackdropImageTags.isNotEmpty()) {
        return ImageRef(parentBackdropItemId, "Backdrop/0", parentBackdropImageTags.first())
    }
    return ownImage("Primary").takeIf { isEpisode } ?: ownImage("Thumb") ?: ownImage("Primary")
        ?: seriesId?.takeIf { seriesPrimaryImageTag != null }?.let { ImageRef(it, "Primary", seriesPrimaryImageTag) }
}

fun MediaItem.logoImage(): ImageRef? = ownImage("Logo")
    ?: parentLogoItemId?.takeIf { isEpisode && parentLogoImageTag != null }?.let { ImageRef(it, "Logo", parentLogoImageTag) }

fun MediaItem.stillImage(): ImageRef? = ownImage("Primary") ?: wideImage()

private fun MediaItem.ownImage(kind: String) = imageTags[kind]?.let { ImageRef(id, kind, it) }
private fun MediaItem.ownBackdrop() = backdropImageTags.firstOrNull()?.let { ImageRef(id, "Backdrop/0", it) }

/** "1h 42m", or null when the length isn't known. */
fun formatRuntime(ticks: Long?): String? {
    val minutes = ((ticks ?: return null) + TICKS_PER_MINUTE / 2) / TICKS_PER_MINUTE
    return when {
        minutes <= 0 -> null
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}

val MediaItem.ratingText: String?
    get() = communityRating?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it) }

val MediaItem.typeName: String
    get() = when {
        isSeries -> "Series"
        isCollection -> "Collection"
        isEpisode -> "Episode"
        else -> "Film"
    }

/** "2024 · PG-13 · 1h 42m". */
val MediaItem.cardMeta: String
    get() = listOfNotNull(
        year?.toString(),
        officialRating?.takeIf { it.isNotBlank() },
        when {
            isSeries -> "Series"
            isCollection -> "Collection"
            else -> formatRuntime(runTimeTicks)
        },
    ).joinToString(" · ")

/** "S1:E2", or null when the numbers aren't known. */
val MediaItem.episodeCode: String?
    get() = if (seasonNumber != null && episodeNumber != null) "S$seasonNumber:E$episodeNumber" else null

/** How much has been watched, from 0 to 1. */
val MediaItem.progress: Float
    get() {
        val percent = userData.playedPercentage
            ?: runTimeTicks?.takeIf { it > 0 }?.let { userData.positionTicks * 100.0 / it } ?: 0.0
        return (percent / 100).toFloat().coerceIn(0f, 1f)
    }

val MediaItem.canResume: Boolean get() = userData.positionTicks > 0 && !userData.played

val MediaItem.timeLeft: String?
    get() = if (!canResume) null else formatRuntime((runTimeTicks ?: 0) - userData.positionTicks)?.let { "$it left" }

/** The second line of a wide card. */
val MediaItem.wideSubtitle: String
    get() = when {
        isEpisode -> listOfNotNull(episodeCode?.replace(":", " "), name.takeIf { it.isNotEmpty() }).joinToString(" · ")
        else -> timeLeft ?: cardMeta
    }

/** "Airs Jan 4 · S1:E2 · Name", for the upcoming episodes row. */
val MediaItem.upcomingSubtitle: String
    get() {
        val month = premiereDate?.takeIf { it.length >= 10 }?.substring(5, 7)?.toIntOrNull()
        val day = premiereDate?.takeIf { it.length >= 10 }?.substring(8, 10)?.toIntOrNull()
        val airs = if (month in 1..12 && day != null) "Airs ${MONTHS[month!! - 1]} $day" else null
        return listOfNotNull(airs, episodeCode, name.takeIf { it.isNotEmpty() }).joinToString(" · ")
    }

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** The longer badges in the details window. */
fun MediaItem.detailBadges(): List<String> {
    val specs = if (mediaStreams.isEmpty()) mediaSpecs ?: MediaSpecs() else readSpecs(mediaStreams)
    return listOfNotNull(
        criticRating?.takeIf { it > 0 }?.let { "${it.toInt()}% Critics" },
        when (specs.res) { "8K" -> "8K UHD"; "4K" -> "4K UHD"; else -> specs.res },
        if (specs.hdr == "DV") "Dolby Vision" else specs.hdr,
        when (specs.audio) { "ATMOS" -> "Dolby Atmos"; "TRUEHD" -> "TrueHD"; else -> specs.audio },
        "CC".takeIf { mediaStreams.any { it.type == "Subtitle" } },
    ).take(6)
}

/** The episode a series' Play button should start: one in progress, then the first unwatched, then the first. */
fun nextEpisode(episodes: List<MediaItem>): MediaItem? {
    val regular = episodes.filter { (it.seasonNumber ?: 1) > 0 }.ifEmpty { episodes }
    return regular.filter { it.canResume }.maxByOrNull { it.userData.lastPlayedDate.orEmpty() }
        ?: regular.firstOrNull { !it.userData.played }
        ?: regular.firstOrNull()
}

/** Titles whose names match [query], best match first. */
fun searchLocally(items: List<MediaItem>, query: String): List<MediaItem> {
    val wanted = query.trim().lowercase()
    if (wanted.isEmpty()) return emptyList()
    return items.distinctBy { it.key }.mapNotNull { item ->
        val name = item.name.lowercase()
        val score = when {
            name == wanted -> 4
            name.startsWith(wanted) -> 3
            " $wanted" in name -> 2
            wanted in name -> 1
            else -> return@mapNotNull null
        }
        item to score
    }.sortedByDescending { it.second }.map { it.first }
}
