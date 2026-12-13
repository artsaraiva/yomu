package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UseRecommendedTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val gb = 1024L * 1024 * 1024
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", gb, "Apache-2.0", multilingual = true)

    @Test
    fun `the summary names the model, its download and the Performance reset`() {
        assertEquals(
            "Switches to Qwen2.5 1.5B Instruct (1.0 GB download) and resets Performance to defaults.",
            recommendedSummary(resources, Recommendation(qwen.id, qwen, gb, resetsLimits = true))
        )
    }

    @Test
    fun `a downloaded model is switched to without naming a download`() {
        assertEquals("Switches to Qwen2.5 1.5B Instruct.", recommendedSummary(resources, Recommendation(qwen.id, qwen, 0L)))
    }

    @Test
    fun `on the recommended model the summary lists only the Performance reset`() {
        assertEquals("Resets Performance to defaults.", recommendedSummary(resources, Recommendation(qwen.id, resetsLimits = true)))
    }
}
