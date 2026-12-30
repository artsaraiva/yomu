package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.ui.theme.SectionLabel
import com.yomu.core.Constants

// Translation specialists, including ones trained for more than manga. Prompt format alone can't identify them.
private val specialists = setOf(
    Constants.INDEX_TRANSLATE_2B_MODEL_ID,
    Constants.CAT_TRANSLATION_MODEL_ID,
    Constants.CAT_TRANSLATION_14B_MODEL_ID,
    Constants.HY_MT2_18B_MODEL_ID
)

/**
 * The same phone model order in setup, Settings and Home (#794). Index leads the specialists; other models keep
 * their order within each section. Home already groups by where translation runs, so it only needs the order.
 */
@Composable
internal fun TranslatorGroups(models: List<SlotDeliverable>, showHeadings: Boolean = true, row: @Composable (SlotDeliverable) -> Unit) {
    val (translation, general) = models.partition { it.id in specialists }
    val heading = Modifier.padding(start = 4.dp, top = 8.dp)
    if (showHeadings && translation.isNotEmpty()) SectionLabel(stringResource(R.string.translator_group_manga), heading)
    translation.sortedByDescending { it.id == Constants.INDEX_TRANSLATE_2B_MODEL_ID }.forEach { model -> key(model.id) { row(model) } }
    if (showHeadings && general.isNotEmpty()) SectionLabel(stringResource(R.string.translator_group_general), heading)
    general.forEach { model -> key(model.id) { row(model) } }
}
