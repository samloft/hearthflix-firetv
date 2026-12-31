package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.parseIsoMillis
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

// Ported from `openWatchStatsModal` in StreamFlix 1.0.3's 13-user-settings.js (GPL-3.0).

/** A stretch of time to count. With neither [year] nor [days] it is all time. */
data class StatsPeriod(val label: String, val year: Int? = null, val days: Int? = null) {
    val allTime get() = year == null && days == null

    companion object {
        fun choices(now: Long, zone: TimeZone = TimeZone.getDefault()): List<StatsPeriod> {
            val year = CalendarDay.at(now, zone).year
            return listOf(
                StatsPeriod("All Time"), StatsPeriod("$year Year in Review", year = year),
                StatsPeriod("${year - 1}", year = year - 1), StatsPeriod("Last 30 Days", days = 30),
            )
        }
    }
}

data class Tally(val name: String, val count: Int, val id: String? = null)

data class WatchStats(
    val count: Int,
    val minutes: Long,
    val movies: Int,
    val episodes: Int,
    val shows: Int,
    val genres: List<Tally>,
    val decades: List<Tally>,
    val series: List<Tally>,
    val people: List<Tally>,
    val recent: List<MediaItem>,
) {
    val time get() = if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
    val timeHint get() = if (minutes >= 1440) String.format(Locale.US, "%.1f days watched", minutes / 1440.0) else "$count completed"
    val showsHint get() = "$shows unique show${if (shows == 1) "" else "s"}"
}

private class Counter {
    private val counts = LinkedHashMap<String, Tally>()
    fun add(name: String?, id: String? = null) {
        val clean = name?.trim().orEmpty()
        if (clean.isEmpty()) return
        val old = counts[clean]
        counts[clean] = Tally(clean, (old?.count ?: 0) + 1, old?.id ?: id?.ifEmpty { null })
    }
    fun top(limit: Int) = counts.values.sortedByDescending { it.count }.take(limit)
}

/** [history] is newest first. Repeat viewings only count towards all time, because only the latest has a date. */
fun watchStats(history: List<MediaItem>, period: StatsPeriod, now: Long, zone: TimeZone = TimeZone.getDefault()): WatchStats {
    val counted = if (period.allTime) history else history.filter {
        val at = parseIsoMillis(it.userData.lastPlayedDate)
        when {
            at == 0L -> false
            period.days != null -> at >= now - period.days * 86_400_000L
            else -> CalendarDay.at(at, zone).year == period.year
        }
    }
    var ticks = 0L
    val genres = Counter()
    val decades = Counter()
    val series = Counter()
    val people = Counter()
    for (item in counted) {
        val times = if (period.allTime) item.userData.playCount.coerceIn(1, 20) else 1
        ticks += (item.runTimeTicks ?: 0).coerceAtLeast(0) * times
        if (item.isEpisode) series.add(item.seriesName, item.seriesId)
        item.genres.forEach { genres.add(it) }
        item.year?.takeIf { it in 1900..2100 }?.let { decades.add("${it / 10 * 10}s") }
        item.people.take(6).filter { it.type == "Actor" || it.type == "Director" }.forEach { people.add(it.name, it.id) }
    }
    return WatchStats(
        count = counted.size,
        minutes = (ticks / 600_000_000.0).roundToLong(),
        movies = counted.count { it.isMovie },
        episodes = counted.count { it.isEpisode },
        shows = counted.filter { it.isEpisode }.mapNotNull { it.seriesId?.ifEmpty { null } ?: it.seriesName?.ifEmpty { null } }.distinct().size,
        genres = genres.top(6),
        decades = decades.top(5),
        series = series.top(5),
        people = people.top(8),
        recent = counted.distinctBy { it.seriesId?.takeIf { _ -> it.isEpisode } ?: it.id }.take(8),
    )
}
