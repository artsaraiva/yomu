package com.yomu.app.ui.theme

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Every slider: [value] in [valueRange] over [steps], an ink thumb, ink where it has travelled and a muted track ahead
 * of it. Steps draw no ticks: a slider of a hundred steps would turn its track into a dotted line. The thumb is a flat
 * disc, since Material's casts a blurred shadow. A faint ink halo shows while it is held, focused or hovered, where
 * Material's ripple would.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        colors = paperSliderColors(),
        interactionSource = interaction,
        thumb = { PaperSliderThumb(interaction) },
        steps = steps
    )
}

@Composable
private fun paperSliderColors(): SliderColors {
    val controls = LocalYomuColors.current.controls
    return SliderDefaults.colors(
        thumbColor = Color(controls.on), activeTrackColor = Color(controls.on), inactiveTrackColor = Color(controls.off),
        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent
    )
}

@Composable
private fun PaperSliderThumb(interaction: MutableInteractionSource) {
    val on = Color(LocalYomuColors.current.controls.on)
    val pressed by interaction.collectIsPressedAsState()
    val dragged by interaction.collectIsDraggedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    Spacer(
        Modifier.size(THUMB_DP.dp).hoverable(interaction).drawBehind {
            if (pressed || dragged || focused || hovered) drawCircle(on.copy(alpha = HALO_ALPHA), radius = THUMB_DP.dp.toPx())
            drawCircle(on)
        }
    )
}

/** Material's thumb size, so the track's ends still meet the thumb's centre. */
private const val THUMB_DP = 20
private const val HALO_ALPHA = 0.12f
