package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.ui.AppLanguage
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSheetRow

/** Current value shown on the Settings root's App language row (#746). */
internal fun appLanguageLabel(resources: Resources, selected: AppLanguage?): String =
    selected?.nativeName ?: resources.getString(R.string.settings_app_language_system)

/** Bottom sheet listing System default and each supported UI language in its native name (#746). */
@Composable
internal fun AppLanguageSheet(
    selected: AppLanguage?,
    onChoose: (AppLanguage?) -> Unit,
    onDismiss: () -> Unit
) {
    // Recreating while the popup is exiting can leave Android 8 waiting for input focus
    // indefinitely. Remove the sheet first and hand the choice to the focused host only once.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val choice = pending
    if (choice != null) {
        if (LocalWindowInfo.current.isWindowFocused) {
            LaunchedEffect(choice) {
                onDismiss()
                onChoose(AppLanguage.fromTag(choice))
            }
        }
        return
    }
    PaperSheet(stringResource(R.string.settings_app_language), onDismiss, expand = true) {
        PaperSheetRow(
            title = stringResource(R.string.settings_app_language_system),
            detail = null,
            checked = selected == null
        ) {
            pending = "" // System default
        }
        Divider(Modifier.padding(horizontal = 16.dp))
        AppLanguage.entries.forEach { language ->
            PaperSheetRow(
                title = language.nativeName,
                detail = null,
                checked = language == selected
            ) {
                pending = language.tag
            }
        }
    }
}
