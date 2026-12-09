package com.yomu.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun PaperLoading(message: String = "Loading…") {
    val colors = LocalYomuColors.current
    val shimmer = remember { Animatable(0f) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) shimmer.animateTo(1f, tween(900))
    }
    PaperSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            listOf(1f, 0.7f, 0.85f).forEach { width ->
                Box(Modifier.fillMaxWidth(width).height(10.dp).clip(MaterialTheme.shapes.small).background(
                    Brush.linearGradient(
                        listOf(Color(colors.edge), Color(colors.paperRaised), Color(colors.edge)),
                        start = Offset(shimmer.value * 800 - 400, 0f), end = Offset(shimmer.value * 800, 0f)
                    )
                ))
            }
        }
    }
}

/**
 * The error card. A screen reader reads its warning and message once when the card appears, so a screen swapping it in
 * needs no code of its own (#638); Try again stays out of what is read. A card brought back after rotation isn't read again.
 */
@Composable
fun PaperError(message: String, onRetry: () -> Unit) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val restored = remember { shown }
    var live by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        shown = true
        // A live region is read when it changes, not when it appears, so it is switched on once the card is on screen.
        if (!restored) {
            delay(LIVE_REGION_DELAY_MS)
            live = true
        }
    }
    Surface(
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.error), modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.semantics { if (live) liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = "Error", tint = MaterialTheme.colorScheme.error)
                Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
            PaperButton("Try again", onRetry)
        }
    }
}

/** Past Compose's 100 ms batching of accessibility changes, so the switch isn't folded into the card's appearance. */
private const val LIVE_REGION_DELAY_MS = 500L

@Composable
fun PaperEmpty(message: String) {
    PaperSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.DateRange, contentDescription = null)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun PaperSuccess(message: String, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(message) {
        delay(accessibility?.calculateRecommendedTimeoutMillis(2400, containsIcons = true, containsText = true) ?: 2400)
        dismiss()
    }
    PaperSurface(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Check, contentDescription = "Success", tint = MaterialTheme.colorScheme.primary)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
