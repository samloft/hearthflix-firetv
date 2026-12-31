package app.hearthflix.firetv.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * A title. StreamFlix's discovery endpoints and Jellyfin's own endpoints use the same PascalCase
 * names, so one class covers both. Streams, people and studios only come from Jellyfin's item call.
 */
@Serializable
data class MediaItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("LocationType") val locationType: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("ProductionYear") val year: Int? = null,
    @SerialName("PremiereDate") val premiereDate: String? = null,
    @SerialName("DateCreated") val dateCreated: String? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("CommunityRating") val communityRating: Double? = null,
    @SerialName("CriticRating") val criticRating: Double? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("Taglines") val taglines: List<String> = emptyList(),
    @SerialName("Status") val status: String? = null,
    @SerialName("ChildCount") val childCount: Int? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
    @SerialName("ParentIndexNumber") val seasonNumber: Int? = null,
    @SerialName("IndexNumber") val episodeNumber: Int? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropImageTags: List<String> = emptyList(),
    @SerialName("UserData") val userData: UserData = UserData(),
    @SerialName("MediaSpecs") val mediaSpecs: MediaSpecs? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStream> = emptyList(),
    @SerialName("People") val people: List<Person> = emptyList(),
    @SerialName("Studios") val studios: List<NamedItem> = emptyList(),
    @SerialName("ParentLogoItemId") val parentLogoItemId: String? = null,
    @SerialName("ParentLogoImageTag") val parentLogoImageTag: String? = null,
    @SerialName("Chapters") val chapters: List<Chapter> = emptyList(),
    /** By media source, then by picture width. */
    @SerialName("Trickplay") val trickplay: Map<String, Map<String, TrickplayInfo>> = emptyMap(),
    /** One for each version of the title, such as a 4K and a 1080p file. */
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("Container") val container: String? = null,
    @SerialName("MediaType") val mediaType: String? = null,
    /** More than one when a film is split across several files. */
    @SerialName("PartCount") val partCount: Int? = null,
    @SerialName("SpecialFeatureCount") val specialFeatureCount: Int? = null,
    @SerialName("ExtraType") val extraType: String? = null,
    /** Names one entry in a playlist, which can hold the same title twice. */
    @SerialName("PlaylistItemId") val playlistItemId: String? = null,
    @SerialName("ProductionLocations") val productionLocations: List<String> = emptyList(),
) {
    @Transient
    val key: String = normaliseId(id)

    /** Milliseconds since 1970, or 0 when unknown. */
    @Transient
    val createdAt: Long = parseIsoMillis(dateCreated)

    val isSeries get() = type == "Series"
    val isEpisode get() = type == "Episode"
    val isMovie get() = type == "Movie"
    val isCollection get() = type == "BoxSet"
    val isPlaylist get() = type == "Playlist"
    val hasParts get() = (partCount ?: 0) > 1
    /** An episode Jellyfin knows about but has no file for. */
    val isMissing get() = locationType == "Virtual"
    val hasBackdrop get() = backdropImageTags.isNotEmpty() || parentBackdropImageTags.isNotEmpty()
}

@Serializable
data class UserData(
    @SerialName("PlaybackPositionTicks") val positionTicks: Long = 0,
    @SerialName("PlayCount") val playCount: Int = 0,
    @SerialName("IsFavorite") val isFavorite: Boolean = false,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
    @SerialName("UnplayedItemCount") val unplayedCount: Int? = null,
    @SerialName("LastPlayedDate") val lastPlayedDate: String? = null,
)

/** StreamFlix's compact badge data. */
@Serializable
data class MediaSpecs(val res: String? = null, val hdr: String? = null, val audio: String? = null)

@Serializable
data class MediaStream(
    @SerialName("Type") val type: String = "",
    @SerialName("Index") val index: Int = -1,
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Profile") val profile: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("VideoRange") val videoRange: String? = null,
    @SerialName("VideoRangeType") val videoRangeType: String? = null,
    @SerialName("VideoDoViTitle") val dolbyVisionTitle: String? = null,
    @SerialName("DvProfile") val dolbyVisionProfile: Int? = null,
    @SerialName("AudioSpatialFormat") val spatialFormat: String? = null,
    @SerialName("BitRate") val bitRate: Int? = null,
    @SerialName("BitDepth") val bitDepth: Int? = null,
    @SerialName("RealFrameRate") val frameRate: Double? = null,
    @SerialName("AverageFrameRate") val averageFrameRate: Double? = null,
    @SerialName("ChannelLayout") val channelLayout: String? = null,
    @SerialName("IsForced") val isForced: Boolean = false,
    @SerialName("IsHearingImpaired") val isHearingImpaired: Boolean = false,
    @SerialName("IsExternal") val isExternal: Boolean = false,
    @SerialName("IsTextSubtitleStream") val isText: Boolean = false,
    /** How the server will supply a subtitle track. Only set in a playback reply. */
    @SerialName("DeliveryMethod") val deliveryMethod: String? = null,
    @SerialName("DeliveryUrl") val deliveryUrl: String? = null,
)

