package com.yomu.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import android.util.Size
import android.view.WindowManager
import android.widget.FrameLayout
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble

class TranslationRenderOverlay internal constructor(
    private val context: Context,
    private val windowManager: WindowManager,
    /** Saves a name a bubble card adds to the glossary; false when it was refused. */
    private val saveName: (term: String, rendering: String) -> Boolean,
    private val learning: CardLearning? = null,
    /** What a bubble card draws: the built-in actions, then any bound in Hilt (#736). */
    private val actions: List<CardAction> = bubbleCardActions,
    /** Told true while a bubble card is on screen and false once it is gone, so the floating button can keep off it (#726). */
    private val onCardShown: (Boolean) -> Unit = {},
    /** The display's current size in pixels, which a captured page is stretched over; while null, a page is drawn at its captured size. */
    private val displaySize: () -> Size?
) {
    companion object {
        private const val TAG = "TranslationRender"
        private const val OCR_BACKGROUND_ALPHA = 0xAA
        private const val OCR_TEXT_SIZE_DP = 14f
        private const val OCR_LINE_SPACING = 1.2f
    }

    private var overlayView: FrameLayout? = null

    /** True while a page, or the OCR pass before it, is drawn over the screen. */
    val isShowing: Boolean get() = overlayView != null
    private var finished = false
    private var finishedBubbles: List<TypesetBubble> = emptyList()

    /**
     * What a finished page paints, in the captured page's pixels: each bubble's box and its glyph box. Null while no
     * finished page is drawn, or a bubble card is open over it, since a card hides the screen as no bubble does (#613).
     */
    val finishedPagePaint: List<OverlayBounds>?
        get() = if (!finished || (overlayView as? TranslatedPageLayout)?.card != null) null
        else finishedBubbles.flatMap { listOfNotNull(it.boundingBox, it.coverBox) }.map { OverlayBounds(it[0], it[1], it[2], it[3]) }
    private var pageWidth: Int = 0
    private var pageHeight: Int = 0
    private var bubbleStates: List<OverlayBubbleState> = emptyList()

    /**
     * Replaces the preview with the finished page in the supplied bubble order, enabling dismissal gestures.
     * [language] and [sourceLanguage] are the languages the page was translated into and read from, which its bubble cards name.
     */
    fun show(
        bubbles: List<TypesetBubble>,
        pageWidth: Int,
        pageHeight: Int,
        language: TargetLanguage,
        sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE
    ) {
        remove()
        finished = true
        finishedBubbles = bubbles

        val params = translatedPageWindowParams()
        overlayView = object : TranslatedPageLayout(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val screenLocation = IntArray(2)

            /** Maps finished bubbles into canvas coordinates and records their bounds for gesture hit testing. */
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                getLocationOnScreen(screenLocation)
                val mapParams = mapParams(pageWidth, pageHeight, screenLocation)
                drawnBounds = bubbles.map { canvasBounds(it, mapParams, canvas) }
                bubbles.forEachIndexed { index, bubble ->
                    drawTypesetBubble(canvas, bubble, drawnBounds[index], paint, mapParams)
                }
            }
        }.apply {
            setWillNotDraw(false)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { remove() }
            onGesture = { outcome ->
                when (outcome) {
                    TranslatedPageGestures.Outcome.None -> Unit
                    TranslatedPageGestures.Outcome.DismissPage -> performClick()
                    TranslatedPageGestures.Outcome.CloseCard -> {
                        val closed = card
                        card = null
                        typing = false
                        // While the card is still up, so a keyboard serving one of its fields is put away with it.
                        windowManager.setInput(this, params, input)
                        closed?.let(::removeView)
                    }
                    is TranslatedPageGestures.Outcome.OpenCard -> {
                        val tapped = drawnBounds[outcome.bubbleIndex]
                        // The card takes the half of the page away from the bubble, so the reader still sees it.
                        val cardAtTop = (tapped.top + tapped.bottom) / 2 > height / 2
                        val host = BubbleCardHost(
                            saveName = saveName,
                            setTyping = {
                                typing = it
                                windowManager.setInput(this, params, input)
                            },
                            close = { onGesture(TranslatedPageGestures.Outcome.CloseCard) },
                            closePage = ::remove
                        )
                        card = bubbleCard(context, bubbles[outcome.bubbleIndex], cardAtTop, language, host, sourceLanguage, actions, learning = learning).reportShown(onCardShown).also(::addView)
                        windowManager.setInput(this, params, input)
                    }
                }
            }
        }

        windowManager.addView(overlayView, params)
    }

    /** Snapshots OCR states and refreshes the preview, creating an untouchable window when needed. */
    fun showOcrBubbles(
        states: List<OverlayBubbleState>,
        pageWidth: Int,
        pageHeight: Int
    ) {
        this.pageWidth = pageWidth
        this.pageHeight = pageHeight
        bubbleStates = states.toList()

        val existingView = overlayView
        if (existingView != null) {
            existingView.invalidate()
            return
        }

        val params = translatedPageWindowParams().apply {
            // A live preview sits above the floating button: taking touches would swallow the cancel tap (#76).
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        overlayView = object : FrameLayout(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val screenLocation = IntArray(2)

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                getLocationOnScreen(screenLocation)
                val mapParams = mapParams(this@TranslationRenderOverlay.pageWidth, this@TranslationRenderOverlay.pageHeight, screenLocation)
                Log.d(
                    TAG,
                    "ocr render canvasW=${canvas.width} canvasH=${canvas.height} pageW=$pageWidth pageH=$pageHeight overlayX=${screenLocation[0]} overlayY=${screenLocation[1]} scaleX=${mapParams.scaleX} scaleY=${mapParams.scaleY}"
                )
                for (state in bubbleStates) {
                    drawOverlayBubbleState(canvas, state, paint, mapParams)
                }
            }
        }.apply {
            setWillNotDraw(false)
            setBackgroundColor(Color.TRANSPARENT)
        }

        windowManager.addView(overlayView, params)
    }

    /** Switches one preview box to its typeset bubble; the preview stays untouchable while bubbles arrive. */
    fun showTypesetBubble(bubble: TypesetBubble) {
        bubbleStates = bubbleStates.withTypeset(bubble)
        overlayView?.invalidate()
    }

    /** Closes a finished page, as a tap beside its bubbles does; a preview still arriving stays (#609). */
    fun dismissPage() {
        if (finished) remove()
    }

    /** Detaches the current overlay and clears its preview states. */
    fun remove() {
        overlayView?.let { windowManager.removeView(it) }
        overlayView = null
        finished = false
        finishedBubbles = emptyList()
        bubbleStates = emptyList()
    }

    /** Lays a page captured at [pageWidth] × [pageHeight] over the display, seen from a window at [screenLocation]. */
    private fun mapParams(pageWidth: Int, pageHeight: Int, screenLocation: IntArray): OverlayCoordinateMapper.MapParams {
        val screen = displaySize() ?: Size(pageWidth, pageHeight)
        return OverlayCoordinateMapper.params(
            captureWidth = pageWidth,
            captureHeight = pageHeight,
            displayWidth = screen.width,
            displayHeight = screen.height,
            overlayScreenX = screenLocation[0],
            overlayScreenY = screenLocation[1]
        )
    }

    /** Maps a typeset bubble from capture coordinates and clips its bounds to the canvas. */
    private fun canvasBounds(
        bubble: TypesetBubble,
        params: OverlayCoordinateMapper.MapParams,
        canvas: Canvas
    ): OverlayBounds = OverlayCoordinateMapper.clampToCanvas(
        OverlayCoordinateMapper.map(bubble.boundingBox, params),
        canvas.width.toFloat(),
        canvas.height.toFloat()
    )

    private fun drawTypesetBubble(
        canvas: Canvas,
        bubble: TypesetBubble,
        mappedBounds: OverlayBounds,
        paint: Paint,
        params: OverlayCoordinateMapper.MapParams
    ) {
        val bx = mappedBounds.left
        val by = mappedBounds.top
        val bw = mappedBounds.width()
        val bh = mappedBounds.height()
        val outline = bubbleOutline(bubble, mappedBounds, params)

        paint.isAntiAlias = true
        paint.color = bubble.backgroundColor
        canvas.drawPath(outline, paint)

        val saveCount = canvas.save()
        canvas.clipPath(outline)

        paint.color = bubble.textColor
        // The box is mapped into canvas space; the typeset size has to follow it or text that
        // was measured to fit overflows the drawn bubble.
        val scale = minOf(params.scaleX, params.scaleY)
        paint.textSize = bubble.fontSize * scale
        paint.typeface = Typeface.DEFAULT

        val lineHeight = bubble.lineHeight * scale
        val totalTextHeight = lineHeight * bubble.textLines.size
        val blockTop = by + (bh - totalTextHeight) / 2f
        var textY = blockTop - paint.fontMetrics.ascent

        for (line in bubble.textLines) {
            val lineWidth = paint.measureText(line)
            val textX = bx + (bw - lineWidth) / 2f
            canvas.drawText(line, textX, textY, paint)
            textY += lineHeight
        }

        canvas.restoreToCount(saveCount)
    }

    /** Draws the final typeset bubble when available, otherwise its dark OCR preview. */
    private fun drawOverlayBubbleState(
        canvas: Canvas,
        state: OverlayBubbleState,
        paint: Paint,
        params: OverlayCoordinateMapper.MapParams
    ) {
        // Drawn exactly as the finished page will draw it, so nothing moves when the page completes.
        state.typeset?.let { typeset ->
            drawTypesetBubble(canvas, typeset, canvasBounds(typeset, params, canvas), paint, params)
            return
        }
        val bounds = state.bounds
        val sourceBounds = floatArrayOf(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val mappedBounds = OverlayCoordinateMapper.map(sourceBounds, params)
        val bx = mappedBounds.left
        val by = mappedBounds.top
        val bw = mappedBounds.width()
        val bh = mappedBounds.height()
        val radius = minOf(bw, bh) * 0.12f

        paint.isAntiAlias = true
        paint.color = Color.argb(OCR_BACKGROUND_ALPHA, 0, 0, 0)
        canvas.drawRoundRect(bx, by, bx + bw, by + bh, radius, radius, paint)

        val saveCount = canvas.save()
        canvas.clipRect(bx, by, bx + bw, by + bh)

        paint.color = Color.WHITE
        paint.textSize = OCR_TEXT_SIZE_DP * context.resources.displayMetrics.density
        paint.typeface = Typeface.DEFAULT_BOLD

        val lines = wrapText(state.ocrText, bw * 0.9f, paint)
        val lineHeight = paint.fontSpacing * OCR_LINE_SPACING
        val totalTextHeight = lineHeight * lines.size
        val blockTop = by + (bh - totalTextHeight) / 2f
        var textY = blockTop - paint.fontMetrics.ascent

        for (line in lines) {
            val lineWidth = paint.measureText(line)
            val textX = bx + (bw - lineWidth) / 2f
            canvas.drawText(line, textX, textY, paint)
            textY += lineHeight
        }

        canvas.restoreToCount(saveCount)
    }
}
