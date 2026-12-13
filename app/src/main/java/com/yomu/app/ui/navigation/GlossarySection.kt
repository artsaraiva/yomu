package com.yomu.app.ui.navigation

import androidx.compose.runtime.Composable

/**
 * A section a registered translator adds to the Names screen (#738), registered through Hilt's `@IntoSet` beside the
 * translator itself, as a [TranslatorPageSide] is. [content] runs inside the Names page's column (where it can call
 * `hiltViewModel()`), and calls `onEntriesChanged` after adding or editing an entry so the glossary list refreshes.
 */
class GlossarySection(
    val content: @Composable (onEntriesChanged: () -> Unit) -> Unit
)
