package app.hearthflix.firetv.ui.player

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

// Sizes, colours and spacing come from StreamFlix's player stylesheet in TV mode.

internal val PanelFill = Color(0xF0121214)
internal val Ink = Color(0xFF0B0B0B)

/** A round button on the control bar. [active] marks the one whose panel is open or whose choice is on. */
@Composable
internal fun BarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Double = 31.0,
    active: Boolean = false,
    number: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .semantics { contentDescription = label }
            .size(50.css)
            .background(if (active || focused) Sf.white(0.14f) else Color.Transparent, CircleShape)
            .border(2.css, if (focused) Sf.white(0.8f) else Color.Transparent, CircleShape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        NumberedIcon(icon, iconSize, number, Modifier.graphicsLayer { if (focused) { scaleX = 1.1f; scaleY = 1.1f } })
        if (active) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.css).size(5.css).background(Sf.Red, CircleShape))
    }
}

@Composable
internal fun NumberedIcon(icon: ImageVector, size: Double, number: String?, modifier: Modifier = Modifier) =
    Box(modifier, contentAlignment = Alignment.Center) {
        SfIcon(icon, size.css)
        // The circle's centre is a little below the icon's.
        if (number != null) BasicText(number, Modifier.offset(y = (size / 24).css), style = sfText((size * 0.31).cssText, 800))
    }

@Composable
internal fun PanelTitle(text: String, modifier: Modifier = Modifier) =
    BasicText(text.uppercase(), modifier, style = sfText(13.cssText, 800, Sf.white(0.58f), letterSpacing = 1.cssText))

/** A line in a list where one thing is chosen. */
@Composable
internal fun OptionRow(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val color = if (focused) Ink else if (selected) Color.White else Sf.white(0.78f)
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.css))
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.css, vertical = 11.css),
        horizontalArrangement = Arrangement.spacedBy(10.css),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) SfIcon(SfIcons.Check, 17.css, color) else Spacer(Modifier.size(17.css))
        BasicText(text, style = sfText(16.cssText, if (selected) 700 else 500, color), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small choice that turns white when chosen. */
@Composable
internal fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, on: Color = Color.White) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(9.css)
    Box(
        modifier
            .border(3.css, if (focused) Color.White else Color.Transparent, RoundedCornerShape(13.css))
            .padding(5.css)
            .background(if (selected) on else Sf.white(if (focused) 0.2f else 0.09f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(34.css)
            .padding(horizontal = 13.css),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = sfText(14.cssText, 700, if (selected && on == Color.White) Ink else Color.White), maxLines = 1)
    }
}

@Composable
internal fun PillSection(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(5.css)) {
    PanelTitle(title, Modifier.padding(start = 5.css))
    content()
}

@Composable
internal fun <T> PillRow(options: List<T>, selected: T, label: (T) -> String, onChoose: (T) -> Unit, first: Modifier = Modifier) =
    Row {
        options.forEach { option ->
            Pill(label(option), option == selected, { onChoose(option) }, if (option == selected) first else Modifier)
        }
    }
