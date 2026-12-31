package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSource
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.normaliseId

// Choices made on a title's page before it plays, and the order things play in. Contains no Android code.

/** The version and tracks chosen for one title. Null leaves that choice to the usual rules. */
data class PlayChoice(
    val itemId: String,
    val sourceId: String? = null,
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
) {
    val tracksChosen get() = audioIndex != null || subtitleIndex != null

    fun isFor(item: MediaItem) = normaliseId(itemId) == item.key
}

/** A title's versions. Older replies only list tracks on the item itself. */
val MediaItem.versions: List<MediaSource>
    get() = mediaSources.ifEmpty { if (mediaStreams.isEmpty()) emptyList() else listOf(MediaSource(mediaStreams = mediaStreams)) }

val MediaSource.audioTracks get() = mediaStreams.filter { it.type == "Audio" }
val MediaSource.subtitleTracks get() = mediaStreams.filter { it.type == "Subtitle" }

val MediaStream.trackName: String get() = displayTitle ?: title ?: language ?: "Track $index"

/** What will play when Play is pressed. */
data class PlannedTracks(val source: MediaSource, val audioIndex: Int?, val subtitleIndex: Int) {
    val audio: MediaStream? get() = source.audioTracks.firstOrNull { it.index == audioIndex }
    val subtitle: MediaStream? get() = source.subtitleTracks.firstOrNull { it.index == subtitleIndex }
}

/** Works out the same tracks the player will use, so the page shows what pressing Play gives. */
fun planTracks(item: MediaItem, choice: PlayChoice?, remembered: TrackPreference?): PlannedTracks? {
    val chosen = choice?.takeIf { it.isFor(item) }
    val versions = item.versions
    val source = versions.firstOrNull { chosen?.sourceId != null && it.id == chosen.sourceId } ?: versions.firstOrNull() ?: return null
    val audio = source.audioTracks
    val subtitles = source.subtitleTracks
    fun Int?.inAudio() = this?.takeIf { index -> audio.any { it.index == index } }
    fun Int?.inSubtitles() = this?.takeIf { index -> index == SUBTITLES_OFF || subtitles.any { it.index == index } }
    return PlannedTracks(
        source,
        chosen?.audioIndex.inAudio() ?: remembered?.audioIndexIn(source.mediaStreams) ?: source.defaultAudioStreamIndex.inAudio()
            ?: (audio.firstOrNull { it.isDefault } ?: audio.firstOrNull())?.index,
        chosen?.subtitleIndex.inSubtitles() ?: remembered?.subtitleIndexIn(source.mediaStreams)
            ?: source.defaultSubtitleStreamIndex.inSubtitles() ?: SUBTITLES_OFF,
    )
}

/** Titles to play one after another, such as a playlist. [index] is the one playing. */
data class PlayQueue(val name: String, val items: List<MediaItem>, val index: Int = 0) {
    val current: MediaItem? get() = items.getOrNull(index)
    val next: MediaItem? get() = items.getOrNull(index + 1)
    fun at(index: Int) = copy(index = index.coerceIn(0, maxOf(0, items.lastIndex)))
}

/** A film split across several files. [parts] starts with the film itself. */
data class FilmParts(val parts: List<MediaItem>, val index: Int = 0) {
    val film: MediaItem get() = parts.first()
    val next: MediaItem? get() = parts.getOrNull(index + 1)
    val label get() = "Part ${index + 1} of ${parts.size}"

    /** A later part, carrying the film's name and artwork so the player still shows the film. */
    fun part(index: Int): MediaItem = if (index == 0) film else parts[index].copy(
        name = film.name, type = film.type, overview = film.overview, year = film.year,
        officialRating = film.officialRating, communityRating = film.communityRating,
        seriesId = film.seriesId, seriesName = film.seriesName, seasonNumber = film.seasonNumber,
        episodeNumber = film.episodeNumber, seriesPrimaryImageTag = film.seriesPrimaryImageTag,
        parentBackdropItemId = if (film.backdropImageTags.isNotEmpty()) film.id else film.parentBackdropItemId,
        parentBackdropImageTags = film.backdropImageTags.ifEmpty { film.parentBackdropImageTags },
        partCount = null,
    )
}
