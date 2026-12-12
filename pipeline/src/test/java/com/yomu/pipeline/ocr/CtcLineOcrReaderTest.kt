package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import android.graphics.Color
import com.yomu.ml.OnnxRuntime
import com.yomu.pipeline.OcrModelSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.math.exp

@RunWith(RobolectricTestRunner::class)
class CtcLineOcrReaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun probsRow(numClasses: Int, peakIdx: Int, peakProb: Float): FloatArray {
        val rest = (1f - peakProb) / (numClasses - 1)
        return FloatArray(numClasses) { if (it == peakIdx) peakProb else rest }
    }

    private fun concatRows(vararg rows: FloatArray): FloatArray {
        val out = FloatArray(rows.sumOf { it.size })
        var offset = 0
        for (row in rows) {
            row.copyInto(out, offset)
            offset += row.size
        }
        return out
    }

    private fun dictFile(vararg entries: String): File = tmp.newFile().apply {
        writeText(entries.joinToString("\n") + "\n", Charsets.UTF_8)
    }

    private fun crop(width: Int = 104, height: Int = 104, color: Int = Color.WHITE): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun `decodeCtcGreedy drops blanks, collapses duplicates, decodes space token N+1, and averages emitted probabilities`() {
        // Vocab layout: 0 = blank "", 1..N = dict lines, N+1 = space " ".
        val vocab = listOf("", "你", "好", " ")
        val numClasses = vocab.size
        // Steps: [blank, 你(0.9), 你(0.8), blank, 你(0.7), space(0.6), 好(0.8), 好(0.5), blank]
        // Emitted: "你"(0.9), "你"(0.7), " "(0.6), "好"(0.8) -> "你你 好", mean = (0.9 + 0.7 + 0.6 + 0.8) / 4 = 0.75
        val output = concatRows(
            probsRow(numClasses, 0, 0.99f),
            probsRow(numClasses, 1, 0.90f),
            probsRow(numClasses, 1, 0.80f),
            probsRow(numClasses, 0, 0.95f),
            probsRow(numClasses, 1, 0.70f),
            probsRow(numClasses, 3, 0.60f),
            probsRow(numClasses, 2, 0.80f),
            probsRow(numClasses, 2, 0.50f),
            probsRow(numClasses, 0, 0.98f)
        )

        val (text, confidence) = decodeCtcGreedy(output, timeSteps = 9, numClasses = numClasses, vocab = vocab)

        assertEquals("你你 好", text)
        assertEquals(0.75f, confidence, 1e-4f)
    }

    @Test
    fun `decodeCtcGreedy applies per-timestep softmax when output looks like logits`() {
        val vocab = listOf("", "龍", "鳳")
        // Logits have values outside [-0.05, 1.05], triggering softmax.
        val row0 = floatArrayOf(-1f, 3f, 1f)
        val row1 = floatArrayOf(-2f, 0f, 2f)
        val output = concatRows(row0, row1)

        val expectedP0 = (exp(3.0) / (exp(-1.0) + exp(3.0) + exp(1.0))).toFloat()
        val expectedP1 = (exp(2.0) / (exp(-2.0) + exp(0.0) + exp(2.0))).toFloat()

        val (text, confidence) = decodeCtcGreedy(output, timeSteps = 2, numClasses = 3, vocab = vocab)

        assertEquals("龍鳳", text)
        assertEquals((expectedP0 + expectedP1) / 2f, confidence, 1e-4f)
    }

    @Test
    fun `decodeCtcGreedy returns empty string and zero confidence when all timesteps are blank or out of range`() {
        val vocab = listOf("", "中")
        val allBlank = concatRows(
            probsRow(numClasses = 3, peakIdx = 0, peakProb = 0.99f),
            probsRow(numClasses = 3, peakIdx = 2, peakProb = 0.95f) // index 2 >= vocab.size
        )

        val (text, confidence) = decodeCtcGreedy(allBlank, timeSteps = 2, numClasses = 3, vocab = vocab)

        assertEquals("", text)
        assertEquals(0f, confidence, 1e-6f)
        assertEquals("" to 0f, decodeCtcGreedy(FloatArray(0), timeSteps = 0, numClasses = 2, vocab = vocab))
    }

    @Test
    fun `decodeCtcGreedy trims leading and trailing spaces`() {
        val vocab = listOf("", "中", " ")
        val output = concatRows(
            probsRow(3, 2, 0.90f),
            probsRow(3, 1, 0.90f),
            probsRow(3, 2, 0.90f)
        )

        val (text, confidence) = decodeCtcGreedy(output, timeSteps = 3, numClasses = 3, vocab = vocab)

        assertEquals("中", text)
        assertEquals(0.90f, confidence, 1e-4f)
    }

    @Test
    fun `rotate90Ccw swaps dimensions and maps vertical top-to-bottom column to horizontal left-to-right row`() {
        // 2x3 image:
        // row 0: [A, B]
        // row 1: [C, D]
        // row 2: [E, F]
        // After 90° CCW rotation (3x2):
        // row 0: [B, D, F]
        // row 1: [A, C, E]
        val pixels = intArrayOf(
            1, 2,
            3, 4,
            5, 6
        )

        val (rotated, dims) = rotate90Ccw(pixels, width = 2, height = 3)

        assertEquals(3 to 2, dims)
        assertEquals(listOf(2, 4, 6, 1, 3, 5), rotated.toList())
    }

    @Test
    fun `prepareCtcInput resizes proportionally to height 48 and normalizes BGR channels in CHW layout`() {
        // 96x48 stays exact 96x48 so pixel values are unaffected by resampling.
        val color = Color.rgb(255, 128, 0)
        val pixels = IntArray(96 * 48) { color }

        val (tensor, shape) = prepareCtcInput(pixels, width = 96, height = 48)

        assertEquals(listOf(1L, 3L, 48L, 96L), shape.toList())
        val plane = 48 * 96
        assertEquals(3 * plane, tensor.size)
        // BGR order: B=0 -> -1.0, G=128 -> (128/255 - 0.5)/0.5, R=255 -> +1.0
        assertEquals(-1f, tensor[0], 1e-4f)
        assertEquals((128f / 255f - 0.5f) / 0.5f, tensor[plane], 1e-4f)
        assertEquals(1f, tensor[2 * plane], 1e-4f)
    }

    @Test
    fun `prepareCtcInput clamps resized width between 16 and 1600`() {
        // Ultra-narrow: 4x48 -> proportional width 4 -> clamped to 16
        val (_, narrowShape) = prepareCtcInput(IntArray(4 * 48) { Color.WHITE }, width = 4, height = 48)
        assertEquals(listOf(1L, 3L, 48L, 16L), narrowShape.toList())

        // Ultra-wide: 2000x48 -> proportional width 2000 -> clamped to 1600
        val (_, wideShape) = prepareCtcInput(IntArray(2000 * 48) { Color.WHITE }, width = 2000, height = 48)
        assertEquals(listOf(1L, 3L, 48L, 1600L), wideShape.toList())
    }

    @Test
    fun `extractText reads multi-line horizontal bubble, joins with empty separator, and averages line confidence`() {
        val loaded = mutableSetOf<String>()
        val recInputs = mutableListOf<Pair<String, List<Long>>>()
        var recCall = 0
        // Vocab from dict("你", "好", "世", "界"): 0="", 1="你", 2="好", 3="世", 4="界", 5=" "
        val numClasses = 6

        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    loaded += invocation.getArgument<String>(0)
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "releaseModel" -> {
                    loaded -= invocation.getArgument<String>(0)
                    null
                }
                "runFloatTensor" -> {
                    val path = invocation.getArgument<String>(0)
                    val inputName = invocation.getArgument<String>(1)
                    val shape = invocation.getArgument<LongArray>(3)
                    if (path == "det.onnx") {
                        val h = shape[2].toInt()
                        val w = shape[3].toInt()
                        val map = FloatArray(w * h)
                        // Two horizontal lines in a 128x128 padded map
                        for (y in 24..36) for (x in 20..108) map[y * w + x] = 0.9f
                        for (y in 76..88) for (x in 20..108) map[y * w + x] = 0.9f
                        OnnxRuntime.TensorResult(map, longArrayOf(1L, 1L, h.toLong(), w.toLong()))
                    } else {
                        recInputs += inputName to shape.toList()
                        val out = if (recCall++ == 0) {
                            concatRows(probsRow(numClasses, 1, 0.90f), probsRow(numClasses, 2, 0.90f))
                        } else {
                            concatRows(probsRow(numClasses, 3, 0.80f), probsRow(numClasses, 4, 0.80f))
                        }
                        OnnxRuntime.TensorResult(out, longArrayOf(1L, 2L, numClasses.toLong()))
                    }
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

        val dict = dictFile("你", "好", "世", "界")
        val reader: OcrReader = CtcLineOcrReader(runtime).apply {
            assertTrue(load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dict.path)))
        }

        assertTrue(reader.isLoaded())
        val result = reader.extractText(crop(width = 104, height = 104))

        assertEquals("你好世界", result?.text)
        assertEquals(0.85f, checkNotNull(result).confidence, 1e-4f)
        assertEquals(listOf(104f, 104f, 0f, 0f), result.boundingBox.toList())
        assertEquals(2, recInputs.size)
        assertTrue(recInputs.all { (name, shape) -> name == "x" && shape[2] == 48L })
    }

    @Test
    fun `extractText skips blank lines from confidence averaging and decodes space token N+1 from loaded dict`() {
        val loaded = mutableSetOf<String>()
        var recCall = 0
        // dict("A", "B") -> vocab = ["", "A", "B", " "] (index 3 = space N+1)
        val numClasses = 4

        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    loaded += invocation.getArgument<String>(0)
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "runFloatTensor" -> {
                    val path = invocation.getArgument<String>(0)
                    val shape = invocation.getArgument<LongArray>(3)
                    if (path == "det.onnx") {
                        val h = shape[2].toInt()
                        val w = shape[3].toInt()
                        val map = FloatArray(w * h)
                        for (y in 24..36) for (x in 20..108) map[y * w + x] = 0.9f
                        for (y in 76..88) for (x in 20..108) map[y * w + x] = 0.9f
                        OnnxRuntime.TensorResult(map, longArrayOf(1L, 1L, h.toLong(), w.toLong()))
                    } else {
                        val out = if (recCall++ == 0) {
                            concatRows(
                                probsRow(numClasses, 1, 0.90f),
                                probsRow(numClasses, 3, 0.90f),
                                probsRow(numClasses, 2, 0.90f)
                            )
                        } else {
                            // All-blank second line must not drag down mean confidence.
                            concatRows(probsRow(numClasses, 0, 0.99f), probsRow(numClasses, 0, 0.99f))
                        }
                        val steps = out.size / numClasses
                        OnnxRuntime.TensorResult(out, longArrayOf(1L, steps.toLong(), numClasses.toLong()))
                    }
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

        val reader = CtcLineOcrReader(runtime).apply {
            assertTrue(load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dictFile("A", "B").path)))
        }

        val result = reader.extractText(crop(width = 104, height = 104))

        assertEquals("A B", result?.text)
        assertEquals(0.90f, checkNotNull(result).confidence, 1e-4f)
    }

    @Test
    fun `extractText rotates vertical column 90 degrees CCW before CTC recognition`() {
        val loaded = mutableSetOf<String>()
        var capturedRecShape: List<Long>? = null
        val numClasses = 4 // "", "天", "下", " "

        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    loaded += invocation.getArgument<String>(0)
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "runFloatTensor" -> {
                    val path = invocation.getArgument<String>(0)
                    val shape = invocation.getArgument<LongArray>(3)
                    if (path == "det.onnx") {
                        // Return empty probability map so DbLineDetector falls back to full 40x160 vertical crop.
                        val h = shape[2].toInt()
                        val w = shape[3].toInt()
                        OnnxRuntime.TensorResult(FloatArray(w * h), longArrayOf(1L, 1L, h.toLong(), w.toLong()))
                    } else {
                        capturedRecShape = shape.toList()
                        val out = concatRows(probsRow(numClasses, 1, 0.95f), probsRow(numClasses, 2, 0.95f))
                        OnnxRuntime.TensorResult(out, longArrayOf(1L, 2L, numClasses.toLong()))
                    }
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

        val dict = dictFile("天", "下")
        val reader = CtcLineOcrReader(runtime).apply {
            assertTrue(load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dict.path)))
        }

        // Tall 40x160 crop (height > 1.5 * width -> vertical = true).
        // Rotated 90° CCW -> 160x40 -> resized to height 48 -> width = round(160 * 48 / 40) = 192.
        // Without rotation, width would have been round(40 * 48 / 160) = 12 -> clamped to 16.
        val result = reader.extractText(crop(width = 40, height = 160))

        assertEquals("天下", result?.text)
        assertEquals(listOf(1L, 3L, 48L, 192L), capturedRecShape)
    }

    @Test
    fun `extractText returns null when recognizer inference fails or reader is unloaded`() {
        val loaded = mutableSetOf<String>()
        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    loaded += invocation.getArgument<String>(0)
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "runFloatTensor" -> {
                    val path = invocation.getArgument<String>(0)
                    if (path == "det.onnx") {
                        val shape = invocation.getArgument<LongArray>(3)
                        OnnxRuntime.TensorResult(FloatArray(shape[2].toInt() * shape[3].toInt()), longArrayOf(1L, 1L, shape[2], shape[3]))
                    } else {
                        null
                    }
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

        val reader = CtcLineOcrReader(runtime)
        assertNull(reader.extractText(crop()))

        assertTrue(reader.load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dictFile("中").path)))
        assertNull(reader.extractText(crop()))
    }

    @Test
    fun `release unloads det and rec graphs and leaves reader unable to read`() {
        val loaded = mutableSetOf<String>()
        val released = mutableListOf<String>()
        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    loaded += invocation.getArgument<String>(0)
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "releaseModel" -> {
                    val path = invocation.getArgument<String>(0)
                    loaded -= path
                    released += path
                    null
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

        val reader = CtcLineOcrReader(runtime).apply {
            assertTrue(load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dictFile("中").path)))
        }
        reader.release()

        assertFalse(reader.isLoaded())
        assertEquals(listOf("det.onnx", "rec.onnx"), released)
        assertNull(reader.extractText(crop()))
    }

    @Test
    fun `partial load failures release already-loaded models and leave clean state`() {
        fun checkFailure(failingLoads: Set<String>, dictPath: String, expectedReleased: List<String>) {
            val loaded = mutableSetOf<String>()
            val released = mutableListOf<String>()
            val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
                when (invocation.method.name) {
                    "loadModel" -> {
                        val path = invocation.getArgument<String>(0)
                        val ok = path !in failingLoads
                        if (ok) loaded += path
                        ok
                    }
                    "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                    "releaseModel" -> {
                        val path = invocation.getArgument<String>(0)
                        loaded -= path
                        released += path
                        null
                    }
                    else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
                }
            }

            val reader = CtcLineOcrReader(runtime)
            assertFalse(reader.load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dictPath)))
            assertFalse(reader.isLoaded())
            assertEquals(expectedReleased, released)
            assertTrue(loaded.isEmpty())
        }

        val validDict = dictFile("中").path
        val emptyDict = tmp.newFile().path
        val missingDict = File(tmp.root, "missing.txt").path

        checkFailure(setOf("det.onnx"), validDict, emptyList())
        checkFailure(setOf("rec.onnx"), validDict, listOf("det.onnx"))
        checkFailure(emptySet(), missingDict, listOf("det.onnx", "rec.onnx"))
        checkFailure(emptySet(), emptyDict, listOf("det.onnx", "rec.onnx"))
    }
}
