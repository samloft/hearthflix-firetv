package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.MediaStream
import kotlinx.serialization.Serializable

/** A remembered audio and subtitle choice. It describes tracks by language, as numbers differ between files. */
@Serializable
data class TrackPreference(
    val audioLanguage: String? = null,
    val audioTitle: String? = null,
    val subtitlesOff: Boolean = false,
    val subtitleLanguage: String? = null,
    val subtitleForced: Boolean = false,
    val subtitleHearingImpaired: Boolean = false,
)

@Serializable
data class TrackMemory(
    val rememberSeries: Boolean = false,
    val bySeries: Map<String, TrackPreference> = emptyMap(),
    val default: TrackPreference? = null,
) {
    /** A series' own choice wins over the profile's default. */
    fun preferenceFor(seriesKey: String?): TrackPreference? =
        seriesKey?.takeIf { rememberSeries }?.let { bySeries[it] } ?: default
}

const val SUBTITLES_OFF = -1

fun describeTracks(audio: MediaStream?, subtitle: MediaStream?) = TrackPreference(
    audioLanguage = audio?.language?.lowercase(),
    audioTitle = audio?.title,
    subtitlesOff = subtitle == null,
    subtitleLanguage = subtitle?.language?.lowercase(),
    subtitleForced = subtitle?.isForced == true,
    subtitleHearingImpaired = subtitle?.isHearingImpaired == true,
)

/** The matching audio track's index, or null to leave the choice to the server. */
fun TrackPreference.audioIndexIn(streams: List<MediaStream>): Int? {
    if (audioLanguage == null) return null
    val matching = streams.filter { it.type == "Audio" && it.language?.lowercase() == audioLanguage }
    return (matching.firstOrNull { it.title == audioTitle } ?: matching.firstOrNull { !it.isCommentary } ?: matching.firstOrNull())?.index
}

/** The matching subtitle track's index, [SUBTITLES_OFF], or null when nothing suits. */
fun TrackPreference.subtitleIndexIn(streams: List<MediaStream>): Int? {
    if (subtitlesOff) return SUBTITLES_OFF
    if (subtitleLanguage == null) return null
    return streams.filter { it.type == "Subtitle" && it.language?.lowercase() == subtitleLanguage }.minByOrNull {
        (if (it.isForced != subtitleForced) 4 else 0) +
            (if (it.isHearingImpaired != subtitleHearingImpaired) 2 else 0) + (if (it.isCommentary) 8 else 0)
    }?.takeIf { it.isForced == subtitleForced }?.index
}

private val MediaStream.isCommentary get() = "commentary" in "${title.orEmpty()} ${displayTitle.orEmpty()}".lowercase()
