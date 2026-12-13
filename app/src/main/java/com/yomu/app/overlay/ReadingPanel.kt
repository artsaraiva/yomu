package com.yomu.app.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.doOnNextLayout
import com.yomu.app.R
import com.yomu.app.translation.TranslatorPageAction
import com.yomu.app.ui.theme.overlayControlPaper
import com.yomu.app.ui.theme.paperColors
import com.yomu.core.Constants

/**
 * The panel a long-press on the floating button opens (#551). It docks where [readingPanelFrame] puts it, so the page stays
 * visible, and runs top to bottom by how often a reader needs each row: act on this page, then the rows that tune every
 * page, folded behind "More settings". Auto mode and the exits sit below those in a part that never scrolls, so a reader
 * holding the phone in one hand reaches them as soon as the panel opens (#625). System Back closes it (#626). Nothing in it
 * is drawn in the accent, which belongs to the floating button.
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
    private val unblockTouchesBelow: () -> Unit,
    /** The action a translator offers for the page on screen, or null for none (#670); read each time the panel opens. */
    private val pageAction: () -> TranslatorPageAction? = { null },
    private val onPageActionRequested: (TranslatorPageAction) -> Unit = {}
) {
    private var panelView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var buttonX = 0
    private val views = PanelViews(context)
    private val exits = PanelExits(views, onOpenApp = { remove(); onOpenAppRequested() }, onStop = onStopRequested)
    private val back = CloseOnBack(::remove)
    /** Each button that is enabled only while its rule holds, such as the last page's actions once a page exists. */
    private val enabledWhen = mutableMapOf<Button, () -> Boolean>()
    private var fontSizeLabel: TextView? = null
    private var smallerText: Button? = null
    private var largerText: Button? = null
    private var fontSizeScale = Constants.DEFAULT_FONT_SIZE_SCALE

    /** True while the panel is open; it closes itself from its ✕, an outside tap, system Back or "Open Yomu". */
    val isShowing: Boolean get() = panelView != null

    /** Opens the panel; [buttonX] is the floating button's left edge, which picks the side in landscape. */
    fun show(buttonX: Int) {
        if (panelView != null) return
        this.buttonX = buttonX
        val content = object : LinearLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean = back.onKey(event) || super.dispatchKeyEvent(event)
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = context.overlayControlPaper()
            addView(ScrollView(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                addView(createBody())
            })
            addView(createPinned())
        }
        val frame = frameFor(content)
        val params = WindowManager.LayoutParams(
            frame.width, frame.height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = frame.x
            y = frame.y
            // Open as long as its window is up, so the window takes Back from the reading app until it is removed.
            take(WindowInput.Back)
        }
        panelView = content
        this.params = params
        updateAppearance()
        blockTouchesBelow(::remove)
        windowManager.addView(content, params)
        back.take(content)
        content.alpha = 0f
        if (ValueAnimator.areAnimatorsEnabled()) content.translationY = views.dp(16).toFloat()
        content.animate().alpha(1f).translationY(0f).setDuration(180).start()
    }

    fun remove() {
        back.release()
        panelView?.let {
            it.animate().cancel()
            if (it.isAttachedToWindow) windowManager.removeView(it)
        }
        panelView = null
        params = null
        unblockTouchesBelow()
        views.clear()
        enabledWhen.clear()
        fontSizeLabel = null
        smallerText = null
        largerText = null
    }

    fun updateAppearance() {
        val colors = context.paperColors()
        panelView?.background = context.overlayControlPaper(colors)
        views.applyColors(colors)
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

    private fun frameFor(content: View): PanelFrame {
        val available = overlayControlSize(context, windowManager)
        return readingPanelFrame(available.x, available.y, buttonX, views.dp(8), views.dp(SIDE_WIDTH_DP)) { width ->
            content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            content.measuredHeight
        }
    }

    /** Fits the window to the panel again after a row folds or unfolds, such as More settings or the languages. */
    private fun resize() {
        val content = panelView ?: return
        val params = params ?: return
        val frame = frameFor(content)
        if (frame.height != params.height || frame.y != params.y) {
            params.width = frame.width
            params.height = frame.height
            params.x = frame.x
            params.y = frame.y
            if (content.isAttachedToWindow) windowManager.updateViewLayout(content, params)
        } else {
            // Measuring for the frame left the views sized for no height limit; lay them out in the window again.
            content.requestLayout()
        }
    }

    /** Resizes the window whenever this part of the panel changes height, once it has been laid out. */
    private fun View.resizesPanel() = addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
        if (oldBottom > oldTop && bottom - top != oldBottom - oldTop) post(::resize)
    }

    /** What scrolls: the language, what acts on this page, and the rows that tune every page behind More settings. */
    private fun createBody(): LinearLayout = views.column().apply {
        setPadding(views.dp(16), views.dp(8), views.dp(16), views.dp(8))
        addView(views.row().apply {
            gravity = Gravity.TOP
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = views.weighted()
                addView(languageSwitch.createView())
                addView(views.caption(modelName()))
            })
            addView(views.textButton("✕") { remove() }.apply { contentDescription = context.getString(R.string.overlay_panel_close_description) })
        })
        addView(regionRow())
        addView(views.row(topMargin = 8).apply {
            addView(lastPageButton(context.getString(R.string.overlay_panel_translate_again), onTranslateAgainRequested))
            addView(lastPageButton(context.getString(R.string.overlay_panel_report_page), onReportRequested).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = views.dp(8) })
        })
        pageAction()?.let { addPageAction(it) }
        val tuning = views.column().apply {
            addView(textSizeRow())
            addView(bubblesFoundChoice.createView())
            addView(recallSwitch.createView())
        }
        addView(views.disclosure(context.getString(R.string.overlay_panel_more_settings), tuning) { row ->
            // Rows unfolded below the fold would look like nothing happened; the panel then grows to show as many as fit.
            doOnNextLayout { (parent as? ScrollView)?.scrollTo(0, row.top) }
        })
        addView(tuning)
        refreshFontSize()
        refreshAvailability()
        resizesPanel()
    }

    /** What never scrolls: auto mode and the exits, in reach as soon as the panel opens. */
    private fun createPinned(): LinearLayout = views.column().apply {
        setPadding(views.dp(16), 0, views.dp(16), views.dp(8))
        addView(views.divider())
        addView(autoModeSwitch.createView())
        addView(exits.createView())
        resizesPanel()
    }

    private fun textSizeRow(): LinearLayout = views.row(topMargin = 8).apply {
        addView(views.label(context.getString(R.string.overlay_panel_text_size)).apply { layoutParams = views.weighted() })
        addView(views.glyphButton("−", context.getString(R.string.overlay_panel_smaller_text)) { stepFontSize(FontSizeSteps.smaller(fontSizeScale)) }.also { smallerText = it })
        addView(views.label("").apply {
            gravity = Gravity.CENTER
            minWidth = views.dp(64)
            // Spoken as it changes, so a reader using TalkBack hears where each step landed.
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            fontSizeLabel = this
        })
        addView(views.glyphButton("+", context.getString(R.string.overlay_panel_larger_text)) { stepFontSize(FontSizeSteps.larger(fontSizeScale)) }.also { largerText = it })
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
    private fun regionRow(): LinearLayout = views.row(topMargin = 12).apply {
        if (!hasKeptBox()) {
            addView(regionButton(R.string.overlay_panel_translate_region, onRegionRequested).apply { enabledWhen[this] = { !isTranslating() } })
            return@apply
        }
        addView(regionButton(R.string.overlay_adjust_box, onAdjustRequested).apply { enabledWhen[this] = { !isTranslating() } })
        addView(regionButton(R.string.overlay_let_go_of_box, onLetGoRequested).apply {
            (layoutParams as LinearLayout.LayoutParams).apply { marginStart = views.dp(8); weight = 2f }
        })
    }

    /** A button of the region row; each is as tall as its neighbour, whose label may wrap. */
    private fun regionButton(@StringRes label: Int, action: () -> Unit): Button = views.shapedButton(context.getString(label)) { remove(); action() }.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
    }

    /** A translator's action on the page on screen (#670): it needs a page, and waits while one translates. */
    private fun LinearLayout.addPageAction(action: TranslatorPageAction) {
        addView(views.row(topMargin = 8).apply {
            addView(lastPageButton(action.label) { onPageActionRequested(action) }.apply { enabledWhen[this] = { hasLastPage() && !isTranslating() } })
        })
        action.caption?.let { addView(views.caption(it)) }
    }

    private fun lastPageButton(label: String, action: () -> Unit): Button = views.shapedButton(label) { remove(); action() }.apply {
        // As tall as its neighbour, whose label may wrap at a large font scale.
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        enabledWhen[this] = hasLastPage
    }

    private companion object {
        /** The panel's width when it docks to a side in landscape. */
        const val SIDE_WIDTH_DP = 360
    }
}