@Serializable
data class Person(
    @SerialName("Id") val id: String? = null,
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String? = null,
    @SerialName("Role") val role: String? = null,
    @SerialName("PrimaryImageTag") val imageTag: String? = null,
)

@Serializable
data class NamedItem(@SerialName("Name") val name: String = "")

@Serializable
data class ItemsDto(
    @SerialName("Items") val items: List<MediaItem> = emptyList(),
    @SerialName("TotalRecordCount") val total: Int = 0,
)

/** The choices Jellyfin offers for filtering a list of titles. */
@Serializable
data class FiltersDto(
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("OfficialRatings") val ratings: List<String> = emptyList(),
    @SerialName("Years") val years: List<Int> = emptyList(),
)

@Serializable
data class NewPlaylist(
    @SerialName("Name") val name: String,
    @SerialName("Ids") val ids: List<String>,
    @SerialName("UserId") val userId: String,
    @SerialName("MediaType") val mediaType: String,
    @SerialName("IsPublic") val isPublic: Boolean,
)

@Serializable
data class PlaylistCreated(@SerialName("Id") val id: String = "")

@Serializable
data class PositionUpdate(@SerialName("PlaybackPositionTicks") val positionTicks: Long)

@Serializable
data class BootstrapDto(
    val ok: Boolean = false,
    val profileId: String? = null,
    val isKids: Boolean = false,
    val preferences: PreferencesDto = PreferencesDto(),
    val hub: HubDto = HubDto(),
)

@Serializable
data class PreferencesDto(
    val cardBadgeStyle: String = "pills",
    val autoplayNextEpisode: Boolean = true,
    val autoplayPreviews: Boolean = true,
    val autoSkipIntroMode: String = "off",
    val homeRowOrder: List<String> = emptyList(),
    val homeHiddenRows: List<String> = emptyList(),
    val navOrder: List<String> = emptyList(),
)

/** `SaveProfileUiPreferencesRequest`. Anything left null stays as it is on the server. */
@Serializable
data class SavePreferences(
    val resetToDefault: Boolean? = null,
    /** Empty to follow the server. */
    val cardBadgeStyle: String? = null,
    val homeRowOrder: List<String>? = null,
    val homeHiddenRows: List<String>? = null,
    val navHiddenBuiltIns: List<String>? = null,
    val navLibraryIds: List<String>? = null,
    val navOrder: List<String>? = null,
    val navLibrariesConfigured: Boolean? = null,
    val autoSkipIntroMode: String? = null,
    val autoplayNextEpisode: Boolean? = null,
    val autoplayPreviews: Boolean? = null,
)

@Serializable
data class PreferencesReply(val ok: Boolean = false, val preferences: PreferencesDto = PreferencesDto())

@Serializable
data class LayoutReply(val ok: Boolean = false, val profile: ProfileUiDto = ProfileUiDto())

@Serializable
data class HubDto(
    val views: List<MediaItem> = emptyList(),
    val userHomePreferences: HomePreferencesDto = HomePreferencesDto(),
    val libraryLatest: List<LibraryLatestDto> = emptyList(),
    val resumeItems: List<MediaItem> = emptyList(),
    val nextUpItems: List<MediaItem> = emptyList(),
    val favoriteItems: List<MediaItem> = emptyList(),
    val allMovies: List<MediaItem> = emptyList(),
    val allSeries: List<MediaItem> = emptyList(),
    val collectionsItems: List<MediaItem> = emptyList(),
    val filteredHeroPool: List<MediaItem> = emptyList(),
    val totalMoviesCount: Int = 0,
    val totalSeriesCount: Int = 0,
    val totalCollectionsCount: Int = 0,
    val popularScores: Map<String, Double> = emptyMap(),
)

@Serializable
data class HomePreferencesDto(
    val hasCustomHomeSections: Boolean = false,
    val homeSections: List<String> = emptyList(),
    val orderedViews: List<String> = emptyList(),
    val latestItemsExcludes: List<String> = emptyList(),
    val myMediaExcludes: List<String> = emptyList(),
    val hidePlayedInLatest: Boolean = false,
)

@Serializable
data class LibraryLatestDto(
    val id: String = "",
    val name: String = "Library",
    val collectionType: String? = null,
    val items: List<MediaItem> = emptyList(),
)

/**
 * The parts of `GET /StreamFlix/PublicConfig` that shape the home page. The client API doesn't return
 * these. The web app reads them from here, and every value falls back to StreamFlix's own default.
 */
