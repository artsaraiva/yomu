package com.yomu.app.ui.theme

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.VisualTransformation

/**
 * Yomu's one text field: Material's outlined field with focus in ink. Material gives a focused field's label, outline
 * and cursor `primary`, the accent, which made small accent text on paper and a second accent spot on screen (#648).
 * The unfocused outline is muted ink, not Material's `outline` (`edge`), which is under 3:1 on paper (#667); focus still
 * stands out as full ink at twice the width. The error colours stay Material's, which are already the theme's `error`.
 */
@Composable
fun PaperTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    OutlinedTextField(
        value, onValueChange, modifier,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = true,
        colors = paperTextFieldColors()
    )
}

@Composable
private fun paperTextFieldColors() = LocalYomuColors.current.let { colors ->
    val ink = Color(colors.ink)
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ink,
        unfocusedBorderColor = Color(colors.inkMuted),
        focusedLabelColor = ink,
        cursorColor = ink,
        selectionColors = paperSelectionColors(colors)
    )
}

/**
 * Selected text and its handles in ink, not Material's accent. The highlight is light enough that ink text on it keeps
 * more than 4.5:1 by day and by night.
 */
internal fun paperSelectionColors(colors: YomuColors) =
    TextSelectionColors(handleColor = Color(colors.ink), backgroundColor = Color(colors.ink).copy(alpha = SELECTION_ALPHA))

private const val SELECTION_ALPHA = 0.25f
