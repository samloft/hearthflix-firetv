package app.hearthflix.firetv.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

internal val PanelFill = Color(0xF7131316)
private val Danger = Color(0xFFFF7A80)

@Composable
internal fun AccountMenu(
    profileName: String,
    profile: ProfileDto?,
    avatarUrl: String?,
    kids: Boolean,
    kidsLocked: Boolean,
    onSwitchProfile: () -> Unit,
    onSettings: () -> Unit,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
    onClose: () -> Unit,
    /** The household pages this profile may open. */
    extras: List<MenuEntry> = emptyList(),
) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    var confirming by remember { mutableStateOf(false) }
    LaunchedEffect(confirming) { first.focusWhenReady() }

    Box(Modifier.fillMaxSize().focusTrap()) {
        BlurredBackdrop(Color(0x8006070A))
        val shape = RoundedCornerShape(20.css)
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.css, end = 60.css)
                .width(348.css)
                .background(PanelFill, shape)
                .border(1.css, Sf.white(0.14f), shape)
                .padding(8.css),
        ) {
            Row(
                Modifier.padding(12.css),
                horizontalArrangement = Arrangement.spacedBy(14.css),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfilePicture(profile, avatarUrl, 48, 12)
                Column(verticalArrangement = Arrangement.spacedBy(3.css)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.css), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            profileName, Modifier.weight(1f, fill = false),
                            style = sfText(18.cssText, 700), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (kids) KidsBadge()
                    }
                    if (kids) BasicText("Kids Mode · Family-friendly titles", style = sfText(13.5.cssText, color = Text2), maxLines = 1)
                }
            }
            Box(Modifier.padding(horizontal = 10.css, vertical = 4.css).fillMaxWidth().height(1.css).background(Hairline))
            if (kids) {
                // Changing server and signing out are for adults, who find them on the profile picker.
                extras.forEach { MenuItem(it.label, it.icon, onClick = it.open) }
                ExitKidsMenuButton(kidsLocked, onSwitchProfile, Modifier.focusRequester(first))
            } else if (confirming) {
                BasicText(
                    "Sign out on this TV? You'll need to sign in again.",
                    Modifier.padding(14.css), style = sfText(16.cssText, color = Text2, lineHeight = 23.cssText),
                )
                MenuItem("Cancel", SfIcons.ChevronLeft, Modifier.focusRequester(first)) { confirming = false }
                MenuItem("Sign out", SfIcons.Logout, color = Danger, onClick = onSignOut)
            } else {
                // Ten entries fit on the screen at this height.
                val height = if (extras.size > 4) 48 else 52
                MenuItem("Switch Profile", SfIcons.User, Modifier.focusRequester(first), height = height, onClick = onSwitchProfile)
                extras.forEach { MenuItem(it.label, it.icon, height = height, onClick = it.open) }
                MenuItem("Settings", SfIcons.Gear, height = height, onClick = onSettings)
                MenuItem("Change server", SfIcons.Server, height = height, onClick = onChangeServer)
                MenuItem("Sign out", SfIcons.Logout, color = Danger, height = height) { confirming = true }
            }
        }
    }
}

internal class MenuEntry(val label: String, val icon: ImageVector, val open: () -> Unit)

/** A list to choose one thing from, such as a season. */
@Composable
internal fun ChoicePanel(title: String, options: List<String>, selected: Int, onChoose: (Int) -> Unit, onClose: () -> Unit, width: Int = 440) {
    BackHandler(onBack = onClose)
    val focus = remember { FocusRequester() }
    val start = selected.coerceIn(0, options.lastIndex.coerceAtLeast(0))
    val list = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, start - 3))
    LaunchedEffect(Unit) { focus.focusWhenReady() }

    Box(
        Modifier.fillMaxSize().background(Color(0xB306070A)).focusTrap(),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(18.css)
        Column(
            Modifier.width(width.css).background(PanelFill, shape).border(1.css, Sf.white(0.14f), shape).padding(12.css),
        ) {
            BasicText(title, Modifier.padding(12.css), style = sfText(20.cssText, 700))
            LazyColumn(Modifier.heightIn(max = 480.css), list) {
                itemsIndexed(options) { index, option ->
                    MenuItem(
                        option, SfIcons.Check.takeIf { index == selected },
                        if (index == start) Modifier.focusRequester(focus) else Modifier,
                    ) { onChoose(index) }
                }
            }
        }
    }
}

@Composable
internal fun MenuItem(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    height: Int = 52,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) Sf.white(0.12f) else Color.Transparent, shape)
            .border(2.css, if (focused) Color.White else Color.Transparent, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(height.css)
            .padding(horizontal = 14.css),
        horizontalArrangement = Arrangement.spacedBy(14.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SfIcon(icon, 20.css, color) else Spacer(Modifier.size(20.css))
        BasicText(text, style = sfText(16.5.cssText, 600, color), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
