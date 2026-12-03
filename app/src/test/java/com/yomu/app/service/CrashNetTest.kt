package com.yomu.app.service

import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.MapSharedPreferences
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The crash net (#594): which model closed Yomu last time, and why, as the next launch sees it. */
class CrashNetTest {

    private val prefs = MapSharedPreferences()
    private var clock = 1_000L
    private val qwen = LlmModelCatalog.DEFAULT
    private val qwenPath = File("/data/models/llm", qwen.ggufFileName).path

    /** No exit Android recorded was a low-memory kill. */
    private val noLowMemoryExit = ExitReasons { false }

    /** Android recorded a low-memory kill of Yomu's last process at [at]. */
    private fun lowMemoryExitAt(at: Long) = ExitReasons { since -> at >= since }

    private fun run(sdk: Int = 30, exits: ExitReasons = noLowMemoryExit) = CrashNet(prefs, exits, sdk) { clock }

    /** The next process start: it reads what the last one left. */
    private fun nextLaunch(sdk: Int = 30, exits: ExitReasons = noLowMemoryExit) = run(sdk, exits).also { it.checkLastRun() }

    @Test
    fun `a model still loading when Yomu closed is a crash while loading, on every API level`() {
        run(sdk = 26).loading(qwenPath)

        assertEquals(ModelCrash(qwen.id, CrashCause.LOADING), nextLaunch(sdk = 26).unanswered())
    }

    @Test
    fun `the first page clears the load mark`() {
        run(sdk = 26).apply {
            loading(qwenPath)
            pageTranslated()
        }

        assertNull(nextLaunch(sdk = 26).unanswered())
    }

    @Test
    fun `a clean load failure clears the load mark`() {
        run().apply {
            loading(qwenPath)
            loadFailed()
        }

        assertNull(nextLaunch(exits = lowMemoryExitAt(2_000L)).unanswered())
    }

    @Test
    fun `a low-memory exit after the first page is a crash on API 30 and up`() {
        run().apply {
            loading(qwenPath)
            pageTranslated()
        }

        assertEquals(ModelCrash(qwen.id, CrashCause.LOW_MEMORY), nextLaunch(exits = lowMemoryExitAt(5_000L)).unanswered())
    }

    @Test
    fun `below API 30 a low-memory exit after the first page is not caught`() {
        run(sdk = 29).apply {
            loading(qwenPath)
            pageTranslated()
        }

        assertNull(nextLaunch(sdk = 29, exits = lowMemoryExitAt(5_000L)).unanswered())
    }

    @Test
    fun `a low-memory exit while the model loaded says it needed more memory`() {
        run().loading(qwenPath)

        assertEquals(ModelCrash(qwen.id, CrashCause.LOW_MEMORY), nextLaunch(exits = lowMemoryExitAt(1_500L)).unanswered())
    }

    @Test
    fun `a low-memory exit with no phone model in memory is no crash`() {
        run().apply {
            loading(qwenPath)
            pageTranslated()
            released()
        }

        assertNull(nextLaunch(exits = lowMemoryExitAt(5_000L)).unanswered())
    }

    @Test
    fun `a low-memory exit from before the model loaded is no crash`() {
        run().apply {
            loading(qwenPath)
            pageTranslated()
        }

        assertNull(nextLaunch(exits = lowMemoryExitAt(500L)).unanswered())
    }

    @Test
    fun `answering puts the prompt away until another crash`() {
        run().loading(qwenPath)
        nextLaunch().answer()

        assertNull(nextLaunch().unanswered())
        run().loading(qwenPath)
        assertEquals(ModelCrash(qwen.id, CrashCause.LOADING), nextLaunch().unanswered())
    }

    @Test
    fun `an unanswered crash stays until it is answered`() {
        run().loading(qwenPath)
        nextLaunch()

        assertEquals(ModelCrash(qwen.id, CrashCause.LOADING), nextLaunch().unanswered())
    }
}
