package com.yomu.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.yomu.app.ui.theme.PaperLinkRow
import com.yomu.app.ui.theme.PaperSheet

private const val REPOSITORY = "https://github.com/artsaraiva/yomu"
internal const val EDRDG_LICENCE = "https://www.edrdg.org/edrdg/licence.html"
internal const val JMDICT_PROJECT = "https://www.edrdg.org/wiki/index.php/JMdict-EDICT_Dictionary_Project"
internal const val KUROMOJI_PROJECT = "https://github.com/atilika/kuromoji"
internal const val ANKIDROID_API = "https://github.com/ankidroid/Anki-Android/tree/main/api"
internal const val IPADIC_NOTICE = "https://github.com/atilika/kuromoji/blob/e18ff911fd/kuromoji-ipadic/NOTICE.md"

/** About: the version, the source and licence, reporting a problem, the dictionary's acknowledgements and the AnkiDroid API credit. */
@Composable
internal fun AboutSheet(onDismiss: () -> Unit) {
    var dictionaryOpen by rememberSaveable { mutableStateOf(false) }
    if (dictionaryOpen) {
        DictionarySheet(onDismiss)
        return
    }
    val uri = LocalUriHandler.current
    PaperSheet("About", onDismiss) {
        Text(
            "Yomu v${appVersion()}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        PaperLinkRow("Source code and licence", "Free software under the GNU AGPL-3.0") { uri.openUri(REPOSITORY) }
        PaperLinkRow("Report a problem", "Opens a new issue on GitHub") { uri.openUri("$REPOSITORY/issues/new") }
        PaperEntryRow("Dictionary", "JMdict, Kuromoji and IPADIC") { dictionaryOpen = true }
        PaperLinkRow("AnkiDroid API", "Sends saved words to AnkiDroid, under the GNU LGPL-3.0") { uri.openUri(ANKIDROID_API) }
    }
}

/**
 * The JMdict acknowledgement, on a screen of its own reached from About, as EDRDG's licence asks of phone apps
 * (ADR-0028), followed by the credits of the tokenizer that splits Japanese into words and its dictionary. The
 * JMdict wording follows EDRDG's sample statement.
 */
@Composable
private fun DictionarySheet(onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    PaperSheet("Dictionary", onDismiss) {
        Text(
            "Yomu uses the JMdict dictionary file. This file is the property of the Electronic Dictionary Research and " +
                "Development Group, and is used in conformance with the Group's licence, Creative Commons " +
                "Attribution-ShareAlike 4.0.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        PaperLinkRow("JMdict project", "The dictionary and its documentation") { uri.openUri(JMDICT_PROJECT) }
        PaperLinkRow("Licence", "EDRDG's licence statement") { uri.openUri(EDRDG_LICENCE) }
        Text(
            "Japanese is split into words by Kuromoji, under the Apache License 2.0, with the IPADIC dictionary " +
                "(mecab-ipadic 2.7.0), copyright Nara Institute of Science and Technology, under its own licence.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        PaperLinkRow("Kuromoji", "Japanese tokenizer, Apache License 2.0") { uri.openUri(KUROMOJI_PROJECT) }
        PaperLinkRow("IPADIC notice", "The dictionary's copyright and licence") { uri.openUri(IPADIC_NOTICE) }
    }
}

/** A row of a [PaperSheet] that opens another sheet in the app: [title] over [detail], ending in a chevron. */
@Composable
private fun PaperEntryRow(title: String, detail: String, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = muted)
    }
}

/** The installed app's version name, as About and its Settings row show it. */
@Composable
internal fun appVersion(): String {
    val context = LocalContext.current
    return remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
}
