package com.yomu.app.ui.theme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp

/** A bottom sheet on raised paper with [title] over scrolling [content]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalYomuColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(colors.paperRaised), contentColor = Color(colors.ink)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }
            )
            content()
        }
    }
}

/**
 * One choice in a [PaperSheet]: a check beside the [checked] one, and [detail] under the title when there is one, with
 * any [warning] in it in the error color.
 */
@Composable
internal fun PaperSheetRow(title: String, detail: String?, checked: Boolean, enabled: Boolean = true, warning: String? = null, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (checked) Icon(Icons.Default.Check, contentDescription = "Selected") else Spacer(Modifier.size(24.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) LocalContentColor.current else muted)
            detail?.let { Text(warnedText(it, warning), style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}

/** [text] with [warning] in it drawn in the error color, so a risk stands out of a muted detail line (#590). */
@Composable
internal fun warnedText(text: String, warning: String?): AnnotatedString {
    val error = MaterialTheme.colorScheme.error
    return buildAnnotatedString {
        append(text)
        val start = warning?.let(text::indexOf) ?: -1
        if (warning != null && start >= 0) addStyle(SpanStyle(color = error), start, start + warning.length)
    }
}
