package app.hearthflix.firetv.playback

import app.hearthflix.firetv.data.discovery.SeenNotices
import app.hearthflix.firetv.data.discovery.PreviewSound
import app.hearthflix.firetv.data.discovery.SearchHistory
import android.content.SharedPreferences
import app.hearthflix.firetv.data.playback.TrackMemory
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** How subtitles look. The choices and values are StreamFlix's. */
@Serializable
data class SubtitleLook(
    val size: Size = Size.Medium,
    val color: Tint = Tint.White,
    val backdrop: Backdrop = Backdrop.Shadow,
    val raised: Boolean = false,
) {
    enum class Size(val label: String, val scale: Float) { Small("S", 0.85f), Medium("M", 1f), Large("L", 1.22f), ExtraLarge("XL", 1.45f) }
    enum class Tint(val label: String, val argb: Long) { White("White", 0xFFFFFFFF), Yellow("Yellow", 0xFFFDE047), Cyan("Cyan", 0xFF67E8F9) }
    enum class Backdrop(val label: String, val opacity: Float) { Shadow("Shadow", 0f), Pill("Tint", 0.68f), Box("Solid", 0.92f) }
}

/** One profile's recent searches on this device. */
class SavedSearches(private val prefs: SharedPreferences, profileId: String) : SearchHistory {
    private val name = "searches-$profileId"
    override var searches: List<String>
        get() = prefs.getString(name, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        set(value) = prefs.edit().putString(name, value.joinToString("\n")).apply()
}

/** Whether one profile hears hero previews on this device. */
class SavedPreviewSound(private val prefs: SharedPreferences, profileId: String) : PreviewSound {
    private val name = "preview-sound-$profileId"
    override var on: Boolean
        get() = prefs.getBoolean(name, false)
        set(value) = prefs.edit().putBoolean(name, value).apply()
}

/** Which notifications one profile has seen on this device. */
class SavedSeenNotices(private val prefs: SharedPreferences, profileId: String) : SeenNotices {
    private val name = "seen-$profileId"
    override var seen: List<String>
        get() = prefs.getString(name, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        set(value) = prefs.edit().putString(name, value.joinToString("\n")).apply()
}

/** Remembers on this device which Kids profiles an adult unlocked for tonight. */
class BedtimeUnlocks(private val prefs: SharedPreferences) {
    fun isUnlocked(profileId: String): Boolean {
        val left = prefs.getLong("bedtime-$profileId", 0) - System.currentTimeMillis()
        // A clock set back a long way shouldn't stretch the unlock.
        return left in 1..24 * 3_600_000L
    }

    fun unlock(profileId: String, minutes: Int) =
        prefs.edit().putLong("bedtime-$profileId", System.currentTimeMillis() + minutes * 60_000L).apply()
}

/** Player choices kept on this device for one profile. */
class PlayerSettings(private val prefs: SharedPreferences, private val profileId: String) {
    var tracks: TrackMemory
        get() = read("tracks") ?: TrackMemory()
        set(value) = write("tracks", Json.encodeToString(value))

    var look: SubtitleLook
        get() = read("look") ?: SubtitleLook()
        set(value) = write("look", Json.encodeToString(value))

    /** Shared by every profile, because it depends on the TV. */
    var matchRefreshRate: Boolean
        get() = prefs.getBoolean("match-refresh-rate", true)
        set(value) = prefs.edit().putBoolean("match-refresh-rate", value).apply()

    private inline fun <reified T> read(name: String): T? = try {
        prefs.getString("$name-$profileId", null)?.let { Json.decodeFromString<T>(it) }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun write(name: String, value: String) = prefs.edit().putString("$name-$profileId", value).apply()
}
