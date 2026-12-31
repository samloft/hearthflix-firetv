package app.hearthflix.firetv.data.api

import kotlinx.serialization.Serializable

// Field names follow StreamFlix 1.0.3.0's controller source. Anything the server may omit has a default.

/** `PasswordLoginRequest`. The reply has the same fields as a finished pairing. */
@Serializable
data class PasswordLogin(
    val username: String,
    val password: String,
    val deviceId: String,
    val deviceName: String,
    val appName: String,
    val appVersion: String,
)

@Serializable
data class OkReply(val ok: Boolean = false, val message: String = "")

// Recommendations

@Serializable
data class RecommendationsDto(val recommendations: List<Recommendation> = emptyList())

/** A title someone else in the household suggested. */
@Serializable
data class Recommendation(
    val id: String = "",
    val fromProfileName: String = "",
    val fromAvatarEmoji: String = "",
    val fromAvatarColorHex: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val itemType: String = "",
    val note: String = "",
    val createdAtUtc: String = "",
    val read: Boolean = false,
)

@Serializable
data class NewRecommendation(val fromProfileId: String, val toProfileId: String, val itemId: String, val note: String)

@Serializable
data class ReadRecommendations(val profileId: String, val recommendationId: String? = null, val markAll: Boolean? = null)

// Seerr

@Serializable
data class SeerrSearchDto(val results: List<SeerrRequestDto> = emptyList())

@Serializable
data class SeerrSeason(
    val seasonNumber: Int = 0,
    val name: String = "",
    val episodeCount: Int = 0,
    val year: String = "",
    val status: Int = 1,
    val statusLabel: String = "",
)

/** One of the download servers Seerr can send a request to. */
@Serializable
data class SeerrServer(val id: Int = 0, val name: String = "", val is4k: Boolean = false, val isDefault: Boolean = false)

@Serializable
data class NewSeerrRequest(
    val tmdbId: Int,
    val mediaType: String,
    val seasons: List<Int>? = null,
    val is4k: Boolean? = null,
    val serverId: Int? = null,
)

@Serializable
data class SeerrSubmitted(
    val ok: Boolean = false,
    val requestId: Int? = null,
    val mediaStatus: Int = 0,
    val statusLabel: String = "",
    val message: String = "",
)

@Serializable
data class CancelSeerrRequest(val requestId: Int, val profileId: String)

// Profiles

/** A profile as the web app's editor sees it. */
@Serializable
data class ManagedProfile(
    val id: String = "",
    val name: String = "",
    val avatarColorIndex: Int = 0,
    val avatarIconIndex: Int = 0,
    val avatarEmoji: String = "",
    val avatarColorHex: String = "",
    val isKids: Boolean = false,
    val kidsExitPinRequired: Boolean = false,
    val isAdmin: Boolean = false,
    val isOwner: Boolean = false,
    val isExternalUser: Boolean = false,
    val showInHouseholdPicker: Boolean = true,
    val maturityRating: String = "",
    val hasPin: Boolean = false,
    val pinLength: Int = 0,
    val autoplayNextEpisode: Boolean = true,
    val autoplayPreviews: Boolean = true,
    val useCustomAvatarImage: Boolean = false,
    val avatarImageTag: String = "",
    val avatarToken: String = "",
    val bedtimeStart: String = "",
    val bedtimeEnd: String = "",
) {
    fun shown() = ProfileDto(
        id = id, name = name, avatarEmoji = avatarEmoji, avatarColorHex = avatarColorHex,
        useCustomAvatarImage = useCustomAvatarImage, avatarImageTag = avatarImageTag, avatarToken = avatarToken,
        isKids = isKids, hasPin = hasPin, pinLength = pinLength,
    )
}

/** The part of `PublicConfig` that managing profiles needs. */
@Serializable
data class ManagedProfiles(val isAdmin: Boolean = false, val profiles: List<ManagedProfile> = emptyList())

/**
 * `SaveProfileRequest`. The server overwrites every field without a default here, so those always have
 * to be sent. Null leaves a setting as it is.
 */
@Serializable
data class SaveProfile(
    val id: String,
    val name: String,
    val avatarColorIndex: Int,
    val avatarIconIndex: Int,
    val avatarEmoji: String,
    val avatarColorHex: String,
    val isKids: Boolean,
    val autoplayNextEpisode: Boolean,
    val autoplayPreviews: Boolean,
    val maturityRating: String? = null,
    val kidsExitPinRequired: Boolean? = null,
    val bedtimeStart: String? = null,
    val bedtimeEnd: String? = null,
    /** A new PIN, or [CLEAR_PIN]. */
    val pin: String? = null,
    val currentPin: String? = null,
    val clearCustomAvatar: Boolean? = null,
    val showInHouseholdPicker: Boolean? = null,
    val jellyfinUserId: String? = null,
    val jellyfinUsername: String? = null,
) {
    companion object {
        const val CLEAR_PIN = "__CLEAR__"
        const val NEW_ACCOUNT = "__CREATE__"
    }
}

@Serializable
data class ProfilePin(val profileId: String, val pin: String)

@Serializable
data class DeleteProfile(val profileId: String, val deleteJellyfinUser: Boolean)

// Guest passes and devices

@Serializable
data class GuestPass(
    val id: String = "",
    val label: String = "",
    val profileName: String = "",
    val profileEmoji: String = "",
    val profileColorHex: String = "",
    val expiresAtUtc: String = "",
    /** Zero means any number of devices. */
    val maxRedemptions: Int = 0,
    val redemptionCount: Int = 0,
    /** `active`, `expired`, `exhausted` or `revoked`. */
    val status: String = "",
    val code: String = "",
    val shareUrl: String = "",
)

@Serializable
data class GuestProfile(
    val id: String = "",
    val name: String = "",
    val avatarEmoji: String = "",
    val isKids: Boolean = false,
    val isExternalUser: Boolean = false,
)

@Serializable
data class GuestPassesDto(
    val passes: List<GuestPass> = emptyList(),
    val eligibleProfiles: List<GuestProfile> = emptyList(),
    val defaultGuestProfileId: String? = null,
    val canUseAutoGuest: Boolean = false,
)

@Serializable
data class NewGuestPass(val label: String, val profileId: String, val durationHours: Int, val maxRedemptions: Int)

@Serializable
data class GuestPassCreated(val pass: GuestPass = GuestPass(), val code: String = "", val shareUrl: String = "")

@Serializable
data class RevokeGuestPass(val id: String)

@Serializable
data class DevicesDto(val devices: List<DeviceDto> = emptyList())

@Serializable
data class DeviceDto(
    val deviceId: String = "",
    val deviceName: String = "",
    val appName: String = "",
    val appVersion: String = "",
    val userId: String = "",
    val jellyfinUsername: String = "",
    val profileName: String? = null,
    val profileEmoji: String? = null,
    val profileColorHex: String? = null,
    val isGuestPass: Boolean = false,
    val guestPassLabel: String? = null,
    val isLive: Boolean = false,
    val nowPlaying: String = "",
    val isPaused: Boolean = false,
    val isCurrentDevice: Boolean = false,
    val lastActivityUtc: String = "",
)

@Serializable
data class RevokeDevice(val deviceId: String, val userId: String)

@Serializable
data class DeviceRevoked(val wasCurrentDevice: Boolean = false)

@Serializable
class EmptyBody
