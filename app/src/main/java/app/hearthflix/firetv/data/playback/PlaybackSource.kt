package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.ApiException
import app.hearthflix.firetv.data.api.ItemsDto
import app.hearthflix.firetv.data.api.MediaItem
import app.hearthflix.firetv.data.api.MediaSource
import app.hearthflix.firetv.data.api.MediaStream
import app.hearthflix.firetv.data.api.PlaybackInfoRequest
import app.hearthflix.firetv.data.api.PlaybackReport
import app.hearthflix.firetv.data.api.PlaybackStop
import app.hearthflix.firetv.data.api.SegmentsDto
import app.hearthflix.firetv.data.api.StreamFlixApi
import app.hearthflix.firetv.data.api.TrailerDto
import app.hearthflix.firetv.data.auth.ActiveProfile
import app.hearthflix.firetv.data.discovery.HomeContent

/** What to ask the server for. */
data class StreamRequest(
    val itemId: String,
    val positionTicks: Long,
    val maxBitrate: Int = UNLIMITED_BITRATE,
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
    val mediaSourceId: String? = null,
    /** After the original file has failed to play. */
    val forceConversion: Boolean = false,
    /** Only sound this device decodes itself, so it can be processed. */
    val decodeAudio: Boolean = false,
)

/** A stream that is ready to open. */
data class ResolvedStream(
    val itemId: String,
    val url: String,
    val isHls: Boolean,
    val isDirect: Boolean,
    val source: MediaSource,
    val playSessionId: String?,
    val audioIndex: Int?,
    val subtitleIndex: Int,
    /** Subtitle files that come separately, by track index. */
    val subtitleUrls: Map<Int, String>,
) {
    val playMethod get() = if (isDirect) "DirectPlay" else "Transcode"
    val audio: List<MediaStream> get() = source.mediaStreams.filter { it.type == "Audio" }
    val subtitles: List<MediaStream> get() = source.mediaStreams.filter { it.type == "Subtitle" }
}

/** Finds streams and reports progress for one profile. Contains no Android code. */
class PlaybackSource(
    private val api: StreamFlixApi,
    private val profile: ActiveProfile,
    val device: DeviceCapabilities,
) {
    private val token = profile.accessToken
    val headers: Map<String, String> = api.mediaHeaders(token)

    suspend fun item(id: String): MediaItem = api.playable(token, profile.userId, id)

    suspend fun resolve(request: StreamRequest): ResolvedStream {
        val info = api.playbackInfo(
            token, request.itemId,
            PlaybackInfoRequest(
                userId = profile.userId,
                maxStreamingBitrate = request.maxBitrate,
                startTimeTicks = request.positionTicks,
                audioStreamIndex = request.audioIndex,
                subtitleStreamIndex = request.subtitleIndex,
                mediaSourceId = request.mediaSourceId,
                deviceProfile = deviceProfile(if (request.decodeAudio) device.decodingHere() else device, request.maxBitrate),
                enableDirectPlay = !request.forceConversion,
                enableDirectStream = !request.forceConversion,
                enableTranscoding = true,
                allowVideoStreamCopy = !request.forceConversion,
                allowAudioStreamCopy = !request.forceConversion,
                autoOpenLiveStream = true,
            ),
        )
        val source = info.mediaSources.firstOrNull { it.id == request.mediaSourceId } ?: info.mediaSources.firstOrNull()
        if (info.errorCode != null || source == null) throw ApiException(200, info.errorCode, playbackError(info.errorCode))

        val direct = source.supportsDirectPlay && !request.forceConversion
        val url = if (direct) api.directPlayUrl(request.itemId, source, info.playSessionId)
        else source.transcodingUrl?.let(api::serverUrl)
            ?: throw ApiException(200, "NoCompatibleStream", playbackError("NoCompatibleStream"))
        return ResolvedStream(
            itemId = request.itemId,
            url = url,
            isHls = !direct && source.transcodingSubProtocol == "hls",
            isDirect = direct,
            source = source,
            playSessionId = info.playSessionId,
            audioIndex = request.audioIndex ?: source.defaultAudioStreamIndex
                ?: source.mediaStreams.firstOrNull { it.type == "Audio" }?.index,
            subtitleIndex = request.subtitleIndex ?: source.defaultSubtitleStreamIndex ?: SUBTITLES_OFF,
            subtitleUrls = source.mediaStreams.filter { it.type == "Subtitle" && it.deliveryMethod == "External" }
                .mapNotNull { stream -> stream.deliveryUrl?.let(api::serverUrl)?.let { stream.index to it } }.toMap(),
        )
    }

    private fun playbackError(code: String?) = when (code) {
        "NotAllowed" -> "This profile isn't allowed to play that title."
        "RateLimitExceeded" -> "Too many streams are playing on this account."
        else -> "The server can't supply a version of this title that this device can play."
    }

    suspend fun reportStart(report: PlaybackReport) = api.reportStart(token, report)
    suspend fun reportProgress(report: PlaybackReport) = api.reportProgress(token, report)
    suspend fun reportStopped(report: PlaybackStop) = api.reportStopped(token, report)

    /** Skipping is an extra, so a server that can't supply the times just doesn't offer it. */
    suspend fun segments(id: String): SegmentsDto = optional(SegmentsDto()) { api.segments(token, id) }

    suspend fun trailer(id: String): TrailerDto = optional(TrailerDto()) { api.trailer(token, id) }

    suspend fun laterParts(id: String): List<MediaItem> =
        optional(ItemsDto()) { api.additionalParts(token, profile.userId, id) }.items

    suspend fun episodes(seriesId: String): List<MediaItem> =
        optional(ItemsDto()) { api.episodes(token, profile.userId, seriesId) }.items

    suspend fun similar(id: String): List<MediaItem> =
        HomeContent.kidsSafe(optional(ItemsDto()) { api.similar(token, profile.userId, id, 8) }.items, profile.isKids)

    fun trickplayUrl(id: String, width: Int, sheet: Int, mediaSourceId: String) = api.trickplayUrl(id, width, sheet, mediaSourceId)

    fun serverUrl(path: String): String? = api.serverUrl(path)

    private inline fun <T> optional(fallback: T, call: () -> T): T = try {
        call()
    } catch (e: ApiException) {
        if (e.status == 401) throw e
        fallback
    }
}
