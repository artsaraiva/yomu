package com.yomu.app

import androidx.test.platform.app.InstrumentationRegistry
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.core.Constants
import com.yomu.core.GenerationParams
import com.yomu.core.PageTranslation
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslatablePage
import com.yomu.core.TranslationSlot
import com.yomu.ml.LlamaBridge
import com.yomu.ml.LlamaTranslationBridge
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal val mode = InstrumentationRegistry.getArguments().getString("indexMode", "line").also {
    require(it in listOf("line", "maker", "yomu"))
}

/** Test-only entry. No catalog, settings, or default changes. */
internal val indexOption = checkNotNull(LlmModelCatalog.fromId(Constants.QWEN35_2B_MODEL_ID)).copy(
    id = "index_2b_$mode",
    displayName = "Index-Translate 2B",
    ggufFileName = "index_2b_q4_k_m.gguf",
    sizeBytes = 1_312_164_352L,
    idKeyedBatch = mode != "line",
    generationDefaults = GenerationParams(temperature = 0f, topK = 1, topP = 1f, seed = 7)
)

/** Capture the actual panels in memory during the timed run. Write replies locally between runs. */
internal class IndexTrial(
    private val slot: LlamaTranslationBridge,
    private val file: File
) : TranslationSlot by slot {
    private val pages = linkedMapOf<String, TranslatablePage>()
    private var input: TranslatablePage? = null
    private lateinit var output: PageTranslation

    override suspend fun translatePage(page: TranslatablePage, onBubble: (Int, String) -> Unit): PageTranslation {
        input = page
        return slot.translatePage(page, onBubble).also { output = it }
    }

    fun record(name: String) {
        val source = input ?: return
        pages[name] = source
        input = null
        write("benchmark", name, source, output)
    }

    private fun write(mode: String, name: String, page: TranslatablePage, reply: PageTranslation) {
        val lines = JSONArray()
        for (b in page.panels.flatten()) lines.put(JSONObject().apply {
            put("id", b.bubbleId)
            put("source", b.sourceText)
            put("answer", reply.byId[b.bubbleId] ?: JSONObject.NULL)
        })
        val row = JSONObject().apply {
            put("mode", mode)
            put("name", name)
            put("target", page.targetLanguage.code)
            put("status", reply.outcome.name)
            put("fallback", reply.batchOverflowFallback)
            put("elapsed", reply.durationMs)
            put("lines", lines)
        }
        file.appendText("$row\n")
    }

    /** Preserve each OCR input, use the same loaded weights and clear conversation state across prompts. */
    suspend fun compare(native: LlamaBridge) {
        val sample = pages.entries.first { it.key == "bourei-p04.jpg" }
        for (target in TargetLanguage.entries.filter { it != TargetLanguage.ENGLISH }) {
            slot.endSession()
            val page = sample.value.copy(targetLanguage = target)
            write("language", sample.key, page, slot.translatePage(page))
        }
        if (mode != "line") return
        for (maker in listOf(true, false)) {
            val batch = LlamaTranslationBridge(native, slot.activeProfile.copy(idKeyedBatch = true), indexInstruction = maker)
            for ((key, page) in pages) {
                batch.endSession()
                write(if (maker) "maker" else "yomu", key, page, batch.translatePage(page))
            }
        }
    }
}
