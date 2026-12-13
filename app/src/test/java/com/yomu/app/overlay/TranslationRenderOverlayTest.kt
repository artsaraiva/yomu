package com.yomu.app.overlay

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.text.Spanned
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.learning.Word
import com.yomu.core.learning.WordBreakdown
import com.yomu.pipeline.bubble.BalloonShape
import com.yomu.pipeline.typesetting.TypesetBubble
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TranslationRenderOverlayTest {
    private val saved = mutableListOf<Pair<String, String>>()
    /** The overlay [finishedPage] drew its page with. */
    private lateinit var drawn: TranslationRenderOverlay

    /** Verifies the first OCR preview survives window creation and changes to the typeset background on arrival. */
    @Test
    fun firstPreviewCanBeTypesetOnSingleBubblePage() {
        val windowManager = mock(WindowManager::class.java)
        val overlay = TranslationRenderOverlay(RuntimeEnvironment.getApplication(), windowManager, { _, _ -> true }) { null }
        val bounds = OverlayBounds(10f, 10f, 110f, 70f)
        overlay.showOcrBubbles(listOf(OverlayBubbleState(1, bounds, "OCR")), 120, 80)

        val viewCaptor = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager).addView(viewCaptor.capture(), any(WindowManager.LayoutParams::class.java))
        val view = viewCaptor.value.apply {
            measure(
                View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 120, 80)
        }
        assertEquals(Color.argb(0xAA, 0, 0, 0), pixelAt(view, 20, 40))

        overlay.showTypesetBubble(
            TypesetBubble(1, "Hello", "OCR", 12f, listOf("Hello"), floatArrayOf(10f, 10f, 110f, 70f))
        )
        assertEquals(0xFFFFFFFF.toInt(), pixelAt(view, 20, 40))
    }

    /** A shaped bubble paints its oval plus the glyph box, leaving the oval's corners to the page. */
    @Test
    fun shapedBubblePaintsItsOvalAndGlyphBox() {
        val windowManager = mock(WindowManager::class.java)
        val overlay = TranslationRenderOverlay(RuntimeEnvironment.getApplication(), windowManager, { _, _ -> true }) { null }
        overlay.showOcrBubbles(listOf(OverlayBubbleState(1, OverlayBounds(10f, 10f, 110f, 70f), "OCR")), 120, 80)
        val viewCaptor = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager).addView(viewCaptor.capture(), any(WindowManager.LayoutParams::class.java))
        val view = viewCaptor.value.apply {
            measure(
                View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 120, 80)
        }
        val oval = floatArrayOf(10f, 10f, 110f, 70f)

        overlay.showTypesetBubble(
            TypesetBubble(
                1, "Hello", "OCR", 12f, listOf("Hello"), oval,
                shape = BalloonShape(oval, ellipse = true),
                coverBox = floatArrayOf(55f, 4f, 65f, 76f)
            )
        )

        assertEquals("oval centre", 0xFFFFFFFF.toInt(), pixelAt(view, 30, 40))
        assertEquals("oval corner stays page", Color.TRANSPARENT, pixelAt(view, 13, 13))
        assertEquals("glyph box past the oval", 0xFFFFFFFF.toInt(), pixelAt(view, 60, 6))
    }

    @Test
    fun `a tapped bubble's card names the page's language`() {
        val page = finishedPage(mock(WindowManager::class.java))

        tap(page, 60f, 40f)

        assertTrue("Spanish" in texts(page))
        assertTrue("Japanese" in texts(page))
    }

    @Test
    fun `a tapped Korean bubble's card names Korean and the target language`() {
        val page = finishedPage(mock(WindowManager::class.java), SourceLanguage.KOREAN)

        tap(page, 60f, 40f)

        assertTrue("Korean" in texts(page))
        assertTrue("Spanish" in texts(page))
        assertFalse("Japanese" in texts(page))
    }

    @Test
    fun `the page takes the keyboard only while a name is being added`() {
        val windowManager = mock(WindowManager::class.java)
        val page = finishedPage(windowManager)
        tap(page, 60f, 40f)
        assertFalse(takesKeyboard(page, windowManager))

        clickLabelled(page, "Add a name from this bubble")
        assertTrue(takesKeyboard(page, windowManager))

        views(page).filterIsInstance<EditText>()[1].setText("Luffy")
        clickLabelled(page, "Save")
        assertEquals(listOf("OCR" to "Luffy"), saved)
        assertFalse(takesKeyboard(page, windowManager))
    }

    /** Typing ends with the card still open and its window still focused, which alone would leave the keyboard up. */
    @Test
    fun `saving a name puts the keyboard away while the card stays open`() {
        val windowManager = mock(WindowManager::class.java)
        val page = finishedPage(windowManager)
        tap(page, 60f, 40f)
        clickLabelled(page, "Add a name from this bubble")
        val field = views(page).filterIsInstance<EditText>()[1]
        val keyboard = RuntimeEnvironment.getApplication().getSystemService(InputMethodManager::class.java)
        keyboard.showSoftInput(field, 0)
        field.setText("Luffy")

        clickLabelled(page, "Save")

        assertFalse(shadowOf(keyboard).isSoftInputVisible)
        assertTrue(focusable(page, windowManager))
    }

    /** Only the window holding input focus is offered Back, under gesture and three-button navigation alike (#626). */
    @Test
    fun `an open card takes back from the reading app until back closes it`() {
        val windowManager = mock(WindowManager::class.java)
        val page = finishedPage(windowManager)
        assertFalse(focusable(page, windowManager))

        tap(page, 60f, 40f)
        assertTrue(focusable(page, windowManager))
        page.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        page.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))

        assertEquals(0, page.childCount)
        assertFalse(focusable(page, windowManager))
        assertFalse(page.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
    }

    @Test
    fun `a card closed from its own close button gives back to the reading app`() {
        val windowManager = mock(WindowManager::class.java)
        val page = finishedPage(windowManager)
        tap(page, 60f, 40f)

        views(page).first { it.contentDescription == "Close" }.performClick()

        assertEquals(0, page.childCount)
        assertFalse(focusable(page, windowManager))
    }

    @Test
    fun `back closes the card and gives the keyboard back`() {
        val windowManager = mock(WindowManager::class.java)
        val page = finishedPage(windowManager)
        tap(page, 60f, 40f)
        clickLabelled(page, "Add a name from this bubble")

        page.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        page.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))

        assertEquals(0, page.childCount)
        assertFalse(focusable(page, windowManager))
    }

    /**
     * Auto mode, a new translation or a resize can take the page down between a back gesture and its callback, which
     * the platform posts without checking it is still registered. Closing the card then would lay out a removed window.
     */
    @Test
    @Config(sdk = [34])
    fun `a back gesture that lands after the page is taken down does nothing`() {
        val app = RuntimeEnvironment.getApplication()
        // Predictive back on, as targetSdk 36 has it on Android 16, so Back goes to the window's callback.
        ReflectionHelpers.callInstanceMethod<Unit>(
            app.applicationInfo, "setEnableOnBackInvokedCallback", ClassParameter.from(Boolean::class.javaPrimitiveType, true)
        )
        val real = app.getSystemService(WindowManager::class.java)
        var added: View? = null
        val windows = object : WindowManager by real {
            override fun addView(view: View, params: ViewGroup.LayoutParams) = real.addView(view, params).also { added = view }
        }
        // Through the windows the service gives the page, which pass a layout on to the real window manager.
        val overlay = TranslationRenderOverlay(app, HideableWindows(windows), { _, _ -> true }) { null }
        overlay.show(listOf(TypesetBubble(1, "Hola", "OCR", 12f, listOf("Hola"), floatArrayOf(10f, 10f, 110f, 70f))), 120, 80, TargetLanguage.SPANISH)
        val page = checkNotNull(added) as ViewGroup
        shadowOf(Looper.getMainLooper()).idle()
        page.measure(View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY))
        page.layout(0, 0, 120, 80)
        pixelAt(page, 0, 0)
        tap(page, 60f, 40f)
        shadowOf(Looper.getMainLooper()).idle()
        val dispatcher: OnBackInvokedDispatcher = checkNotNull(page.findOnBackInvokedDispatcher())
        val posted: OnBackInvokedCallback = checkNotNull(ReflectionHelpers.callInstanceMethod(dispatcher, "getTopCallback"))

        overlay.dismissPage()
        shadowOf(Looper.getMainLooper()).idle()
        posted.onBackInvoked()

        assertFalse(overlay.isShowing)
    }

    /**
     * The floating button may lie over the card's close button, wherever the reader left it, so it is told to hide while a
     * card is up: from the tap until the card is closed or goes with its page (#726).
     */
    @Test
    fun `an open card reports itself shown until it is closed or its page is taken down`() {
        val app = RuntimeEnvironment.getApplication()
        val real = app.getSystemService(WindowManager::class.java)
        var added: View? = null
        val windows = object : WindowManager by real {
            override fun addView(view: View, params: ViewGroup.LayoutParams) = real.addView(view, params).also { added = view }
        }
        val shown = mutableListOf<Boolean>()
        val overlay = TranslationRenderOverlay(app, windows, { _, _ -> true }, onCardShown = { shown += it }) { null }
        overlay.show(listOf(TypesetBubble(1, "Hola", "OCR", 12f, listOf("Hola"), floatArrayOf(10f, 10f, 110f, 70f))), 120, 80, TargetLanguage.SPANISH)
        val page = checkNotNull(added) as ViewGroup
        shadowOf(Looper.getMainLooper()).idle()
        page.measure(View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY))
        page.layout(0, 0, 120, 80)
        pixelAt(page, 0, 0)

        tap(page, 60f, 40f)
        assertEquals(listOf(true), shown)
        views(page).first { it.contentDescription == "Close" }.performClick()
        assertEquals(listOf(true, false), shown)
        tap(page, 60f, 40f)
        overlay.dismissPage()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(true, false, true, false), shown)
    }

    /** A drawn Spanish page of one bubble, laid out at the size it was captured. */
    /** A press on the floating button closes the page under it before the gesture runs (#609). */
    @Test
    fun `dismissing the page removes a finished page`() {
        val windowManager = mock(WindowManager::class.java)
        val overlay = TranslationRenderOverlay(RuntimeEnvironment.getApplication(), windowManager, { _, _ -> true }) { null }
        overlay.show(listOf(TypesetBubble(1, "Hola", "OCR", 12f, listOf("Hola"), floatArrayOf(10f, 10f, 110f, 70f))), 120, 80, TargetLanguage.SPANISH)

        overlay.dismissPage()

        assertFalse(overlay.isShowing)
        verify(windowManager).removeView(any(View::class.java))
    }

    /** The button is dragged, or pressed to stop, while a page is still arriving: its preview is no page to close. */
    @Test
    fun `dismissing the page leaves a preview still arriving`() {
        val windowManager = mock(WindowManager::class.java)
        val overlay = TranslationRenderOverlay(RuntimeEnvironment.getApplication(), windowManager, { _, _ -> true }) { null }
        overlay.showOcrBubbles(listOf(OverlayBubbleState(1, OverlayBounds(10f, 10f, 110f, 70f), "OCR")), 120, 80)

        overlay.dismissPage()

        assertTrue(overlay.isShowing)
        verify(windowManager, never()).removeView(any(View::class.java))
    }

    /** Auto mode reads the screen around what a finished page paints, to tell when the page under it changes (#613). */
    @Test
    fun `a finished page paints its bubbles until it is cleared`() {
        finishedPage(mock(WindowManager::class.java))
        assertEquals(listOf(OverlayBounds(10f, 10f, 110f, 70f)), drawn.finishedPagePaint)

        drawn.dismissPage()

        assertEquals(null, drawn.finishedPagePaint)
    }

    @Test
    fun `an open bubble card hides more than the page's bubbles`() {
        val page = finishedPage(mock(WindowManager::class.java))

        tap(page, 60f, 40f)

        assertEquals(null, drawn.finishedPagePaint)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a bubble card shows furigana while learning mode is on`() {
        val dispatcher = UnconfinedTestDispatcher()
        val words = object : WordBreakdown {
            override suspend fun breakDown(text: String, source: SourceLanguage) = listOf(Word("日本", 0, 2, "にほん", "日本", emptyList()))
        }
        val learning = CardLearning({ true }, words, CoroutineScope(dispatcher), dispatcher)
        val page = finishedPage(mock(WindowManager::class.java), learning = learning, original = "日本")

        tap(page, 60f, 40f)

        val original = views(page).filterIsInstance<TextView>().first { it.text.toString() == "日本" }.text as Spanned
        assertEquals(listOf("にほん"), original.getSpans(0, original.length, FuriganaSpan::class.java).map { it.reading })
    }

    @Test
    fun `a card draws the actions the overlay was given, built-in or bound`() {
        val bound = object : CardAction by AddName {
            override fun label(resources: Resources, card: CardBubble) = "Bound action"
        }
        val page = finishedPage(mock(WindowManager::class.java), actions = cardActions(setOf(bound)))

        tap(page, 60f, 40f)

        val labels = views(page).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(labels.contains("Add a name from this bubble"))
        assertTrue(labels.contains("Bound action"))
    }

    @Test
    fun `a preview still arriving is no finished page`() {
        val overlay = TranslationRenderOverlay(RuntimeEnvironment.getApplication(), mock(WindowManager::class.java), { _, _ -> true }) { null }

        overlay.showOcrBubbles(listOf(OverlayBubbleState(1, OverlayBounds(10f, 10f, 110f, 70f), "OCR")), 120, 80)

        assertEquals(null, overlay.finishedPagePaint)
    }

    private fun finishedPage(
        windowManager: WindowManager,
        sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
        learning: CardLearning? = null,
        original: String = "OCR",
        actions: List<CardAction> = bubbleCardActions
    ): ViewGroup {
        val overlay = TranslationRenderOverlay(
            RuntimeEnvironment.getApplication(), windowManager, { term, rendering -> saved.add(term to rendering) }, learning, actions
        ) { null }
        drawn = overlay
        overlay.show(
            listOf(TypesetBubble(1, "Hola", original, 12f, listOf("Hola"), floatArrayOf(10f, 10f, 110f, 70f))),
            120,
            80,
            TargetLanguage.SPANISH,
            sourceLanguage
        )
        val viewCaptor = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager).addView(viewCaptor.capture(), any(WindowManager.LayoutParams::class.java))
        return (viewCaptor.value as ViewGroup).apply {
            measure(
                View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 120, 80)
            // Bubbles can be tapped only once a draw has placed them.
            pixelAt(this, 0, 0)
        }
    }

    /** Whether the window's latest layout params let it take input focus, and with it system Back. */
    private fun focusable(page: View, windowManager: WindowManager): Boolean =
        latestFlags(page, windowManager)?.let { it and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 } ?: false

    /** Whether the window's latest layout params let it take the keyboard. */
    private fun takesKeyboard(page: View, windowManager: WindowManager): Boolean =
        latestFlags(page, windowManager)?.let(WindowManager.LayoutParams::mayUseInputMethod) ?: false

    private fun latestFlags(page: View, windowManager: WindowManager): Int? {
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager, atLeast(0)).updateViewLayout(eq(page), params.capture())
        return params.allValues.lastOrNull()?.flags
    }

    private fun tap(page: View, x: Float, y: Float) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, x, y, 0)
            page.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private fun texts(page: View): List<String> = views(page).filterIsInstance<TextView>().map { it.text.toString() }

    private fun clickLabelled(page: View, label: String) {
        val text = views(page).first { it is TextView && it.text.toString() == label }
        generateSequence(text) { it.parent as? View }.first { it.isClickable }.performClick()
    }

    /** Draws the overlay into a fixed-size bitmap and returns the pixel used to check its bubble background. */
    private fun pixelAt(view: View, x: Int, y: Int): Int {
        val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap.getPixel(x, y)
    }
}
