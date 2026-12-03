package com.yomu.ml

import com.yomu.core.ModelProfile
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslatableBubble
import com.yomu.core.TranslatablePage
import com.yomu.core.TranslationPromptMode
import com.yomu.core.TranslationStatus
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the crash net hears from the phone model's slot (#594): a load starting, failing cleanly, its first use, its release. */
class LlamaTranslationBridgeLoadWatchTest {

    private val model = File.createTempFile("model", ".gguf")
    private val events = mutableListOf<String>()

    @After
    fun deleteModel() {
        model.delete()
    }

    private fun watch(native: FakeLlamaBridge) = object : ModelLoadWatch {
        override fun loading(modelPath: String) {
            events += "loading $modelPath after ${native.loads.size} loads"
        }

        override fun loadFailed() {
            events += "load failed"
        }

        override fun pageTranslated() {
            events += "page"
        }

        override fun released() {
            events += "released"
        }
    }

    private fun slot(native: FakeLlamaBridge) = LlamaTranslationBridge(native, profile(), watch(native))

    private fun profile(path: String = model.absolutePath) = ModelProfile(path, false, TranslationPromptMode.TRANSLATION_ONLY)

    private fun page() = TranslatablePage(listOf(listOf(TranslatableBubble(1, "こんにちは"))), TargetLanguage.ENGLISH)

    @Test
    fun `the watch hears of a load just before the native load starts`() = runTest {
        val native = FakeLlamaBridge(loaded = false) { GenerationResult.Success("Hello", 1L) }

        assertTrue(slot(native).ensureReady())

        assertEquals(listOf("loading ${model.absolutePath} after 0 loads"), events)
    }

    @Test
    fun `a clean load failure tells the watch`() = runTest {
        val native = FakeLlamaBridge(loaded = false, loadSucceeds = false) { GenerationResult.Success("Hello", 1L) }
        val slot = slot(native)

        assertFalse(slot.ensureReady())

        assertEquals(TranslationStatus.Error("load_failed"), slot.status)
        assertEquals(listOf("loading ${model.absolutePath} after 0 loads", "load failed"), events)
    }

    @Test
    fun `a page from the loaded model tells the watch`() = runTest {
        val native = FakeLlamaBridge(loaded = false) { GenerationResult.Success("Hello", 1L) }

        slot(native).translatePage(page())

        assertEquals(listOf("loading ${model.absolutePath} after 0 loads", "page"), events)
    }

    @Test
    fun `a model already in memory is no load`() = runTest {
        val native = FakeLlamaBridge { GenerationResult.Success("Hello", 1L) }

        slot(native).translatePage(page())

        assertEquals(listOf("page"), events)
    }

    @Test
    fun `switching model and closing each tell the watch the model was released`() = runTest {
        val native = FakeLlamaBridge { GenerationResult.Success("Hello", 1L) }
        val slot = slot(native)
        assertTrue(slot.ensureReady())

        slot.selectModel(profile("/other.gguf"))
        slot.close()

        assertEquals(listOf("released", "released"), events)
    }
}
