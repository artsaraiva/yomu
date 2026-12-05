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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

private const val SHRINK_MS = 200

/**
 * A chrome screen whose header stays put while [body] scrolls under it (#629): Back when [onBack] is given, the
 * screen's [title], and its [action], such as Recent's Clear, so a long screen keeps its way out and its action in
 * reach. [scroll] is the state [body] scrolls with. Once it leaves the top, the title shrinks from a headline to a
 * title and moves up, and the header keeps the height it had at rest.
 *
 * The header has no surface, shadow or line of its own: it is drawn on the screen's paper and the body is cut off
 * under it, since a line as wide as the column would read as the top edge of a card cut there.
 */
@Composable
fun PaperScreen(
    title: String,
    scroll: ScrollableState,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    body: @Composable () -> Unit
) {
    Column(modifier.fillMaxSize()) {
        ScreenHeader(title, scrolled = scroll.canScrollBackward, onBack, action)
        Box(Modifier.weight(1f)) { body() }
    }
}

@Composable
private fun ScreenHeader(title: String, scrolled: Boolean, onBack: (() -> Unit)?, action: (@Composable () -> Unit)?) {
    val reduceMotion = rememberReduceMotion()
    val shrink by animateFloatAsState(
        if (scrolled) 1f else 0f, if (reduceMotion) snap() else tween(SHRINK_MS), label = "header shrink"
    )
    // Kept while the title is smaller, even when the resting title took two lines: a shorter header would hand its
    // height to the body, which could then fit, scroll back to the top and grow the header again.
    var restingHeight by remember { mutableIntStateOf(0) }
    val keptHeight = with(LocalDensity.current) { restingHeight.toDp() }
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { if (shrink == 0f) restingHeight = it.height }
            .heightIn(min = if (shrink == 0f) 0.dp else keptHeight)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                // The row moves up as far as room opens under it, so a one-line header keeps its height even when the
                // screen opens already scrolled and its resting height was never measured.
                .padding(top = lerp(24.dp, 8.dp, shrink), bottom = lerp(0.dp, 16.dp, shrink))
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
}
