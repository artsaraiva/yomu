package com.yomu.app.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelManager
import com.yomu.app.service.PickerGroup
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.Translator
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.translation.TranslatorPickerEntry
import com.yomu.core.Constants
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SetupProgressTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val mb = 1024L * 1024
    private val detector = SlotDeliverable(Constants.BUBBLE_DETECTION_MODEL_ID, "RT-DETR v4-s", 40 * mb, "Apache-2.0")
    private val reader = SlotDeliverable(Constants.HAYAI_OCR_MODEL_ID, "hayai", 100 * mb, "Apache-2.0")
    private val zhReader = SlotDeliverable(Constants.PP_OCRV6_ZH_MODEL_ID, "PP-OCRv6 (Chinese)", 22 * mb, "Apache-2.0 (PP-OCRv6)")
    private val translator = SlotDeliverable(LlmModelCatalog.DEFAULT.id, "Qwen2.5 1.5B Instruct", 900 * mb, "Apache-2.0", multilingual = true)
    private val huge = SlotDeliverable(Constants.QWEN35_9B_MODEL_ID, "Qwen3.5 9B", 5_400 * mb, "Apache-2.0", multilingual = true)
    private val eightGb = FitBudget(8L * 1024 * mb, LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT, RuntimeLimits.DEFAULT_CONTEXT_TOKENS)

    private val fresh = HomeUiState(
        deliverables = mapOf(
            ModelType.DETECTION to listOf(detector),
            ModelType.OCR to listOf(reader, zhReader),
            ModelType.LLM to listOf(translator, huge)
        ),
        chosenIds = mapOf(ModelType.DETECTION to detector.id, ModelType.OCR to reader.id, ModelType.LLM to translator.id),
        fitBudget = eightGb
    )

    private val server = PickerGroup(
        Translator.NETWORK_ID, "Your server",
        listOf(TranslatorPickerEntry("Set up your server", null, checked = false) { TranslatorPick.Refused })
    )

    private fun model(id: String, type: ModelType, status: ModelStatus) =
        ModelEntity(id, id, type, "$id.bin", 1L, "", "", status, version = "1", isRequired = true)

    private fun HomeUiState.states() = setupRows().map { it.state }

    @Test
    fun `setup lists each slot's chosen model in download order`() {
        val rows = fresh.setupRows()

        assertEquals(listOf("Bubble finder", "Text reader", "Translator"), rows.map { it.slot(resources) })
        assertEquals(listOf(detector, reader, translator), rows.map { it.deliverable })
    }

    @Test
    fun `models not on the phone yet are missing`() {
        assertEquals(List(3) { SetupModelState.Missing }, fresh.states())
    }

    @Test
    fun `a downloaded model is done`() {
        val state = fresh.copy(models = listOf(model(detector.id, ModelType.DETECTION, ModelStatus.READY)))

        assertEquals(listOf(SetupModelState.Done, SetupModelState.Missing, SetupModelState.Missing), state.states())
    }

    @Test
    fun `the model downloading now shows how many bytes have arrived`() {
        val state = fresh.copy(
            setupStarted = true,
            setupDownload = ModelManager.DownloadProgress(reader.id, 25 * mb, 100 * mb, 25)
        )

        assertEquals(SetupModelState.Downloading(25 * mb, 100 * mb), state.states()[1])
    }

    @Test
    fun `only the model whose download failed is marked failed`() {
        val state = fresh.copy(
            setupStarted = true,
            setupError = true,
            setupFailedId = reader.id,
            models = listOf(model(detector.id, ModelType.DETECTION, ModelStatus.READY))
        )

        assertEquals(listOf(SetupModelState.Done, SetupModelState.Failed, SetupModelState.Missing), state.states())
    }

    @Test
    fun `a chosen model outside the fit budget is too big, even when downloaded`() {
        val state = fresh.copy(
            chosenIds = fresh.chosenIds + (ModelType.LLM to huge.id),
            fitBudget = eightGb.copy(totalMemBytes = 4L * 1024 * mb),
            models = listOf(model(huge.id, ModelType.LLM, ModelStatus.READY))
        )

        assertEquals(SetupModelState.TooBig, state.states()[2])
    }

    @Test
    fun `a row shows its size, and the translator its model too`() {
        val rows = fresh.setupRows()

        assertEquals("40 MB", rows[0].detail(resources))
        assertEquals("Qwen2.5 1.5B Instruct · 900 MB", rows[2].detail(resources))
        assertEquals("Qwen2.5 1.5B Instruct · Couldn't download", rows[2].copy(state = SetupModelState.Failed).detail(resources))
        assertEquals("Qwen2.5 1.5B Instruct · Too big for this phone", rows[2].copy(state = SetupModelState.TooBig).detail(resources))
    }

    @Test
    fun `a row says where its model stands, the same however many bytes have arrived`() {
        val row = fresh.setupRows()[2]

        assertEquals("Not downloaded", row.spokenState(resources))
        assertEquals("Downloading", row.copy(state = SetupModelState.Downloading(1 * mb, 900 * mb)).spokenState(resources))
        assertEquals("Downloading", row.copy(state = SetupModelState.Downloading(800 * mb, 900 * mb)).spokenState(resources))
        assertEquals("Downloaded", row.copy(state = SetupModelState.Done).spokenState(resources))
        assertEquals("Couldn't download", row.copy(state = SetupModelState.Failed).spokenState(resources))
        assertEquals("Too big for this phone", row.copy(state = SetupModelState.TooBig).spokenState(resources))
    }

    @Test
    fun `the kit is one download, counting finished models whole and the running one by its bytes`() {
        val state = fresh.copy(
            setupStarted = true,
            models = listOf(model(detector.id, ModelType.DETECTION, ModelStatus.READY)),
            setupDownload = ModelManager.DownloadProgress(reader.id, 25 * mb, 100 * mb, 25)
        )
        val kit = state.setupKit()

        assertEquals(1_040 * mb, kit.totalBytes)
        assertEquals(65 * mb, kit.downloadedBytes)
        assertEquals(0.0625f, kit.fraction, 0.0001f)
        assertEquals("65 MB of 1.0 GB", kit.progressText(resources))
        assertFalse(kit.downloaded)
    }

    @Test
    fun `a kit not started shows its whole size`() {
        assertEquals("1.0 GB", fresh.setupKit().progressText(resources))
        assertEquals(0f, fresh.setupKit().fraction, 0f)
    }

    @Test
    fun `the kit is downloaded once every model in it is`() {
        val done = fresh.copy(models = listOf(
            model(detector.id, ModelType.DETECTION, ModelStatus.READY),
            model(reader.id, ModelType.OCR, ModelStatus.READY),
            model(translator.id, ModelType.LLM, ModelStatus.READY)
        ))

        assertTrue(done.setupKit().downloaded)
        assertEquals("Downloaded · 1.0 GB", done.setupKit().progressText(resources))
    }

    @Test
    fun `the kit's announcement changes when the download starts and ends, not as bytes arrive`() {
        val early = fresh.copy(setupStarted = true, setupDownload = ModelManager.DownloadProgress(translator.id, 1 * mb, 900 * mb, 0))
        val late = fresh.copy(setupStarted = true, setupDownload = ModelManager.DownloadProgress(translator.id, 800 * mb, 900 * mb, 88))
        val done = fresh.copy(setupStarted = true, setupDownloadsReady = true, models = listOf(
            model(detector.id, ModelType.DETECTION, ModelStatus.READY),
            model(reader.id, ModelType.OCR, ModelStatus.READY),
            model(translator.id, ModelType.LLM, ModelStatus.READY)
        ))

        assertEquals("Reading kit, not downloaded, 1.0 GB", fresh.setupKit().announcement(resources))
        assertEquals("Reading kit, downloading", early.setupKit().announcement(resources))
        assertEquals(early.setupKit().announcement(resources), late.setupKit().announcement(resources))
        assertEquals("Reading kit, downloaded", done.setupKit().announcement(resources))
        assertEquals("Reading kit, download failed", fresh.copy(setupStarted = true, setupError = true).setupKit().announcement(resources))
        assertEquals("Reading kit, download paused", fresh.copy(setupStarted = true, setupPause = KitPause.DataLimit).setupKit().announcement(resources))
        assertEquals(
            "Reading kit, download paused, no connection",
            fresh.copy(setupStarted = true, setupPause = KitPause.Offline).setupKit().announcement(resources)
        )
    }

    @Test
    fun `the kit asks to keep Yomu open while it downloads, not while it is paused`() {
        assertFalse(fresh.setupKit().asksToKeepOpen)
        assertTrue(fresh.copy(setupStarted = true).setupKit().asksToKeepOpen)
        assertFalse(fresh.copy(setupStarted = true, setupPause = KitPause.Offline).setupKit().asksToKeepOpen)
    }

    @Test
    fun `the kit step asks for the download, then Continue once the kit is in`() {
        val done = fresh.copy(models = listOf(
            model(detector.id, ModelType.DETECTION, ModelStatus.READY),
            model(reader.id, ModelType.OCR, ModelStatus.READY),
            model(translator.id, ModelType.LLM, ModelStatus.READY)
        ))

        assertEquals(KitStage.Ready(downloaded = false), fresh.kitStage())
        assertEquals(KitStage.Ready(downloaded = true), done.kitStage())
    }

    @Test
    fun `the kit step asks for nothing while the download runs`() {
        assertEquals(KitStage.Downloading, fresh.copy(setupStarted = true).kitStage())
    }

    @Test
    fun `a failed download asks to try again`() {
        assertEquals(KitStage.Failed, fresh.copy(setupStarted = true, setupError = true).kitStage())
    }

    @Test
    fun `a translator too big for this phone asks for another, not a download that would be refused`() {
        val state = fresh.copy(
            chosenIds = fresh.chosenIds + (ModelType.LLM to huge.id),
            fitBudget = eightGb.copy(totalMemBytes = 4L * 1024 * mb)
        )

        assertEquals(huge, (state.kitStage() as KitStage.TooBig).row.deliverable)
    }

    @Test
    fun `a kit handed to a translator not set up yet asks for that translator's setup`() {
        val state = fresh.copy(
            models = listOf(model(detector.id, ModelType.DETECTION, ModelStatus.READY), model(reader.id, ModelType.OCR, ModelStatus.READY)),
            translatorGroups = listOf(server), setupTranslatorId = server.translatorId
        )

        assertEquals(KitStage.SetUpTranslator(server), state.kitStage())
    }

    @Test
    fun `the kit names the model too big for this phone`() {
        val state = fresh.copy(
            chosenIds = fresh.chosenIds + (ModelType.LLM to huge.id),
            fitBudget = eightGb.copy(totalMemBytes = 4L * 1024 * mb)
        )

        assertEquals(huge, state.setupKit().tooBig?.deliverable)
        assertEquals("Reading kit, a model is too big for this phone", state.setupKit().announcement(resources))
        assertEquals(null, fresh.setupKit().tooBig)
    }

    @Test
    fun `setup is running only between tapping Download and the last model finishing or failing`() {
        assertFalse(fresh.setupRunning)
        assertTrue(fresh.copy(setupStarted = true).setupRunning)
        assertFalse(fresh.copy(setupStarted = true, setupError = true).setupRunning)
        assertFalse(fresh.copy(setupStarted = true, setupDownloadsReady = true).setupRunning)
    }

    @Test
    fun `setup that hands the pages to another translator lists only the reading models`() {
        val state = fresh.copy(translatorGroups = listOf(server), setupTranslatorId = server.translatorId)

        assertEquals(listOf("Bubble finder", "Text reader"), state.setupRows().map { it.slot(resources) })
        assertEquals("140 MB", state.setupKit().progressText(resources))
    }

    @Test
    fun `a translator already taking the pages leaves the phone model out of setup`() {
        val state = fresh.copy(phoneTranslates = false)

        assertEquals(listOf("Bubble finder", "Text reader"), state.setupRows().map { it.slot(resources) })
    }

    @Test
    fun `setup offers each translator with picker entries in place of the phone model`() {
        val state = fresh.copy(translatorGroups = listOf(server))

        assertEquals(listOf(server), state.setupTranslatorOffers())
        assertEquals(server, state.copy(setupTranslatorId = server.translatorId).setupTranslatorGroup())
        assertTrue("nothing to offer once one is chosen", state.copy(setupTranslatorId = server.translatorId).setupTranslatorOffers().isEmpty())
    }

    private fun budget(gib: Long, percent: Int = LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT) =
        FitBudget(gib * 1024 * mb, percent, RuntimeLimits.DEFAULT_CONTEXT_TOKENS)

    @Test
    fun `a phone the recommended model grades Tight on is warned, and can still download`() {
        val state = fresh.copy(fitBudget = budget(3))

        assertTrue(state.setupLowMemory)
        assertNull("the warning never blocks the download", state.setupKit().tooBig)
    }

    @Test
    fun `a phone the recommended model grades Comfortable on is not warned`() {
        assertFalse(fresh.setupLowMemory)
    }

    @Test
    fun `the warning reads the phone at default Performance, not the reader's lowered budget`() {
        assertFalse(fresh.copy(fitBudget = budget(8, percent = 30)).setupLowMemory)
    }

    @Test
    fun `a phone whose memory can't be read is not warned`() {
        assertFalse(fresh.copy(fitBudget = budget(0)).setupLowMemory)
    }

    @Test
    fun `setup that leaves the phone model out does not warn of memory`() {
        val state = fresh.copy(fitBudget = budget(3), translatorGroups = listOf(server), setupTranslatorId = server.translatorId)

        assertFalse(state.setupLowMemory)
    }

    @Test
    fun `choosing Chinese in setup includes pp_ocrv6_zh in the kit rows, size, and readiness`() {
        val chinese = fresh.copy(setupSourceLanguage = SourceLanguage.CHINESE)
        val rows = chinese.setupRows()

        assertEquals(listOf("Bubble finder", "Text reader", "Chinese text reader", "Translator"), rows.map { it.slot(resources) })
        assertEquals(listOf(detector, reader, zhReader, translator), rows.map { it.deliverable })
        assertEquals((40 + 100 + 22 + 900) * mb, chinese.setupKit().totalBytes)
        assertEquals("22 MB", rows[2].detail(resources))

        val baseReady = chinese.copy(
            models = listOf(
                model(detector.id, ModelType.DETECTION, ModelStatus.READY),
                model(reader.id, ModelType.OCR, ModelStatus.READY),
                model(translator.id, ModelType.LLM, ModelStatus.READY)
            )
        )
        assertFalse(baseReady.setupKit().downloaded)
        assertTrue(baseReady.copy(models = baseReady.models + model(zhReader.id, ModelType.OCR, ModelStatus.READY)).setupKit().downloaded)
    }

    @Test
    fun `choosing Japanese or Korean in setup never includes pp_ocrv6_zh in the kit`() {
        for (source in listOf(SourceLanguage.JAPANESE, SourceLanguage.KOREAN)) {
            val rows = fresh.copy(setupSourceLanguage = source).setupRows()
            assertEquals(listOf("Bubble finder", "Text reader", "Translator"), rows.map { it.slot(resources) })
            assertTrue(rows.none { it.deliverable.id == Constants.PP_OCRV6_ZH_MODEL_ID })
        }
    }
}
