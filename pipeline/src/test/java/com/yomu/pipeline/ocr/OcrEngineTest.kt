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
class OcrEngineTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val steps = mutableListOf<Long>()
    private var prefillRows = 0

    /** A decode whose prefill picks [first] and whose steps pick each next id of [then]. */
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

    private fun runtime(decode: HayaiDecode?): OnnxRuntime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
        when (invocation.method.name) {
            "loadModel", "isModelLoaded" -> true
            "startHayaiDecode" -> decode.also { prefillRows = invocation.getArgument(5) }
            else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
        }
    }

    private fun logitsPeakingAt(id: Int) = FloatArray(16004).also { it[id] = 50f }

    private fun engine(runtime: OnnxRuntime, tokenizer: File = tokenizer()): OcrEngine =
        OcrEngine(runtime).apply { loadModel("prefill.onnx", "decode.onnx", tokenizer.path, positions().path) }

    private fun tokenizer() = tmp.newFile().apply {
        writeText("""{"added_tokens":[{"id":16002,"content":"<eos>","special":true}],"model":{"vocab":{"ãģ§":275,"!?":1144}}}""")
    }

    private fun positions() = tmp.newFile().apply {
        val header = "{'descr': '<f4', 'fortran_order': False, 'shape': (4, 2), }".padEnd(117) + "\n"
        val buffer = ByteBuffer.allocate(10 + header.length + 8 * 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(0x93.toByte()).put("NUMPY".toByteArray()).put(1).put(0).putShort(header.length.toShort()).put(header.toByteArray())
        writeBytes(buffer.array())
    }

    private fun crop(width: Int = 111, height: Int = 166) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    @Test
    fun `reads a crop by feeding each chosen token back until the stop token`() {
        val read = engine(runtime(decode(first = 275, then = listOf(1144, 16002)))).extractText(crop())

        assertEquals("で!?", read?.text)
        assertEquals(1f, checkNotNull(read).confidence, 1e-4f)
        assertEquals(listOf(275L, 1144L), steps)
    }

    @Test
    fun `the pad token also ends a read`() {
        val read = engine(runtime(decode(first = 275, then = listOf(16000)))).extractText(crop())

        assertEquals("で", read?.text)
    }

    @Test
    fun `the crop reaches the prefill on its shape-keeping patch grid`() {
        engine(runtime(decode(first = 16002, then = emptyList()))).extractText(crop(width = 111, height = 166))

        assertEquals(17, prefillRows)
    }

    @Test
    fun `a failed prefill gives no read`() {
        assertNull(engine(runtime(decode = null)).extractText(crop()))
    }

    @Test
    fun `without its tokenizer the engine is not loaded and reads nothing`() {
        val engine = OcrEngine(runtime(decode(first = 275, then = listOf(16002))))

        assertFalse(engine.loadModel("prefill.onnx", "decode.onnx", File(tmp.root, "missing.json").path, positions().path))
        assertFalse(engine.isModelLoaded())
        assertNull(engine.extractText(crop()))
    }

    @Test
    fun `loads when both graphs, the tokenizer and the positions load`() {
        val engine = OcrEngine(runtime(decode(first = 275, then = listOf(16002))))

        assertTrue(engine.loadModel("prefill.onnx", "decode.onnx", tokenizer().path, positions().path))
    }

    private fun fakeReader(
        label: String,
        events: MutableList<String>,
        loaded: Boolean = true,
        text: String = label
    ): OcrReader = object : OcrReader {
        private var isActive = loaded

        override fun extractText(region: Bitmap): OcrResult? =
            if (isActive) OcrResult(text, 0.99f, floatArrayOf()) else null

        override fun isLoaded(): Boolean = isActive

        override fun release() {
            isActive = false
            events += "release:$label"
        }
    }

    private fun hayaiSpec(tag: String) =
        OcrModelSpec.Hayai("$tag-prefill.onnx", "$tag-decode.onnx", "$tag-tok.json", "$tag-pos.npy")

    @Test
    fun `load delegates reads, loaded state and release to the active OcrReader`() {
        val events = mutableListOf<String>()
        val engine = OcrEngine { spec ->
            events += "open:${(spec as OcrModelSpec.Hayai).prefillPath}"
            fakeReader("first", events, text = "こんにちは")
        }

        assertTrue(engine.load(hayaiSpec("a")))
        assertTrue(engine.isModelLoaded())
        assertEquals("こんにちは", engine.extractText(crop())?.text)

        engine.release()

        assertFalse(engine.isModelLoaded())
        assertNull(engine.extractText(crop()))
        assertEquals(listOf("open:a-prefill.onnx", "release:first"), events)
    }

    @Test
    fun `swapping specs releases the previous reader before opening the next one`() {
        val events = mutableListOf<String>()
        val engine = OcrEngine { spec ->
            val name = (spec as OcrModelSpec.Hayai).prefillPath.substringBefore("-")
            events += "open:$name"
            fakeReader(name, events, text = "read-$name")
        }

        assertTrue(engine.load(hayaiSpec("first")))
        assertTrue(engine.load(hayaiSpec("second")))

        assertEquals("read-second", engine.extractText(crop())?.text)
        assertEquals(listOf("open:first", "release:first", "open:second"), events)
    }

    @Test
    fun `a failed spec swap releases the prior reader and leaves the engine unloaded`() {
        val events = mutableListOf<String>()
        val engine = OcrEngine { spec ->
            val name = (spec as OcrModelSpec.Hayai).prefillPath.substringBefore("-")
            events += "open:$name"
            if (name == "first") fakeReader(name, events) else null
        }

        assertTrue(engine.load(hayaiSpec("first")))
        assertFalse(engine.load(hayaiSpec("broken")))

        assertFalse(engine.isModelLoaded())
        assertNull(engine.extractText(crop()))
        assertEquals(listOf("open:first", "release:first", "open:broken"), events)
    }

    @Test
    fun `a reader that reports unloaded after open is released and rejected`() {
        val events = mutableListOf<String>()
        val engine = OcrEngine { fakeReader("half", events, loaded = false) }

        assertFalse(engine.load(hayaiSpec("half")))
        assertFalse(engine.isModelLoaded())
        assertNull(engine.extractText(crop()))
        assertEquals(listOf("release:half"), events)
    }

    @Test
    fun `swapping Hayai specs through OnnxRuntime releases the old graphs before loading the new ones`() {
        val events = mutableListOf<String>()
        val loaded = mutableSetOf<String>()
        val onnx = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    val path = invocation.getArgument<String>(0)
                    events += "load:$path"
                    loaded += path
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "releaseModel" -> {
                    val path = invocation.getArgument<String>(0)
                    events += "release:$path"
                    loaded -= path
                    null
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val engine = OcrEngine(onnx)
        val tok = tokenizer().path
        val pos = positions().path

        assertTrue(engine.load(OcrModelSpec.Hayai("a-pre.onnx", "a-dec.onnx", tok, pos)))
        assertTrue(engine.load(OcrModelSpec.Hayai("b-pre.onnx", "b-dec.onnx", tok, pos)))

        assertEquals(
            listOf("load:a-pre.onnx", "load:a-dec.onnx", "release:a-pre.onnx", "release:a-dec.onnx", "load:b-pre.onnx", "load:b-dec.onnx"),
            events
        )
    }

    @Test
    fun `swapping between Hayai and PpOcrV6 specs through OnnxRuntime releases old graphs before loading new ones`() {
        val events = mutableListOf<String>()
        val loaded = mutableSetOf<String>()
        val onnx = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> {
                    val path = invocation.getArgument<String>(0)
                    events += "load:$path"
                    loaded += path
                    true
                }
                "isModelLoaded" -> invocation.getArgument<String>(0) in loaded
                "releaseModel" -> {
                    val path = invocation.getArgument<String>(0)
                    events += "release:$path"
                    loaded -= path
                    null
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val engine = OcrEngine(onnx)
        val tok = tokenizer().path
        val pos = positions().path
        val dict = tmp.newFile().apply { writeText("你\n好\n", Charsets.UTF_8) }.path

        assertTrue(engine.load(OcrModelSpec.Hayai("pre.onnx", "dec.onnx", tok, pos)))
        assertTrue(engine.load(OcrModelSpec.PpOcrV6("det.onnx", "rec.onnx", dict)))
        assertTrue(engine.isModelLoaded())

        engine.release()

        assertEquals(
            listOf(
                "load:pre.onnx", "load:dec.onnx",
                "release:pre.onnx", "release:dec.onnx",
                "load:det.onnx", "load:rec.onnx",
                "release:det.onnx", "release:rec.onnx"
            ),
            events
        )
    }
}
