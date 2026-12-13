package com.yomu.app.overlay

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FloatingButtonOverlayTest {
    private val windowManager = mock(WindowManager::class.java)
    private val overlay = FloatingButtonOverlay(RuntimeEnvironment.getApplication(), windowManager)

    /** Windows of one type stack in the order they are added, so the layer must go in first to leave the button usable. */
    @Test
    fun touchLayerCoversTheScreenUnderTheButton() {
        val button = overlay.show(0, 0, onTap = {}, onDragEnd = { _, _ -> })

        val (layer, layerParams) = addedWindows()[0]
        assertSame(button, addedWindows()[2].first)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, layerParams.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, layerParams.height)
        assertEquals(View.GONE, layer.visibility)
    }

    @Test
    fun blockedTouchLayerSwallowsTouchesAndReportsTheirRelease() {
        overlay.show(0, 0, onTap = {}, onDragEnd = { _, _ -> })
        val layer = addedWindows()[0].first
        var releases = 0

        overlay.blockTouchesBelow { releases++ }
        assertEquals(View.VISIBLE, layer.visibility)
        assertTrue(layer.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN)))
        assertTrue(layer.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE)))
        assertEquals(0, releases)
        assertTrue(layer.dispatchTouchEvent(touch(MotionEvent.ACTION_UP)))
        assertEquals(1, releases)

        overlay.unblockTouchesBelow()
        assertEquals(View.GONE, layer.visibility)
    }

    /** The reading panel must close on touch-down, a frame or more before a tap starts a capture that could still show it. */
    @Test
    fun pressReportsTouchDownBeforeTheGestureEnds() {
        var presses = 0
        var taps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onPress = { presses++ })

        button.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN))
        assertEquals(1, presses)
        assertEquals(0, taps)
    }

    /** TalkBack sends the button a click, never raw touches, so the hold that opens the panel needs an action of its own (#608). */
    @Test
    fun aLongClickFromAnAccessibilityServiceReportsTheLongPress() {
        var longPresses = 0
        val button = overlay.show(0, 0, onTap = {}, onDragEnd = { _, _ -> }, onLongPress = { longPresses++ })

        assertTrue(button.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null))

        assertEquals(1, longPresses)
    }

    /** Under TalkBack a double-tap is a click, so the edit it opens is offered as a named action while a box is kept (#608). */
    @Test
    fun adjustTheBoxIsAnAccessibilityActionOnlyWhileADoubleTapIsAwaited() {
        var awaiting = true
        var taps = 0
        var doubleTaps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onDoubleTap = { doubleTaps++ }, awaitsDoubleTap = { awaiting })

        val adjust = button.createAccessibilityNodeInfo().actionList.single { it.label == "Adjust the box" }
        assertTrue(button.performAccessibilityAction(adjust.id, null))
        assertEquals(1, doubleTaps)
        assertEquals(0, taps)

        awaiting = false
        assertTrue(button.createAccessibilityNodeInfo().actionList.none { it.label == "Adjust the box" })
        assertFalse(button.performAccessibilityAction(adjust.id, null))
        assertEquals(1, doubleTaps)
    }

    /** While a box is kept, a double-tap opens it for an edit (#605) and must not also start a page. */
    @Test
    fun twoTapsWhileADoubleTapIsAwaitedReportOnlyTheDoubleTap() {
        var taps = 0
        var doubleTaps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onDoubleTap = { doubleTaps++ }, awaitsDoubleTap = { true })

        button.tap()
        button.tap()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertEquals(1, doubleTaps)
        assertEquals(0, taps)
    }

    /** Only while a double-tap means something does a tap wait for a second one; otherwise a page starts at once. */
    @Test
    fun oneTapIsReportedAtOnceOrOnceTheDoubleTapTimeIsUp() {
        var awaiting = false
        var taps = 0
        var doubleTaps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onDoubleTap = { doubleTaps++ }, awaitsDoubleTap = { awaiting })

        button.tap()
        assertEquals(1, taps)

        awaiting = true
        button.tap()
        assertEquals(1, taps)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getDoubleTapTimeout().toLong()))
        assertEquals(2, taps)
        assertEquals(0, doubleTaps)
    }

    /**
     * A double-tap is timed from the first lift to the second press, as Android's own is, so a second press that lifts
     * late is still one; timed to the lift, the first tap would start a page that the second then cancels.
     */
    @Test
    fun aSecondPressThatLiftsAfterTheDoubleTapTimeIsStillADoubleTap() {
        var taps = 0
        var doubleTaps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onDoubleTap = { doubleTaps++ }, awaitsDoubleTap = { true })

        button.tap()
        button.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getDoubleTapTimeout() + 100L))
        button.dispatchTouchEvent(touch(MotionEvent.ACTION_UP))

        assertEquals(1, doubleTaps)
        assertEquals(0, taps)
    }

    /** A tap and then a drag of the button is a tap and a move, not a double-tap. */
    @Test
    fun aTapFollowedByADragIsStillATap() {
        var taps = 0
        var drags = 0
        var doubleTaps = 0
        val button = overlay.show(0, 200, onTap = { taps++ }, onDragEnd = { _, _ -> drags++ }, onDoubleTap = { doubleTaps++ }, awaitsDoubleTap = { true })

        button.tap()
        button.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN))
        button.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, y = 500f))
        button.dispatchTouchEvent(touch(MotionEvent.ACTION_UP, y = 500f))

        assertEquals(1, taps)
        assertEquals(1, drags)
        assertEquals(0, doubleTaps)
    }

    /**
     * A tap held back asked for what a tap meant when it landed. Auto mode can start a page in the double-tap time, and
     * the same tap, landing then, would stop that page instead.
     */
    @Test
    fun aHeldTapIsDroppedOnceADoubleTapNoLongerMeansAnything() {
        var awaiting = true
        var taps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onDoubleTap = {}, awaitsDoubleTap = { awaiting })

        button.tap()
        awaiting = false
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertEquals(0, taps)
    }

    /** Reading stopped in the double-tap time must not start a page on a button that is gone. */
    @Test
    fun removingTheButtonDropsAHeldTap() {
        var taps = 0
        val button = overlay.show(0, 0, onTap = { taps++ }, onDragEnd = { _, _ -> }, onDoubleTap = {}, awaitsDoubleTap = { true })

        button.tap()
        overlay.remove()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

        assertEquals(0, taps)
    }

    /** The capsule goes in under the button, so the button stays the stop target, and lets every touch through (#552). */
    @Test
    fun progressCapsuleWaitsHiddenUnderTheButtonAndTakesNoTouches() {
        overlay.show(0, 0, onTap = {}, onDragEnd = { _, _ -> })

        val (capsule, capsuleParams) = addedWindows()[1]
        assertEquals(View.GONE, capsule.visibility)
        assertTrue(capsuleParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
    }

    @Test
    fun progressShowsBesideTheButtonAndIsAnnouncedPolitely() {
        overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        val (capsule, capsuleParams) = addedWindows()[1]
        val buttonParams = addedWindows()[2].second

        overlay.showProgress("Reading Japanese text", step = 2)

        assertEquals(View.VISIBLE, capsule.visibility)
        assertEquals("Reading Japanese text. Step 2 of 3", capsule.contentDescription)
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, capsule.accessibilityLiveRegion)
        assertEquals(buttonParams.x, capsuleParams.x)
        assertEquals(buttonParams.y, capsuleParams.y)
        assertTrue(capsuleParams.width > buttonParams.width)
    }

    /** 320 px wide here: a button at the right edge has its room on the left, so the text must keep clear of the right end. */
    @Test
    fun capsuleGrowsLeftFromAButtonAtTheRightEdge() {
        overlay.show(1000, 200, onTap = {}, onDragEnd = { _, _ -> })
        val (capsule, capsuleParams) = addedWindows()[1]
        val buttonParams = addedWindows()[2].second

        overlay.showProgress("Translating", step = 3)

        assertEquals(buttonParams.x + buttonParams.width, capsuleParams.x + capsuleParams.width)
        assertTrue(capsuleParams.x < buttonParams.x)
        assertTrue((capsule as ProgressCapsuleView).buttonAtRight)
    }

    /** A right-to-left locale counts both windows' x from the right edge, so the same numbers put the button on the left end. */
    @Test
    @Config(sdk = [28], qualifiers = "ar")
    fun capsuleReadsClearOfTheButtonInARightToLeftLocale() {
        overlay.show(1000, 200, onTap = {}, onDragEnd = { _, _ -> })
        val capsule = addedWindows()[1].first as ProgressCapsuleView

        overlay.showProgress("Translating", step = 3)

        assertFalse(capsule.buttonAtRight)
    }

    @Test
    fun aRepeatedStageIsNotLaidOutAgain() {
        overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        val capsule = addedWindows()[1].first

        overlay.showProgress("Reading Japanese text", step = 2)
        overlay.showProgress("Reading Japanese text", step = 2)
        overlay.showProgress("Translating", step = 3)

        verify(windowManager, times(2)).updateViewLayout(org.mockito.Mockito.eq(capsule), org.mockito.Mockito.any())
    }

    @Test
    fun hiddenProgressLeavesNoCapsule() {
        overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        overlay.showProgress("Translating", step = 3)

        overlay.hideProgress()

        assertEquals(View.GONE, addedWindows()[1].first.visibility)
    }

    @Test
    fun capsuleFollowsTheButtonWhileItIsDragged() {
        val button = overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        val capsuleParams = addedWindows()[1].second
        overlay.showProgress("Translating", step = 3)

        button.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN))
        button.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, y = 400f))

        assertEquals(addedWindows()[2].second.y, capsuleParams.y)
        assertEquals(300, capsuleParams.y)
    }

    @Test
    fun removingTheButtonRemovesItsCapsule() {
        overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        val capsule = addedWindows()[1].first

        overlay.remove()

        verify(windowManager).removeView(capsule)
    }

    /** A finished page's window is added after the button's and takes touches, so the button goes back above it (#609). */
    @Test
    fun bringingTheButtonToFrontAddsItsWindowAgainAboveTheRest() {
        val button = overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        val params = addedWindows()[2].second

        overlay.bringToFront()

        val order = inOrder(windowManager)
        order.verify(windowManager).removeViewImmediate(button)
        order.verify(windowManager).addView(button, params)
    }

    /** A bubble card's close button may lie under the button, so while a card is up it neither shows nor takes taps (#726). */
    @Test
    fun aHiddenButtonLetsTouchesThroughUntilShownAgain() {
        val button = overlay.show(0, 200, onTap = {}, onDragEnd = { _, _ -> })
        val params = addedWindows()[2].second

        overlay.setHidden(true)
        assertEquals(View.INVISIBLE, button.visibility)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        verify(windowManager).updateViewLayout(button, params)

        overlay.setHidden(false)
        assertEquals(View.VISIBLE, button.visibility)
        assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
    }

    private fun addedWindows(): List<Pair<View, WindowManager.LayoutParams>> {
        val views = ArgumentCaptor.forClass(View::class.java)
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager, times(3)).addView(views.capture(), params.capture())
        return views.allValues.zip(params.allValues)
    }

    private fun View.tap() {
        dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN))
        dispatchTouchEvent(touch(MotionEvent.ACTION_UP))
    }

    private fun touch(action: Int, y: Float = 300f): MotionEvent =
        SystemClock.uptimeMillis().let { MotionEvent.obtain(it, it, action, 200f, y, 0) }
}
