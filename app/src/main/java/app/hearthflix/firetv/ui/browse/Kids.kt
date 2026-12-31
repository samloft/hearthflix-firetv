package app.hearthflix.firetv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.hearthflix.firetv.data.api.Bedtime
import app.hearthflix.firetv.data.discovery.KidsWorld
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.components.focusOutline
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

// The Kids look, from StreamFlix's 09a-kids-and-watch-together.css (GPL-3.0), in its TV sizes.

/** Whether the open profile is a Kids one. */
internal val LocalKids = staticCompositionLocalOf { false }

internal val KidsNavFill = Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFF6366F1)))
private val KidsRainbow = Brush.linearGradient(0f to Color(0xFF38BDF8), 0.52f to Color(0xFF6366F1), 1f to Color(0xFFA855F7))
private val ExitFill = Brush.linearGradient(listOf(Color(0x2E38BDF8), Color(0x3D6366F1)))

@Composable
internal fun KidsBadge(modifier: Modifier = Modifier) = Box(
    modifier.height(20.css).background(KidsRainbow, CircleShape).padding(horizontal = 8.css),
    contentAlignment = Alignment.Center,
) { BasicText("KIDS", style = sfText(10.5.cssText, 900, letterSpacing = 0.95.cssText)) }

/** A soft blue light at the top of the page. */
internal fun Modifier.kidsGlow(): Modifier = drawWithCache {
    val width = size.width * 0.9f
    val height = 420.css.toPx()
    val glow = Brush.radialGradient(
        0f to Color(0x246366F1), 0.42f to Color(0x0D38BDF8), 0.76f to Color.Transparent,
        center = Offset(size.width / 2, 0f), radius = height,
    )
    onDrawBehind {
        scale(width / height, 1f, Offset(size.width / 2, 0f)) {
            drawRect(glow, Offset(size.width / 2 - height, 0f), Size(height * 2, height))
        }
    }
}

/** In the top bar. */
@Composable
internal fun ExitKidsButton(locked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.css)
    Row(
        modifier
            .remembersFocus()
            .focusOutline(focused, 12.css)
            .background(if (focused) Color(0xFF2A2D45) else Color(0xAD141622), shape)
            .border(1.css, Color(0x5C818CF8), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(48.css)
            .padding(horizontal = 18.css),
        horizontalArrangement = Arrangement.spacedBy(8.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(if (locked) SfIcons.Lock else SfIcons.Logout, 18.css, Color(0xFFA5B4FC))
        BasicText("Exit Kids", style = sfText(15.cssText, 700))
    }
}

/** In the account menu. */
@Composable
internal fun ExitKidsMenuButton(locked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(11.css)
    Row(
        modifier
            .fillMaxWidth()
            .padding(8.css)
            .focusOutline(focused, 11.css)
            .background(ExitFill, shape)
            .border(1.css, Color(0x66818CF8), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(48.css),
        horizontalArrangement = Arrangement.spacedBy(9.css, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(if (locked) SfIcons.Lock else SfIcons.Logout, 18.css, Color(0xFFBAE6FD))
        BasicText("Exit Kids", style = sfText(15.cssText, 700))
    }
}

/** The "Kids Worlds" between the navigation and the rows. */
@Composable
internal fun WorldStrip(worlds: List<KidsWorld>, active: KidsWorld, onOpen: (KidsWorld) -> Unit) {
    val chosen = remember { FocusRequester() }
    Row(
        Modifier
            .fillMaxWidth()
            .focusProperties { onEnter = { chosen.tryFocus() } }
            .horizontalFocusStop()
            .horizontalScroll(rememberScrollState())
            .padding(start = Gutter, end = Gutter, top = 4.css, bottom = 24.css),
        horizontalArrangement = Arrangement.spacedBy(10.css),
    ) {
        worlds.forEach { world ->
            val isActive = world == active
            WorldChip(world, isActive, if (isActive) Modifier.focusRequester(chosen) else Modifier) { onOpen(world) }
        }
    }
}

@Composable
private fun WorldChip(world: KidsWorld, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .remembersFocus()
            .focusOutline(focused, 24.css)
            .then(
                if (active) Modifier.background(KidsRainbow, CircleShape)
                else Modifier.background(if (focused) Color(0xFF34384F) else Color(0xB81A1C2A), CircleShape),
            )
            .border(1.css, Sf.white(if (active) 0.42f else 0.14f), CircleShape)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { selected = active }
            .height(48.css)
            .padding(horizontal = 22.css),
        horizontalArrangement = Arrangement.spacedBy(8.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(world.emoji, style = sfText(16.cssText))
        BasicText(world.label, style = sfText(16.cssText, 700), maxLines = 1)
    }
}

/**
 * Replaces browsing during a Kids profile's bedtime. The web version can also be unlocked for the night, but
 * the client API refuses a Kids profile until its bedtime ends, so that button would do nothing here.
 */
@Composable
fun BedtimeScreen(
    brandName: String, profileName: String, bedtime: Bedtime, onSwitchProfile: () -> Unit,
    /** Null for guests, who can't unlock bedtime. */
    onUnlock: (() -> Unit)? = null,
    error: String? = null,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.focusWhenReady() }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0A0C1A)).drawWithCache {
            val night = Brush.radialGradient(
                0f to Color(0x85312E81), 1f to Color.Transparent,
                center = Offset(size.width / 2, size.height * 0.24f), radius = size.width * 0.5f,
            )
            onDrawBehind { drawRect(night) }
        },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(24.css)
        Column(
            Modifier
                .width(480.css)
                .background(Color(0xC714162A), shape)
                .border(1.css, Color(0x38A5B4FC), shape)
                .padding(start = 28.css, end = 28.css, top = 36.css, bottom = 30.css),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(68.css)
                    .background(Brush.linearGradient(listOf(Color(0x47818CF8), Color(0x38FACC15))), CircleShape)
                    .border(1.css, Color(0x61FACC15), CircleShape),
                contentAlignment = Alignment.Center,
            ) { SfIcon(SfIcons.Moon, 34.css, Color(0xFFFDE047)) }
            Spacer(Modifier.height(18.css))
            BasicText("Time for Bed, $profileName!", style = sfText(27.cssText, 800).copy(textAlign = TextAlign.Center))
            Spacer(Modifier.height(10.css))
            val hours = if (bedtime.start.isEmpty()) "" else " from ${bedtime.start} to ${bedtime.end}"
            BasicText(
                "$brandName is resting$hours so everyone gets great sleep.",
                style = sfText(17.cssText, color = Color(0xFFC7D2FE), lineHeight = 25.cssText).copy(textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(24.css))
            SfButton("Switch Profile", onSwitchProfile, Modifier.focusRequester(focus), icon = SfIcons.User)
            if (onUnlock != null) {
                Spacer(Modifier.height(16.css))
                SfButton("Adult Unlock Tonight", onUnlock, icon = SfIcons.Lock)
            }
            if (error != null) {
                Spacer(Modifier.height(14.css))
                BasicText(error, style = sfText(15.cssText, color = Sf.Error))
            }
        }
    }
}
