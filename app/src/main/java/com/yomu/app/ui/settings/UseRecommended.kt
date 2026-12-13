package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.service.Recommendation
import com.yomu.app.ui.theme.LocalYomuColors
import com.yomu.app.ui.theme.DialogAction
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperDialog
import com.yomu.core.toFileSizeString

/** What confirming "Use recommended for this phone" does, listing only the parts that change (#591). */
internal fun recommendedSummary(resources: Resources, recommendation: Recommendation): String {
    val model = recommendation.switchTo?.name
    val download = recommendation.downloadBytes.takeIf { it > 0 }?.toFileSizeString()
    val reset = recommendation.resetsLimits
    return when {
        model == null && reset -> resources.getString(R.string.translator_recommended_reset)
        model == null -> "."
        download != null && reset -> resources.getString(R.string.translator_recommended_switch_download_reset, model, download)
        download != null -> resources.getString(R.string.translator_recommended_switch_download, model, download)
        reset -> resources.getString(R.string.translator_recommended_switch_reset, model)
        else -> resources.getString(R.string.translator_recommended_switch, model)
    }
}

/**
 * "Use recommended for this phone" (#591): a button that first shows what [recommendation] changes, and confirming
 * calls [onUse]. On the recommended setup, a line saying so instead.
 */
@Composable
internal fun UseRecommended(recommendation: Recommendation, onUse: () -> Unit, modifier: Modifier = Modifier) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (recommendation.inUse) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(LocalYomuColors.current.success))
            Text(stringResource(R.string.translator_using_recommended), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    PaperButton(stringResource(R.string.translator_use_recommended), { confirming = true }, modifier)
    if (confirming) {
        PaperDialog(
            title = stringResource(R.string.translator_use_recommended_title),
            onDismissRequest = { confirming = false },
            confirm = DialogAction(stringResource(R.string.translator_use_recommended_confirm)) {
                confirming = false
                onUse()
            },
            dismiss = listOf(DialogAction(stringResource(R.string.translator_cancel)) { confirming = false })
        ) { Text(recommendedSummary(LocalContext.current.resources, recommendation)) }
    }
}

/** Marks the recommended model wherever the picker lists it (#591), as a tag like its others, so the accent stays the screen's one action (#631). */
@Composable
internal fun RecommendedBadge() = ModelTag(stringResource(R.string.translator_recommended_badge))
