package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSource
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.Person
import app.hearthflix.firetv.data.api.normaliseId
import app.hearthflix.firetv.data.playback.versions
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

// What a title's page works out from the server's data. The collection showcase, media info, people and
// playlists are ported from StreamFlix 1.0.3 (GPL-3.0): 11-media-detail-modal.js, 11b-manage-media-tools.js,
// 12e-discovery-social-and-downloads.js and 09d-media-hubs-and-readers.js. Contains no Android code.

// People

val Person.image: ImageRef? get() = if (id != null && imageTag != null) ImageRef(id, "Primary", imageTag) else null

val MediaItem.cast: List<Person>
    get() = people.filter { (it.type == "Actor" || it.type == "GuestStar") && it.name.isNotBlank() }.distinctBy { it.id ?: it.name }

val MediaItem.directors: List<Person>
    get() = people.filter { it.type == "Director" && it.name.isNotBlank() }.distinctBy { it.id ?: it.name }

/** "Born Mar 4, 1980 · London, England", or empty when neither is known. */
val MediaItem.personFacts: String
    get() {
        val born = CalendarDay.parse(premiereDate)?.let { "Born ${it.shortMonth} ${it.day}, ${it.year}" }
        return listOfNotNull(born, productionLocations.firstOrNull()?.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

// Collections

enum class CollectionSort(val label: String) {
    Release("Release Order"), Newest("Newest"), Rating("Top Rated");

    /** [items] arrive in release order. */
    fun apply(items: List<MediaItem>): List<MediaItem> = when (this) {
        Release -> items
        Newest -> items.sortedByDescending { it.year ?: 0 }
        Rating -> items.sortedByDescending { it.communityRating ?: 0.0 }
    }
}

data class CollectionProgress(
    val watched: Int,
    val count: Int,
    val runtimeTicks: Long,
    /** What Play starts. */
    val target: MediaItem?,
    /** The first title not yet watched. */
    val nextUnwatched: MediaItem?,
) {
    val percent get() = if (count == 0) 0 else (watched * 100.0 / count).roundToInt()

    /** "Watched 2 of 5 (40%) · 10h 5m total". */
    val summary: String
        get() = "Watched $watched of $count ($percent%)" + formatRuntime(runtimeTicks)?.let { " · $it total" }.orEmpty()

    val playLabel: String
        get() {
            val name = target?.name ?: return "Play"
            return when {
                target.canResume -> "Resume $name"
                watched > 0 && nextUnwatched != null -> "Continue: $name"
                watched == count -> "Rewatch $name"
                else -> "Play $name"
            }
        }
}

fun collectionProgress(items: List<MediaItem>): CollectionProgress {
    val next = items.firstOrNull { !it.userData.played }
    return CollectionProgress(
        watched = items.count { it.userData.played },
        count = items.size,
        runtimeTicks = items.sumOf { maxOf(0L, it.runTimeTicks ?: 0) },
        target = items.firstOrNull { it.canResume } ?: next ?: items.firstOrNull(),
        nextUnwatched = next,
    )
}

// Versions, extras and parts

/** "4K HDR · 22.4 GB". */
val MediaSource.versionDetails: String
    get() {
        val specs = readSpecs(mediaStreams)
        val video = mediaStreams.firstOrNull { it.type == "Video" }
        val picture = listOfNotNull(specs.res ?: video?.height?.let { "${it}p" }, specs.hdr?.let { if (it == "DV") "Dolby Vision" else it })
        return listOfNotNull(picture.joinToString(" ").ifEmpty { null }, formatSize(size)).joinToString(" · ")
    }

fun MediaSource.versionName(index: Int): String = name?.trim()?.ifEmpty { null } ?: "Version ${index + 1}"

/** The name with its details, leaving out any the name already gives. */
fun MediaSource.versionLabel(index: Int): String {
    val title = versionName(index)
    val extra = versionDetails.split(" · ").filter { it.isNotEmpty() && !title.contains(it, ignoreCase = true) }
    return (listOf(title) + extra).joinToString(" · ")
}

/** Theme songs and videos play in the background on other Jellyfin apps, so they aren't listed. */
fun bonusFeatures(items: List<MediaItem>): List<MediaItem> =
    items.filter { it.extraType != "ThemeSong" && it.extraType != "ThemeVideo" && it.mediaType != "Audio" }.distinctBy { it.key }

/** "Behind the Scenes · 12m". */
val MediaItem.extraSubtitle: String
    get() = listOfNotNull(
        when (extraType) {
            "Clip" -> "Clip"
            "Trailer" -> "Trailer"
            "BehindTheScenes" -> "Behind the Scenes"
            "DeletedScene" -> "Deleted Scene"
            "Interview" -> "Interview"
            "Scene" -> "Scene"
            "Sample" -> "Sample"
            "Featurette" -> "Featurette"
            "Short" -> "Short"
            else -> "Extra"
        },
        formatRuntime(runTimeTicks),
    ).joinToString(" · ")

// Media info

data class InfoSection(val title: String, val rows: List<Pair<String, String>>)

fun formatSize(bytes: Long?): String? = when {
    bytes == null || bytes <= 0 -> null
    bytes >= 1_073_741_824 -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
}

/** The web shows everything in Mbps, which makes most sound and subtitles read "0.0 Mbps". */
fun formatBitrate(bits: Int?): String? = when {
    bits == null || bits <= 0 -> null
    bits < 1_000_000 -> "${maxOf(1, bits / 1000)} kbps"
    else -> String.format(Locale.US, "%.1f Mbps", bits / 1_000_000.0)
}

/**
 * The technical details of one version. [showPath] is for administrators: on the web only they can open
 * media info, and the path reveals how the server's disks are laid out.
 */
fun mediaInfo(item: MediaItem, source: MediaSource? = item.versions.firstOrNull(), showPath: Boolean = false): List<InfoSection> {
    fun section(title: String, vararg rows: Pair<String, String?>) =
        InfoSection(title, rows.mapNotNull { (key, value) -> value?.takeIf { it.isNotBlank() }?.let { key to it } })

    fun describe(stream: MediaStream): InfoSection {
        val language = "Language" to languageName(stream.language)
        val own = when (stream.type) {
            "Video" -> listOf(
                "Resolution" to if ((stream.width ?: 0) > 0 && (stream.height ?: 0) > 0) "${stream.width}×${stream.height}" else null,
                "Profile" to stream.profile,
                "Bit depth" to stream.bitDepth?.takeIf { it > 0 }?.let { "$it bit" },
                "Video range" to stream.videoRange,
                "Frame rate" to stream.frameRate?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.2f fps", it) },
            )
            "Audio" -> listOf(language, "Layout" to (stream.channelLayout ?: stream.channels?.takeIf { it > 0 }?.let { "$it ch" }))
            else -> listOf(language, "Forced" to "Yes".takeIf { stream.isForced }, "Default" to "Yes".takeIf { stream.isDefault })
        }
        return section(
            stream.type + if (stream.index >= 0) " #${stream.index}" else "",
            "Codec" to stream.codec?.uppercase(), *own.toTypedArray(),
            "Bitrate" to formatBitrate(stream.bitRate), "Title" to stream.displayTitle,
        )
    }

    val general = section(
        "General",
        "Container" to (source?.container ?: item.container)?.uppercase(),
        "Size" to formatSize(source?.size),
        "Total bitrate" to formatBitrate(source?.bitrate),
        "Path" to source?.path?.takeIf { showPath },
    )
    val streams = source?.mediaStreams?.ifEmpty { null } ?: item.mediaStreams
    return (listOf(general) + streams.map(::describe)).filter { it.rows.isNotEmpty() }
}

private val LANGUAGES: Map<String, String> by lazy {
    // Jellyfin often uses the older three-letter codes, which Java doesn't list.
    val older = mapOf(
        "fre" to "French", "ger" to "German", "dut" to "Dutch", "chi" to "Chinese", "cze" to "Czech", "gre" to "Greek",
        "rum" to "Romanian", "per" to "Persian", "ice" to "Icelandic", "wel" to "Welsh", "slo" to "Slovak",
    )
    Locale.getISOLanguages().associate { code ->
        val locale = Locale.forLanguageTag(code)
        locale.isO3Language to locale.getDisplayLanguage(Locale.ENGLISH)
    } + older
}

/** "English" for "eng". Unknown codes are shown as they are. */
fun languageName(code: String?): String? {
    val clean = code?.trim()?.ifEmpty { null } ?: return null
    if (clean.length == 2) return Locale.forLanguageTag(clean).getDisplayLanguage(Locale.ENGLISH).ifEmpty { clean }
    return LANGUAGES[clean.lowercase()] ?: clean
}

// Playlists

/** This app only plays video, so music playlists are left out. */
fun videoPlaylists(items: List<MediaItem>): List<MediaItem> = items.filter { !it.mediaType.equals("Audio", ignoreCase = true) }

val MediaItem.isPlayableVideo: Boolean
    get() = !isMissing && (mediaType == "Video" || (mediaType == null && type in setOf("Movie", "Episode", "Video", "MusicVideo")))

val MediaItem.canJoinPlaylist: Boolean get() = !isMissing && (isMovie || isSeries || isEpisode || type == "Video")

fun itemCount(count: Int) = if (count == 1) "1 item" else "$count items"

val MediaItem.playlistSubtitle: String get() = childCount?.takeIf { it > 0 }?.let(::itemCount) ?: "Playlist"

/** "Series · S1:E2 · 45m" or "Movie · 1h 42m". */
val MediaItem.entrySubtitle: String
    get() = listOfNotNull(seriesName ?: type.ifEmpty { null }, episodeCode.takeIf { isEpisode }, formatRuntime(runTimeTicks))
        .joinToString(" · ")

fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (from !in indices || to !in indices) this else toMutableList().apply { add(to, removeAt(from)) }

// Upcoming episodes of one series

data class UpcomingEpisode(val episode: MediaItem, val date: CalendarDay?, val daysAway: Int?) {
    /** "Wed, Jan 6", with the year when it isn't this one. */
    fun airDate(thisYear: Int = CalendarDay.at(System.currentTimeMillis()).year): String = date?.let {
        "${it.weekday}, ${it.shortMonth} ${it.day}" + if (it.year != thisYear) ", ${it.year}" else ""
    } ?: "Date to be announced"

    val countdown: String?
        get() = when (val days = daysAway) {
            null -> null
            0 -> "Today"
            1 -> "Tomorrow"
            else -> if (days > 1) "In $days days" else null
        }
}

/**
 * A series' episodes still to come, soonest first. Jellyfin's list starts yesterday and can include
 * episodes that already have a file. Those are in the episode list, so they are left out here.
 */
fun upcomingFor(
    seriesId: String,
    episodes: List<MediaItem>,
    available: List<MediaItem> = emptyList(),
    now: Long = System.currentTimeMillis(),
    zone: TimeZone = TimeZone.getDefault(),
): List<UpcomingEpisode> {
    val series = normaliseId(seriesId)
    val have = available.map { it.key }.toSet()
    val today = CalendarDay.at(now, zone).number
    return byAirDate(episodes).distinctBy { it.key }
        .filter { (it.seriesId == null || normaliseId(it.seriesId) == series) && it.key !in have }
        .map { episode ->
            val date = CalendarDay.parse(episode.premiereDate, zone)
            UpcomingEpisode(episode, date, date?.let { (it.number - today).toInt() })
        }
        .filter { (it.daysAway ?: 0) >= 0 }
}
