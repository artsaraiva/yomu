package com.yomu.app.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import kotlinx.coroutines.delay

private const val REFRESH_MS = 1_000L

/** What the app is using right now (#79). It lives inside Advanced's Live usage section, so it samples only while that is open. */
@Composable
internal fun LiveUsage(readout: ResourceReadout?, onRefresh: () -> Unit) {
    LaunchedEffect(Unit) {
        while (true) {
            onRefresh()
            delay(REFRESH_MS)
        }
    }
    val context = LocalContext.current
    fun bytes(value: Long) = Formatter.formatShortFileSize(context, value)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // No early return here: leaving a composable lambda mid-group unbalances the Compose group stack on recompose.
        val measuring = stringResource(R.string.translator_usage_measuring)
        if (readout == null) {
            Text(measuring, style = MaterialTheme.typography.bodySmall)
        } else {
            val noPage = stringResource(R.string.translator_usage_no_page)
            val res = context.resources
            fun ms(value: Long?) = value?.let { res.getString(R.string.translator_usage_milliseconds, it) } ?: noPage
            ReadoutRow(stringResource(R.string.translator_usage_app_memory), stringResource(R.string.translator_usage_app_memory_value, bytes(readout.appPssBytes)))
            ReadoutRow(stringResource(R.string.translator_usage_native_heap), bytes(readout.nativeHeapBytes))
            ReadoutRow(
                stringResource(R.string.translator_usage_phone_memory),
                stringResource(R.string.translator_usage_phone_memory_value, bytes(readout.deviceAvailableBytes), bytes(readout.deviceTotalBytes))
            )
            ReadoutRow(
                stringResource(R.string.translator_usage_cpu),
                readout.cpuPercent?.let { res.getString(R.string.translator_usage_cpu_value, it) } ?: measuring
            )
            ReadoutRow(stringResource(R.string.translator_usage_page_time), ms(readout.lastPageTotalMs))
            ReadoutRow(stringResource(R.string.translator_usage_model_time), ms(readout.lastPageMs))
        }
    }
}

@Composable
private fun ReadoutRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End, modifier = Modifier.weight(1f)
        )
    }
}