@Serializable
data class PublicConfigDto(
    val serverId: String = "",
    val top10SelectionMode: String = "most_played",
    val heroRotationSeconds: Int = 9,
    val heroSlideCount: Int = 8,
    val heroSelectionMode: String = "recent",
    val heroContentType: String = "all",
    val heroLibraryIds: List<String> = emptyList(),
    val enableHeroTrailerPreview: Boolean = true,
    val heroTrailerPreviewSeconds: Int = 6,
    val allowHeroTrailerAudio: Boolean = true,
    val allowTvQuickConnect: Boolean = false,
    /** True only when StreamFlix TV Quick Connect and Jellyfin Quick Connect are both on. */
    val quickConnectEnabled: Boolean = false,
    val cardBadgeStyle: String = "pills",
    val showLibrariesInNav: Boolean = true,
    val navHiddenBuiltIns: List<String> = emptyList(),
    val navLibraryIds: List<String> = emptyList(),
    val navOrder: List<String> = emptyList(),
    val homeRowOrder: List<String> = emptyList(),
    val homeHiddenRows: List<String> = emptyList(),
    val cardBadgeIconMode: String = "icons",
    val cardBadgeTone: String = "monochrome",
    val customAccentColor: String? = null,
    val cardBadgeShowResolution: Boolean = true,
    val cardBadgeIncludeHd: Boolean = false,
    val cardBadgeShowVideoRange: Boolean = true,
    val cardBadgeShowAudio: Boolean = true,
    val cardBadgeIncludeSurround: Boolean = false,
    val cardBadgeShowStatus: Boolean = true,
    val enableRichDetailBadges: Boolean = true,
    val enableCollectionShowcase: Boolean = true,
    /** My List filters and the Continue Watching clean-up. */
    val enableMyListTools: Boolean = true,
    /** Whether any adult profile has a PIN, which decides how a Kids profile is locked. */
    val hasAnyAdultPin: Boolean = false,
    /** Whether the open profile belongs to an administrator. */
    val isAdmin: Boolean = false,
    val isGuestPass: Boolean = false,
    val enableGuestPasses: Boolean = false,
    val seerrAllowKids: Boolean = false,
    val profiles: List<ProfileUiDto> = emptyList(),
    val showcaseItems: List<ShowcaseItemDto> = emptyList(),
)

/** A title for the artwork wall. The server only picks titles that everyone on the picker may see. */
@Serializable
data class ShowcaseItemDto(
    val id: String = "",
    val name: String = "",
    val hasBackdrop: Boolean = false,
    val hasPrimary: Boolean = true,
)

@Serializable
data class ProfileUiDto(
    val id: String = "",
    val uiPrefsCustomized: Boolean = false,
    val cardBadgeStyleOverride: String = "",
    val customHomeRowOrder: List<String> = emptyList(),
    val customHomeHiddenRows: List<String> = emptyList(),
    val customNavHiddenBuiltIns: List<String> = emptyList(),
    val customNavLibraryIds: List<String> = emptyList(),
    val customNavOrder: List<String> = emptyList(),
    val customNavLibrariesConfigured: Boolean = false,
    val name: String = "",
    val avatarEmoji: String = "",
    val avatarColorHex: String = "",
    val isKids: Boolean = false,
    val isExternalUser: Boolean = false,
    val canManageGuestPasses: Boolean = false,
    /** Below zero when this profile may not request anything. */
    val seerrRequestQuota: Int = 0,
)

fun normaliseId(id: String?): String = id.orEmpty().replace("-", "").lowercase()

/**
 * Reads the date and time from an ISO 8601 string as UTC. `java.time` needs API 26, and the server
 * sends seven decimal places, which older parsers reject. Fractions are ignored.
 */
fun parseIsoMillis(text: String?): Long {
    if (text == null || text.length < 19) return 0
    fun part(from: Int, to: Int) = text.substring(from, to).toIntOrNull()
    val year = part(0, 4) ?: return 0
    val month = part(5, 7) ?: return 0
    val day = part(8, 10) ?: return 0
    val hour = part(11, 13) ?: return 0
    val minute = part(14, 16) ?: return 0
    val second = part(17, 19) ?: return 0
    // Days since 1970, counting years from March so the leap day falls at the end.
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = Math.floorDiv(y, 400L)
    val yearOfEra = y - era * 400
    val dayOfYear = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
    val days = era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
    return ((days * 24 + hour) * 60 + minute) * 60_000 + second * 1000L
}

@Serializable
data class SeerrRequestsDto(val requests: List<SeerrRequestDto> = emptyList())

/** A title requested through Seerr, or one that can be. StreamFlix sends no release date with it. */
@Serializable
data class SeerrRequestDto(
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val title: String = "",
    val year: String = "",
    val posterUrl: String = "",
    val requestStatus: Int = 0,
    val mediaStatus: Int = 0,
    val statusLabel: String = "",
    val downloadProgress: Int? = null,
    val seasons: List<Int> = emptyList(),
    val jellyfinMediaId: String? = null,
    val requestId: Int = 0,
    val statusKey: String = "",
    val createdAt: String = "",
    val canCancel: Boolean = false,
)

@Serializable
data class SeerrDetailsDto(
    val title: String = "",
    val year: String = "",
    val posterUrl: String = "",
    val overview: String = "",
    val genres: List<String> = emptyList(),
    val rating: Double = 0.0,
    val runtimeMinutes: Int = 0,
    val tagline: String = "",
    val mediaStatus: Int = 1,
    val mediaStatus4k: Int = 1,
    val statusLabel: String = "",
    val downloadProgress: Int? = null,
    val activeRequestId: Int? = null,
    val jellyfinMediaId: String? = null,
    val partialRequestsEnabled: Boolean = true,
    val seasons: List<SeerrSeason> = emptyList(),
    val servers: List<SeerrServer> = emptyList(),
)
