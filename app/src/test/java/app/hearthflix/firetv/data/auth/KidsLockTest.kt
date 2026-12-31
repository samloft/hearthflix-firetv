package app.hearthflix.firetv.data.auth

import app.hearthflix.firetv.data.api.Bedtime
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.api.StreamFlixApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KidsLockTest {
    private fun active(isKids: Boolean = true, locked: Boolean = true) =
        ActiveProfile("k", "Kids", isKids, locked, userId = "u", accessToken = "t")

    @Test
    fun `leaving a locked Kids profile needs an adult`() {
        val adult = ProfileDto("a")
        assertTrue(active().needsAdultToOpen(adult))
        assertFalse(active(locked = false).needsAdultToOpen(adult))
        assertFalse(active(isKids = false).needsAdultToOpen(adult))
    }

    @Test
    fun `moving between Kids profiles only needs an adult when the lock would be lost`() {
        assertFalse(active().needsAdultToOpen(ProfileDto("k2", isKids = true)))
        assertTrue(active().needsAdultToOpen(ProfileDto("k2", isKids = true, kidsExitPinRequired = false)))
        assertFalse(active().needsAdultToOpen(ProfileDto("k", isKids = true, kidsExitPinRequired = false)))
    }

    @Test
    fun `a Kids profile is locked when the server doesn't say`() {
        assertTrue(StreamFlixApi.json.decodeFromString<ProfileDto>("""{"id":"k","isKids":true}""").kidsExitPinRequired)
    }

    @Test
    fun `bedtime can run past midnight`() {
        val night = Bedtime("19:30", "07:00")
        assertEquals(listOf(false, true, true, true, false), listOf(1169, 1170, 0, 419, 420).map(night::includes))
        val nap = Bedtime("13:00", "14:00")
        assertEquals(listOf(false, true, false), listOf(779, 780, 840).map(nap::includes))
    }

    @Test
    fun `an unusable bedtime never locks`() {
        assertFalse(Bedtime("08:00", "08:00").includes(480))
        assertFalse(Bedtime("", "").includes(0))
        assertNull(ProfileDto("k", isKids = true, bedtimeStart = "", bedtimeEnd = "07:00").bedtime)
        assertNull(ProfileDto("a", bedtimeStart = "19:30", bedtimeEnd = "07:00").bedtime)
    }
}
