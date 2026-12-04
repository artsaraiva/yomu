package com.yomu.app.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.yomu.app.ui.theme.paperBackground
import com.yomu.app.ui.theme.paperColors
import com.yomu.core.Constants

/**
 * The panel a long-press on the floating button opens (#551). It docks where [readingPanelFrame] puts it, so
 * the page stays visible, and runs top to bottom by how often a reader needs each row: act on this page,
 * tune how pages read, leave. Nothing in it is drawn in the accent, which belongs to the floating button.
 */
class ReadingPanel(
    private val context: Context,
    private val windowManager: WindowManager,
    private val modelName: () -> String,
    private val languageSwitch: OverlayLanguageSwitch,
    private val recallSwitch: OverlayRecallSwitch,
    private val autoModeSwitch: OverlayAutoModeSwitch,
    private val bubblesFoundChoice: OverlayBubblesFoundChoice,
    private val onFontSizeChanged: (Float) -> Unit,
    private val hasLastPage: () -> Boolean,
    private val isTranslating: () -> Boolean,
    private val onTranslateAgainRequested: () -> Unit,
    private val onRegionRequested: () -> Unit,
    private val hasKeptBox: () -> Boolean,
    private val onLetGoRequested: () -> Unit,
    private val onAdjustRequested: () -> Unit,
    private val onReportRequested: () -> Unit,
    private val onOpenAppRequested: () -> Unit,
    private val onStopRequested: () -> Unit,
    private val blockTouchesBelow: (onRelease: () -> Unit) -> Unit,
    private val unblockTouchesBelow: () -> Unit
) {
    private var panelView: ScrollView? = null
    private val inkTexts = mutableListOf<TextView>()
    private val mutedTexts = mutableListOf<TextView>()
    private val shapedButtons = mutableListOf<Button>()
    /** Each button that is enabled only while its rule holds, such as the last page's actions once a page exists. */
    private val enabledWhen = mutableMapOf<Button, () -> Boolean>()
    private var fontSizeLabel: TextView? = null
    private var smallerText: Button? = null
    private var largerText: Button? = null
    private var fontSizeScale = Constants.DEFAULT_FONT_SIZE_SCALE
    private val density = context.resources.displayMetrics.density

    /** True while the panel is open; it closes itself from its ✕, an outside tap or "Open Yomu". */
    val isShowing: Boolean get() = panelView != null

    /** Opens the panel; [buttonX] is the floating button's left edge, which picks the side in landscape. */
    fun show(buttonX: Int) {
        if (panelView != null) return
        val available = overlayControlSize(context, windowManager)
        val content = ScrollView(context).apply {
            addView(createContentView())
            background = context.paperBackground()
            elevation = density
        }
        val frame = readingPanelFrame(available.x, available.y, buttonX, dp(8), dp(SIDE_WIDTH_DP)) { width ->
            content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            content.measuredHeight
        }
        val params = WindowManager.LayoutParams(
            frame.width, frame.height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = frame.x
            y = frame.y
        }
        panelView = content
        updateAppearance()
        blockTouchesBelow(::remove)
        windowManager.addView(content, params)
        content.alpha = 0f
        if (ValueAnimator.areAnimatorsEnabled()) content.translationY = dp(16).toFloat()
        content.animate().alpha(1f).translationY(0f).setDuration(180).start()
    }

    fun remove() {
        panelView?.let {
            it.animate().cancel()
            if (it.isAttachedToWindow) windowManager.removeView(it)
        }
        panelView = null
        unblockTouchesBelow()
        inkTexts.clear()
        mutedTexts.clear()
        shapedButtons.clear()
        enabledWhen.clear()
        fontSizeLabel = null
        smallerText = null
        largerText = null
    }

    fun updateAppearance() {
        val colors = context.paperColors()
        panelView?.background = context.paperBackground()
        inkTexts.forEach { it.setTextColor(colors.ink) }
        mutedTexts.forEach { it.setTextColor(colors.inkMuted) }
        val dimmable = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(colors.inkMuted, colors.ink)
        )
        shapedButtons.forEach {
            it.setTextColor(dimmable)
            it.background = context.paperBackground()
        }
        languageSwitch.applyColors(colors)
        recallSwitch.applyColors(colors)
        autoModeSwitch.applyColors(colors)
        bubblesFoundChoice.applyColors(colors)
    }

    fun updateFontSizeScale(scale: Float) {
        fontSizeScale = scale.coerceIn(0.5f, 2f)
        refreshFontSize()
    }

    /** Re-checks the buttons that need a last page, or no page translating, after either changes. */
    fun refreshAvailability() = enabledWhen.forEach { (button, enabled) -> button.isEnabled = enabled() }

    private fun createContentView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(8))
        addView(row().apply {
            gravity = Gravity.TOP
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = weighted()
                addView(languageSwitch.createView())
                addView(TextView(context).apply {
                    text = modelName()
                    textSize = 13f
                    mutedTexts.add(this)
                })
            })
            addView(textButton("✕") { remove() }.apply { contentDescription = "Close reading panel" })
        })
        addView(regionRow())
        addView(row(topMargin = 8).apply {
            addView(lastPageButton("Translate again", onTranslateAgainRequested))
            addView(lastPageButton("Report page", onReportRequested).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = dp(8) })
        })
        addView(row(topMargin = 16).apply {
            addView(label("Text size").apply { layoutParams = weighted() })
            addView(shapedButton("−") { stepFontSize(FontSizeSteps.smaller(fontSizeScale)) }.apply {
                contentDescription = "Smaller text"
                smallerText = this
            })
            addView(label("").apply {
                gravity = Gravity.CENTER
                minWidth = dp(64)
                fontSizeLabel = this
            })
            addView(shapedButton("+") { stepFontSize(FontSizeSteps.larger(fontSizeScale)) }.apply {
                contentDescription = "Larger text"
                largerText = this
            })
        })
        addView(bubblesFoundChoice.createView())
        addView(recallSwitch.createView())
        addView(autoModeSwitch.createView())
        addView(row(topMargin = 8).apply {
            addView(textButton("Open Yomu") { remove(); onOpenAppRequested() })
            addView(View(context).apply { layoutParams = weighted() })
            addView(textButton("Stop reading", onStopRequested))
        })
        refreshFontSize()
        refreshAvailability()
    }

    private fun stepFontSize(scale: Float) {
        fontSizeScale = scale
        refreshFontSize()
        onFontSizeChanged(scale)
    }

    private fun refreshFontSize() {
        fontSizeLabel?.text = FontSizeSteps.label(fontSizeScale)
        smallerText?.isEnabled = FontSizeSteps.smaller(fontSizeScale) < fontSizeScale
        largerText?.isEnabled = FontSizeSteps.larger(fontSizeScale) > fontSizeScale
    }

    /**
     * The row that draws a box, which then stays for every later page (#575, #582); while one is kept, it adjusts the box
     * or lets it go instead (#608). The panel is rebuilt each time it opens. Drawing and adjusting start a page, so they
     * wait while one translates; letting go doesn't.
     */
    private fun regionRow(): LinearLayout = row(topMargin = 12).apply {
        if (!hasKeptBox()) {
            addView(regionButton("Translate part of the screen", onRegionRequested).apply { enabledWhen[this] = { !isTranslating() } })
            return@apply
        }
        addView(regionButton("Adjust the box", onAdjustRequested).apply { enabledWhen[this] = { !isTranslating() } })
        addView(regionButton("Stop translating part of the screen", onLetGoRequested).apply {
            (layoutParams as LinearLayout.LayoutParams).apply { marginStart = dp(8); weight = 2f }
        })
    }

    /** A button of the region row; each is as tall as its neighbour, whose label may wrap. */
    private fun regionButton(label: String, action: () -> Unit): Button = shapedButton(label) { remove(); action() }.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
    }

    private fun lastPageButton(label: String, action: () -> Unit): Button = shapedButton(label) { remove(); action() }.apply {
        // As tall as its neighbour, whose label may wrap at a large font scale.
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        enabledWhen[this] = hasLastPage
    }

    private fun label(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 16f
        inkTexts.add(this)
    }

    /** A button with the paper outline, so it reads as one over any artwork. */
    private fun shapedButton(label: String, action: () -> Unit): Button = Button(context).apply {
        styleAsPanelControl(label, action)
        shapedButtons.add(this)
    }

    private fun textButton(label: String, action: () -> Unit): Button = Button(context).apply {
        styleAsPanelControl(label, action)
        background = null
        inkTexts.add(this)
    }

    private fun row(topMargin: Int = 0): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { this.topMargin = dp(topMargin) }
    }

    private fun weighted() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        /** The panel's width when it docks to a side in landscape. */
        const val SIDE_WIDTH_DP = 360
    }
}
