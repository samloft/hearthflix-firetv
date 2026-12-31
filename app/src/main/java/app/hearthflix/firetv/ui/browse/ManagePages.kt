package app.hearthflix.firetv.ui.browse

import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.height
import app.hearthflix.firetv.data.discovery.AVATAR_GROUPS
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.data.discovery.face
import app.hearthflix.firetv.data.discovery.AVATAR_COLORS
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.data.discovery.ago
import app.hearthflix.firetv.data.discovery.MATURITY_LEVELS
import app.hearthflix.firetv.data.discovery.PASS_DURATIONS
import androidx.compose.foundation.background
import app.hearthflix.firetv.data.discovery.choices
import app.hearthflix.firetv.data.discovery.PASS_DEVICES
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.Role
import app.hearthflix.firetv.data.discovery.bedtimeChoices
import androidx.compose.ui.semantics.selected
import app.hearthflix.firetv.data.discovery.StatusPill
import androidx.compose.foundation.layout.Box
import app.hearthflix.firetv.data.discovery.pill
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.shape.RoundedCornerShape
import app.hearthflix.firetv.ui.theme.hexColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import app.hearthflix.firetv.ui.components.SfIcon
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.FlowRow
import app.hearthflix.firetv.ui.theme.sfText
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.data.discovery.Tone
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import app.hearthflix.firetv.data.discovery.ProfileDraft
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import app.hearthflix.firetv.data.discovery.shareable
import androidx.compose.ui.graphics.Color
import app.hearthflix.firetv.data.discovery.expiry
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.style.TextAlign
import app.hearthflix.firetv.data.discovery.app
import app.hearthflix.firetv.data.discovery.owner
import app.hearthflix.firetv.ui.theme.Sf
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.layout
import app.hearthflix.firetv.data.api.Bedtime
import app.hearthflix.firetv.data.api.DeviceDto
import app.hearthflix.firetv.data.api.GuestPass
import app.hearthflix.firetv.data.api.GuestPassesDto
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.api.SaveProfile
import app.hearthflix.firetv.data.discovery.devices
import app.hearthflix.firetv.data.discovery.maturityLabel
import app.hearthflix.firetv.ui.components.FormField
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.pairing.CodePill
import app.hearthflix.firetv.ui.pairing.QrBox
import app.hearthflix.firetv.ui.profiles.Avatar
import app.hearthflix.firetv.ui.profiles.CodeDialog
import app.hearthflix.firetv.ui.profiles.CodeTitle
import app.hearthflix.firetv.ui.theme.css

// Managing profiles, guest passes and signed-in devices.

@Composable
private fun ManageColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().padding(start = Gutter, end = Gutter, top = 40.css),
    verticalArrangement = Arrangement.spacedBy(22.css), content = content,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ManageList(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) =
    CompositionLocalProvider(LocalBringIntoViewSpec provides Centred) {
        LazyColumn(
            modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.css, bottom = 60.css, start = 8.css, end = 8.css),
            verticalArrangement = Arrangement.spacedBy(10.css), content = content,
        )
    }

// Profiles

@Composable
internal fun ProfilesPage(sheet: HouseholdSheet.Profiles, household: HouseholdController) = HouseholdFrame {
    val found = sheet.found ?: return@HouseholdFrame Waiting(sheet.error, household::openProfiles, household::close)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusWhenReady() }
    ManageColumn {
        PageHeading("HOUSEHOLD", "Manage Profiles", "Change names, avatars, PINs and Kids settings.") {
            Chip("Add Profile", icon = SfIcons.Plus) { household.editProfile(null, found) }
        }
        ManageList {
            itemsIndexed(found.profiles, key = { _, p -> p.id }) { index, profile ->
                FocusRow(Modifier.focusIf(first, index == 0), { household.editProfile(profile, found) }) {
                    ProfilePicture(profile.shown(), household.avatarUrl(profile), 60, 12)
                    val about = listOfNotNull(
                        "This profile".takeIf { profile.id == household.profileId },
                        "Administrator".takeIf { profile.isAdmin || profile.isOwner },
                        "External".takeIf { profile.isExternalUser },
                        maturityLabel(profile.maturityRating),
                        "Bedtime ${profile.bedtimeStart}–${profile.bedtimeEnd}".takeIf { profile.isKids && profile.bedtimeStart.isNotEmpty() },
                    ).joinToString(" · ")
                    TwoLines(profile.name, about, Modifier.weight(1f))
                    if (profile.isKids) KidsBadge()
                    if (profile.hasPin) SfIcon(SfIcons.Lock, 20.css, Text2)
                    SfIcon(SfIcons.Edit, 20.css, Text2)
                }
            }
        }
    }
}

