package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import android.graphics.Color
import com.yomu.ml.HayaiDecode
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
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class HayaiOcrReaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val steps = mutableListOf<Long>()
    private val loadedPaths = mutableSetOf<String>()
    private val releasedPaths = mutableListOf<String>()
    private var prefillRows = 0

    private fun decode(first: Int, then: List<Int>): HayaiDecode {
        val next = ArrayDeque(then)
        return Mockito.mock(HayaiDecode::class.java) { invocation ->
            when (invocation.method.name) {
                "getFirstLogits" -> logitsPeakingAt(first)
                "step" -> {
                    steps += invocation.getArgument<Long>(0)
                    logitsPeakingAt(next.removeFirst())
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
    }

    private fun runtime(decode: HayaiDecode?, failingLoads: Set<String> = emptySet()): OnnxRuntime =
        Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    val path = invocation.getArgument<String>(0)
                    val ok = path !in failingLoads
                    if (ok) loadedPaths += path
                    ok
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loadedPaths
                "releaseModel" -> {
                    val path = invocation.getArgument<String>(0)
                    loadedPaths -= path
                    releasedPaths += path
                    null
                }
                "startHayaiDecode" -> decode.also { prefillRows = invocation.getArgument(5) }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }

    private fun logitsPeakingAt(id: Int) = FloatArray(16004).also { it[id] = 50f }

    private fun tokenizer() = tmp.newFile().apply {
        writeText("""{"added_tokens":[{"id":16002,"content":"<eos>","special":true}],"model":{"vocab":{"ãģ§":275,"!?":1144}}}""")
    }

    private fun positions() = tmp.newFile().apply {
        val header = "{'descr': '<f4', 'fortran_order': False, 'shape': (4, 2), }".padEnd(117) + "\n"
        val buffer = ByteBuffer.allocate(10 + header.length + 8 * 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(0x93.toByte()).put("NUMPY".toByteArray()).put(1).put(0).putShort(header.length.toShort()).put(header.toByteArray())
        writeBytes(buffer.array())
    }

    private fun spec(
        prefill: String = "prefill.onnx",
        decode: String = "decode.onnx",
        tokenizer: File = tokenizer(),
        positions: File = positions()
    ) = OcrModelSpec.Hayai(prefill, decode, tokenizer.path, positions.path)

    private fun crop(width: Int = 111, height: Int = 166) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    @Test
    fun `reads a crop as an OcrReader using the shape-keeping patch grid`() {
        val reader: OcrReader = HayaiOcrReader(runtime(decode(first = 275, then = listOf(1144, 16002)))).apply {
            assertTrue(load(spec()))
        }

        assertTrue(reader.isLoaded())
        val read = reader.extractText(crop(width = 111, height = 166))
        assertEquals("で!?", read?.text)
        assertEquals(1f, checkNotNull(read).confidence, 1e-4f)
        assertEquals(listOf(275L, 1144L), steps)
        assertEquals(17, prefillRows)
    }

    @Test
    fun `release unloads both graphs and leaves the reader unable to read`() {
        val reader = HayaiOcrReader(runtime(decode(first = 275, then = listOf(16002)))).apply {
            assertTrue(load(spec()))
        }

        reader.release()

        assertFalse(reader.isLoaded())
        assertEquals(listOf("prefill.onnx", "decode.onnx"), releasedPaths)
        assertNull(reader.extractText(crop()))
    }

    @Test
    fun `a failed decode graph releases the prefill graph and leaves clean state`() {
        val reader = HayaiOcrReader(runtime(decode = null, failingLoads = setOf("decode.onnx")))

        assertFalse(reader.load(spec()))
        assertFalse(reader.isLoaded())
        assertEquals(listOf("prefill.onnx"), releasedPaths)
        assertNull(reader.extractText(crop()))
    }

    @Test
    fun `a missing tokenizer releases both loaded graphs and leaves clean state`() {
        val reader = HayaiOcrReader(runtime(decode = null))

        assertFalse(reader.load(spec(tokenizer = File(tmp.root, "missing.json"))))
        assertFalse(reader.isLoaded())
        assertEquals(listOf("prefill.onnx", "decode.onnx"), releasedPaths)
        assertNull(reader.extractText(crop()))
    }

    @Test
    fun `a missing positions table releases both loaded graphs and leaves clean state`() {
        val reader = HayaiOcrReader(runtime(decode = null))

        assertFalse(reader.load(spec(positions = File(tmp.root, "missing.npy"))))
        assertFalse(reader.isLoaded())
        assertEquals(listOf("prefill.onnx", "decode.onnx"), releasedPaths)
        assertNull(reader.extractText(crop()))
    }
}
