package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import android.graphics.Color
import com.yomu.ml.OnnxRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DbLineDetectorTest {

    private fun probMapWithRects(
        width: Int,
        height: Int,
        rects: List<RectProb>
    ): FloatArray {
        val map = FloatArray(width * height)
        for (rect in rects) {
            for (y in rect.y0..rect.y1) {
                for (x in rect.x0..rect.x1) {
                    map[y * width + x] = rect.prob
                }
            }
        }
        return map
    }

    private data class RectProb(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val prob: Float = 0.9f)

    @Test
    fun `dbTargetSize upscales tiny crops to at least 128 on the short side and aligns to stride 32`() {
        val (rw, rh) = dbTargetSize(origWidth = 40, origHeight = 20, pad = 12)

        assertEquals(0, rw % 32)
        assertEquals(0, rh % 32)
        assertEquals(192, rw)
        assertEquals(128, rh)
    }

    @Test
    fun `dbTargetSize caps oversized crops at 960 on the long side and keeps stride 32`() {
        val (rw, rh) = dbTargetSize(origWidth = 1200, origHeight = 400, pad = 12)

        assertEquals(0, rw % 32)
        assertEquals(0, rh % 32)
        assertEquals(960, rw)
        assertEquals(320, rh)
    }

    @Test
    fun `dbTargetSize enforces a minimum of 32 on extreme aspect ratios`() {
        val (rw, rh) = dbTargetSize(origWidth = 1000, origHeight = 4, pad = 12)

        assertEquals(960, rw)
        assertEquals(32, rh)
    }

    @Test
    fun `prepareDbInput edge-replicates padding and normalizes BGR channels in CHW order`() {
        // 104x104 + 12px pad on each side = 128x128 exact (no resize distortion).
        val width = 104
        val height = 104
        val topLeftColor = Color.rgb(200, 100, 50)
        val bottomRightColor = Color.rgb(10, 20, 30)
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            if (x == 0 && y == 0) topLeftColor else bottomRightColor
        }

        val input = prepareDbInput(pixels, width, height, pad = 12)

        assertEquals(128, input.width)
        assertEquals(128, input.height)
        val plane = 128 * 128
        assertEquals(3 * plane, input.tensor.size)

        // Corner (0, 0) in padded image replicates source pixel (0, 0) = RGB(200, 100, 50) -> BGR(50, 100, 200).
        assertEquals((50f / 255f - 0.485f) / 0.229f, input.tensor[0], 1e-4f)
        assertEquals((100f / 255f - 0.456f) / 0.224f, input.tensor[plane], 1e-4f)
        assertEquals((200f / 255f - 0.406f) / 0.225f, input.tensor[2 * plane], 1e-4f)

        // Bottom-right padded corner (127, 127) replicates source pixel (103, 103) = RGB(10, 20, 30) -> BGR(30, 20, 10).
        val last = plane - 1
        assertEquals((30f / 255f - 0.485f) / 0.229f, input.tensor[last], 1e-4f)
        assertEquals((20f / 255f - 0.456f) / 0.224f, input.tensor[plane + last], 1e-4f)
        assertEquals((10f / 255f - 0.406f) / 0.225f, input.tensor[2 * plane + last], 1e-4f)
    }

    @Test
    fun `extractLines sorts horizontal lines top-to-bottom and row fragments left-to-right`() {
        val map = probMapWithRects(
            width = 160,
            height = 160,
            rects = listOf(
                // Bottom row
                RectProb(x0 = 20, y0 = 110, x1 = 130, y1 = 122),
                // Top row right fragment (slightly offset vertically, still within 0.55 * height)
                RectProb(x0 = 90, y0 = 22, x1 = 140, y1 = 34),
                // Top row left fragment
                RectProb(x0 = 15, y0 = 20, x1 = 65, y1 = 32),
                // Middle row
                RectProb(x0 = 25, y0 = 65, x1 = 125, y1 = 77)
            )
        )

        val lines = extractLines(map, mapWidth = 160, mapHeight = 160, origWidth = 160, origHeight = 160, pad = 0)

        assertEquals(4, lines.size)
        assertTrue(lines.none { it.vertical })
        // Row 1: left fragment before right fragment
        assertTrue(lines[0].left < lines[1].left)
        assertTrue(lines[0].top < lines[2].top)
        assertTrue(lines[1].top < lines[2].top)
        // Row 2 above row 3
        assertTrue(lines[2].top < lines[3].top)
    }

    @Test
    fun `extractLines sorts vertical Traditional Chinese columns right-to-left and flags tall boxes`() {
        val map = probMapWithRects(
            width = 160,
            height = 160,
            rects = listOf(
                // Left column (read last)
                RectProb(x0 = 20, y0 = 20, x1 = 32, y1 = 130),
                // Right column (read first)
                RectProb(x0 = 120, y0 = 20, x1 = 132, y1 = 130),
                // Middle column (read second)
                RectProb(x0 = 70, y0 = 20, x1 = 82, y1 = 130)
            )
        )

        val lines = extractLines(map, mapWidth = 160, mapHeight = 160, origWidth = 160, origHeight = 160, pad = 0)

        assertEquals(3, lines.size)
        assertTrue(lines.all { it.vertical })
        assertTrue(lines[0].left > lines[1].left)
        assertTrue(lines[1].left > lines[2].left)
    }

    @Test
    fun `extractLines leaves roughly square boxes unrotated inside a vertical bubble`() {
        val map = probMapWithRects(
            width = 160,
            height = 160,
            rects = listOf(
                RectProb(x0 = 120, y0 = 20, x1 = 132, y1 = 130),
                RectProb(x0 = 70, y0 = 20, x1 = 82, y1 = 130),
                // Roughly square 1-char box on the left
                RectProb(x0 = 20, y0 = 20, x1 = 34, y1 = 34)
            )
        )

        val lines = extractLines(map, mapWidth = 160, mapHeight = 160, origWidth = 160, origHeight = 160, pad = 0)

        assertEquals(3, lines.size)
        assertTrue(lines[0].vertical)
        assertTrue(lines[1].vertical)
        assertFalse(lines[2].vertical)
    }

    @Test
    fun `extractLines rejects low-probability regions and tiny noise speckles`() {
        val map = probMapWithRects(
            width = 128,
            height = 128,
            rects = listOf(
                // Mean probability 0.35 < 0.4 -> rejected
                RectProb(x0 = 10, y0 = 10, x1 = 80, y1 = 22, prob = 0.35f),
                // Tiny 3-pixel noise -> area < 4 -> rejected
                RectProb(x0 = 10, y0 = 40, x1 = 12, y1 = 40, prob = 0.95f),
                // Valid line
                RectProb(x0 = 20, y0 = 70, x1 = 100, y1 = 82, prob = 0.85f)
            )
        )

        val lines = extractLines(map, mapWidth = 128, mapHeight = 128, origWidth = 128, origHeight = 128, pad = 0)

        assertEquals(1, lines.size)
        assertTrue(lines[0].top in 60..70)
    }

    @Test
    fun `extractLines falls back to full crop when probability map is empty`() {
        val horizontal = extractLines(
            probMap = FloatArray(128 * 128),
            mapWidth = 128,
            mapHeight = 128,
            origWidth = 200,
            origHeight = 80
        )
        assertEquals(listOf(DetectedLine(0, 0, 200, 80, vertical = false)), horizontal)

        val vertical = extractLines(
            probMap = FloatArray(128 * 128),
            mapWidth = 128,
            mapHeight = 128,
            origWidth = 60,
            origHeight = 180
        )
        assertEquals(listOf(DetectedLine(0, 0, 60, 180, vertical = true)), vertical)
    }

    @Test
    fun `extractLines expands boxes with unclip ratio and clamps to crop bounds`() {
        // Component at x=0..19, y=0..9 (20x10): dist = 200 * 1.4 / 60 = 4.667 -> expands past 0 and must clamp to 0.
        val map = probMapWithRects(
            width = 100,
            height = 100,
            rects = listOf(
                RectProb(x0 = 0, y0 = 0, x1 = 19, y1 = 9, prob = 0.9f),
                RectProb(x0 = 80, y0 = 90, x1 = 99, y1 = 99, prob = 0.9f)
            )
        )

        val lines = extractLines(map, mapWidth = 100, mapHeight = 100, origWidth = 100, origHeight = 100, pad = 0)

        assertEquals(2, lines.size)
        // Top-left box: left/top clamped to 0, right = round(20 + 4.667) = 25, bottom = round(10 + 4.667) = 15
        assertEquals(DetectedLine(0, 0, 25, 15, vertical = false), lines[0])
        // Bottom-right box: left = round(80 - 4.667) = 75, top = round(90 - 4.667) = 85, right/bottom clamped to 100
        assertEquals(DetectedLine(75, 85, 100, 100, vertical = false), lines[1])
    }

    @Test
    fun `extractLines caps connected components at 100`() {
        val rects = buildList {
            for (row in 0 until 12) {
                for (col in 0 until 10) {
                    val x0 = col * 12 + 1
                    val y0 = row * 12 + 1
                    add(RectProb(x0 = x0, y0 = y0, x1 = x0 + 5, y1 = y0 + 5, prob = 0.9f))
                }
            }
        }
        val map = probMapWithRects(width = 128, height = 160, rects = rects)

        val lines = extractLines(map, mapWidth = 128, mapHeight = 160, origWidth = 128, origHeight = 160, pad = 0)

        assertEquals(100, lines.size)
    }

    @Test
    fun `detectLines loads model, invokes OnnxRuntime with x input tensor, and releases cleanly`() {
        val loaded = mutableSetOf<String>()
        val released = mutableListOf<String>()
        var capturedInputName: String? = null
        var capturedShape: LongArray? = null

        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    val path = invocation.getArgument<String>(0)
                    loaded += path
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "releaseModel" -> {
                    val path = invocation.getArgument<String>(0)
                    loaded -= path
                    released += path
                    null
                }
                "runFloatTensor" -> {
                    capturedInputName = invocation.getArgument(1)
                    capturedShape = invocation.getArgument(3)
                    val shape = checkNotNull(capturedShape)
                    val h = shape[2].toInt()
                    val w = shape[3].toInt()
                    val map = probMapWithRects(
                        width = w,
                        height = h,
                        rects = listOf(
                            RectProb(x0 = 20, y0 = 24, x1 = w - 21, y1 = 36),
                            RectProb(x0 = 20, y0 = 76, x1 = w - 21, y1 = 88)
                        )
                    )
                    OnnxRuntime.TensorResult(map, longArrayOf(1L, 1L, h.toLong(), w.toLong()))
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

        val detector = DbLineDetector(runtime)
        assertTrue(detector.load("det.onnx"))
        assertTrue(detector.isLoaded())

        val bitmap = Bitmap.createBitmap(104, 104, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val lines = detector.detectLines(bitmap)

        assertEquals("x", capturedInputName)
        assertEquals(listOf(1L, 3L, 128L, 128L), checkNotNull(capturedShape).toList())
        assertEquals(2, lines.size)
        assertTrue(lines[0].top < lines[1].top)

        detector.release()
        assertFalse(detector.isLoaded())
        assertEquals(listOf("det.onnx"), released)
        // After release, detectLines falls back to full crop cleanly.
        assertEquals(listOf(DetectedLine(0, 0, 104, 104, vertical = false)), detector.detectLines(bitmap))
    }

    @Test
    fun `detectLines falls back to full crop when inference fails`() {
        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> true
                "isModelLoaded" -> true
                "runFloatTensor" -> null
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val detector = DbLineDetector(runtime).apply { load("det.onnx") }
        val pixels = IntArray(60 * 180) { Color.WHITE }

        val lines = detector.detectLines(pixels, width = 60, height = 180)

        assertEquals(listOf(DetectedLine(0, 0, 60, 180, vertical = true)), lines)
    }

    @Test
    fun `failed load leaves detector unloaded`() {
        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> false
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val detector = DbLineDetector(runtime)

        assertFalse(detector.load("missing.onnx"))
        assertFalse(detector.isLoaded())
    }

    @Test
    fun `extractLines maps padded and scaled probability map coordinates back to original crop pixels`() {
        // orig 80x40 with pad=12 -> padded 104x64 -> dbTargetSize = 224x128 (scaleX = 104/224, scaleY = 64/128 = 0.5).
        // A box spanning padded coords x=[22, 82] (orig [10, 70]), y=[22, 42] (orig [10, 30]) sits at
        // map x≈[47, 176], y=[44, 84].
        val map = probMapWithRects(
            width = 224,
            height = 128,
            rects = listOf(RectProb(x0 = 47, y0 = 44, x1 = 175, y1 = 83, prob = 0.9f))
        )

        val lines = extractLines(map, mapWidth = 224, mapHeight = 128, origWidth = 80, origHeight = 40, pad = 12)

        assertEquals(1, lines.size)
        val line = lines[0]
        assertFalse(line.vertical)
        assertTrue(line.left in 0..10)
        assertTrue(line.right in 70..80)
        assertTrue(line.top in 0..10)
        assertTrue(line.bottom in 30..40)
    }

    @Test
    fun `detectLines returns empty list for zero-sized input`() {
        val detector = DbLineDetector(Mockito.mock(OnnxRuntime::class.java))

        assertEquals(emptyList<DetectedLine>(), detector.detectLines(IntArray(0), width = 0, height = 10))
        assertEquals(emptyList<DetectedLine>(), detector.detectLines(IntArray(0), width = 10, height = 0))
    }
}
