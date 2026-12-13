package com.yomu.app.ui.home

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.yomu.app.R
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperDialog

/**
 * Asked when a translator's pick needs the reader to agree first, such as the first server pick before any page's
 * text leaves the phone (ADR-0023). Declining changes nothing.
 */
@Composable
internal fun TranslatorConfirmDialog(confirm: TranslatorPick.Confirm, onAccept: () -> Unit, onDecline: () -> Unit) {
    PaperDialog(
        title = confirm.title,
        onDismissRequest = onDecline,
        confirm = DialogAction(confirm.confirmLabel, onClick = onAccept),
        dismiss = listOf(DialogAction(stringResource(R.string.home_cancel), onClick = onDecline))
    ) { Text(confirm.message) }
}
