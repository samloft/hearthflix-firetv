package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.SeerrDetailsDto
import app.hearthflix.firetv.data.api.SeerrRequestDto
import app.hearthflix.firetv.data.api.parseIsoMillis
import java.util.Calendar
import java.util.TimeZone

// The New & Popular tabs and the Coming Soon calendar. Ported from StreamFlix 1.0.3 (GPL-3.0):
// 09a-smart-collections-and-catalog.js, 09b-livetv-and-hub-render.js and 12e-discovery-social-and-downloads.js.

enum class HotTab(val label: String) { All("All"), Trending("Trending"), ComingSoon("Coming Soon"), New("Just Added") }

/** What the New & Popular page loads after it opens. Null means that part is still on its way. */
data class ComingSoon(
    val episodes: List<MediaItem>? = null,
    val requests: List<SeerrRequestDto>? = null,
    val error: String? = null,
) {
    val loading get() = episodes == null || requests == null
    val count get() = episodes.orEmpty().size + requests.orEmpty().size
}

/**
 * Requests still on their way. In Seerr, media status 5 is available and 6 is blocked. The web also lists
 * declined requests (request status 3), which are left out here because they aren't coming.
 */
fun pendingRequests(requests: List<SeerrRequestDto>): List<SeerrRequestDto> = requests
    .filter { it.tmdbId > 0 && it.title.isNotBlank() && it.mediaStatus != 5 && it.mediaStatus != 6 && it.jellyfinMediaId.isNullOrEmpty() }
    .filter { it.requestStatus != 3 }
    .distinctBy { it.requestKey }
    .take(18)

val SeerrRequestDto.isTv get() = mediaType.equals("tv", ignoreCase = true)
val SeerrRequestDto.requestKey get() = "${if (isTv) "tv" else "movie"}:$tmdbId"

/** Artwork from outside the server is only loaded over HTTPS, as on the web. */
val SeerrRequestDto.poster: ImageRef? get() = posterUrl.trim().takeIf { it.startsWith("https://", ignoreCase = true) }?.let(::externalImage)

/** StreamFlix looks up six names per call and labels the rest "Movie #123" or "Series #123". */
val SeerrRequestDto.unnamed get() = title == "${if (isTv) "Series" else "Movie"} #$tmdbId"

fun SeerrRequestDto.filledFrom(details: SeerrDetailsDto): SeerrRequestDto = if (details.title.isBlank()) this else copy(
    title = details.title, year = year.ifEmpty { details.year }, posterUrl = posterUrl.ifEmpty { details.posterUrl },
)

val SeerrRequestDto.status: String
    get() = statusLabel.trim().ifEmpty {
        when {
            (downloadProgress ?: 0) > 0 -> "Downloading · $downloadProgress%"
            mediaStatus == 3 -> "Processing in Seerr"
            mediaStatus == 4 -> "Partially Available"
            else -> "Requested in Seerr"
        }
    }

/** A day on the calendar. [number] counts days since 1970. */
data class CalendarDay(val number: Long, val month: Int, val day: Int) {
    val monthName get() = MONTH_NAMES[month - 1]
    val shortMonth get() = monthName.take(1) + monthName.drop(1).lowercase()
    /** 1 January 1970 was a Thursday. */
    val weekday get() = WEEKDAYS[Math.floorMod(number + 4, 7L).toInt()]
    val year get() = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = number * DAY_MS }[Calendar.YEAR]

    companion object {
        private val DATE_ONLY = Regex("""(\d{4})-(\d{2})-(\d{2})(?:T00:00:00(?:\.0+)?Z?)?""")

        fun at(millis: Long, zone: TimeZone = TimeZone.getDefault()): CalendarDay {
            val local = Calendar.getInstance(zone).apply { timeInMillis = millis }
            return of(local[Calendar.YEAR], local[Calendar.MONTH] + 1, local[Calendar.DAY_OF_MONTH])
        }

        private fun of(year: Int, month: Int, day: Int): CalendarDay {
            val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(year, month - 1, day) }
            return CalendarDay(Math.floorDiv(utc.timeInMillis, DAY_MS), month, day)
        }

        /** Air dates arrive as midnight UTC and mean that date wherever the TV is. */
        fun parse(text: String?, zone: TimeZone = TimeZone.getDefault()): CalendarDay? {
            if (text.isNullOrEmpty()) return null
            val match = DATE_ONLY.matchEntire(text) ?: return parseIsoMillis(text).takeIf { it != 0L }?.let { at(it, zone) }
            val (year, month, day) = match.destructured.toList().map { it.toInt() }
            return if (month in 1..12 && day in 1..31) of(year, month, day) else null
        }
    }
}

private const val DAY_MS = 24 * 3600 * 1000L
private val WEEKDAYS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
private val MONTH_NAMES = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

/** One card in the calendar: an episode or a Seerr request. */
data class CalendarEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val image: ImageRef?,
    val date: CalendarDay?,
    /** Days from today. Null when the date isn't known. */
    val daysAway: Int?,
    val episode: MediaItem? = null,
    val request: SeerrRequestDto? = null,
) {
    val countdown: String?
        get() = when (val days = daysAway) {
            null -> null
            0 -> "Today"
            1 -> "Tomorrow"
            in 2..179 -> "In ${days}d"
            else -> null
        }
}

data class CalendarGroup(val label: String, val entries: List<CalendarEntry>)

/** Soonest first, with undated episodes last. */
fun byAirDate(episodes: List<MediaItem>): List<MediaItem> =
    episodes.sortedBy { parseIsoMillis(it.premiereDate).takeIf { time -> time != 0L } ?: Long.MAX_VALUE }

private val GROUPS = listOf(
    "Recently Released" to 0, "Today" to 1, "Tomorrow" to 2, "This Week" to 7, "Next Week" to 14, "Later" to Int.MAX_VALUE,
)

/**
 * Groups what is coming by how soon it arrives. StreamFlix's list of Seerr requests has no release dates,
 * so those go under "Later" with no date, as they do on the web.
 */
fun comingSoonCalendar(soon: ComingSoon, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): List<CalendarGroup> {
    val today = CalendarDay.at(now, zone)
    val episodes = byAirDate(soon.episodes.orEmpty()).distinctBy { it.key }.map { episode ->
        val date = CalendarDay.parse(episode.premiereDate, zone)
        val code = if (episode.seasonNumber != null && episode.episodeNumber != null) "S${episode.seasonNumber}E${episode.episodeNumber}" else null
        CalendarEntry(
            key = episode.key,
            title = episode.seriesName?.ifEmpty { null } ?: episode.name.ifEmpty { "Episode" },
            subtitle = listOfNotNull(code, episode.name.ifEmpty { null }).joinToString(" · "),
            badge = "TV Episode",
            image = episode.wideImage() ?: episode.posterImage(),
            date = date,
            daysAway = date?.let { (it.number - today.number).toInt() },
            episode = episode,
        )
    }
    val requests = soon.requests.orEmpty().map { request ->
        CalendarEntry(
            key = request.requestKey, title = request.title, subtitle = if (request.isTv) "Requested Series" else "Requested Movie",
            badge = "Seerr", image = request.poster, date = null, daysAway = null, request = request,
        )
    }
    val grouped = (episodes + requests).groupBy { entry -> GROUPS.first { (entry.daysAway ?: 99_999) < it.second }.first }
    return GROUPS.mapNotNull { (label, _) -> grouped[label]?.let { CalendarGroup(label, it) } }
}
