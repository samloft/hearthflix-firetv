package app.hearthflix.firetv.data.api

import kotlinx.serialization.Serializable

// Field names follow the StreamFlix 1.0.3.0 controller source rather than its published docs, which
// differ in places. Everything the server may omit has a default.

@Serializable
data class AuthConfigDto(
    val ok: Boolean = false,
    val apiVersion: String = "",
    val brandName: String = "StreamFlix",
    val accentColor: String = "#E50914",
    val isLocalLan: Boolean = false,
    val lanBypassActive: Boolean = false,
    val methods: AuthMethodsDto = AuthMethodsDto(),
)

@Serializable
data class AuthMethodsDto(
    val deviceQr: Boolean = false,
    val google: Boolean = false,
    val oidc: Boolean = false,
    val jellyfinPassword: Boolean = false,
    val adminFallback: Boolean = false,
    val guestPass: Boolean = false,
)

@Serializable
data class BeginPairRequest(val clientOrigin: String)

@Serializable
data class BeginPairDto(
    val pairId: String,
    val code: String,
    val pollSecret: String,
    val pairUrl: String,
    val expiresAt: String? = null,
)

@Serializable
data class PollPairRequest(val pairId: String, val pollSecret: String)

/** Reply to `POST /StreamFlix/Auth/QuickConnect/Begin`. The client API has no Quick Connect calls. */
@Serializable
data class QuickConnectBeginDto(
    val enabled: Boolean = true,
    val code: String = "",
    val secret: String = "",
    val message: String = "",
)

@Serializable
data class QuickConnectPollRequest(val secret: String)

/** Reply to `POST /StreamFlix/Auth/QuickConnect/Poll`. `approved` is the finished sign-in. */
@Serializable
data class QuickConnectPollDto(
    val status: String = "",
    val verified: Boolean = false,
    val authKind: String? = null,
    val username: String? = null,
    val name: String? = null,
    val isAdmin: Boolean = false,
    val sessionToken: String? = null,
    val expiresAt: String? = null,
    val message: String? = null,
) {
    fun household() = PollPairDto(
        status = "complete",
        verified = verified,
        authKind = authKind,
        username = username,
        name = name,
        isAdmin = isAdmin,
        sessionToken = sessionToken,
        expiresAt = expiresAt,
    )
}

@Serializable
data class PollPairDto(
    /** One of `pending`, `expired`, `invalid` or `complete`. */
    val status: String = "",
    val verified: Boolean = false,
    val authKind: String? = null,
    val email: String? = null,
    val username: String? = null,
    val name: String? = null,
    val isAdmin: Boolean = false,
    val sessionToken: String? = null,
    val expiresAt: String? = null,
)

@Serializable
data class ProfilesDto(val profiles: List<ProfileDto> = emptyList())

@Serializable
data class ProfileDto(
    val id: String,
    val name: String = "",
    val avatarEmoji: String? = null,
    val avatarColorHex: String? = null,
    val useCustomAvatarImage: Boolean = false,
    val avatarImageTag: String? = null,
    val avatarToken: String? = null,
    val isKids: Boolean = false,
    /** Whether leaving this profile needs an adult. Only meaningful for Kids. */
    val kidsExitPinRequired: Boolean = true,
    val bedtimeStart: String? = null,
    val bedtimeEnd: String? = null,
    val hasPin: Boolean = false,
    val pinLength: Int = 0,
    val accountLocked: Boolean = false,
    val accountLockHint: String? = null,
    val accountLockSatisfied: Boolean = true,
    val showInHouseholdPicker: Boolean = true,
    val preferences: PreferencesDto? = null,
) {
    val bedtime: Bedtime?
        get() = if (isKids && !bedtimeStart.isNullOrBlank() && !bedtimeEnd.isNullOrBlank()) Bedtime(bedtimeStart, bedtimeEnd) else null
}

/** The hours a Kids profile is closed, as "HH:mm". They can run past midnight. */
data class Bedtime(val start: String, val end: String) {
    fun includes(minuteOfDay: Int): Boolean {
        val from = minutes(start) ?: return false
        val to = minutes(end) ?: return false
        return if (from <= to) minuteOfDay in from until to else minuteOfDay >= from || minuteOfDay < to
    }

    /** How long an adult's unlock lasts: until this bedtime ends, or ten hours as on the web if that isn't known. */
    fun unlockMinutes(minuteOfDay: Int): Int {
        val to = minutes(end)
        if (to == null || !includes(minuteOfDay)) return 600
        return (to - minuteOfDay + 24 * 60) % (24 * 60)
    }

    private fun minutes(time: String): Int? {
        val (hour, minute) = time.trim().split(":").takeIf { it.size == 2 } ?: return null
        return (hour.toIntOrNull() ?: return null) * 60 + (minute.toIntOrNull() ?: return null)
    }
}

@Serializable
data class AdultPinRequest(val pin: String)

/** [kidsExitToken] stands in for the adult PIN when the next profile is activated. It lasts two minutes. */
@Serializable
data class AdultPinDto(val ok: Boolean = false, val kidsExitToken: String? = null)

@Serializable
data class ActivateRequest(
    val pin: String? = null,
    val adultExitPin: String? = null,
    val exitingKidsProfileId: String? = null,
    val deviceId: String,
    val deviceName: String,
    val appName: String,
    val appVersion: String,
)

@Serializable
data class ActivateDto(
    val userId: String,
    val userName: String = "",
    val accessToken: String,
    val serverId: String = "",
    val serverName: String = "",
)

@Serializable
data class CapabilitiesDto(
    val apiVersion: String = "",
    val pluginVersion: String = "",
    val serverName: String = "",
    val brandName: String = "StreamFlix",
    val scopes: ScopesDto = ScopesDto(),
    val features: FeaturesDto = FeaturesDto(),
    val user: CapabilityUserDto = CapabilityUserDto(),
)

@Serializable
data class FeaturesDto(
    val skipIntro: Boolean = true,
    val autoSkipAllowed: Boolean = true,
)

@Serializable
data class CapabilityUserDto(val isAdmin: Boolean = false)

@Serializable
data class ScopesDto(
    val auth: Boolean = false,
    val discovery: Boolean = false,
    val segments: Boolean = false,
    val profileSync: Boolean = false,
    /** True when the scope is on and Seerr is set up. */
    val seerr: Boolean = false,
)

@Serializable
internal data class ErrorDto(
    val code: String? = null,
    val message: String? = null,
    val retryAfterSeconds: Int? = null,
    val bedtimeStart: String? = null,
    val bedtimeEnd: String? = null,
)
