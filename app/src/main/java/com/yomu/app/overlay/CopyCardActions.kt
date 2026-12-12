package com.yomu.app.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import com.yomu.app.R

/** Copies the bubble's original text. */
internal object CopyOriginal : CardAction {
    override val place = CardActionPlace.BESIDE_ORIGINAL
    override val icon = R.drawable.ic_copy
    override fun label(card: CardBubble) = "Copy ${card.source.promptName}"
    override fun run(scope: CardActionScope) =
        copyToClipboard(scope.context, scope.card.source.promptName, scope.card.bubble.originalText)
}

/** Copies the bubble's translation. */
internal object CopyTranslation : CardAction {
    override val place = CardActionPlace.BESIDE_TRANSLATION
    override val icon = R.drawable.ic_copy
    override fun label(card: CardBubble) = "Copy ${card.target.promptName}"
    override fun run(scope: CardActionScope) =
        copyToClipboard(scope.context, scope.card.target.promptName, scope.card.bubble.translatedText)
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later confirm a copy themselves.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }
}
