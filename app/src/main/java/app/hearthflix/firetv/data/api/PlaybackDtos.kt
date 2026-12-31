package app.hearthflix.firetv.data.api

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Names and types checked against the OpenAPI document of a Jellyfin 12.4.0 server. Request fields have
// no defaults unless null, because the encoder leaves defaults out.

@Serializable
data class PlaybackInfoRequest(
    @SerialName("UserId") val userId: String,
    @SerialName("MaxStreamingBitrate") val maxStreamingBitrate: Int,
    @SerialName("StartTimeTicks") val startTimeTicks: Long,
    @SerialName("AudioStreamIndex") val audioStreamIndex: Int? = null,
    /** -1 turns subtitles off. Null lets the server follow the user's language settings. */
    @SerialName("SubtitleStreamIndex") val subtitleStreamIndex: Int? = null,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("DeviceProfile") val deviceProfile: DeviceProfile,
    @SerialName("EnableDirectPlay") val enableDirectPlay: Boolean,
    @SerialName("EnableDirectStream") val enableDirectStream: Boolean,
    @SerialName("EnableTranscoding") val enableTranscoding: Boolean,
    @SerialName("AllowVideoStreamCopy") val allowVideoStreamCopy: Boolean,
    @SerialName("AllowAudioStreamCopy") val allowAudioStreamCopy: Boolean,
    @SerialName("AutoOpenLiveStream") val autoOpenLiveStream: Boolean,
)

@Serializable
data class DeviceProfile(
    @SerialName("Name") val name: String,
    @SerialName("MaxStreamingBitrate") val maxStreamingBitrate: Int,
    @SerialName("MaxStaticBitrate") val maxStaticBitrate: Int,
    @SerialName("DirectPlayProfiles") val directPlay: List<DirectPlayProfile>,
    @SerialName("TranscodingProfiles") val transcoding: List<TranscodingProfile>,
    @SerialName("CodecProfiles") val codecs: List<CodecProfile>,
    @SerialName("SubtitleProfiles") val subtitles: List<SubtitleProfile>,
)

@Serializable
data class DirectPlayProfile(
    @SerialName("Type") val type: String,
    @SerialName("Container") val container: String,
    @SerialName("VideoCodec") val videoCodec: String,
    @SerialName("AudioCodec") val audioCodec: String,
)

@Serializable
data class TranscodingProfile(
    @SerialName("Type") val type: String,
    @SerialName("Container") val container: String,
    @SerialName("Protocol") val protocol: String,
    @SerialName("Context") val context: String,
    @SerialName("VideoCodec") val videoCodec: String,
    /** The server encodes to the first one, and copies any of the others. */
    @SerialName("AudioCodec") val audioCodec: String,
    @SerialName("MaxAudioChannels") val maxAudioChannels: String,
    @SerialName("MinSegments") val minSegments: Int,
    @SerialName("BreakOnNonKeyFrames") val breakOnNonKeyFrames: Boolean,
)

@Serializable
data class CodecProfile(
    @SerialName("Type") val type: String,
    @SerialName("Codec") val codec: String,
    @SerialName("Conditions") val conditions: List<ProfileCondition>,
)

@Serializable
data class ProfileCondition(
    @SerialName("Condition") val condition: String,
    @SerialName("Property") val property: String,
    @SerialName("Value") val value: String,
    @SerialName("IsRequired") val isRequired: Boolean,
)

@Serializable
data class SubtitleProfile(
    @SerialName("Format") val format: String,
    @SerialName("Method") val method: String,
)

@Serializable
data class PlaybackInfoDto(
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String? = null,
    @SerialName("ErrorCode") val errorCode: String? = null,
)

@Serializable
data class MediaSource(
    @SerialName("Id") val id: String? = null,
    @SerialName("Name") val name: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("ETag") val eTag: String? = null,
    @SerialName("Bitrate") val bitrate: Int? = null,
    @SerialName("Size") val size: Long? = null,
    @SerialName("Path") val path: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean = false,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("TranscodingSubProtocol") val transcodingSubProtocol: String? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStream> = emptyList(),
    @SerialName("DefaultAudioStreamIndex") val defaultAudioStreamIndex: Int? = null,
    @SerialName("DefaultSubtitleStreamIndex") val defaultSubtitleStreamIndex: Int? = null,
)

