package com.yomu.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * A paper button holding [content]: raised paper with an `ink-muted` outline at the card level, or the accent with
 * [accented], at least 48 dp tall. Pressed or disabled, it loses its shadow and lies flat; disabled, it also takes the
 * `edge` outline and an `ink-muted` label.
 */
@Composable
fun PaperAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accented: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalYomuColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = MaterialTheme.shapes.medium
    Surface(
        onClick = onClick, enabled = enabled, interactionSource = interaction,
        modifier = modifier.defaultMinSize(minHeight = 48.dp)
            .paperShadow(if (enabled && !pressed) PaperElevation.Card else PaperElevation.Page, shape, colors),
        shape = shape,
        color = Color(if (accented && enabled) colors.accent else colors.paperRaised),
        contentColor = Color(if (!enabled) colors.inkMuted else if (accented) colors.onAccent else colors.ink),
        border = BorderStroke(1.dp, Color(if (enabled) colors.inkMuted else colors.edge))
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center, content = content)
    }
}

/** A [PaperAction] labelled [text]. */
@Composable
fun PaperButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    PaperAction(onClick, modifier, enabled) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}
