package com.yomu.app.service

import com.yomu.app.overlay.OverlayBounds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Frames are a 108 × 240 phone screen showing a manga page fitted to its width, with black bars above and below,
 * as a gallery or reader app shows one; the measured shares come from real pages framed the same way.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoModeTest {

    private class Frame(val name: String, val pixels: IntArray, val fingerprint: PageFingerprint)

    private val scope = TestScope()
    private var screen = frame("page 1", page(1))
    private var bare = true
    /** The bubbles of the finished page Yomu has drawn, or null while none is drawn. */
    private var drawnBubbles: List<OverlayBounds>? = null
    private var cleared = 0
    private var fingerprints = 0
    /** What auto mode last asked of the drawn page: true to set it aside, false to put it back; null if neither. */
    private var setAside: Boolean? = null
    private val translated = mutableListOf<String>()
    private val autoMode = AutoMode(
        scope = scope,
        screenIsBare = { bare },
        fingerprint = { fingerprints++; screen.fingerprint },
        translate = { translated += screen.name },
        underDrawnPage = { drawnBubbles?.let { PageFingerprint.of(screen.pixels, WIDTH, HEIGHT, listOf(STATUS_BAR) + it) } },
        clearDrawnPage = { cleared++ },
        setAsideDrawnPage = { setAside = it }
    ).apply { on = true }

    @Test
    fun `a new page is translated once the screen has been still for half a second`() {
        autoMode.onFrame()

        scope.advanceTimeBy(499)
        assertEquals(emptyList<String>(), translated)
        scope.advanceTimeBy(2)
        assertEquals(listOf("page 1"), translated)
    }

    @Test
    fun `nothing is translated while the screen keeps drawing frames`() {
        repeat(20) {
            autoMode.onFrame()
            scope.advanceTimeBy(100)
        }

        assertEquals(emptyList<String>(), translated)
    }

    /** Clearing a drawn page or cancelling one redraws the screen, and the page under it is the one just started. */
    @Test
    fun `the page auto mode last started is not translated again`() {
        settle()

        settle()

        assertEquals(listOf("page 1"), translated)
    }

    /** A gallery's toolbars changed 19% of the cells over real pages, a page turn 58–65%. */
    @Test
    fun `a toolbar shown over the page is not a new page`() {
        settle()

        settle(frame("page 1 with toolbars", withToolbars(page(1))))

        assertEquals(listOf("page 1"), translated)
    }

    @Test
    fun `a page counter fading out is not a new page`() {
        settle(frame("page 1 with counter", withCounter(page(1))))

        settle(frame("page 1", page(1)))

        assertEquals(listOf("page 1 with counter"), translated)
    }

    @Test
    fun `a turned page is translated`() {
        settle()

        settle(frame("page 2", page(2)))

        assertEquals(listOf("page 1", "page 2"), translated)
    }

    @Test
    fun `nothing is translated while auto mode is off`() {
        autoMode.on = false

        settle()

        assertEquals(emptyList<String>(), translated)
    }

    /** A drawn page, the reading panel or a running page covers the screen, so a frame then shows Yomu's own drawing. */
    @Test
    fun `nothing is translated while Yomu covers the screen`() {
        bare = false

        settle()

        assertEquals(emptyList<String>(), translated)
    }

    /** A volume-key page turn, or a swipe through a page still translating, changes the page with no touch on the drawn one (#613). */
    @Test
    fun `a drawn page is cleared once the screen under it settles on another page`() {
        settle()
        draw(BUBBLES)

        settle(frame("page 2", withBubbles(page(2))))

        assertEquals(1, cleared)
        assertEquals(null, setAside)
        assertEquals(listOf("page 1"), translated)
    }

    @Test
    fun `a drawn page stays over the page it translates`() {
        settle()
        draw(BUBBLES)

        settle(frame("page 1 translated", withBubbles(page(1))))

        assertEquals(0, cleared)
    }

    /** A kept box can be all bubble, which leaves no cell to tell the page under it by. */
    @Test
    fun `a drawn page that hides the whole screen stays`() {
        settle()
        draw(listOf(OverlayBounds(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat())))

        settle(frame("covered", IntArray(WIDTH * HEIGHT) { gray(255) }))

        assertEquals(0, cleared)
    }

    /**
     * Back passed through to the app, or any change with no touch on the drawn page,
     * must not leave old bubbles over the new page (#651).
     */
    @Test
    fun `a drawn page is set aside while auto mode is off once the screen under it settles on another page`() {
        autoMode.on = false
        autoMode.started(screen.fingerprint)
        draw(BUBBLES)

        settle(frame("page 2", withBubbles(page(2))))

        assertEquals(true, setAside)
        assertEquals(0, cleared)
    }

    /** The notification shade, or a carousel that changes and pauses, covers the page only for a while. */
    @Test
    fun `a page set aside comes back once the screen settles on its own page again while auto mode is off`() {
        autoMode.on = false
        autoMode.started(screen.fingerprint)
        draw(BUBBLES)
        settle(frame("shade", IntArray(WIDTH * HEIGHT) { gray(40) }))

        settle(frame("page 1 again", page(1)))

        assertEquals(false, setAside)
        assertEquals(0, cleared)
    }

    @Test
    fun `a page set aside comes back over its own page after auto mode goes on`() {
        autoMode.on = false
        autoMode.started(screen.fingerprint)
        draw(BUBBLES)
        settle(frame("page 2", withBubbles(page(2))))

        autoMode.on = true
        settle(frame("page 1 again", page(1)))

        assertEquals(false, setAside)
        assertEquals(0, cleared)
    }

    @Test
    fun `nothing is translated after a page is set aside while auto mode is off`() {
        autoMode.on = false
        autoMode.started(screen.fingerprint)
        draw(BUBBLES)
        settle(frame("page 2", withBubbles(page(2))))

        bare = true
        drawnBubbles = null
        settle(frame("page 2", page(2)))

        assertEquals(emptyList<String>(), translated)
    }

    @Test
    fun `a drawn page stays over the page it translates while auto mode is off`() {
        autoMode.on = false
        autoMode.started(screen.fingerprint)
        draw(BUBBLES)

        settle(frame("page 1 translated", withBubbles(page(1))))

        assertEquals(false, setAside)
        assertEquals(0, cleared)
    }

    /** With auto mode off, a screen with nothing of Yomu's drawn on it is never read. */
    @Test
    fun `a bare screen is not read while auto mode is off`() {
        autoMode.on = false

        settle(frame("page 2", page(2)))

        assertEquals(0, fingerprints)
    }

    @Test
    fun `a page the reader tapped is not translated again`() {
        autoMode.started(screen.fingerprint)

        settle()

        assertEquals(emptyList<String>(), translated)
    }

    /** The switch is in the reading panel, and closing the panel redraws the page under it. */
    @Test
    fun `switching auto mode on translates the page in front of the reader`() {
        autoMode.on = false
        settle()

        autoMode.on = true
        settle()

        assertEquals(listOf("page 1"), translated)
    }

    /** Has the screen draw [frame] and then stay still long enough to settle. */
    private fun settle(frame: Frame = screen) {
        screen = frame
        autoMode.onFrame()
        scope.advanceTimeBy(501)
    }

    /** Has Yomu draw a finished page whose bubbles cover [bubbles]. */
    private fun draw(bubbles: List<OverlayBounds>) {
        bare = false
        drawnBubbles = bubbles
    }

    /** The translated bubbles Yomu draws, white over the art. */
    private fun withBubbles(pixels: IntArray): IntArray = pixels.copyOf().also { frame ->
        for (bubble in BUBBLES) {
            for (y in bubble.top.toInt() until bubble.bottom.toInt()) for (x in bubble.left.toInt() until bubble.right.toInt()) frame[y * WIDTH + x] = gray(255)
        }
    }

    private fun frame(name: String, pixels: IntArray) = Frame(name, pixels, PageFingerprint.of(pixels, WIDTH, HEIGHT, listOf(STATUS_BAR)))

    /** Page [number]'s art fills rows [ART_TOP] to [ART_BOTTOM]; each page has its own texture there. */
    private fun page(number: Int): IntArray = IntArray(WIDTH * HEIGHT) { index ->
        val x = index % WIDTH
        val y = index / WIDTH
        gray(if (y in ART_TOP until ART_BOTTOM) (x * (3 + number) + y * (5 + 2 * number) + number * 37) % 200 else 0)
    }

    /** A dark bar under the status bar and a taller one at the bottom, as a gallery shows over the black around a page. */
    private fun withToolbars(pixels: IntArray): IntArray = pixels.copyOf().also { frame ->
        for (y in (6 until 22) + (214 until HEIGHT)) for (x in 0 until WIDTH) frame[y * WIDTH + x] = gray(32)
    }

    /** A reader app's "12 / 40" pill near the bottom edge. */
    private fun withCounter(pixels: IntArray): IntArray = pixels.copyOf().also { frame ->
        for (y in 220 until 227) for (x in 45 until 63) frame[y * WIDTH + x] = gray(90)
    }

    /** Encodes a grayscale level as an opaque ARGB pixel. */
    private fun gray(level: Int): Int = (0xFF shl 24) or (level shl 16) or (level shl 8) or level

    private companion object {
        const val WIDTH = 108
        const val HEIGHT = 240
        const val ART_TOP = 45
        const val ART_BOTTOM = 196
        val STATUS_BAR = OverlayBounds(0f, 0f, WIDTH.toFloat(), 6f)
        val BUBBLES = listOf(OverlayBounds(10f, 55f, 40f, 95f), OverlayBounds(60f, 120f, 100f, 180f))
    }
}
