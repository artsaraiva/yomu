package com.yomu.app.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** The animation's name in Android Studio's tools; no reader sees it. */
private const val SWITCH_ANIMATION = "paper switch"

/**
 * The paper switch as a picture of [checked]. It takes no taps and says nothing to a screen reader: the row it sits in
 * is the switch, so the whole row toggles and is announced once.
 */
@Composable
fun PaperSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val controls = LocalYomuColors.current.controls
    val density = LocalDensity.current.density
    val drawable = remember(density) { PaperSwitchDrawable(density, controls) }
    val fraction by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (rememberReduceMotion()) snap() else tween(durationMillis = 120),
        label = SWITCH_ANIMATION
    )
    Canvas(modifier.size(PaperSwitchSpec.WIDTH.dp, PaperSwitchSpec.HEIGHT.dp)) {
        drawable.colors = controls
        drawable.fraction = fraction
        drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { drawable.draw(it.nativeCanvas) }
    }
}
