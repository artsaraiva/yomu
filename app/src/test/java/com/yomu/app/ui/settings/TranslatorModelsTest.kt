package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.DeliverableSpeed
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.Translator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** How the Translator page lists the phone's models and names what takes the pages (#548). */
@RunWith(RobolectricTestRunner::class)
class TranslatorModelsTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val gb = 1024L * 1024 * 1024
    private val catalog = listOf("a", "b", "c", "d", "e", "f").map { SlotDeliverable(it, "Model $it", gb, "MIT", multilingual = true) }

    private fun group(
        statuses: Map<String, ModelStatus> = emptyMap(),
        busy: Set<String> = emptySet(),
        tooBig: Set<String> = emptySet()
    ) = phoneModels(catalog, statuses, busy) { it.id !in tooBig }

    private fun PhoneModels.ids() = listOf(downloaded, toDownload, tooBig).map { group -> group.map { it.id } }

    @Test
    fun `downloaded models lead and the rest are offered to download`() {
        val groups = group(statuses = mapOf("c" to ModelStatus.READY))

        assertEquals(listOf(listOf("c"), listOf("a", "b", "d", "e", "f"), emptyList()), groups.ids())
    }

    @Test
    fun `models that need more memory than the phone has are set apart`() {
        val groups = group(tooBig = setOf("a", "f"))

        assertEquals(listOf(emptyList(), listOf("b", "c", "d", "e"), listOf("a", "f")), groups.ids())
    }

    @Test
    fun `a downloaded model stays with the downloaded ones when it no longer fits, so it can be deleted`() {
        val groups = group(statuses = mapOf("a" to ModelStatus.READY), tooBig = setOf("a"))

        assertEquals(listOf("a"), groups.downloaded.map { it.id })
        assertEquals(emptyList<String>(), groups.tooBig.map { it.id })
    }

    @Test
    fun `a model that stops fitting while it downloads keeps its row, and with it Cancel`() {
        val groups = group(busy = setOf("f"), tooBig = setOf("f"))

        assertEquals(listOf("a", "b", "c", "d", "e", "f"), groups.toDownload.map { it.id })
        assertEquals(emptyList<String>(), groups.tooBig.map { it.id })
    }

    @Test
    fun `every model is in exactly one group`() {
        val groups = group(statuses = mapOf("b" to ModelStatus.READY, "d" to ModelStatus.DOWNLOADING), busy = setOf("d"), tooBig = setOf("e"))

        assertEquals(catalog.map { it.id }.sorted(), groups.ids().flatten().sorted())
    }

    @Test
    fun `a model's tags are its speed and the languages it writes`() {
        val six = SlotDeliverable("q", "Qwen", gb, "Apache-2.0", multilingual = true)
        val english = SlotDeliverable("c", "CAT", gb, "MIT", speedOverride = DeliverableSpeed.SLOW, multilingual = false)

        assertEquals(listOf("Fast", "6 languages"), modelTags(resources, six))
        assertEquals(listOf("Slow", "English only"), modelTags(resources, english))
    }

    @Test
    fun `a downloaded model's line says whether it is in use, then its size`() {
        val model = catalog.first()

        assertEquals("In use · 1.0 GB", downloadedLine(resources, model, inUse = true, languageBlock = null, FitGrade.COMFORTABLE))
        assertEquals("Downloaded · 1.0 GB", downloadedLine(resources, model, inUse = false, languageBlock = null, FitGrade.COMFORTABLE))
        assertEquals(
            "Downloaded · 1.0 GB · Can't write Spanish",
            downloadedLine(resources, model, inUse = false, languageBlock = "Can't write Spanish", FitGrade.COMFORTABLE)
        )
    }

    @Test
    fun `a downloaded model that doesn't fit comfortably says so`() {
        val model = catalog.first()

        assertEquals("In use · 1.0 GB · Tight fit: may close Yomu", downloadedLine(resources, model, inUse = true, languageBlock = null, FitGrade.TIGHT))
        assertEquals("Downloaded · 1.0 GB · Needs more memory", downloadedLine(resources, model, inUse = false, languageBlock = null, FitGrade.WONT_FIT))
    }

    @Test
    fun `a model to download says nothing until something is happening to it`() {
        val fits = FitGrade.COMFORTABLE
        assertNull(downloadNote(resources, ModelStatus.AVAILABLE, progress = null, pending = false, languageBlock = null, fits))
        assertEquals("Downloading 42% · Takes over when downloaded", downloadNote(resources, ModelStatus.DOWNLOADING, 42, pending = true, languageBlock = null, fits))
        assertEquals("Couldn't download", downloadNote(resources, ModelStatus.ERROR, null, pending = false, languageBlock = null, fits))
        assertEquals("Can't write Spanish", downloadNote(resources, ModelStatus.AVAILABLE, null, pending = false, languageBlock = "Can't write Spanish", fits))
    }

    @Test
    fun `a Tight model to download warns that it may close Yomu`() {
        assertEquals("Tight fit: may close Yomu", downloadNote(resources, ModelStatus.AVAILABLE, null, pending = false, languageBlock = null, FitGrade.TIGHT))
        assertEquals(
            "Downloading 42% · Takes over when downloaded · Tight fit: may close Yomu",
            downloadNote(resources, ModelStatus.DOWNLOADING, 42, pending = true, languageBlock = null, FitGrade.TIGHT)
        )
    }

    @Test
    fun `a model's detail holds what left its card`() {
        val plain = SlotDeliverable("q", "Qwen", gb, "Apache-2.0", multilingual = true)

        assertEquals(listOf("1.0 GB", "Licence: Apache-2.0"), modelFacts(resources, plain, FitGrade.COMFORTABLE))
        assertEquals(listOf("1.0 GB", "Licence: Apache-2.0", "Tight fit: may close Yomu"), modelFacts(resources, plain, FitGrade.TIGHT))
        assertEquals(
            listOf("1.0 GB", "Licence: Apache-2.0", "Experimental", "Needs more memory than this phone has"),
            modelFacts(resources, plain.copy(experimental = true), FitGrade.WONT_FIT)
        )
    }

    @Test
    fun `the folded row says how many models it holds`() {
        assertEquals("3 models need more memory than this phone has", tooBigLabel(resources, 3))
        assertEquals("1 model needs more memory than this phone has", tooBigLabel(resources, 1))
    }

    @Test
    fun `the page lists the ladder and the reader's own models until Show all models is on`() {
        val rung = SlotDeliverable(LlmModelCatalog.LADDER.first(), "Rung", gb, "Apache-2.0", multilingual = true)
        val downloaded = ModelEntity("e", "e", ModelType.LLM, "e.gguf", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false)
        val state = SettingsUiState(
            deliverables = mapOf(ModelType.LLM to catalog + rung),
            selectedIds = mapOf(ModelType.LLM to "b"),
            pendingIds = mapOf(ModelType.LLM to "c"),
            downloads = mapOf("d" to 40),
            models = listOf(downloaded),
            recommendation = Recommendation(rung.id)
        )

        assertEquals(listOf(rung.id, "b", "c", "d", "e"), state.listedModels().map { it.id })
        assertEquals(listOf(rung.id) + catalog.map { it.id }, state.copy(showAllModels = true).listedModels().map { it.id })
    }

    private val phone = Translator.ON_DEVICE_ID
    private val server = Translator.NETWORK_ID
    private val registered = mapOf("third" to "Third")

    @Test
    fun `registered sides sit between the phone and the server, and none leaves the two`() {
        assertEquals(listOf(phone, "third", "fourth", server), pageSides(listOf("third", "fourth")))
        assertEquals(listOf(phone, server), pageSides(emptyList()))
        assertEquals(listOf("On this phone", "Third", "Your server"), pageSides(listOf("third")).map { sideLabel(resources, it, registered) })
    }

    @Test
    fun `the page opens on the side that takes the next page`() {
        val sides = pageSides(listOf("third"))

        assertEquals(phone, openingSide(phone, sides))
        assertEquals(server, openingSide(server, sides))
        assertEquals("third", openingSide("third", sides))
        assertEquals("a translator with no side of its own", phone, openingSide("fourth", sides))
    }

    @Test
    fun `a side that doesn't have the pages yet says who does and what hands them over`() {
        assertNull(sideNote(resources, phone, activeTranslator = phone, serverReady = false))
        assertNull(sideNote(resources, server, activeTranslator = server, serverReady = true))
        assertEquals(
            "Your server translates the pages until you pick a model here.",
            sideNote(resources, phone, activeTranslator = server, serverReady = true)
        )
        assertEquals(
            "Another translator has the pages until you pick a model here.",
            sideNote(resources, phone, activeTranslator = "fourth", serverReady = false)
        )
        assertEquals(
            "Pages translate on this phone until your server is connected and a model is picked.",
            sideNote(resources, server, activeTranslator = phone, serverReady = false)
        )
        assertEquals(
            "Your server is ready, and pages still translate on this phone.",
            sideNote(resources, server, activeTranslator = phone, serverReady = true)
        )
    }

    @Test
    fun `a registered translator is named wherever it has the pages`() {
        assertNull(sideNote(resources, "third", activeTranslator = "third", serverReady = false, registered))
        assertEquals("Third translates the pages until you pick a model here.", sideNote(resources, phone, "third", serverReady = false, registered))
        assertEquals(
            "Third translates the pages until your server is connected and a model is picked.",
            sideNote(resources, server, "third", serverReady = false, registered)
        )
        assertEquals("Your server is ready, and Third still translates the pages.", sideNote(resources, server, "third", serverReady = true, registered))
        assertEquals("This phone translates the pages until Third can take them.", sideNote(resources, "third", phone, serverReady = false, registered))
        assertEquals("Your server translates the pages until Third can take them.", sideNote(resources, "third", server, serverReady = true, registered))
    }
}