@Composable
internal fun ProfileEditor(sheet: HouseholdSheet.EditProfile, household: HouseholdController) {
    val draft = sheet.draft
    sheet.check?.let { check ->
        Box(Modifier.fillMaxSize().background(Sf.Background))
        return CodeDialog(
            length = draft.original.pinLength.takeIf { it > 0 }?.coerceAtMost(8), attempt = check.attempt, error = check.error,
            busy = check.busy, lockedUntil = check.lockedUntil, onSubmit = household::checkPin, onClose = household::leaveEditor,
        ) { CodeTitle("Profile Lock", "Enter your current PIN to edit ${draft.original.name}.") }
    }
    val first = remember { FocusRequester() }
    var newPin by remember { mutableStateOf(false) }
    val edit: ((ProfileDraft) -> ProfileDraft) -> Unit = household::changeProfile
    fun save() {
        if (draft.changed || draft.isNew) household.saveProfile() else household.leaveEditor()
    }

    HouseholdFrame(first) { ask ->
        BackHandler {
            if (draft.changed && !sheet.saving) ask(Overlay { close ->
                Confirm("Save your changes?", "You changed this profile and haven't saved it.", "Save", { close(); save() }, "Discard", household::leaveEditor, close)
            }) else household.leaveEditor()
        }
        LaunchedEffect(Unit) { first.focusWhenReady() }
        Row(Modifier.fillMaxSize().padding(start = Gutter, end = Gutter, top = 48.css), horizontalArrangement = Arrangement.spacedBy(56.css)) {
            Column(Modifier.width(320.css), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.css)) {
                BasicText(if (draft.isNew) "Add Profile" else "Edit Profile", style = sfText(34.cssText, 800))
                ProfilePicture(draft.face, household.avatarUrl(draft.original), 170, 22)
                BasicText(draft.name.ifBlank { "New profile" }, style = sfText(24.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (draft.kids) KidsBadge()
                sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
                if (draft.signsOutOthers) BasicText(
                    "Saving this signs out other devices using this profile.",
                    style = sfText(14.5.cssText, color = Gold, lineHeight = 21.cssText).copy(textAlign = TextAlign.Center),
                )
                WideButton(if (sheet.saving) "Saving…" else "Save", ::save, primary = true)
                WideButton("Cancel", { household.leaveEditor() })
                if (sheet.canDelete) WideButton("Delete Profile", {
                    ask(confirm("Delete ${draft.original.name}?", "The profile is removed from this server. Its Jellyfin account and watch history are kept.", "Delete", household::deleteProfile))
                })
            }
            ManageList(Modifier.weight(1f)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.css)) {
                        Heading("Name", if (draft.isNew) "A Jellyfin account with the same name is created for this profile." else null)
                        FormField(draft.name, "Profile name", Modifier.focusRequester(first).remembersFocus(), limit = 40) { name -> edit { it.copy(name = name) } }
                    }
                }
                item {
                    Column(Modifier.padding(top = 12.css), verticalArrangement = Arrangement.spacedBy(12.css)) {
                        Heading("Avatar", if (draft.hasPhoto) "Choosing an icon replaces the photo. Photos can be uploaded on the web." else "Photo avatars can be uploaded on the web.")
                        FlowRow(Modifier.padding(6.css), horizontalArrangement = Arrangement.spacedBy(14.css), verticalArrangement = Arrangement.spacedBy(14.css)) {
                            AVATAR_COLORS.forEach { color ->
                                Swatch(color, hexColor(color), color.equals(draft.color, true) && !draft.hasPhoto, 40) {
                                    edit { it.copy(color = color, dropPhoto = it.original.useCustomAvatarImage) }
                                }
                            }
                        }
                        val groups = remember { drawableAvatars() }
                        groups.forEach { (group, icons) ->
                            BasicText(group, style = sfText(14.5.cssText, 600, Text2))
                            FlowRow(Modifier.padding(6.css), horizontalArrangement = Arrangement.spacedBy(10.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
                                icons.forEach { icon ->
                                    val on = icon == draft.emoji && !draft.hasPhoto
                                    Swatch(icon, if (on) hexColor(draft.color) else Sf.white(0.07f), on, 46, icon) { edit { it.withEmoji(icon) } }
                                }
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.padding(top = 12.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
                        Heading("Profile Lock")
                        Card {
                            val status = when {
                                draft.pin == SaveProfile.CLEAR_PIN -> "The PIN will be removed when you save."
                                draft.pin != null -> "A new PIN will be set when you save."
                                draft.hasPin -> "A PIN is needed to open this profile."
                                else -> "Anyone can open this profile."
                            }
                            ValueRow(if (draft.hasPin) "Change PIN" else "Set PIN", status, "") { newPin = true }
                            if (draft.hasPin) ValueRow("Remove PIN", "", "") {
                                edit { it.copy(pin = if (it.original.hasPin) SaveProfile.CLEAR_PIN else null) }
                            }
                        }
                    }
                }
                if (sheet.admin) item {
                    Column(Modifier.padding(top = 12.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
                        Heading("Maturity & Kids")
                        Card {
                            ValueRow("Maturity Rating", "", maturityLabel(draft.maturity)) {
                                ask(choose("Maturity Rating", MATURITY_LEVELS, draft.maturity, 560) { level -> edit { it.copy(maturity = level) } })
                            }
                            if (draft.canBeKids) SwitchRow("Kids Profile", "Shows only family-friendly titles in the Kids layout.", draft.kids) {
                                edit { it.withKids(!it.kids) }
                            }
                            if (draft.kids) {
                                SwitchRow("Require Adult PIN to Exit", "An adult has to approve leaving this profile.", draft.exitPin) {
                                    edit { it.copy(exitPin = !it.exitPin) }
                                }
                                SwitchRow("Bedtime", "Closes this profile overnight.", draft.hasBedtime) {
                                    edit { if (it.hasBedtime) it.withBedtime("", "") else it.withBedtime("20:30", "07:00") }
                                }
                                if (draft.hasBedtime) {
                                    ValueRow("Bedtime Starts", "", draft.bedtimeStart) {
                                        ask(choose("Bedtime Starts", bedtimeChoices(draft.bedtimeStart).map { it to it }, draft.bedtimeStart) { t -> edit { it.withBedtime(t, it.bedtimeEnd) } })
                                    }
                                    ValueRow("Bedtime Ends", "", draft.bedtimeEnd) {
                                        ask(choose("Bedtime Ends", bedtimeChoices(draft.bedtimeEnd).map { it to it }, draft.bedtimeEnd) { t -> edit { it.withBedtime(it.bedtimeStart, t) } })
                                    }
                                }
                            }
                        }
                    }
                }
                // Nearer than the one on the left after scrolling this far.
                item {
                    ActionButton(if (sheet.saving) "Saving…" else "Save", SfIcons.Check, ::save, Modifier.padding(top = 12.css), primary = true, height = 50.css)
                }
            }
        }
    }
    if (newPin) CodeDialog(
        length = null, attempt = 0, error = null, busy = false, lockedUntil = 0,
        onSubmit = { pin -> newPin = false; edit { it.copy(pin = pin) } }, onClose = { newPin = false },
    ) { CodeTitle("New PIN", "Choose 4 to 8 digits, then select the tick.") }
}

/** Leaves out icons newer than this TV's emoji font. */
private fun drawableAvatars(): List<Pair<String, List<String>>> {
    val paint = android.graphics.Paint()
    return AVATAR_GROUPS.map { (group, icons) -> group to icons.filter(paint::hasGlyph) }.filter { it.second.isNotEmpty() }
}

@Composable
private fun Swatch(label: String, fill: Color, on: Boolean, size: Int, icon: String? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (icon == null) 50 else 24)
    Box(
        Modifier.remembersFocus().focusOutline(focused, (if (icon == null) size / 2 else 11).css).size(size.css)
            .background(fill, shape).border(2.css, if (on) Color.White else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) BasicText(icon, style = sfText(24.cssText))
        else if (on) SfIcon(SfIcons.BoldCheck, 20.css)
    }
}

@Composable
private fun ValueRow(title: String, hint: String, value: String, onClick: () -> Unit) = FocusRow(onClick = onClick) {
    TwoLines(title, hint, Modifier.weight(1f))
    if (value.isNotEmpty()) BasicText(value, style = sfText(16.cssText, 600, Text2), maxLines = 1)
    SfIcon(SfIcons.ChevronRight, 18.css, Text3)
}

// Guest passes

@Composable
internal fun GuestPassesPage(sheet: HouseholdSheet.GuestPasses, household: HouseholdController) {
    val first = remember { FocusRequester() }
    HouseholdFrame(first) { ask ->
        val found = sheet.found ?: return@HouseholdFrame Waiting(sheet.error, household::openGuestPasses, household::close)
        LaunchedEffect(Unit) { first.focusWhenReady() }
        ManageColumn {
            PageHeading("HOUSEHOLD INVITES", "Temporary Guest Passes", "Share an expiring QR code or invite link locked to a single non-admin profile.")
            sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
            Row(horizontalArrangement = Arrangement.spacedBy(36.css)) {
                NewPass(found, sheet.busy, first, household, ask)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.css)) {
                    Heading("Guest Passes (${found.passes.size})")
                    if (found.passes.isEmpty()) EmptyNote("No Guest Passes created yet. Generate one when friends or family visit.")
                    ManageList {
                        items(found.passes, key = { it.id }) { pass ->
                            FocusRow(onClick = {
                                val options = listOfNotNull(
                                    ("show" to "Show QR & Link").takeIf { pass.shareable },
                                    "revoke" to if (pass.status == "active") "Revoke" else "Delete",
                                )
                                ask(choose(pass.label.ifEmpty { "Guest Pass" }, options, null) { choice ->
                                    if (choice == "show") household.showPass(pass)
                                    else ask(confirm("Revoke this pass?", "Anyone using “${pass.label.ifEmpty { "Guest Pass" }}” loses access straight away.", "Revoke") {
                                        first.tryFocus()
                                        household.revokePass(pass)
                                    })
                                })
                            }) {
                                ProfilePicture(ProfileDto(id = "", avatarEmoji = pass.profileEmoji.ifEmpty { "🎟️" }, avatarColorHex = pass.profileColorHex), null, 52, 12)
                                TwoLines(
                                    pass.label.ifEmpty { "Guest Pass" },
                                    listOf("Profile: ${pass.profileName}", pass.devices, expiry(pass.expiresAtUtc)).filter { it.isNotEmpty() }.joinToString(" · "),
                                    Modifier.weight(1f),
                                )
                                Pill(pass.pill)
                            }
                        }
                    }
                }
            }
        }
        sheet.shown?.let { SharePass(it) { household.showPass(null); first.tryFocus() } }
    }
}

