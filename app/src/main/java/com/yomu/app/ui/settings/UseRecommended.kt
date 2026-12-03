package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.ui.theme.LocalYomuColors
import com.yomu.app.ui.theme.PaperButton
import com.yomu.core.toFileSizeString

private const val USE_RECOMMENDED = "Use recommended for this phone"

/** What confirming "Use recommended for this phone" does, listing only the parts that change (#591). */
internal fun recommendedSummary(recommendation: Recommendation): String {
    val switch = recommendation.switchTo?.let { model ->
        val bytes = recommendation.downloadBytes
        "switches to ${model.name}" + if (bytes > 0) " (${bytes.toFileSizeString()} download)" else ""
    }
    val reset = "resets Performance to defaults".takeIf { recommendation.resetsLimits }
    return listOfNotNull(switch, reset).joinToString(" and ").replaceFirstChar(Char::uppercase) + "."
}

/** [deliverables] with the recommended one first, so the picker leads with it (#591); the rest keep their order. */
internal fun pinnedFirst(deliverables: List<SlotDeliverable>, recommendedId: String?): List<SlotDeliverable> =
    deliverables.sortedByDescending { it.id == recommendedId }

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
            Text("You're using the recommended setup", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    PaperButton(USE_RECOMMENDED, { confirming = true }, modifier)
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("$USE_RECOMMENDED?") },
            text = { Text(recommendedSummary(recommendation)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onUse()
                }) { Text("Use recommended") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } }
        )
    }
}

/** Marks the recommended model wherever the picker lists it (#591). */
@Composable
internal fun RecommendedBadge() {
    val colors = LocalYomuColors.current
    Surface(shape = MaterialTheme.shapes.small, color = Color(colors.accent), contentColor = Color(colors.onAccent)) {
        Text("Recommended for this phone", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}
