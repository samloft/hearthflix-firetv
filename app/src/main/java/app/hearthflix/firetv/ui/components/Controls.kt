package app.hearthflix.firetv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

/** StreamFlix's TV focus outline: a 3px white line, 3px outside the control. */
fun Modifier.focusOutline(focused: Boolean, radius: Dp): Modifier = drawBehind {
    if (!focused) return@drawBehind
    val line = 3.css.toPx()
    val distance = 3.css.toPx() + line / 2
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(-distance, -distance),
        size = Size(size.width + distance * 2, size.height + distance * 2),
        cornerRadius = CornerRadius(radius.toPx() + distance),
        style = Stroke(line),
    )
}

enum class ButtonKind { Primary, Ghost }

@Composable
fun SfButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Ghost,
    icon: ImageVector? = null,
    busy: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(9.css)
    val primary = kind == ButtonKind.Primary
    val fill = when {
        primary -> Sf.Red
        focused -> Sf.white(0.12f)
        else -> Sf.white(0.055f)
    }
    Row(
        modifier = modifier
            .focusOutline(focused, 9.css)
            .background(fill, shape)
            .border(1.css, if (primary) Sf.Red else Sf.white(if (focused) 0.42f else 0.2f), shape)
            // Stays focusable while busy, so focus isn't lost when the work finishes.
            .clickable(interaction, indication = null, role = Role.Button) { if (!busy) onClick() }
            .defaultMinSize(minHeight = 46.css)
            .padding(horizontal = 20.css, vertical = 10.css),
        horizontalArrangement = Arrangement.spacedBy(8.css, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) Spinner(18.css) else if (icon != null) SfIcon(icon, 18.css)
        BasicText(
            text,
            style = sfText(16.cssText, if (primary) 800 else 600),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Spinner(size: Dp, modifier: Modifier = Modifier, color: Color = Color.White) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(780, easing = LinearEasing)),
        label = "angle",
    )
    androidx.compose.foundation.layout.Box(
        modifier
            .size(size)
            .graphicsLayer { rotationZ = angle.value }
            .drawBehind {
                val line = this.size.minDimension * 0.1f
                val inset = line / 2
                val arc = Size(this.size.width - line, this.size.height - line)
                drawCircle(Sf.white(0.25f), radius = arc.minDimension / 2, style = Stroke(line))
                drawArc(color, -90f, 90f, false, Offset(inset, inset), arc, style = Stroke(line, cap = StrokeCap.Round))
            },
    )
}

/** The red-tinted alert box StreamFlix shows above its sign-in forms. */
@Composable
fun ErrorBox(message: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.css)
    BasicText(
        message,
        modifier = modifier
            .background(Sf.Red.copy(alpha = 0.16f), shape)
            .border(1.css, Sf.Red.copy(alpha = 0.5f), shape)
            .padding(horizontal = 14.css, vertical = 12.css),
        style = sfText(16.cssText, color = Color(0xFFFFB3B3), lineHeight = 23.cssText),
    )
}

fun Modifier.dimmed(dim: Boolean): Modifier = if (dim) alpha(0.3f) else this