@Composable
private fun NewPass(found: GuestPassesDto, busy: Boolean, first: FocusRequester, household: HouseholdController, ask: (Overlay) -> Unit) {
    val choices = found.choices()
    var label by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf(choices.firstOrNull()?.first) }
    var hours by remember { mutableStateOf(24) }
    var devices by remember { mutableStateOf(2) }
    fun <T> List<Pair<T, String>>.name(value: T?) = firstOrNull { it.first == value }?.second.orEmpty()
    Column(Modifier.width(460.css), verticalArrangement = Arrangement.spacedBy(10.css)) {
        Heading("New Pass")
        FormField(label, "Weekend Guest, House Sitter…", Modifier.focusRequester(first).remembersFocus(), limit = 60) { label = it }
        ValueRow("Locked Profile", choices.name(profile).ifEmpty { "No eligible profiles" }, "") {
            if (choices.isNotEmpty()) ask(choose("Locked Profile", choices, profile) { profile = it })
        }
        ValueRow("Expires In", "", PASS_DURATIONS.name(hours)) { ask(choose("Expires In", PASS_DURATIONS, hours) { hours = it }) }
        ValueRow("Max Devices", "", PASS_DEVICES.name(devices)) { ask(choose("Max Devices", PASS_DEVICES, devices) { devices = it }) }
        Spacer(Modifier.height(6.css))
        WideButton(if (busy) "Working…" else "Create Pass", { household.createPass(label, profile, hours, devices) }, primary = true)
    }
}

