package app.hearthflix.firetv.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.hearthflix.firetv.ExitCheck
import app.hearthflix.firetv.ui.components.SfButton
import app.hearthflix.firetv.ui.components.SfIcon
import app.hearthflix.firetv.ui.components.SfIcons
import app.hearthflix.firetv.ui.theme.Sf
import app.hearthflix.firetv.ui.theme.css
import app.hearthflix.firetv.ui.theme.cssText
import app.hearthflix.firetv.ui.theme.sfText

private val NUMBER_WORDS = listOf("Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine")

/** Asks for an adult PIN, or in a household without one, for four numbers that a small child can't read. */
@Composable
fun ExitKidsDialog(check: ExitCheck, onAnswer: (String) -> Unit, onClose: () -> Unit) {
    val digits = check.digits
    CodeDialog(
        length = digits?.size,
        attempt = check.attempt,
        error = check.error,
        busy = check.busy,
        lockedUntil = check.lockedUntil,
        onSubmit = onAnswer,
        onClose = onClose,
        footer = {
            Spacer(Modifier.height(18.css))
            SfButton(if (check.bedtime) "Cancel" else "Stay in Kids", onClose)
        },
    ) {
        val badge = RoundedCornerShape(14.css)
        // The dialog has no room for the badge as well as a longer message.
        if (!check.bedtime) Box(
            Modifier
                .size(48.css)
                .background(Brush.linearGradient(listOf(Color(0x3338BDF8), Color(0x476366F1))), badge)
                .border(1.css, Color(0x66818CF8), badge),
            contentAlignment = Alignment.Center,
        ) { SfIcon(if (digits == null) SfIcons.Lock else SfIcons.Shield, 22.css, Color(0xFFBAE6FD)) }
        Spacer(Modifier.height(12.css))
        CodeTitle(
            if (check.bedtime) "Adult Unlock Tonight" else if (digits == null) "Exit Kids Mode" else "Grown-Up Check",
            if (check.bedtime && digits == null) "Enter any adult profile PIN to unlock bedtime for tonight."
            else if (check.bedtime) "Type these numbers to unlock tonight:"
            else if (digits == null) "Enter any adult profile PIN to leave Kids mode."
            else "Enter these four numbers as digits to exit Kids mode:",
        )
        if (digits != null) {
            val box = RoundedCornerShape(12.css)
            Spacer(Modifier.height(14.css))
            Row(
                Modifier
                    .background(Sf.white(0.05f), box)
                    .border(1.css, Sf.white(0.1f), box)
                    .padding(horizontal = 16.css, vertical = 11.css),
                horizontalArrangement = Arrangement.spacedBy(10.css),
            ) {
                digits.forEachIndexed { index, digit ->
                    if (index > 0) BasicText("·", style = sfText(18.cssText, 800, Sf.Muted))
                    BasicText(NUMBER_WORDS[digit], style = sfText(18.cssText, 800, Color(0xFFE0F2FE)))
                }
            }
        }
    }
}
