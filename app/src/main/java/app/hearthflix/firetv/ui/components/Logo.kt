package app.hearthflix.firetv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

/**
 * The app's own mark: a block H. The launcher images in `res/drawable-nodpi` use the same shape.
 */
private val Mark: ImageVector = ImageVector.Builder(
    defaultWidth = 50.dp, defaultHeight = 50.dp, viewportWidth = 100f, viewportHeight = 100f,
).apply {
    addPath(
        addPathNodes(
            "M22 10 H28 Q36 10 36 18 V82 Q36 90 28 90 H22 Q14 90 14 82 V18 Q14 10 22 10 Z " +
                "M72 10 H78 Q86 10 86 18 V82 Q86 90 78 90 H72 Q64 90 64 82 V18 Q64 10 72 10 Z " +
                "M36 41 H64 Q70 41 70 47 V53 Q70 59 64 59 H36 Q30 59 30 53 V47 Q30 41 36 41 Z",
        ),
        fill = Brush.linearGradient(listOf(Color(0xFFFF4040), Color(0xFFE50914), Color(0xFF8E0A14)), Offset(18f, 10f), Offset(82f, 90f)),
    )
}.build()

/** The app's mark beside its name. [size] is the text size in CSS pixels. */
@Composable
fun Logo(brandName: String, size: Int, spacing: Double) = Row(
    horizontalArrangement = Arrangement.spacedBy((size * 0.3).css),
    verticalAlignment = Alignment.CenterVertically,
) {
    Image(Mark, contentDescription = null, Modifier.size((size * 1.25).css))
    BasicText(brandName.uppercase(), style = sfText(size.cssText, 800, Color.White, letterSpacing = spacing.cssText), maxLines = 1)
}
