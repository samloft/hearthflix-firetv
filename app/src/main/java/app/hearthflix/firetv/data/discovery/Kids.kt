package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem

// Ported from StreamFlix 1.0.3's 12b-kids-mode.js (GPL-3.0). Names, order and matching are the same.

/** The "Kids Worlds" above the rows on a Kids home page. Each one narrows the page to a kind of title. */
enum class KidsWorld(val id: String, val label: String, val emoji: String, private val genres: List<String> = emptyList()) {
    All("all", "All Kids", "🌟"),
    Animation("animation", "Animation", "🎨", listOf("animation", "anime", "cartoon")),
    Family("family", "Family", "🧸", listOf("family", "kids", "children")),
    Adventure("adventure", "Adventure", "🚀", listOf("adventure", "action", "sci-fi")),
    Comedy("comedy", "Silly & Funny", "😂", listOf("comedy", "funny")),
    Fantasy("fantasy", "Magic & Fantasy", "🦄", listOf("fantasy", "magic", "fairy")),
    Short("short", "Quick Watch", "⚡");

    operator fun contains(item: MediaItem): Boolean = when (this) {
        All -> true
        Short -> item.isEpisode || (item.runTimeTicks ?: 0) in 1..35 * TICKS_PER_MINUTE
        else -> item.genres.any { genre -> genres.any { genre.contains(it, ignoreCase = true) } }
    }

    companion object {
        private const val TICKS_PER_MINUTE = 600_000_000L

        /** The worlds that have something in them, or none when there would be nothing to choose between. */
        fun available(titles: List<MediaItem>): List<KidsWorld> {
            if (titles.size < 2) return emptyList()
            return entries.filter { world -> titles.any { it in world } }.takeIf { it.size > 1 }.orEmpty()
        }
    }
}
