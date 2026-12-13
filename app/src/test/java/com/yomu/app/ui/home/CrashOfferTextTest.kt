package com.yomu.app.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.service.CrashCause
import com.yomu.app.service.CrashOffer
import com.yomu.app.service.SlotDeliverable
import com.yomu.core.toFileSizeString
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the crash prompt tells the reader (#594). */
@RunWith(RobolectricTestRunner::class)
class CrashOfferTextTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    private val qwen4b = SlotDeliverable("qwen4b", "Qwen3.5 4B", 2_700_000_000L, "Apache-2.0")
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", 1_100_000_000L, "Apache-2.0")

    @Test
    fun `a crash while loading says Yomu closed while loading the model`() {
        assertEquals("Yomu closed while loading Qwen3.5 4B.", crashMessage(resources, CrashOffer(qwen4b, CrashCause.LOADING, qwen)))
    }

    @Test
    fun `a low-memory exit says the model needed more memory than the phone had free`() {
        assertEquals(
            "Yomu closed because Qwen3.5 4B needed more memory than this phone had free.",
            crashMessage(resources, CrashOffer(qwen4b, CrashCause.LOW_MEMORY, qwen))
        )
    }

    @Test
    fun `the offer names the smaller model and the download it needs`() {
        assertEquals(
            "Qwen2.5 1.5B Instruct needs less memory. It downloads ${qwen.sizeBytes.toFileSizeString()} first.",
            crashOfferDetail(resources, CrashOffer(qwen4b, CrashCause.LOADING, qwen, qwen.sizeBytes))
        )
    }

    @Test
    fun `a downloaded smaller model needs no download`() {
        assertEquals("Qwen2.5 1.5B Instruct needs less memory.", crashOfferDetail(resources, CrashOffer(qwen4b, CrashCause.LOADING, qwen)))
    }

    @Test
    fun `with nothing smaller it offers no model`() {
        assertEquals("Yomu has no smaller model to recommend.", crashOfferDetail(resources, CrashOffer(qwen, CrashCause.LOADING, null)))
    }
}
