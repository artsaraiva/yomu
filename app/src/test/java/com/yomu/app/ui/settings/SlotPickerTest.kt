package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.service.SwitchReason
import com.yomu.app.translation.FitGrade
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SlotPickerTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val gb = 1024L * 1024 * 1024

    @Test
    fun `a translation model's detail line shows its language label after the speed label`() {
        val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", gb, "Apache-2.0", multilingual = true)
        val cat = SlotDeliverable("cat", "CAT-Translate 1.4B", gb, "MIT", experimental = true, multilingual = false)

        assertEquals("1.0 GB · Fast · 6 languages · Apache-2.0 · Fits this phone", deliverableDetail(resources, qwen, FitGrade.COMFORTABLE))
        assertEquals("1.0 GB · Fast · English only · MIT · Experimental · Needs more memory", deliverableDetail(resources, cat, FitGrade.WONT_FIT))
    }

    @Test
    fun `a Tight model's detail line warns that it may close Yomu`() {
        val qwen = SlotDeliverable("qwen", "Qwen3.5 4B", gb, "Apache-2.0", experimental = true, multilingual = true)

        assertEquals(
            "1.0 GB · Fast · 6 languages · Apache-2.0 · Experimental · Tight fit: may close Yomu",
            deliverableDetail(resources, qwen, FitGrade.TIGHT)
        )
    }

    @Test
    fun `a reading model's detail line carries no language label`() {
        val ocr = SlotDeliverable("ocr", "manga-ocr", gb, "Apache-2.0 (manga-ocr)")

        assertEquals("1.0 GB · Fast · Apache-2.0 (manga-ocr) · Fits this phone", deliverableDetail(resources, ocr, FitGrade.COMFORTABLE))
    }

    @Test
    fun `an entry blocked by the target language says why`() {
        val cat = SlotDeliverable("cat", "CAT-Translate 1.4B", gb, "MIT", multilingual = false)

        assertEquals(
            "1.0 GB · Fast · MIT · Fits this phone · Can't write Spanish",
            deliverableDetail(resources, cat, FitGrade.COMFORTABLE, languageBlock = "Can't write Spanish")
        )
    }

    @Test
    fun `the switch dialog says what each reason means for the reader`() {
        assertEquals("It takes longer to translate each page.", switchReasonText(resources, SwitchReason.SLOW))
        assertEquals("It needs most of this phone's memory. Yomu may close while translating.", switchReasonText(resources, SwitchReason.TIGHT))
    }

    @Test
    fun `deleting the model in use warns that reading stops while the phone translates`() {
        assertEquals(
            DeletePrompt("Delete the model in use?", "Yomu can't translate or read until you pick and download a model."),
            deleteSelectedPrompt(resources, phoneModelIdle = false)
        )
    }

    @Test
    fun `deleting the phone model while a server translates says reading stays on`() {
        assertEquals(
            DeletePrompt(
                "Delete this model?",
                "It isn't translating now, so reading stays on. If the server stops being set up, its pages go to the " +
                    "phone, and Yomu can't translate until you pick and download a model."
            ),
            deleteSelectedPrompt(resources, phoneModelIdle = true)
        )
    }
}
