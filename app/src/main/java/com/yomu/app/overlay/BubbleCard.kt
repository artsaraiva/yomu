package com.yomu.app.overlay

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
import androidx.annotation.DrawableRes
import com.yomu.app.R
import com.yomu.app.ui.label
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
    val close: () -> Unit,
    /** Closes the whole page, card and all, as when the reader leaves it for another screen. */
    val closePage: () -> Unit
)

/**
 * The card a tapped bubble opens (#553): both texts and a button for each of [actions] that applies to the bubble, such as
 * a copy for each text and the way to add a name without leaving the manga. [language] and [sourceLanguage] are the
 * languages the page was translated into and read from. With [learning], the original text gains furigana once ready,
 * and a tap on one of its words opens the word panel, with a button for each of [wordActions].
 */
internal fun bubbleCard(
    context: Context,
    bubble: TypesetBubble,
    atTop: Boolean,
    language: TargetLanguage,
    host: BubbleCardHost,
    sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
    actions: List<CardAction> = bubbleCardActions,
    learning: CardLearning? = null,
    wordActions: List<WordAction> = learning?.wordActions ?: wordPanelActions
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
        val card = CardBubble(bubble, sourceLanguage, language, learning?.appliesTo(sourceLanguage) == true)
        lateinit var original: OriginalText
        val scope = CardActionScope(context, card, host, ::show, { show(texts, typing = false) }) { original.show(it) }
        original = OriginalText(TextView(context), sourceLanguage, learning) { word ->
            scope.open(wordPanel(scope, original, word, wordActions), false)
        }
        texts = bubbleTexts(context, card, original.view, actions.filter { it.appliesTo(card) }, host.close) { it.run(scope) }
        original.show(bubble.originalText)
        addView(texts)
        layoutParams = dock(atTop)
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) {
                original.close()
                actions.forEach { it.cardClosed() }
            }
        })
    }
}

private fun bubbleTexts(
    context: Context,
    card: CardBubble,
    original: TextView,
    actions: List<CardAction>,
    onClose: () -> Unit,
    onAction: (CardAction) -> Unit
): View {
    val colors = context.paperColors()
    val density = context.resources.displayMetrics.density
    fun dp(value: Int): Int = (value * density).toInt()
    fun placed(place: CardActionPlace) = actions.filter { it.place == place }
    fun textRow(view: TextView, size: Float, place: CardActionPlace): LinearLayout = cardRow(context).apply {
        addView(view.apply {
            textSize = size
            setTextColor(colors.ink)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        placed(place).forEach { action -> addView(iconButton(context, action.icon, action.label(context.resources, card)) { onAction(action) }) }
    }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(cardRow(context).apply {
            addView(cardLabel(context, context.getString(card.source.label)).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
            addView(iconButton(context, R.drawable.ic_close, context.getString(R.string.overlay_close), onClose))
        })
        addView(textRow(original, 20f, CardActionPlace.BESIDE_ORIGINAL))
        addView(cardDivider(context))
        addView(cardLabel(context, context.getString(card.target.label)))
        addView(textRow(TextView(context).apply { text = card.bubble.translatedText }, 16f, CardActionPlace.BESIDE_TRANSLATION))
        placed(CardActionPlace.BELOW).forEach { action -> addView(wideButton(context, action.icon, action.label(context.resources, card)) { onAction(action) }) }
    }
}

/** The rule between the card's two texts. */
internal fun cardDivider(context: Context): View = View(context).apply {
    val density = context.resources.displayMetrics.density
    fun dp(value: Int): Int = (value * density).toInt()
    setBackgroundColor(context.paperColors().edge)
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { setMargins(0, dp(8), dp(8), dp(12)) }
}

/** A full-width paper button with an icon and a label. */
internal fun wideButton(context: Context, @DrawableRes icon: Int, label: String, action: () -> Unit): LinearLayout =
    cardRow(context).apply {
        val colors = context.paperColors()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        background = context.paperButtonBackground()
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, dp(12), dp(8), 0) }
        setOnClickListener { action() }
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                // A row of icon and text, so a screen reader has to be told it is a button.
                info.className = Button::class.java.name
            }
        }
        addView(ImageView(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(colors.ink)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
        })
        addView(TextView(context).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colors.ink)
        })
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

/** A 48dp icon button that a screen reader names by [description]. */
internal fun iconButton(context: Context, @DrawableRes icon: Int, description: String, action: () -> Unit): ImageButton =
    ImageButton(context).apply {
        val size = (48 * context.resources.displayMetrics.density).toInt()
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(context.paperColors().ink)
        contentDescription = description
        background = null
        layoutParams = LinearLayout.LayoutParams(size, size)
        setOnClickListener { action() }
    }
