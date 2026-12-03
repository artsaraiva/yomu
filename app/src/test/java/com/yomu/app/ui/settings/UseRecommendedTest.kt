package com.yomu.app.ui.settings

import com.yomu.app.service.RecommendedChange
import com.yomu.app.service.SlotDeliverable
import org.junit.Assert.assertEquals
import org.junit.Test

class UseRecommendedTest {
    private val gb = 1024L * 1024 * 1024
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", gb, "Apache-2.0", multilingual = true)
    private val cat = SlotDeliverable("cat", "CAT-Translate 0.8B", gb / 2, "MIT", multilingual = false)
    private val hy = SlotDeliverable("hy", "Hy-MT2 1.8B", gb, "Apache-2.0", experimental = true, multilingual = true)

    @Test
    fun `the summary names the model, its download and the Performance reset`() {
        assertEquals(
            "Switches to Qwen2.5 1.5B Instruct (1.00 GB download) and resets Performance to defaults.",
            recommendedSummary(RecommendedChange(qwen, gb, resetsLimits = true))
        )
    }

    @Test
    fun `a downloaded model is switched to without naming a download`() {
        assertEquals("Switches to Qwen2.5 1.5B Instruct.", recommendedSummary(RecommendedChange(qwen, 0L, resetsLimits = false)))
    }

    @Test
    fun `on the recommended model the summary lists only the Performance reset`() {
        assertEquals("Resets Performance to defaults.", recommendedSummary(RecommendedChange(null, 0L, resetsLimits = true)))
    }

    @Test
    fun `the recommended model is pinned first and the rest keep their order`() {
        assertEquals(listOf(qwen, cat, hy), pinnedFirst(listOf(cat, qwen, hy), qwen.id))
        assertEquals(listOf(cat, qwen, hy), pinnedFirst(listOf(cat, qwen, hy), null))
    }
}
