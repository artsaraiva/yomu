package com.yomu.app

import android.app.ActivityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslatableBubble
import com.yomu.core.TranslatablePage
import com.yomu.ml.LlamaBridge
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.translation.deadTranslationReason
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IndexSmokeTest {
    /** Direct model calls isolate the language instruction from OCR. The fixtures are original dialogue. */
    @Test
    fun translateControls(): Unit = runBlocking {
        val prompts = mapOf(
            SourceLanguage.KOREAN to listOf("오늘은 학교에 가지 마.", "기차는 세 시에 출발해."),
            SourceLanguage.CHINESE to listOf("今天别去学校。", "火车三点出发。")
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val budget = FitBudget(
            ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem,
            LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT,
            RuntimeLimits.DEFAULT_CONTEXT_TOKENS
        )
        val weights = File(context.filesDir, indexOption.ggufFileName)
        File("/data/local/tmp/yomu-speed/models/llm", indexOption.ggufFileName).copyTo(weights, overwrite = true)
        val profile = LlmModelCatalog.profileFor(indexOption, context.filesDir, indexOption.generationDefaults, RuntimeLimits(), budget)
        val slot = LlamaTranslationBridge(LlamaBridge(context), profile, indexInstruction = mode != "yomu")
        val file = File(context.filesDir, "smoke_$mode.jsonl").apply { writeText("") }
        try {
            check(slot.ensureReady())
            for ((source, lines) in prompts) {
                val panel = lines.mapIndexed { i, text -> TranslatableBubble(i, text) }
                for (target in TargetLanguage.entries) {
                    slot.endSession()
                    val output = slot.translatePage(TranslatablePage(listOf(panel), target, source))
                    for (bubble in panel) {
                        val answer = output.byId[bubble.bubbleId]
                        val row = JSONObject().apply {
                            put("source", source.code)
                            put("target", target.code)
                            put("text", bubble.sourceText)
                            put("reply", answer ?: JSONObject.NULL)
                            put("status", output.outcome.name)
                            put("problem", deadTranslationReason(answer, source))
                        }
                        file.appendText("$row\n")
                    }
                }
            }
            check(file.readLines().size == prompts.values.sumOf { it.size } * TargetLanguage.entries.size)
        } finally {
            slot.close()
            weights.delete()
        }
    }
}
