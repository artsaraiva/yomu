package com.yomu.app.ui.navigation

import androidx.compose.runtime.Composable
import com.yomu.app.translation.AppDestination

/**
 * A side a registered translator adds to the Translator page (#567), registered through Hilt's `@IntoSet` beside the
 * translator itself, as a [TranslatorScreen] is. The page's control shows [label] between the phone's and the
 * server's sides; turning to it hands [translatorId] the next page once that translator can run, and the page shows
 * [content] below the control. [content] runs in the page's back-stack entry, where it can call `hiltViewModel()`, and
 * opens any [AppDestination] with the function it is given, such as a screen its translator brings.
 */
class TranslatorPageSide(
    val translatorId: String,
    val label: String,
    val content: @Composable (open: (AppDestination) -> Unit) -> Unit
)
