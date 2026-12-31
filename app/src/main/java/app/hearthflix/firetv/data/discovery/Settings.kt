package app.hearthflix.firetv.data.discovery

import app.hearthflix.firetv.data.api.ProfileUiDto
import app.hearthflix.firetv.data.api.SavePreferences
import app.hearthflix.firetv.data.api.normaliseId

// Choices and labels follow StreamFlix 1.0.3 (GPL-3.0): 05-profile-picker-and-editor.js and
// 09a-smart-collections-and-catalog.js.

enum class AutoSkip(val id: String, val label: String) {
    Off("off", "Show Skip Button (Manual)"),
    Intro("intro", "Auto-Skip Intros"),
    IntroAndRecap("intro_recap", "Auto-Skip Intros & Recaps"),
    ;

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id.trim().lowercase() } ?: Off
    }
}

/** Badge styles a profile can choose. The empty one follows the server. */
val BADGE_CHOICES = listOf("" to "Default", "pills" to "Pills", "strip" to "Strip", "ribbon" to "Ribbon", "off" to "Off")

/** Home rows this app can show. Other rows in a saved order are kept for the web app. */
val ROW_LABELS = mapOf(
    "mymedia" to "My Media",
    "latestmedia" to "Recently Added Media (by Library Order)",
    "resume" to "Continue Watching",
    "nextup" to "Next Up",
    "personal" to "Top Picks for You",
    "because" to "Because You Watched (Dynamic)",
    "top10" to "Top 10 Today",
    "mylist" to "My List",
    "acclaimed" to "Critically Acclaimed",
    "movies" to "New Movies",
    "series" to "New Shows",
    "gems" to "Hidden Gems",
    "collections" to "Collections",
    "watchagain" to "Watch It Again",
)

/** One entry in a list that can be reordered and switched on or off. */
data class LayoutEntry(val id: String, val label: String, val shown: Boolean, val note: String? = null)

/** A navigation tab on offer. [replaces] is the built-in tab that a library tab takes the place of. */
data class NavChoice(val id: String, val label: String, val replaces: String? = null, val empty: Boolean = false) {
    val isLibrary get() = id.startsWith("lib:")
}

/** What the server and this sign-in allow a profile to change. */
data class SettingsAccess(
    val autoSkip: Boolean = true,
    /** Whether tabs can be hidden. Without it only their order can change. */
    val hideTabs: Boolean = true,
)

/** The layout as saved, with everything the editor needs to know about it. */
data class LayoutSetup(
    val access: SettingsAccess,
    /** Every row ID in order, including those this app doesn't show. */
    val rows: List<String>,
    val hiddenRows: Set<String>,
    /** Every tab ID in order, including those this app doesn't show. */
    val tabs: List<String>,
    val defaultTabs: List<String>,
    val choices: List<NavChoice>,
    val hiddenTabs: Set<String>,
    /** Normalised IDs of the libraries that have a tab. */
    val libraries: Set<String>,
    /** Library IDs as the server writes them, by normalised ID. */
    val libraryIds: Map<String, String>,
    /** Saved library IDs that this app can't offer, kept for the web app. */
    val otherLibraries: List<String>,
    val offersLibraries: Boolean,
    /** Whether the profile has any saved layout or appearance. */
    val customised: Boolean,
    val serverBadge: String,
    val previewsAllowed: Boolean,
    val soundAllowed: Boolean,
)

/** The settings screen's contents before they are saved. */
data class SettingsDraft(
    val autoplayNext: Boolean,
    val previews: Boolean,
    val sound: Boolean,
    val autoSkip: AutoSkip,
    val badge: String,
    val rows: List<String>,
    val hiddenRows: Set<String>,
    val tabs: List<String>,
    val hiddenTabs: Set<String>,
    val libraries: Set<String>,
) {
    fun rowEntries(): List<LayoutEntry> = rows.mapNotNull { id -> ROW_LABELS[id]?.let { LayoutEntry(id, it, id !in hiddenRows) } }

    fun tabEntries(setup: LayoutSetup): List<LayoutEntry> {
        val choices = setup.choices.associateBy { it.id }
        val replaced = setup.choices.filter { it.libraryKey in libraries }.mapNotNull { it.replaces }.toSet()
        return tabs.mapNotNull { id ->
            val choice = choices[id] ?: return@mapNotNull null
            val shown = if (choice.isLibrary) choice.libraryKey in libraries else id !in hiddenTabs
            val note = when {
                choice.isLibrary -> "Library"
                shown && id in replaced -> "Replaced by its library"
                shown && choice.empty -> "Nothing in it yet"
                else -> null
            }
            LayoutEntry(id, choice.label, shown, note)
        }
    }

    fun toggleRow(id: String) = copy(hiddenRows = hiddenRows.toggled(id))
    fun moveRow(id: String, by: Int) = copy(rows = rows.swapped(id, by) { it in ROW_LABELS })

    fun toggleTab(id: String) =
        if (id.startsWith("lib:")) copy(libraries = libraries.toggled(id.drop(4))) else copy(hiddenTabs = hiddenTabs.toggled(id))

    fun moveTab(setup: LayoutSetup, id: String, by: Int): SettingsDraft {
        val offered = setup.choices.map { it.id }.toSet()
        return copy(tabs = tabs.swapped(id, by) { it in offered })
    }

    fun resetTabOrder(setup: LayoutSetup) = copy(tabs = setup.defaultTabs)
}

