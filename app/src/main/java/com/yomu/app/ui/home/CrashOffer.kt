package com.yomu.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.service.CrashOffer
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperDialog
import com.yomu.app.ui.theme.PaperSurface

/**
 * Home's card after a phone model closed Yomu (#594): what happened, and the smaller model offered, if any. [onAnswer]
 * hears true when the reader takes it, false when they keep their model or there was none to take.
 */
@Composable
internal fun CrashCard(offer: CrashOffer, onAnswer: (accept: Boolean) -> Unit) {
    val resources = LocalContext.current.resources
    PaperSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(crashMessage(resources, offer), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Text(crashOfferDetail(resources, offer), style = MaterialTheme.typography.bodyMedium)
            val switchTo = offer.switchTo
            if (switchTo == null) {
                PaperButton(stringResource(R.string.home_crash_ok), { onAnswer(false) })
            } else {
                PaperButton(stringResource(R.string.home_crash_switch_to, switchTo.name), { onAnswer(true) }, Modifier.fillMaxWidth())
                TextButton(
                    onClick = { onAnswer(false) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                ) { Text(stringResource(R.string.home_crash_keep, offer.crashed.name)) }
            }
        }
    }
}

/** The same question as [CrashCard], asked when the reader taps Start reading before answering it. */
@Composable
private fun CrashOfferDialog(offer: CrashOffer, onAnswer: (accept: Boolean) -> Unit, onDismiss: () -> Unit) {
    val switchTo = offer.switchTo
    val resources = LocalContext.current.resources
    val keep = stringResource(R.string.home_crash_keep, offer.crashed.name)
    PaperDialog(
        title = switchTo?.let { stringResource(R.string.home_crash_switch_question, it.name) } ?: stringResource(R.string.home_crash_title),
        onDismissRequest = onDismiss,
        confirm = DialogAction(stringResource(if (switchTo != null) R.string.home_crash_switch else R.string.home_start_reading)) {
            onAnswer(switchTo != null)
        },
        dismiss = listOfNotNull(switchTo?.let { DialogAction(keep) { onAnswer(false) } })
    ) { Text(stringResource(R.string.home_crash_dialog_text, crashMessage(resources, offer), crashOfferDetail(resources, offer))) }
}

/**
 * Start reading, on Home or at the end of setup, asking first about a crash the reader hasn't answered (#594), then
 * going on to [start], screen-capture consent. A switch to a model that needs a download stays on Home while it
 * downloads, since starting now would load the model that crashed.
 */
@Composable
internal fun rememberStartReading(offer: CrashOffer?, onAnswer: (accept: Boolean) -> Unit, start: () -> Unit): () -> Unit {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking && offer != null) {
        CrashOfferDialog(
            offer,
            onAnswer = { accept ->
                asking = false
                onAnswer(accept)
                if (!accept || offer.downloadBytes == 0L) start()
            },
            onDismiss = { asking = false }
        )
    }
    return { if (offer != null) asking = true else start() }
}