@Composable
private fun SharePass(pass: GuestPass, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    BackHandler(onBack = close)
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Box(Modifier.fillMaxSize().background(Color(0xCC06070A)).focusTrap(), contentAlignment = Alignment.Center) {
        Panel(560) {
            Column(Modifier.fillMaxWidth().padding(20.css), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.css)) {
                BasicText("READY TO SHARE", style = sfText(12.cssText, 800, Sf.Red, letterSpacing = 1.5.cssText))
                BasicText(pass.label.ifEmpty { "Guest Pass" }, style = sfText(26.cssText, 800), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pass.shareUrl.isNotEmpty()) QrBox(pass.shareUrl, "Guest pass QR code")
                if (pass.code.isNotEmpty()) CodePill(pass.code)
                BasicText(listOf(pass.profileName, expiry(pass.expiresAtUtc)).filter { it.isNotEmpty() }.joinToString(" · "), style = sfText(15.cssText, color = Text2))
                if (pass.shareUrl.isNotEmpty()) BasicText(pass.shareUrl, style = sfText(13.cssText, color = Text3).copy(textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
                ActionButton("Done", null, close, Modifier.focusRequester(focus), primary = true, height = 48.css)
            }
        }
    }
}

// Devices

@Composable
internal fun DevicesPage(sheet: HouseholdSheet.Devices, household: HouseholdController) {
    val first = remember { FocusRequester() }
    HouseholdFrame(first) { ask ->
        val devices = sheet.devices ?: return@HouseholdFrame Waiting(sheet.error, household::openDevices, household::close)
        LaunchedEffect(Unit) { first.focusWhenReady() }
        ManageColumn {
            PageHeading("SECURITY", "Signed-in Devices", "Select a device to sign it out.") {
                Chip("Refresh", Modifier.focusRequester(first), icon = SfIcons.Refresh, onClick = household::openDevices)
                Chip("Sign Out Everywhere", icon = SfIcons.Logout) {
                    ask(confirm("Sign out everywhere?", "Every signed-in device, including this TV, will have to sign in again.", "Sign Out All", household::revokeAllDevices))
                }
            }
            sheet.error?.let { ErrorBox(it, Modifier.fillMaxWidth()) }
            if (devices.isEmpty()) EmptyNote("No signed-in devices.")
            ManageList {
                items(devices) { device ->
                    val name = device.deviceName.ifEmpty { "Unknown device" }
                    FocusRow(onClick = {
                        ask(confirm(
                            if (device.isCurrentDevice) "Sign out this TV?" else "Sign out $name?",
                            if (device.isCurrentDevice) "You'll need to sign in again here." else "$name will have to sign in again.",
                            "Sign Out",
                        ) {
                            first.tryFocus()
                            household.revokeDevice(device)
                        })
                    }) {
                        val face = device.face
                        if (face != null) ProfilePicture(face, null, 52, 12)
                        else Box(Modifier.size(52.css).background(Sf.white(0.08f), RoundedCornerShape(12.css)), contentAlignment = Alignment.Center) { SfIcon(SfIcons.Tv, 24.css) }
                        TwoLines(name, deviceAbout(device), Modifier.weight(1f))
                        if (device.isCurrentDevice) Pill(StatusPill("This TV", Tone.Working))
                        if (device.isGuestPass) Pill(StatusPill("Guest", Tone.Waiting))
                        if (device.isLive) Pill(StatusPill("Active", Tone.Ready))
                        SfIcon(SfIcons.Logout, 20.css, Text2)
                    }
                }
            }
        }
    }
}

private fun deviceAbout(device: DeviceDto) = listOf(
    device.owner, device.app,
    if (device.nowPlaying.isNotEmpty()) "${if (device.isPaused) "Paused" else "Watching"}: ${device.nowPlaying}" else ago(device.lastActivityUtc),
).filter { it.isNotEmpty() }.joinToString(" · ")
