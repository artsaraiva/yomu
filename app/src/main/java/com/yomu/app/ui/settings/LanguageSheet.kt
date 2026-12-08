package com.yomu.app.ui.settings

import androidx.compose.runtime.Composable
import com.yomu.app.ui.theme.PaperSheet
import com.yomu.app.ui.theme.PaperSheetRow
import com.yomu.core.TargetLanguage

/** The language as Home's Language row and the Settings root both show it (#631): what Yomu reads, then what it writes. */
internal fun languageLabel(language: TargetLanguage): String = "Japanese → ${language.promptName}"

/** The language sheet Home's Language row and the Settings root both open; a language no model can write says why. */
@Composable
internal fun LanguageSheet(
    selected: TargetLanguage,
    unavailable: (TargetLanguage) -> String?,
    onChoose: (TargetLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    PaperSheet("Language", onDismiss) {
        TargetLanguage.entries.forEach { language ->
            val reason = unavailable(language)
            PaperSheetRow(language.promptName, reason, language == selected, enabled = reason == null) {
                onDismiss()
                onChoose(language)
            }
        }
    }
}
