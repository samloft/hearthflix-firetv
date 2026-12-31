package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSpecs
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.PublicConfigDto

// Which badges a card shows. Ported from `getEffectiveCardBadgePrefs`, `buildCardMediaBadgesResult` and
// `extractItemMediaSpecs` in StreamFlix 1.0.3's 08b-search-and-hub-cards.js (GPL-3.0).

enum class BadgeStyle { Pills, Strip, Ribbon, Off }

enum class BadgeTone { Monochrome, Tint, Accent }

enum class BadgeKind { Resolution, Range, Audio }

data class SpecBadge(val kind: BadgeKind, val label: String)

/** The badge settings chosen in StreamFlix. */
data class BadgeLook(
    val style: BadgeStyle = BadgeStyle.Pills,
    val icons: Boolean = true,
    val tone: BadgeTone = BadgeTone.Monochrome,
    /** Rank, "New", watched and unwatched counts. */
    val status: Boolean = true,
    val accent: String? = null,
) {
    /** Wide cards have no ribbon, so they use pills. */
    fun styleFor(wide: Boolean) = if (wide && style == BadgeStyle.Ribbon) BadgeStyle.Pills else style
}

/** [style] is the profile's own choice, or the server's when it has none. */
fun badgeLook(config: PublicConfigDto, style: String): BadgeLook {
    val chosen = when (style.trim().lowercase()) {
        "strip" -> BadgeStyle.Strip
        "ribbon" -> BadgeStyle.Ribbon
        "off" -> BadgeStyle.Off
        else -> BadgeStyle.Pills
    }
    return BadgeLook(
        style = chosen,
        icons = config.cardBadgeIconMode.trim().lowercase() != "text",
        tone = when (config.cardBadgeTone.trim().lowercase()) {
            "subtle_tint" -> BadgeTone.Tint
            "accent" -> BadgeTone.Accent
            else -> BadgeTone.Monochrome
        },
        status = chosen != BadgeStyle.Off && config.cardBadgeShowStatus,
        accent = config.customAccentColor,
    )
}

private val NO_BADGES = setOf("Book", "BoxSet", "TvChannel", "Program", "Audio", "MusicAlbum", "Photo", "PhotoAlbum")

/** Quality badges for a card, in the order they are shown. [known] stands in when the item carries no details. */
fun MediaItem.specBadges(config: PublicConfigDto, known: MediaSpecs? = null): List<SpecBadge> {
    if (type in NO_BADGES) return emptyList()
    val specs = mediaSpecs ?: (if (mediaStreams.isNotEmpty()) readSpecs(mediaStreams) else known) ?: return emptyList()
    fun badge(kind: BadgeKind, label: String?, wanted: (String) -> Boolean) =
        label?.takeIf { it.isNotEmpty() && wanted(it) }?.let { SpecBadge(kind, it) }
    return listOfNotNull(
        badge(BadgeKind.Resolution, specs.res) {
            config.cardBadgeShowResolution && (it in setOf("8K", "4K", "1440p") || config.cardBadgeIncludeHd)
        },
        badge(BadgeKind.Range, specs.hdr) { config.cardBadgeShowVideoRange },
        badge(BadgeKind.Audio, specs.audio) {
            config.cardBadgeShowAudio && (it !in setOf("5.1", "7.1") || config.cardBadgeIncludeSurround)
        },
    )
}

/** The two best badges, written along a corner ribbon. */
fun ribbonText(badges: List<SpecBadge>): String {
    val labels = badges.take(2).map { it.label }
    return labels.joinToString(if (labels.sumOf { it.length } > 6) " " else " · ")
}

private val PICTURE_CODECS = setOf("mjpeg", "png", "webp", "bmp", "gif")
private val HDR_WORD = Regex("""\bHDR\b""")
private val DTS_MA_WORD = Regex("""\b(MA|HRA)\b""")

private val MediaStream.isPicture get() = codec.orEmpty().trim().lowercase() in PICTURE_CODECS

/** The same as `ParseCompactMediaSpecs` in the plugin, for titles that come straight from Jellyfin. */
internal fun readSpecs(streams: List<MediaStream>): MediaSpecs {
    var video: MediaStream? = null
    for (stream in streams) {
        if (stream.type != "Video") continue
        val best = video
        if (best == null || (!stream.isPicture &&
                (best.isPicture || (stream.width ?: 0) > (best.width ?: 0) || (stream.height ?: 0) > (best.height ?: 0)))
        ) video = stream
    }
    val width = video?.width ?: 0
    val height = video?.height ?: 0
    val title = "${video?.displayTitle.orEmpty()} ${video?.title.orEmpty()}".uppercase()
    val res = when {
        width >= 7200 || height >= 4200 || "8K" in title || "4320P" in title -> "8K"
        width >= 3800 || height >= 2100 || "4K" in title || "2160P" in title -> "4K"
        width >= 2500 || height >= 1400 || "1440P" in title -> "1440p"
        width >= 1900 || height >= 1040 || "1080P" in title -> "HD"
        else -> null
    }
    val range = "${video?.videoRangeType.orEmpty()} ${video?.videoRange.orEmpty()} ${video?.dolbyVisionTitle.orEmpty()} $title".uppercase()
    val hdr = when {
        video == null -> null
        (video.dolbyVisionProfile ?: 0) > 0 || !video.dolbyVisionTitle.isNullOrBlank() ||
            "DOVI" in range || "DOLBY VISION" in range -> "DV"
        "HDR10+" in range || "HDR10PLUS" in range -> "HDR10+"
        "HDR10" in range -> "HDR10"
        "HLG" in range -> "HLG"
        HDR_WORD.containsMatchIn(range) && "SDR" !in range -> "HDR"
        else -> null
    }
    val audio = streams.filter { it.type == "Audio" }.mapNotNull { stream ->
        val spatial = stream.spatialFormat.orEmpty().uppercase()
        val codec = stream.codec.orEmpty().uppercase()
        val profile = stream.profile.orEmpty().uppercase()
        val text = "${stream.displayTitle.orEmpty()} ${stream.title.orEmpty()} $profile $codec".uppercase()
        when {
            "ATMOS" in spatial || "ATMOS" in text -> 6 to "ATMOS"
            "DTSX" in spatial || listOf("DTS:X", "DTS-X", "DTSX").any { it in text } -> 5 to "DTS:X"
            "TRUEHD" in text -> 4 to "TRUEHD"
            listOf("DTS-HD", "DTSHD", "DTS-MA", "DTS:HD").any { it in text } ||
                ("DTS" in codec && DTS_MA_WORD.containsMatchIn(profile)) -> 3 to "DTS-HD"
            (stream.channels ?: 0) >= 8 -> 2 to "7.1"
            (stream.channels ?: 0) >= 6 -> 1 to "5.1"
            else -> null
        }
    }.maxByOrNull { it.first }?.second
    return MediaSpecs(res, hdr, audio)
}
