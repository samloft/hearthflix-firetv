@file:OptIn(UnstableApi::class)

package app.hearthflix.firetv.playback

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import app.hearthflix.firetv.data.playback.DeviceCapabilities
import app.hearthflix.firetv.data.playback.VideoDecoder

private val VIDEO_TYPES = mapOf(
    "video/avc" to "h264", "video/hevc" to "hevc", "video/x-vnd.on2.vp9" to "vp9", "video/x-vnd.on2.vp8" to "vp8",
    "video/av01" to "av1", "video/mpeg2" to "mpeg2video", "video/mp4v-es" to "mpeg4",
)

private val AUDIO_TYPES = mapOf(
    "audio/mp4a-latm" to listOf("aac"), "audio/ac3" to listOf("ac3"), "audio/eac3" to listOf("eac3"),
    "audio/mpeg" to listOf("mp3"), "audio/mpeg-L2" to listOf("mp2"), "audio/flac" to listOf("flac"),
    "audio/opus" to listOf("opus"), "audio/vorbis" to listOf("vorbis"), "audio/alac" to listOf("alac"),
    "audio/vnd.dts" to listOf("dts"), "audio/true-hd" to listOf("truehd"),
    "audio/g711-alaw" to listOf("pcm_alaw"), "audio/g711-mlaw" to listOf("pcm_mulaw"),
)

/** Asks Android what this device decodes in hardware, and what the TV or amplifier accepts untouched. */
fun readCapabilities(context: Context): DeviceCapabilities {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
    val video = mutableMapOf<String, VideoDecoder>()
    // PCM needs no decoder.
    val audio = mutableSetOf("pcm_s16le", "pcm_s24le", "pcm_s16be")
    for (decoder in decoders) for (type in decoder.supportedTypes) {
        AUDIO_TYPES[type.lowercase()]?.let(audio::addAll)
        val codec = VIDEO_TYPES[type.lowercase()] ?: continue
        // Software decoders can't keep up with full HD on a streaming stick.
        if (decoder.isSoftware) continue
        val found = describe(codec, decoder.getCapabilitiesForType(type)) ?: continue
        if (found.maxWidth > (video[codec]?.maxWidth ?: 0)) video[codec] = found
    }

    val decoded = audio.toSet()
    val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    val output = AudioCapabilities.getCapabilities(context, attributes, null)
    if (output.supportsEncoding(C.ENCODING_AC3)) audio += "ac3"
    if (output.supportsEncoding(C.ENCODING_E_AC3)) audio += "eac3"
    if (output.supportsEncoding(C.ENCODING_DTS)) audio += "dts"
    if (output.supportsEncoding(C.ENCODING_DOLBY_TRUEHD)) audio += "truehd"

    // HDR10 can be sent to any 10-bit decoder: Fire OS converts it for a TV without HDR. Dolby Vision is only
    // listed in the forms that carry an ordinary picture inside.
    val ranges = mutableSetOf("SDR", "DOVIWithSDR")
    if (video["hevc"]?.tenBit == true || video["vp9"]?.tenBit == true) {
        ranges += listOf("HDR10", "HLG", "HDR10Plus", "DOVIWithHDR10", "DOVIWithHLG", "DOVIWithHDR10Plus")
    }
    return DeviceCapabilities(video, audio, output.supportsEncoding(C.ENCODING_AC3), ranges, decoded)
}

private val MediaCodecInfo.isSoftware: Boolean
    get() = if (Build.VERSION.SDK_INT >= 29) !isHardwareAccelerated
    else name.lowercase().let { it.startsWith("omx.google.") || it.startsWith("c2.android.") || ".sw." in it }

private fun describe(codec: String, capabilities: MediaCodecInfo.CodecCapabilities): VideoDecoder? {
    val sizes = capabilities.videoCapabilities ?: return null
    val (width, height) = SIZES.firstOrNull { (w, h) -> sizes.isSizeSupported(w, h) } ?: return null
    val levels = capabilities.profileLevels
    val profiles = levels.map { it.profile }.toSet()
    return when (codec) {
        "h264" -> VideoDecoder(
            width, height, AVC_LEVELS.filterKeys { l -> levels.any { it.level >= l } }.values.maxOrNull() ?: 0,
            listOf("high", "main", "baseline", "constrained baseline"),
        )
        "hevc" -> {
            val tenBit = CodecProfileLevel.HEVCProfileMain10 in profiles
            VideoDecoder(
                width, height, HEVC_LEVELS.filterKeys { l -> levels.any { it.level >= l } }.values.maxOrNull() ?: 0,
                if (tenBit) listOf("main", "main 10") else listOf("main"), tenBit,
            )
        }
        "vp9" -> VideoDecoder(width, height, 0, emptyList(), profiles.any { it and VP9_TEN_BIT != 0 })
        "av1" -> VideoDecoder(width, height, 0, emptyList(), CodecProfileLevel.AV1ProfileMain10 in profiles)
        else -> VideoDecoder(width, height, 0, emptyList())
    }
}

private val SIZES = listOf(3840 to 2160, 1920 to 1080, 1280 to 720, 720 to 480)
private const val VP9_TEN_BIT = CodecProfileLevel.VP9Profile2 or CodecProfileLevel.VP9Profile2HDR

/** Android's level constants against the numbers Jellyfin compares with. */
private val AVC_LEVELS = mapOf(
    CodecProfileLevel.AVCLevel31 to 31, CodecProfileLevel.AVCLevel4 to 40, CodecProfileLevel.AVCLevel41 to 41,
    CodecProfileLevel.AVCLevel42 to 42, CodecProfileLevel.AVCLevel5 to 50, CodecProfileLevel.AVCLevel51 to 51,
    CodecProfileLevel.AVCLevel52 to 52,
)
private val HEVC_LEVELS = mapOf(
    CodecProfileLevel.HEVCMainTierLevel4 to 120, CodecProfileLevel.HEVCMainTierLevel41 to 123,
    CodecProfileLevel.HEVCMainTierLevel5 to 150, CodecProfileLevel.HEVCMainTierLevel51 to 153,
    CodecProfileLevel.HEVCMainTierLevel52 to 156,
)
