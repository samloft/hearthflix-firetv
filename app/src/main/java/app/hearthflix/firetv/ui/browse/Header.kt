package app.hearthflix.firetv.ui.browse

import app.hearthflix.firetv.ui.components.Logo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.data.discovery.NavPill
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.profiles.Avatar
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

private val HeaderFade = Brush.verticalGradient(0f to Color(0xF20C0C0C), 0.65f to Color(0xC70C0C0C), 1f to Color.Transparent)

/** Stays at the top while the page scrolls underneath. */
@Composable
internal fun TopBar(
    brandName: String,
    profileName: String,
    profile: ProfileDto?,
    avatarUrl: String?,
    below: FocusRequester,
    kids: Boolean,
    kidsLocked: Boolean,
    onExitKids: () -> Unit,
    unread: Int = 0,
    onNotifications: (() -> Unit)? = null,
    onProfile: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(78.css).background(HeaderFade).padding(horizontal = Gutter),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.css), verticalAlignment = Alignment.CenterVertically) {
            Logo(brandName, 30, 1.5)
            if (kids) KidsBadge()
        }

        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        // The page lies behind this bar, not below it, so the remote can't find its own way down.
        val downToPage = Modifier.focusProperties { down = below }
        Row(horizontalArrangement = Arrangement.spacedBy(10.css), verticalAlignment = Alignment.CenterVertically) {
            if (kids) ExitKidsButton(kidsLocked, onExitKids, downToPage)
            if (onNotifications != null) BellButton(unread, downToPage.padding(end = 6.css), onNotifications)
            Box(
                downToPage
                    .remembersFocus()
                    .focusOutline(focused, 14.css)
                    .background(if (focused) Sf.white(0.16f) else Color.Transparent, RoundedCornerShape(14.css))
                    .clickable(interaction, indication = null, role = Role.Button, onClick = onProfile)
                    .semantics { contentDescription = "Account menu for $profileName" }
                    .padding(3.css),
            ) { ProfilePicture(profile, avatarUrl, 40, 10) }
        }
    }
}

@Composable
internal fun ProfilePicture(profile: ProfileDto?, avatarUrl: String?, size: Int, corner: Int) {
    if (profile != null) {
        Avatar(profile, avatarUrl, Modifier.size(size.css), corner, size / 2)
    } else {
        Box(
            Modifier.size(size.css).background(Sf.Red, RoundedCornerShape(corner.css)),
            contentAlignment = Alignment.Center,
        ) { SfIcon(SfIcons.User, (size / 2).css) }
    }
}

/** The navigation pills, Surprise Me and search. Scrolls away with the page, as on the web. */
@Composable
internal fun SubNav(
    pills: List<NavPill>,
    active: String,
    activeFocus: FocusRequester,
    canSurprise: Boolean,
    onOpen: (String) -> Unit,
    onSurprise: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the full library, on pages that have one. */
    onBrowse: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter)
            .focusProperties { onEnter = { activeFocus.tryFocus() } }
            .horizontalFocusStop(),
        horizontalArrangement = Arrangement.spacedBy(16.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            val shape = RoundedCornerShape(12.css)
            Row(
                Modifier
                    .background(Glass, shape)
                    .border(1.css, Hairline, shape)
                    .horizontalScroll(rememberScrollState())
                    .padding(4.css),
                horizontalArrangement = Arrangement.spacedBy(2.css),
            ) {
                pills.forEach { pill ->
                    val isActive = pill.id == active
                    Pill(pill.label, isActive, if (isActive) Modifier.focusRequester(activeFocus) else Modifier) { onOpen(pill.id) }
                }
            }
        }
        if (onBrowse != null) BarButton("Browse All", SfIcons.Sliders, Color.White, onBrowse)
        if (canSurprise) BarButton("Surprise Me", SfIcons.Shuffle, Sf.Red, onSurprise)
        BarButton("Search titles", SfIcons.Search, Text3, onSearch, Modifier.width((if (onBrowse != null) 190 else 260).css), Text3)
    }
}

@Composable
private fun Pill(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.css)
    val kids = LocalKids.current
    val fill = when {
        active && kids -> KidsNavFill
        active -> SolidColor(Color.White)
        else -> SolidColor(if (focused) Sf.white(0.16f) else Color.Transparent)
    }
    Box(
        modifier
            .remembersFocus()
            // Drawn inside the pill, because the bar clips anything outside it.
            .background(fill, shape)
            .border(3.css, if (!focused) Color.Transparent else if (active && !kids) Sf.Red else Color.White, shape)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 22.css, vertical = 9.css),
    ) {
        BasicText(label, style = sfText(16.cssText, 600, if (active && kids) Color.White else if (active) Color(0xFF0B0B0B) else Sf.white(0.86f)), maxLines = 1)
    }
}

@Composable
private fun BarButton(
    text: String,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Row(
        modifier
            .remembersFocus()
            .focusOutline(focused, 12.css)
            .background(if (focused) Sf.white(0.16f) else Glass, shape)
            .border(1.css, Hairline, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(46.css)
            .padding(horizontal = 16.css),
        horizontalArrangement = Arrangement.spacedBy(9.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(icon, 19.css, iconTint)
        BasicText(text, style = sfText(15.5.cssText, 600, textColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
