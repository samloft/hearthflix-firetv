package app.hearthflix.firetv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hearthflix.firetv.R

/**
 * StreamFlix's stylesheets are written in CSS pixels. A 1080p TV is 960dp wide, so this app treats
 * the screen as a 1440px-wide page: one CSS pixel is two thirds of a dp. Values written as `18.css`
 * can therefore be compared directly with the StreamFlix source.
 */
private const val DP_PER_CSS_PX = 960f / 1440f

val Int.css: Dp get() = (this * DP_PER_CSS_PX).dp
val Double.css: Dp get() = (this * DP_PER_CSS_PX).toFloat().dp
val Int.cssText: TextUnit get() = (this * DP_PER_CSS_PX).sp
val Double.cssText: TextUnit get() = (this * DP_PER_CSS_PX).sp

object Sf {
    val Red = Color(0xFFE50914)
    val Background = Color(0xFF141414)
    val GateBackground = Color(0xFF060606)
    val Muted = Color(0xFFB3B3B3)
    val Kids = Color(0xFFFFB300)
    val Error = Color(0xFFFF7A7A)
    val Ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    fun white(alpha: Float) = Color.White.copy(alpha = alpha)
}

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700), inter(800), inter(900))

fun sfText(
    size: TextUnit,
    weight: Int = 400,
    color: Color = Color.White,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
) = TextStyle(
    fontFamily = Inter,
    fontSize = size,
    fontWeight = FontWeight(weight),
    color = color,
    letterSpacing = letterSpacing,
    lineHeight = lineHeight,
)

/** Parses `#RRGGBB` from the server, falling back when it is missing or malformed. */
fun hexColor(hex: String?, fallback: Color = Sf.Red): Color {
    val digits = hex?.removePrefix("#")?.takeIf { it.length == 6 } ?: return fallback
    return digits.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: fallback
}
