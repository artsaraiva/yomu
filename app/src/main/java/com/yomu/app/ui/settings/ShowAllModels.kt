package com.yomu.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.yomu.app.R

/**
 * The translator picker's "Show all models" switch (#593), the same in setup's sheet and on the Translator page: off,
 * the picker lists the short list; on, the whole catalog.
 */
@Composable
internal fun ShowAllModels(on: Boolean, onChange: (Boolean) -> Unit) =
    SwitchPanel(stringResource(R.string.translator_show_all_models), stringResource(R.string.translator_show_all_models_description), on, onChange)