private val NavChoice.libraryKey get() = id.removePrefix("lib:")

private fun Set<String>.toggled(id: String) = if (id in this) this - id else this + id

/** Swaps an entry with the next one the screen shows, stepping over those it doesn't. */
private fun List<String>.swapped(id: String, by: Int, offered: (String) -> Boolean): List<String> {
    val from = indexOf(id)
    if (from < 0 || by == 0) return this
    var to = from + by
    while (to in indices && !offered(this[to])) to += by
    if (to !in indices) return this
    return toMutableList().also { it[from] = it[to]; it[to] = id }
}

/** What has to be sent to save a draft. Both are null when nothing changed. */
data class SettingsChange(
    /** Goes to the client API. */
    val preferences: SavePreferences?,
    /** Goes to the web app's layout call. */
    val layout: SavePreferences?,
)

/** [problem] explains a part that could not be saved. */
data class SavedSettings(val content: HomeContent, val problem: String? = null)

/** The settings screen's starting point. */
class SettingsForm(val setup: LayoutSetup, val initial: SettingsDraft) {
    fun change(draft: SettingsDraft): SettingsChange {
        fun <T> changed(pick: (SettingsDraft) -> T): T? = pick(draft).takeIf { it != pick(initial) }

        val rowsChanged = draft.rows != initial.rows || draft.hiddenRows != initial.hiddenRows
        val orderChanged = draft.tabs != initial.tabs
        val visibilityChanged = setup.access.hideTabs && (draft.hiddenTabs != initial.hiddenTabs || draft.libraries != initial.libraries)
        val tabOrder = if (draft.tabs == setup.defaultTabs) emptyList() else draft.tabs.take(64)
        // As on the web, choosing the server's own style means following the server.
        val badge = changed { it.badge }?.let { if (it == setup.serverBadge) "" else it }

        val layout = if (visibilityChanged || (orderChanged && setup.access.hideTabs)) SavePreferences(
            navHiddenBuiltIns = draft.hiddenTabs.toList(),
            navLibraryIds = if (setup.offersLibraries) {
                setup.libraryIds.filterKeys { it in draft.libraries }.values.toList() + setup.otherLibraries
            } else null,
            navLibrariesConfigured = true.takeIf { setup.offersLibraries },
            navOrder = tabOrder,
        ) else null

        var preferences = SavePreferences(
            cardBadgeStyle = badge,
            homeRowOrder = draft.rows.takeIf { rowsChanged },
            homeHiddenRows = draft.hiddenRows.toList().takeIf { rowsChanged },
            navOrder = tabOrder.takeIf { orderChanged && layout == null },
            autoSkipIntroMode = changed { it.autoSkip.id }?.takeIf { setup.access.autoSkip },
            autoplayNextEpisode = changed { it.autoplayNext },
            autoplayPreviews = changed { it.previews },
        )
        val any = preferences != SavePreferences() || layout != null
        if (!any) return SettingsChange(null, null)

        // Any save marks the profile as customised, after which the client API reports the profile's own
        // hidden rows. Carrying the server's over keeps other StreamFlix apps showing the same rows.
        if (!rowsChanged && !setup.customised && draft.hiddenRows.isNotEmpty()) {
            preferences = preferences.copy(homeHiddenRows = draft.hiddenRows.toList())
        }
        // The client API is always asked first, so its permission checks cover the layout call too.
        return SettingsChange(preferences, layout)
    }
}

/** Applies a saved change to the profile's stored layout, as the server does. */
internal fun ProfileUiDto.after(change: SavePreferences): ProfileUiDto = if (change.resetToDefault == true) ProfileUiDto(id) else copy(
    uiPrefsCustomized = true,
    cardBadgeStyleOverride = change.cardBadgeStyle ?: cardBadgeStyleOverride,
    customHomeRowOrder = change.homeRowOrder ?: customHomeRowOrder,
    customHomeHiddenRows = change.homeHiddenRows ?: customHomeHiddenRows,
    customNavOrder = change.navOrder ?: customNavOrder,
    customNavHiddenBuiltIns = change.navHiddenBuiltIns ?: customNavHiddenBuiltIns,
    customNavLibraryIds = change.navLibraryIds ?: customNavLibraryIds,
    customNavLibrariesConfigured = if (change.navLibraryIds != null) change.navLibrariesConfigured ?: true else customNavLibrariesConfigured,
)

internal fun navKey(id: String): String {
    val clean = id.trim()
    return if (clean.startsWith("lib:", ignoreCase = true)) "lib:" + normaliseId(clean.drop(4)) else clean.lowercase()
}
