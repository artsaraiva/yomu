package com.yomu.pipeline

/** Times a page's stages in order, each from the end of the one before; [startTime] is when the page reached the pipeline. */
internal class StageClock {
    val startTime = System.currentTimeMillis()
    val stageTimesMs = linkedMapOf<TranslationPipeline.Stage, Long>()
    private var stageStart = startTime

    /** Starts the next stage now, so what ran since the last one ended, such as loading the vision models, is left out. */
    fun restart() {
        stageStart = System.currentTimeMillis()
    }

    /** Records [stage] as having run from the last stage's end until now, and starts the next stage now. */
    fun end(stage: TranslationPipeline.Stage) {
        val now = System.currentTimeMillis()
        stageTimesMs[stage] = now - stageStart
        stageStart = now
    }
}
