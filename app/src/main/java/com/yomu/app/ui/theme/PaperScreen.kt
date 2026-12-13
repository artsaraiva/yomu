package com.yomu.app.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.yomu.app.R

private const val SHRINK_MS = 200

/** The header animations' names in Android Studio's tools; no reader sees them. */
private const val SHRINK_ANIMATION = "header shrink"
private const val ONE_ROW_ANIMATION = "header one row"

/**
 * Below this height the header is one row: a short screen, such as landscape, or one the keyboard leaves under 480dp.
 * It is the screen's own height, after the system bars and the keyboard, not the window's.
 */
internal val SHORT_SCREEN = 480.dp

/** The header's one row: room for Back, at least, and the title, which grows past it with the font size. */
internal val HEADER_ROW = 48.dp

/** The room above the row at rest, so a normal screen's resting header is [HEADER_ROW] plus this. */
internal val HEADER_TOP_AT_REST = 24.dp

/**
 * A chrome screen whose header stays put while [body] scrolls under it (#629): Back when [onBack] is given, the
 * screen's [title], and its [action], such as Recent's Clear, so a long screen keeps its way out and its action in
 * reach. [scroll] is the state [body] scrolls with. Once it leaves the top, the title shrinks from a headline to a
 * title and moves up, and the header keeps the height it had at rest.
 *
 * On a screen shorter than [SHORT_SCREEN], such as landscape or one the keyboard leaves that short, the header is one row,
 * Back, the title at its smaller size and the action, at rest and scrolled, so it gives the body all the height it can
 * spare (#644). Its height follows the screen's, never the scroll, so a body that only just fits can't set it bouncing.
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
    // The screen's own height, which the keyboard shortens, since ChromeContent keeps the screen clear of it.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val short = maxHeight < SHORT_SCREEN
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title, scrolled = scroll.canScrollBackward, short = short, onBack, action)
            Box(Modifier.weight(1f)) { body() }
        }
    }
}

@Composable
private fun ScreenHeader(
    title: String,
    scrolled: Boolean,
    short: Boolean,
    onBack: (() -> Unit)?,
    action: (@Composable () -> Unit)?
) {
    val reduceMotion = rememberReduceMotion()
    val spec = if (reduceMotion) snap<Float>() else tween(SHRINK_MS)
    val shrink by animateFloatAsState(if (scrolled) 1f else 0f, spec, label = SHRINK_ANIMATION)
    val oneRow by animateFloatAsState(if (short) 1f else 0f, spec, label = ONE_ROW_ANIMATION)
    // Kept while the title is smaller, even when the resting title took two lines: a shorter header would hand its
    // height to the body, which could then fit, scroll back to the top and grow the header again. A short screen
    // lets it go, since there the header's height follows the screen's alone.
    var restingHeight by remember { mutableIntStateOf(0) }
    val keptHeight = with(LocalDensity.current) { restingHeight.toDp() }
    val atRest = shrink == 0f && oneRow == 0f
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { if (atRest) restingHeight = it.height }
            .heightIn(min = if (shrink == 0f) 0.dp else lerp(keptHeight, 0.dp, oneRow))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                // The row moves up as far as room opens under it, so a one-line header keeps its height even when the
                // screen opens already scrolled and its resting height was never measured. On a short screen both go.
                .padding(
                    top = lerp(lerp(HEADER_TOP_AT_REST, 8.dp, shrink), 0.dp, oneRow),
                    bottom = lerp(lerp(0.dp, 16.dp, shrink), 0.dp, oneRow)
                )
                // A minimum, never a fixed height, so a larger font grows the header instead of clipping the title.
                .heightIn(min = HEADER_ROW),
            verticalAlignment = Alignment.CenterVertically
        ) {
            onBack?.let { IconButton(onClick = it) { Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.home_paper_back)) } }
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = lerp(MaterialTheme.typography.headlineLarge, MaterialTheme.typography.titleLarge, maxOf(shrink, oneRow))
            )
            action?.invoke()
        }
    }
}
