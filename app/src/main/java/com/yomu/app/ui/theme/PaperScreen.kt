package com.yomu.app.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

private const val SHRINK_MS = 200

/**
 * A chrome screen whose header stays put while [body] scrolls under it (#629): Back when [onBack] is given, the
 * screen's [title], and its [action], such as Recent's Clear. [scroll] is the state [body] scrolls with. Once it leaves
 * the top, the title shrinks from a headline to a title and an edge line marks where the body slides under the header,
 * so a long screen keeps its way out and its action in reach. The header has no surface of its own: it is drawn on the
 * screen's paper.
 */
@Composable
fun PaperScreen(
    title: String,
    scroll: ScrollableState,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    body: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, scrolled = scroll.canScrollBackward, onBack, action)
        Box(Modifier.weight(1f)) { body() }
    }
}

@Composable
private fun ScreenHeader(title: String, scrolled: Boolean, onBack: (() -> Unit)?, action: (@Composable () -> Unit)?) {
    val reduceMotion = rememberReduceMotion()
    val shrink by animateFloatAsState(if (scrolled) 1f else 0f, if (reduceMotion) snap() else tween(SHRINK_MS), label = "header shrink")
    val edge = Color(LocalYomuColors.current.edge)
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val stroke = 1.dp.toPx()
                val y = size.height - stroke / 2
                drawLine(edge.copy(alpha = shrink), Offset(0f, y), Offset(size.width, y), stroke)
            }
            .padding(top = lerp(24.dp, 8.dp, shrink))
            // A minimum, never a fixed height, so a larger font grows the header instead of clipping the title.
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        onBack?.let { IconButton(onClick = it) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } }
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = lerp(MaterialTheme.typography.headlineLarge, MaterialTheme.typography.titleLarge, shrink)
        )
        action?.invoke()
    }
}
