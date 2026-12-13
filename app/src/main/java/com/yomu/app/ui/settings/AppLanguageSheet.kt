package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
    PaperSheet(stringResource(R.string.settings_app_language), onDismiss) {
        PaperSheetRow(
            title = stringResource(R.string.settings_app_language_system),
            detail = null,
            checked = selected == null
        ) {
            onChoose(null)
            onDismiss()
        }
        Divider(Modifier.padding(horizontal = 16.dp))
        AppLanguage.entries.forEach { language ->
            PaperSheetRow(
                title = language.nativeName,
                detail = null,
                checked = language == selected
            ) {
                onChoose(language)
                onDismiss()
            }
        }
    }
}
