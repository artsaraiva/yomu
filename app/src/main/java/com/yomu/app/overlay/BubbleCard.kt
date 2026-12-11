package com.yomu.app.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import com.yomu.app.R
import com.yomu.app.ui.theme.overlayControlPaper
import com.yomu.app.ui.theme.paperButtonBackground
import com.yomu.app.ui.theme.paperColors
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble

/** What the page a bubble card opens on does for it. */
internal class BubbleCardHost(
    /** Saves a name to the glossary; false when it was refused. */
    val saveName: (term: String, rendering: String) -> Boolean,
    /** Tells the page whether the card's fields need the keyboard. */
    val setTyping: (Boolean) -> Unit,
    val close: () -> Unit
)

/**
 * The card a tapped bubble opens (#553): both texts with a copy each, and the way to add a name from the
 * bubble without leaving the manga. [language] and [sourceLanguage] are the languages the page was translated into
 * and read from.
 */
internal fun bubbleCard(
    context: Context,
    bubble: TypesetBubble,
    atTop: Boolean,
    language: TargetLanguage,
    host: BubbleCardHost,
    sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE
): View {
    val density = context.resources.displayMetrics.density
    val margin = (8 * density).toInt()
    return ScrollView(context).apply {
        background = context.overlayControlPaper()
        setPadding(2 * margin, margin, margin, 2 * margin)
        var docksTop = atTop
        // The part of the page the keyboard covers. Android 17 fits the window above the keyboard yet lays its views out
        // full height (#642), so a card docked at the bottom is lifted by it; where the views shrink with the window it is 0.
        var keyboard = 0
        fun dock(top: Boolean) = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL or if (top) Gravity.TOP else Gravity.BOTTOM
        ).apply { setMargins(margin, margin, margin, margin + if (top) 0 else keyboard) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setOnApplyWindowInsetsListener { view, insets ->
                val covered = insets.getInsets(WindowInsets.Type.ime()).bottom
                if (covered != keyboard) {
                    keyboard = covered
                    layoutParams = dock(docksTop)
                }
                view.onApplyWindowInsets(insets)
            }
        }
        lateinit var texts: View
        fun show(content: View, typing: Boolean) {
            // Before the swap, so the keyboard can be put away while the field it serves is still on the card.
            host.setTyping(typing)
            removeAllViews()
            addView(content)
            // Before Android 11 an overlay window cannot be fitted above the keyboard, so the fields go to the top, clear of it.
            docksTop = atTop || typing && Build.VERSION.SDK_INT < Build.VERSION_CODES.R
            layoutParams = dock(docksTop)
            if (typing) content.requestFocus()
        }
        val source = sourceLanguage.promptName
        texts = bubbleTexts(context, bubble, source, language.promptName, host.close) {
            show(bubbleNameFields(context, bubble.originalText, source, host.saveName) { show(texts, typing = false) }, typing = true)
        }
        addView(texts)
        layoutParams = dock(atTop)
    }
}

private fun bubbleTexts(
    context: Context,
    bubble: TypesetBubble,
    sourceLanguage: String,
    language: String,
    onClose: () -> Unit,
    onAddName: () -> Unit
): View {
    val colors = context.paperColors()
    val density = context.resources.displayMetrics.density
    fun dp(value: Int): Int = (value * density).toInt()
    fun textRow(label: String, text: String, size: Float): LinearLayout = cardRow(context).apply {
        addView(TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(colors.ink)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        addView(iconButton(context, R.drawable.ic_copy, "Copy $label") { copyToClipboard(context, label, text) })
    }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(cardRow(context).apply {
            addView(cardLabel(context, sourceLanguage).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
            addView(iconButton(context, R.drawable.ic_close, "Close", onClose))
        })
        addView(textRow(sourceLanguage, bubble.originalText, 20f))
        addView(View(context).apply {
            setBackgroundColor(colors.edge)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(0, dp(8), dp(8), dp(12)) }
        })
        addView(cardLabel(context, language))
        addView(textRow(language, bubble.translatedText, 16f))
        addView(cardRow(context).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            background = context.paperButtonBackground()
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, dp(12), dp(8), 0) }
            setOnClickListener { onAddName() }
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    // A row of icon and text, so a screen reader has to be told it is a button.
                    info.className = Button::class.java.name
                }
            }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_glossary)
                imageTintList = ColorStateList.valueOf(colors.ink)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
            })
            addView(TextView(context).apply {
                text = "Add a name from this bubble"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(colors.ink)
            })
        })
    }
}

internal fun cardRow(context: Context): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

/** The small capital label above a text or a field. */
internal fun cardLabel(context: Context, label: String): TextView = TextView(context).apply {
    text = label
    textSize = 12f
    typeface = Typeface.DEFAULT_BOLD
    isAllCaps = true
    letterSpacing = 0.07f
    setTextColor(context.paperColors().inkMuted)
}

private fun iconButton(context: Context, @DrawableRes icon: Int, description: String, action: () -> Unit): ImageButton =
    ImageButton(context).apply {
        val size = (48 * context.resources.displayMetrics.density).toInt()
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(context.paperColors().ink)
        contentDescription = description
        background = null
        layoutParams = LinearLayout.LayoutParams(size, size)
        setOnClickListener { action() }
    }

private fun copyToClipboard(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later confirm a copy themselves.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }
}
