package com.yomu.app.ui.settings

import androidx.compose.runtime.Composable

/**
 * The translator picker's "Show all models" switch (#593), the same in setup's sheet and on the Translator page: off,
 * the picker lists the short list; on, the whole catalog.
 */
@Composable
internal fun ShowAllModels(on: Boolean, onChange: (Boolean) -> Unit) =
    SwitchPanel("Show all models", "Lists every model, including Experimental, Uncensored and larger ones.", on, onChange)
