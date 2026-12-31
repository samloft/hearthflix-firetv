package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.ActivateDto
import app.hearthflix.firetv.data.api.PollPairDto
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.APP_NAME
import app.hearthflix.firetv.data.api.StreamFlixApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

/** The household sign-in that comes from pairing. It can list and activate profiles, nothing more. */
@Serializable
data class HouseholdSession(
    val token: String,
    val displayName: String = "",
    val authKind: String = "",
    val isAdmin: Boolean = false,
    val expiresAt: String? = null,
) {
    val isGuest get() = authKind == "guest_pass"
}

/** The chosen profile and the Jellyfin token that activating it returned. */
@Serializable
data class ActiveProfile(
    val id: String,
    val name: String,
    val isKids: Boolean = false,
    val kidsExitPinRequired: Boolean = true,
    val userId: String,
    val serverName: String = "",
    val accessToken: String,
) {
    /** Leaving Kids needs an adult, except for another Kids profile that is just as locked. */
    fun needsAdultToOpen(target: ProfileDto): Boolean =
        isKids && kidsExitPinRequired && target.id != id && (!target.isKids || !target.kidsExitPinRequired)
}

@Serializable
data class Session(
    /** Tokens are only ever sent to the server that issued them. */
    val serverUrl: String,
    val brandName: String = "HearthFlix",
    val household: HouseholdSession? = null,
    val active: ActiveProfile? = null,
)

/** Single source of truth for which server, household and profile this TV is using. */
class SessionRepository(private val store: SecretStore) {
    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Choosing a different server drops every credential from the old one. */
    fun setServer(url: String, brandName: String) {
        val current = _session.value
        save(
            if (current?.serverUrl == url) current.copy(brandName = brandName)
            else Session(serverUrl = url, brandName = brandName),
        )
    }

    fun setHousehold(result: PollPairDto) {
        val current = _session.value ?: return
        save(
            current.copy(
                household = HouseholdSession(
                    token = requireNotNull(result.sessionToken),
                    displayName = listOf(result.name, result.email, result.username)
                        .firstOrNull { !it.isNullOrBlank() }.orEmpty(),
                    authKind = result.authKind.orEmpty(),
                    isAdmin = result.isAdmin,
                    expiresAt = result.expiresAt,
                ),
                active = null,
            ),
        )
    }

    fun setActiveProfile(profile: ProfileDto, result: ActivateDto) {
        val current = _session.value ?: return
        save(
            current.copy(
                active = ActiveProfile(
                    id = profile.id,
                    name = profile.name,
                    isKids = profile.isKids,
                    kidsExitPinRequired = profile.kidsExitPinRequired,
                    userId = result.userId,
                    serverName = result.serverName,
                    accessToken = result.accessToken,
                ),
            ),
        )
    }

    /** Keeps the stored name in step after the open profile was renamed. */
    fun renameActiveProfile(id: String, name: String) {
        val current = _session.value ?: return
        val active = current.active?.takeIf { it.id == id && it.name != name } ?: return
        save(current.copy(active = active.copy(name = name)))
    }

    /** Used when the server rejects the profile's token but the household may still be signed in. */
    fun clearActiveProfile() {
        _session.value?.let { save(it.copy(active = null)) }
    }

    fun signOut() {
        _session.value?.let { save(it.copy(household = null, active = null)) }
    }

    private fun load(): Session? = try {
        store.read()?.let { StreamFlixApi.json.decodeFromString<Session>(it).copy(brandName = APP_NAME) }
    } catch (_: SerializationException) {
        null
    }

    private fun save(session: Session) {
        store.write(StreamFlixApi.json.encodeToString(Session.serializer(), session))
        _session.value = session
    }
}
