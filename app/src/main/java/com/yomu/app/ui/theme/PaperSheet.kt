package com.yomu.app.ui.theme

import androidx.annotation.StringRes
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
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.yomu.app.R

/** What the external-link icon on a [PaperLinkRow] tells a screen reader, after the row's own words. */
@StringRes
internal val OPENS_OUTSIDE_YOMU: Int = R.string.home_paper_opens_outside

/**
 * A bottom sheet with [title] over scrolling [content], on the paper every popup shares with [PaperDialog]: raised
 * paper with 28 dp top corners at the popup level. Set [expand] for a picker whose options should
 * be visible together when there is room.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperSheet(title: String, onDismiss: () -> Unit, expand: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalYomuColors.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = expand)
    val shape = BottomSheetDefaults.ExpandedShape
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Material slides the sheet up inside this modifier, so the shadow is moved down by the sheet's own offset.
        modifier = Modifier.paperShadow(PaperElevation.Popup, shape, colors, slide = { sheet.requireOffset() }, grounded = true),
        sheetState = sheet,
        shape = shape,
        containerColor = Color(colors.paperRaised),
        contentColor = Color(colors.ink),
        tonalElevation = 0.dp
    ) {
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
        if (checked) Icon(Icons.Default.Check, contentDescription = stringResource(R.string.home_paper_selected)) else Spacer(Modifier.size(24.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) LocalContentColor.current else muted)
            detail?.let { Text(warnedText(it, warning), style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}

/**
 * A row of a [PaperSheet] that leaves the app, such as a web page: [title] over [detail], ending in an external-link
 * icon that a screen reader hears with the row. Nothing in it is chosen, so it keeps no room for a check.
 */
@Composable
internal fun PaperLinkRow(title: String, detail: String, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Icon(painterResource(R.drawable.ic_external_link), contentDescription = stringResource(OPENS_OUTSIDE_YOMU), modifier = Modifier.size(20.dp), tint = muted)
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
