package app.hearthflix.firetv.data.playback

import app.hearthflix.firetv.data.api.CodecProfile
import app.hearthflix.firetv.data.api.DeviceProfile
import app.hearthflix.firetv.data.api.DirectPlayProfile
import app.hearthflix.firetv.data.api.ProfileCondition
import app.hearthflix.firetv.data.api.SubtitleProfile
import app.hearthflix.firetv.data.api.TranscodingProfile

/** What a hardware video decoder accepts. [profiles] use Jellyfin's names. */
data class VideoDecoder(val maxWidth: Int, val maxHeight: Int, val maxLevel: Int, val profiles: List<String>, val tenBit: Boolean = false)

/** What this device can play, read from Android. Codec names are Jellyfin's. */
data class DeviceCapabilities(
    val video: Map<String, VideoDecoder>,
    /** Decoded here, or passed through to the TV or amplifier. */
    val audio: Set<String>,
    /** Dolby Digital can go to the TV untouched, which keeps surround sound. */
    val dolbyPassthrough: Boolean,
    /** Ranges the decoder and screen can show, such as `HDR10`. SDR is always included. */
    val videoRanges: Set<String>,
    /** The part of [audio] this device decodes itself. */
    val decodedAudio: Set<String> = audio,
) {
    /** The same device when sound has to be decoded here, as Night Mode needs. */
    fun decodingHere() = copy(audio = decodedAudio, dolbyPassthrough = false)


    val maxWidth: Int get() = video.values.maxOfOrNull { it.maxWidth } ?: 1920
}

const val UNLIMITED_BITRATE = 120_000_000

/** Describes the device to Jellyfin, which then decides between the original file and a converted stream. */
fun deviceProfile(device: DeviceCapabilities, maxBitrate: Int): DeviceProfile {
    val video = VIDEO_ORDER.filter { it in device.video }
    val audio = AUDIO_ORDER.filter { it in device.audio }
    // The server encodes to the first audio codec. Dolby Digital keeps 5.1 when the TV or amplifier takes it.
    val encodeTo = if (device.dolbyPassthrough && "ac3" in device.audio) listOf("ac3", "aac") else listOf("aac", "ac3")
    val hlsAudio = (encodeTo + listOf("eac3", "mp3")).filter { it in device.audio }
    return DeviceProfile(
        name = "HearthFlix for Fire TV",
        maxStreamingBitrate = maxBitrate,
        maxStaticBitrate = maxBitrate,
        directPlay = listOf(
            DirectPlayProfile("Video", CONTAINERS, video.joinToString(","), audio.joinToString(",")),
        ),
        transcoding = listOf(
            TranscodingProfile(
                type = "Video", container = "ts", protocol = "hls", context = "Streaming",
                videoCodec = listOf("h264", "hevc").filter { it in device.video }.joinToString(","),
                audioCodec = hlsAudio.joinToString(","),
                maxAudioChannels = "6", minSegments = 1, breakOnNonKeyFrames = false,
            ),
        ),
        codecs = video.map { codec -> videoRules(codec, device.video.getValue(codec), device.videoRanges) },
        subtitles = EMBEDDED_SUBTITLES.map { SubtitleProfile(it, "Embed") } +
            TEXT_SUBTITLES.map { SubtitleProfile(it, "External") },
    )
}

private fun videoRules(codec: String, decoder: VideoDecoder, ranges: Set<String>) = CodecProfile(
    type = "Video", codec = codec,
    conditions = listOfNotNull(
        atMost("Width", decoder.maxWidth, required = true),
        atMost("Height", decoder.maxHeight, required = true),
        decoder.maxLevel.takeIf { it > 0 }?.let { atMost("VideoLevel", it, required = false) },
        atMost("VideoBitDepth", if (decoder.tenBit) 10 else 8, required = false),
        decoder.profiles.takeIf { it.isNotEmpty() }?.let {
            ProfileCondition("EqualsAny", "VideoProfile", it.joinToString("|"), isRequired = false)
        },
        ProfileCondition("EqualsAny", "VideoRangeType", ranges.sorted().joinToString("|"), isRequired = false),
    ),
)

private fun atMost(property: String, value: Int, required: Boolean) =
    ProfileCondition("LessThanEqual", property, "$value", required)

private const val CONTAINERS = "mkv,matroska,webm,mp4,m4v,mov,ts,mpegts,m2ts,avi,mpg,mpeg,flv,3gp"
private val VIDEO_ORDER = listOf("h264", "hevc", "vp9", "av1", "vp8", "mpeg4", "mpeg2video")
private val AUDIO_ORDER = listOf(
    "aac", "ac3", "eac3", "mp3", "mp2", "flac", "opus", "vorbis", "alac", "dts", "truehd",
    "pcm_s16le", "pcm_s24le", "pcm_s16be", "pcm_mulaw", "pcm_alaw",
)

/** Read straight from the file. Picture formats that aren't listed get drawn into the video by the server. */
private val EMBEDDED_SUBTITLES =
    listOf("subrip", "srt", "ass", "ssa", "webvtt", "vtt", "mov_text", "pgssub", "pgs", "dvdsub", "vobsub", "dvbsub")

/** The first one is what the server converts other text formats to. */
private val TEXT_SUBTITLES = listOf("vtt", "webvtt", "srt", "subrip")