/** Used for all three reports: start, progress and stop. The server ignores what a report doesn't use. */
@Serializable
data class PlaybackReport(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String?,
    @SerialName("PlaySessionId") val playSessionId: String?,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("CanSeek") val canSeek: Boolean,
    @SerialName("IsPaused") val isPaused: Boolean,
    @SerialName("IsMuted") val isMuted: Boolean,
    @SerialName("PlayMethod") val playMethod: String,
    @SerialName("AudioStreamIndex") val audioStreamIndex: Int? = null,
    @SerialName("SubtitleStreamIndex") val subtitleStreamIndex: Int? = null,
)

@Serializable
data class PlaybackStop(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String?,
    @SerialName("PlaySessionId") val playSessionId: String?,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("Failed") val failed: Boolean,
)

@Serializable
data class Chapter(
    @SerialName("Name") val name: String? = null,
    @SerialName("StartPositionTicks") val startTicks: Long = 0,
    @SerialName("ImageTag") val imageTag: String? = null,
)

/** Preview pictures for the seek bar, packed [tileWidth] by [tileHeight] to an image. */
@Serializable
data class TrickplayInfo(
    @SerialName("Width") val width: Int = 0,
    @SerialName("Height") val height: Int = 0,
    @SerialName("TileWidth") val tileWidth: Int = 0,
    @SerialName("TileHeight") val tileHeight: Int = 0,
    @SerialName("ThumbnailCount") val count: Int = 0,
    @SerialName("Interval") val intervalMs: Int = 0,
)

/** `GET /StreamFlix/Api/v1/Items/{id}/Segments`. */
@Serializable
data class SegmentsDto(
    val autoSkipMode: String = "off",
    val segments: SegmentSetDto = SegmentSetDto(),
)

@Serializable
data class SegmentSetDto(
    val intro: SegmentDto? = null,
    val recap: SegmentDto? = null,
    val preview: SegmentDto? = null,
    val commercial: SegmentDto? = null,
    val credits: SegmentDto? = null,
)

@Serializable
data class SegmentDto(val startSeconds: Double = 0.0, val endSeconds: Double = 0.0)

/**
 * `GET /StreamFlix/Api/v1/Items/{id}/Trailer`. `ok` is false when there isn't one. The app also fills this
 * in itself for trailer files found through Jellyfin.
 */
@Serializable
data class TrailerDto(
    val ok: Boolean = false,
    val kind: String = "none",
    val title: String = "",
    val localTrailerId: String? = null,
    val embedPath: String? = null,
    val youtubeId: String? = null,
) {
    /** The YouTube video, checked because it becomes part of an address handed to another app. */
    val videoId: String? get() = youtubeId?.takeIf(YOUTUBE_ID::matches)
}

private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

// Remote control through Jellyfin's session socket.

@Serializable
data class RemoteCapabilities(
    @SerialName("PlayableMediaTypes") val playableMediaTypes: List<String>,
    @SerialName("SupportedCommands") val supportedCommands: List<String>,
    @SerialName("SupportsMediaControl") val supportsMediaControl: Boolean,
    @SerialName("SupportsPersistentIdentifier") val supportsPersistentIdentifier: Boolean,
)

/** Every message on the socket. What [data] holds depends on [type]. */
@Serializable
data class RemoteMessage(
    @SerialName("MessageType") val type: String = "",
    @SerialName("Data") val data: JsonElement? = null,
)

@Serializable
data class RemotePlay(
    @SerialName("ItemIds") val itemIds: List<String> = emptyList(),
    @SerialName("PlayCommand") val command: String = "",
    @SerialName("StartIndex") val startIndex: Int? = null,
    @SerialName("StartPositionTicks") val startPositionTicks: Long? = null,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("AudioStreamIndex") val audioStreamIndex: Int? = null,
    @SerialName("SubtitleStreamIndex") val subtitleStreamIndex: Int? = null,
)

@Serializable
data class RemotePlaystate(
    @SerialName("Command") val command: String = "",
    @SerialName("SeekPositionTicks") val seekPositionTicks: Long? = null,
)

@Serializable
data class RemoteGeneral(
    @SerialName("Name") val name: String = "",
    @SerialName("Arguments") val arguments: Map<String, String?> = emptyMap(),
)
