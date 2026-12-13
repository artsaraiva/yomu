package com.yomu.app.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.widget.Toast
import com.yomu.app.R
import com.yomu.app.ui.inlineLabel
import com.yomu.app.ui.label

/** Copies the bubble's original text. */
internal object CopyOriginal : CardAction {
    override val place = CardActionPlace.BESIDE_ORIGINAL
    override val icon = R.drawable.ic_copy
    override fun label(resources: Resources, card: CardBubble): String =
        resources.getString(R.string.overlay_card_copy, resources.getString(card.source.inlineLabel))
    override fun run(scope: CardActionScope) =
        copyToClipboard(scope.context, scope.context.getString(scope.card.source.label), scope.card.originalText)
}

/** Copies the bubble's translation. */
internal object CopyTranslation : CardAction {
    override val place = CardActionPlace.BESIDE_TRANSLATION
    override val icon = R.drawable.ic_copy
    override fun label(resources: Resources, card: CardBubble): String =
        resources.getString(R.string.overlay_card_copy, resources.getString(card.target.inlineLabel))
    override fun run(scope: CardActionScope) =
        copyToClipboard(scope.context, scope.context.getString(scope.card.target.label), scope.card.bubble.translatedText)
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later confirm a copy themselves.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.overlay_card_copied, Toast.LENGTH_SHORT).show()
    }
}
