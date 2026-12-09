package com.yomu.app.ui.theme

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One button of a [PaperDialog]: [label], which runs [onClick] while [enabled]. */
class DialogAction(val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * Yomu's one dialog, on the paper of [PaperSheet]: raised paper with 28 dp corners at the popup level, [title] over
 * [text], then each of [dismiss] as an ink [PaperTextButton] and [confirm] last as a [PaperButton]. Dialogs pass their
 * buttons as actions and never draw them, so no dialog's button can take the accent.
 */
@Composable
fun PaperDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirm: DialogAction,
    dismiss: List<DialogAction> = emptyList(),
    text: @Composable () -> Unit
) {
    val colors = LocalYomuColors.current
    val shape = MaterialTheme.shapes.extraLarge
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { PaperButton(confirm.label, confirm.onClick, enabled = confirm.enabled) },
        modifier = Modifier.paperShadow(PaperElevation.Popup, shape, colors),
        dismissButton = if (dismiss.isEmpty()) null else {
            { Row { dismiss.forEach { PaperTextButton(it.label, it.onClick, enabled = it.enabled) } } }
        },
        title = { Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) },
        text = text,
        shape = shape,
        containerColor = Color(colors.paperRaised),
        titleContentColor = Color(colors.ink),
        textContentColor = Color(colors.ink),
        tonalElevation = 0.dp
    )
}

/** A quiet action, [text] in ink and never the accent, on a 48 dp target as tall as a [PaperButton] beside it. */
@Composable
fun PaperTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = Color(LocalYomuColors.current.ink))
    ) { Text(text) }
}
