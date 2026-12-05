package com.yomu.app.ui.theme

import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * The radio of every list of choices: an ink dot in an ink ring when [selected], a muted ring when not. With a null
 * [onClick] it is a picture only, for a row that is itself the choice.
 */
@Composable
fun PaperRadio(selected: Boolean, onClick: (() -> Unit)? = null, enabled: Boolean = true) {
    val controls = LocalYomuColors.current.controls
    RadioButton(
        selected = selected, onClick = onClick, enabled = enabled,
        colors = RadioButtonDefaults.colors(
            selectedColor = Color(controls.on), unselectedColor = Color(controls.off),
            disabledSelectedColor = Color(controls.disabled), disabledUnselectedColor = Color(controls.disabled)
        )
    )
}

/**
 * Every slider's colours: an ink thumb, ink where it has travelled and a muted track ahead of it. Steps draw no ticks:
 * a slider of a hundred steps would turn its track into a dotted line.
 */
@Composable
fun paperSliderColors(): SliderColors {
    val controls = LocalYomuColors.current.controls
    return SliderDefaults.colors(
        thumbColor = Color(controls.on), activeTrackColor = Color(controls.on), inactiveTrackColor = Color(controls.off),
        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent
    )
}
