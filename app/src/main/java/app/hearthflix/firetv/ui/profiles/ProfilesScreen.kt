package app.hearthflix.firetv.ui.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.ProfilesState
import app.hearthflix.firetv.data.api.ProfileDto
import app.hearthflix.firetv.ui.components.ErrorBox
import app.hearthflix.firetv.ui.components.GateScaffold
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.Spinner
import app.hearthflix.firetv.ui.components.dimmed
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.hexColor
import app.hearthflix.firetv.ui.theme.sfText
import coil3.compose.AsyncImage

@Composable
fun ProfilesScreen(
    brandName: String,
    accountName: String,
    activeProfileId: String?,
    state: ProfilesState,
    avatarUrl: (ProfileDto) -> String?,
    onSelect: (ProfileDto) -> Unit,
    onPin: (String) -> Unit,
    onClosePin: () -> Unit,
    onRetry: () -> Unit,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
    onBack: (() -> Unit)?,
    onUnlock: () -> Unit = {},
) {
    if (onBack != null) BackHandler(onBack = onBack)

    GateScaffold(
        brandName,
        wall = state.wall,
        actions = {
            if (accountName.isNotEmpty()) AccountChip(accountName)
            SfButton("Switch Server", onChangeServer, icon = SfIcons.Server)
            SfButton("Sign out", onSignOut, icon = SfIcons.Logout)
        },
    ) {
        when {
            state.profiles.isNotEmpty() -> Picker(state, activeProfileId, avatarUrl, onSelect, onUnlock)
            state.error != null -> LoadFailed(state.error, onRetry)
            state.loading -> Spinner(52.css, color = Sf.Red)
            else -> LoadFailed("This account has no profiles it can open.", onRetry)
        }
    }

    state.pin?.let { PinDialog(it, avatarUrl(it.profile), onPin, onClosePin) }
}

@Composable
private fun Picker(
    state: ProfilesState,
    activeProfileId: String?,
    avatarUrl: (ProfileDto) -> String?,
    onSelect: (ProfileDto) -> Unit,
    onUnlock: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val initial = state.profiles.indexOfFirst { it.id == activeProfileId }.coerceAtLeast(0)
    LaunchedEffect(Unit) { firstFocus.requestFocus() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 20.css, bottom = 68.css),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText("Who's watching?", style = sfText(60.cssText, 800, letterSpacing = (-0.5).cssText))
        Spacer(Modifier.height(10.css))
        BasicText(
            "Pick your profile to jump back into your shows.",
            style = sfText(18.cssText, color = Sf.Muted),
        )
        Spacer(Modifier.height(if (state.error == null) 38.css else 20.css))
        state.error?.let {
            ErrorBox(it, Modifier.widthIn(max = 700.css))
            if (state.closed != null) {
                Spacer(Modifier.height(16.css))
                SfButton("Adult Unlock Tonight", onUnlock, icon = SfIcons.Lock)
            }
            Spacer(Modifier.height(24.css))
        }
        FlowRow(
            Modifier.widthIn(max = 1040.css),
            horizontalArrangement = Arrangement.spacedBy(32.css, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(32.css),
            maxItemsInEachRow = 5,
        ) {
            state.profiles.forEachIndexed { index, profile ->
                ProfileTile(
                    profile = profile,
                    imageUrl = avatarUrl(profile),
                    opening = state.activatingId == profile.id,
                    dim = state.activatingId != null && state.activatingId != profile.id,
                    onClick = { onSelect(profile) },
                    modifier = if (index == initial) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun ProfileTile(
    profile: ProfileDto,
    imageUrl: String?,
    opening: Boolean,
    dim: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focus by animateFloatAsState(if (focused) 1f else 0f, tween(200, easing = Sf.Ease), label = "focus")
    val locked = profile.accountLocked && !profile.accountLockSatisfied

    Column(
        modifier
            .width(180.css)
            .dimmed(dim)
            .graphicsLayer {
                translationY = -6.css.toPx() * focus
                scaleX = 1f + 0.05f * focus
                scaleY = 1f + 0.05f * focus
            }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    translationY = -6.css.toPx() * focus
                    scaleX = 1f + 0.06f * focus
                    scaleY = 1f + 0.06f * focus
                }
                .drawBehind {
                    // A 3px ring outside the 3px border, as the last matching StreamFlix rule sets it.
                    val ring = 3.css.toPx()
                    if (focus > 0f) drawRoundRect(
                        Color.White.copy(alpha = 0.92f * focus),
                        Offset(-ring, -ring),
                        Size(size.width + ring * 2, size.height + ring * 2),
                        CornerRadius(24.css.toPx() + ring),
                    )
                },
        ) {
            Avatar(profile, imageUrl, Modifier.size(164.css), corner = 24, emojiSize = 68, focusBorder = focus, faded = locked)
            if (profile.hasPin || locked) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.css)
                        .size(28.css)
                        .background(Color.Black.copy(alpha = 0.72f), CircleShape)
                        .border(1.css, Sf.white(0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { SfIcon(SfIcons.Lock, 15.css) }
            }
            if (profile.isKids) {
                BasicText(
                    "KIDS",
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.css)
                        .background(Sf.Kids, RoundedCornerShape(5.css))
                        .padding(horizontal = 6.css, vertical = 2.css),
                    style = sfText(13.cssText, 900, Color.Black, letterSpacing = 0.8.cssText),
                )
            }
            if (opening) {
                Box(
                    Modifier.size(164.css).clip(RoundedCornerShape(24.css)).background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) { Spinner(38.css) }
            }
        }
        Spacer(Modifier.height(14.css))
        BasicText(
            profile.name,
            style = sfText(20.cssText, 700, if (focused) Color.White else Sf.Muted).copy(textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The emoji stays underneath the photo, so a photo that fails to load falls back to it. */
@Composable
internal fun Avatar(
    profile: ProfileDto,
    imageUrl: String?,
    modifier: Modifier,
    corner: Int,
    emojiSize: Int,
    focusBorder: Float = 0f,
    faded: Boolean = false,
) {
    val shape = RoundedCornerShape(corner.css)
    Box(
        modifier
            .graphicsLayer { alpha = if (faded) 0.6f else 1f }
            .clip(shape)
            .background(hexColor(profile.avatarColorHex))
            .border(3.css, Color.White.copy(alpha = focusBorder), shape),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(profile.avatarEmoji?.takeIf { it.isNotBlank() } ?: "🎬", style = sfText(emojiSize.cssText))
        if (imageUrl != null) {
            AsyncImage(
                imageUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(3.css * focusBorder).clip(shape),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun AccountChip(name: String) {
    val shape = RoundedCornerShape(50)
    BasicText(
        name,
        Modifier
            .widthIn(max = 280.css)
            .background(Color(0xA60F0F0F), shape)
            .border(1.css, Sf.white(0.14f), shape)
            .padding(horizontal = 16.css, vertical = 9.css),
        style = sfText(16.cssText, color = Color(0xFFE5E5E5)),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun LoadFailed(message: String, onRetry: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ErrorBox(message, Modifier.widthIn(max = 700.css))
        Spacer(Modifier.height(24.css))
        SfButton("Try again", onRetry, Modifier.focusRequester(focus), icon = SfIcons.Refresh)
    }
}
