package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.ActivateDto
import app.hearthflix.firetv.data.api.PollPairDto
import app.hearthflix.firetv.data.api.ProfileDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SessionRepositoryTest {
    private class FakeStore(var value: String? = null) : SecretStore {
        override fun read() = value
        override fun write(value: String?) { this.value = value }
    }

    private val store = FakeStore()

    private fun signedIn() = SessionRepository(store).apply {
        setServer("http://a:8096", "StreamFlix")
        setHousehold(PollPairDto(status = "complete", verified = true, sessionToken = "house", username = "sam"))
        setActiveProfile(ProfileDto(id = "p", name = "Sam"), ActivateDto(userId = "u", accessToken = "jf"))
    }

    @Test fun survivesRestart() {
        signedIn()
        val restored = SessionRepository(store).session.value!!
        assertEquals("house", restored.household?.token)
        assertEquals("sam", restored.household?.displayName)
        assertEquals("jf", restored.active!!.accessToken)
    }

    @Test fun changingServerDropsTokens() {
        val repository = signedIn()
        repository.setServer("http://b:8096", "Other")
        assertNull(repository.session.value!!.household)
        assertNull(repository.session.value!!.active)
    }

    @Test fun reconnectingToSameServerKeepsTokens() {
        val repository = signedIn()
        repository.setServer("http://a:8096", "Renamed")
        assertNotNull(repository.session.value!!.active)
        assertEquals("Renamed", repository.session.value!!.brandName)
    }

    @Test fun signOutKeepsServerOnly() {
        val repository = signedIn()
        repository.signOut()
        val stored = SessionRepository(store).session.value!!
        assertEquals("http://a:8096", stored.serverUrl)
        assertNull(stored.household)
        assertNull(stored.active)
    }

    @Test fun ignoresUnreadableData() = assertNull(SessionRepository(FakeStore("not json")).session.value)
}
