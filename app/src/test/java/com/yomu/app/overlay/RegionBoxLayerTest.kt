package com.yomu.app.overlay

import android.graphics.Insets
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RegionBoxLayerTest {
    private val windowManager = mock(WindowManager::class.java)
    private val layer = RegionBoxLayer(RuntimeEnvironment.getApplication(), windowManager)
    private val drawn = mutableListOf<Pair<PointF, PointF>>()
    private val edited = mutableListOf<RectF>()
    private var cancels = 0

    private fun shown(): Pair<View, WindowManager.LayoutParams> {
        layer.show(onDrawn = { start, end -> drawn += start to end }, onCancelled = { cancels++ })
        val view = ArgumentCaptor.forClass(View::class.java)
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager).addView(view.capture(), params.capture())
        return view.value to params.value
    }

    private fun View.touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        dispatchTouchEvent(MotionEvent.obtain(now, now, action, x, y, 0))
    }

    @Test
    fun `a drag reports where the finger went down and where it lifted`() {
        val (view, _) = shown()

        view.touch(MotionEvent.ACTION_DOWN, 100f, 200f)
        view.touch(MotionEvent.ACTION_MOVE, 250f, 300f)
        view.touch(MotionEvent.ACTION_MOVE, 400f, 600f)
        view.touch(MotionEvent.ACTION_UP, 400f, 600f)

        assertEquals(listOf(PointF(100f, 200f) to PointF(400f, 600f)), drawn)
        assertEquals(0, cancels)
    }

    @Test
    fun `a tap reports a drag that ends where it began`() {
        val (view, _) = shown()

        view.touch(MotionEvent.ACTION_DOWN, 100f, 200f)
        view.touch(MotionEvent.ACTION_UP, 100f, 200f)

        assertEquals(listOf(PointF(100f, 200f) to PointF(100f, 200f)), drawn)
    }

    @Test
    fun `a gesture the system cancels reports a cancel and no drag`() {
        val (view, _) = shown()

        view.touch(MotionEvent.ACTION_DOWN, 100f, 200f)
        view.touch(MotionEvent.ACTION_CANCEL, 300f, 400f)

        assertEquals(1, cancels)
        assertEquals(emptyList<Pair<PointF, PointF>>(), drawn)
    }

    /** It must take every touch, a drag that starts on the floating button included, but never the back key. */
    @Test
    fun `the layer covers the screen, takes touches and takes no focus`() {
        val (_, params) = shown()

        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.height)
        assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
    }

    /**
     * Gesture navigation takes a touch that starts on a side edge as Back (#581). Android lets a window keep at most
     * 200 dp of each edge from it, so the layer keeps the middle 200 dp: 600 px at xxhdpi.
     */
    @Test
    @Config(sdk = [34], qualifiers = "xxhdpi")
    fun `a drag can start on either side edge in the middle of the screen`() {
        val (view, _) = shown()

        view.layout(0, 0, 1080, 2400)

        assertEquals(listOf(Rect(0, 900, 1080, 1500)), view.systemGestureExclusionRects)
    }

    private fun View.laidOut(width: Int, height: Int) = apply {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun View.descendants(): List<View> =
        if (this is ViewGroup) (0 until childCount).map(::getChildAt).flatMap { listOf(it) + it.descendants() } else emptyList()

    private fun View.instruction(): View = descendants().first { it is RegionInstructionView }

    /** Each line of the instruction that shows, top to bottom, without its button. */
    private fun View.instructionLines(): List<String> = instruction().descendants()
        .filter { it is TextView && it !is Button && it.visibility == View.VISIBLE }
        .map { (it as TextView).text.toString() }

    private fun View.cancelButton(): Button = descendants().filterIsInstance<Button>().single()

    /** What the system takes of each edge: [bars] and [cutout] to draw on, [gestures] to start its own gestures from. */
    private fun View.withInsets(bars: Insets, gestures: Insets, cutout: Insets = Insets.NONE) = apply {
        dispatchApplyWindowInsets(
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.systemBars(), bars)
                .setInsets(WindowInsets.Type.systemGestures(), gestures)
                .setInsets(WindowInsets.Type.displayCutout(), cutout)
                .build()
        )
    }

    /** One instruction a line, and no line for cancelling: the button says that (#618). */
    @Test
    fun `the layer says what to do, a line for each thing`() {
        val (view, _) = shown()

        assertEquals(listOf("Drag a box over the text"), view.instructionLines())
    }

    /** Gesture navigation takes a drag from a side edge as Back, outside the part the layer keeps from it (#581). */
    @Test
    @Config(sdk = [34])
    fun `with gesture navigation the layer says to start away from the edge`() {
        val (view, _) = shown()

        view.withInsets(bars = Insets.of(0, 100, 0, 60), gestures = Insets.of(80, 100, 80, 60))

        assertEquals(listOf("Drag a box over the text", "Start away from the screen edge"), view.instructionLines())
    }

    @Test
    @Config(sdk = [34])
    fun `with navigation buttons the layer says nothing of the edge`() {
        val (view, _) = shown()

        view.withInsets(bars = Insets.of(0, 100, 0, 130), gestures = Insets.of(0, 100, 0, 130))

        assertEquals(listOf("Drag a box over the text"), view.instructionLines())
    }

    @Test
    fun `Cancel on the instruction reports a cancel and no drag`() {
        val (view, _) = shown()
        view.laidOut(1080, 2400)

        view.cancelButton().performClick()

        assertEquals(1, cancels)
        assertEquals(emptyList<Pair<PointF, PointF>>(), drawn)
    }

    /** The button keeps its touch, so the layer under it reports no drag that ends where it began. */
    @Test
    fun `a touch on Cancel is no drag`() {
        val (view, _) = shown()
        view.laidOut(1080, 2400)
        val cancel = view.cancelButton()
        val (x, y) = view.instruction().left + cancel.left + cancel.width / 2f to view.instruction().top + cancel.top + cancel.height / 2f

        view.touch(MotionEvent.ACTION_DOWN, x, y)
        view.touch(MotionEvent.ACTION_UP, x, y)

        assertEquals(emptyList<Pair<PointF, PointF>>(), drawn)
    }

    /** 48 dp a side is 144 px at xxhdpi. */
    @Test
    @Config(qualifiers = "xxhdpi")
    fun `Cancel is a labelled button a finger can hit`() {
        val (view, _) = shown()
        view.laidOut(1080, 2400)

        val cancel = view.cancelButton()

        assertEquals("Cancel", cancel.text.toString())
        assertEquals("Cancel translating part of the screen", cancel.contentDescription)
        assertTrue(cancel.width >= 144 && cancel.height >= 144)
    }

    /** At mdpi the capsule keeps 16 px from what the system takes. */
    @Test
    @Config(sdk = [34])
    fun `upright, the instruction sits under the status bar and above the gesture area`() {
        val (view, _) = shown()

        view.withInsets(bars = Insets.of(0, 100, 0, 60), gestures = Insets.of(80, 100, 80, 60)).laidOut(1080, 2400)

        val instruction = view.instruction()
        assertEquals(116, instruction.top)
        assertEquals("centred", 1080f, (instruction.left + instruction.right).toFloat(), 1f)
        assertTrue(instruction.left >= 96 && instruction.bottom <= 2400 - 76)
    }

    @Test
    @Config(sdk = [34])
    fun `sideways, the instruction keeps clear of the cutout and the navigation bar`() {
        val (view, _) = shown()

        view.withInsets(bars = Insets.of(0, 60, 130, 0), gestures = Insets.of(0, 60, 130, 0), cutout = Insets.of(120, 0, 0, 0))
            .laidOut(2400, 1080)

        val instruction = view.instruction()
        assertEquals(76, instruction.top)
        assertEquals("centred in what is left", 120f + 2400 - 130, (instruction.left + instruction.right).toFloat(), 1f)
        assertTrue(instruction.left >= 136 && instruction.right <= 2400 - 146)
    }

    /** The capsule would cover what the reader is boxing. */
    @Test
    fun `the instruction gets out of the way while a box is dragged`() {
        val (view, _) = shown()
        view.laidOut(1080, 2400)

        view.touch(MotionEvent.ACTION_DOWN, 100f, 600f)
        view.touch(MotionEvent.ACTION_MOVE, 250f, 900f)

        assertEquals(View.INVISIBLE, view.instruction().visibility)
    }

    /** A drag may start anywhere, the capsule's own paper included; only its button keeps a touch. */
    @Test
    fun `a drag that starts on the instruction's paper is still a drag`() {
        val (view, _) = shown()
        view.laidOut(1080, 2400)
        val instruction = view.instruction()

        view.touch(MotionEvent.ACTION_DOWN, instruction.left + 4f, instruction.top + 4f)
        view.touch(MotionEvent.ACTION_MOVE, 400f, 600f)
        view.touch(MotionEvent.ACTION_UP, 400f, 600f)

        assertEquals(listOf(PointF(instruction.left + 4f, instruction.top + 4f) to PointF(400f, 600f)), drawn)
    }

    private fun editing(box: RectF): View {
        layer.edit(box, onEdited = { edited += it }, onCancelled = { cancels++ })
        val view = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager).addView(view.capture(), any(WindowManager.LayoutParams::class.java))
        return view.value.apply {
            measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            layout(0, 0, 1080, 2400)
        }
    }

    /** A kept box is moved and resized on the layer (#605); a tap outside it hands back where the reader left it. */
    @Test
    fun `an edit reports the box where a tap outside left it`() {
        val view = editing(RectF(200f, 600f, 700f, 1100f))

        view.touch(MotionEvent.ACTION_DOWN, 450f, 850f)
        view.touch(MotionEvent.ACTION_MOVE, 500f, 780f)
        view.touch(MotionEvent.ACTION_MOVE, 550f, 700f)
        view.touch(MotionEvent.ACTION_UP, 550f, 700f)
        assertEquals(emptyList<RectF>(), edited)
        view.touch(MotionEvent.ACTION_DOWN, 900f, 300f)
        view.touch(MotionEvent.ACTION_UP, 900f, 300f)

        assertEquals(listOf(RectF(300f, 450f, 800f, 950f)), edited)
        assertEquals(0, cancels)
    }

    @Test
    fun `a gesture the system cancels during an edit reports a cancel and no box`() {
        val view = editing(RectF(200f, 600f, 700f, 1100f))

        view.touch(MotionEvent.ACTION_DOWN, 450f, 850f)
        view.touch(MotionEvent.ACTION_CANCEL, 550f, 700f)

        assertEquals(1, cancels)
        assertEquals(emptyList<RectF>(), edited)
    }

    /**
     * A box against a side edge has its handles where gesture navigation starts Back (#581). Android keeps at most 200 dp
     * of each edge for a window, so the layer keeps each handle's 48 dp square, two to an edge, and the middle 104 dp
     * left over: 144 px and 312 px at xxhdpi.
     */
    @Test
    @Config(sdk = [34], qualifiers = "xxhdpi")
    fun `a handle against a side edge can be dragged without going Back`() {
        val view = editing(RectF(0f, 300f, 600f, 2100f))

        assertEquals(
            listOf(
                Rect(0, 228, 72, 372), Rect(528, 228, 672, 372), Rect(0, 2028, 72, 2172), Rect(528, 2028, 672, 2172),
                Rect(0, 1044, 1080, 1356)
            ),
            view.systemGestureExclusionRects
        )
    }

    /** An edit ends on a tap outside the box and has nothing to cancel, so it shows no button. */
    @Test
    fun `the edit layer says what to do, a line for each thing`() {
        val view = editing(RectF(200f, 600f, 700f, 1100f))

        assertEquals(listOf("Drag the box to move it", "Drag a corner to resize it", "Tap outside to finish"), view.instructionLines())
        assertEquals(emptyList<Button>(), view.descendants().filterIsInstance<Button>())
    }

    @Test
    fun `the edit instruction gets out of the way while the box is dragged, then comes back`() {
        val view = editing(RectF(200f, 600f, 700f, 1100f))

        view.touch(MotionEvent.ACTION_DOWN, 450f, 850f)
        view.touch(MotionEvent.ACTION_MOVE, 500f, 780f)
        assertEquals(View.INVISIBLE, view.instruction().visibility)
        view.touch(MotionEvent.ACTION_UP, 500f, 780f)

        assertEquals(View.VISIBLE, view.instruction().visibility)
    }

    @Test
    fun `the layer is showing until it is removed`() {
        val (view, _) = shown()
        assertTrue(layer.isShowing)

        layer.remove()

        assertFalse(layer.isShowing)
        verify(windowManager).removeView(view)
        layer.remove()
        verify(windowManager).removeView(any(View::class.java))
    }
}
