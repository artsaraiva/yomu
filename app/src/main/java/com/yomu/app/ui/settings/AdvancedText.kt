package com.yomu.app.ui.settings

import com.yomu.app.db.entities.ModelType
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.ResourceLimit
import com.yomu.core.GenerationBound
import com.yomu.core.RuntimeLimits
import kotlin.math.abs

/** The Advanced page's sections, in the order it lists them (#549). */
internal enum class AdvancedSection(val title: String, val appliedNote: String? = null) {
    BubbleFinding("Bubble finding", "Applied on the next page"),
    TextReading("Text reading"),
    Generation("Generation", "Applied on the next page"),
    Performance("Performance", "Applied on the next page"),
    LiveUsage("Live usage")
}

/** The one line a closed section shows about its current state. */
internal fun SettingsUiState.summary(section: AdvancedSection): String = when (section) {
    AdvancedSection.BubbleFinding -> {
        val threshold = thresholdText(detectionThreshold)
        "${selectedName(ModelType.DETECTION)} · threshold ${if (threshold.default == null) "at default" else threshold.value}"
    }
    AdvancedSection.TextReading -> selectedName(ModelType.OCR)
    AdvancedSection.Generation -> "Sampler · ${if (generationOverridden) "changed from this model's defaults" else "this model's defaults"}"
    AdvancedSection.Performance -> {
        val threads = resourceLimits.getValue(ResourceLimit.THREADS)
        "$threads ${if (threads == 1) "thread" else "threads"} · ${resourceLimits.getValue(ResourceLimit.CONTEXT_TOKENS)} tokens · " +
            "${resourceLimits.getValue(ResourceLimit.FIT_BUDGET_PERCENT)}% memory"
    }
    AdvancedSection.LiveUsage -> "Memory, CPU and the last page's time"
}

private fun SettingsUiState.selectedName(type: ModelType): String =
    deliverables[type].orEmpty().firstOrNull { it.id == selectedIds[type] }?.name ?: "No model selected"

/** Whether [section] holds a value off its default, which is when its Reset does anything. */
internal fun SettingsUiState.canReset(section: AdvancedSection): Boolean = when (section) {
    AdvancedSection.BubbleFinding -> detectionThreshold != DetectionThresholdStore.DEFAULT
    AdvancedSection.Generation -> generationOverridden
    AdvancedSection.Performance -> ResourceLimit.entries.any { resourceLimits[it] != it.default }
    AdvancedSection.TextReading, AdvancedSection.LiveUsage -> false
}

/** One message naming every stored value in [labels] that was recovered to its default, or null for none. */
internal fun recoveryWarning(labels: List<String>): String? =
    labels.takeIf { it.isNotEmpty() }?.let { "Some saved settings were invalid and are using their defaults: ${it.joinToString()}." }

/** What a slider row says beside its label: the value now, and the default only while the value differs from it. */
internal data class SliderText(val value: String, val default: String?)

private fun <T> sliderText(value: T, default: T, format: (T) -> String): SliderText =
    SliderText(format(value), format(default).takeIf { value != default })

internal fun limitText(limit: ResourceLimit, value: Int, cores: Int = RuntimeLimits.MAX_THREADS): SliderText =
    sliderText(value, limit.default) {
        when (limit) {
            ResourceLimit.THREADS -> "$it of $cores cores"
            ResourceLimit.CONTEXT_TOKENS -> "$it tokens"
            ResourceLimit.FIT_BUDGET_PERCENT -> "$it% of this phone"
        }
    }

internal fun thresholdText(value: Float): SliderText = sliderText(value, DetectionThresholdStore.DEFAULT) { "%.2f".format(it) }

/**
 * [default] is the selected model's own sampling, not the bound's, since each model's maker recommends its own. It may
 * sit between two steps (a 0.05 temperature on a 0.1 slider), where it is written out in full so it never reads the
 * same as the value beside it; and a step computed as `min + n × step` may miss it by float error, which is no change.
 */
internal fun generationText(bound: GenerationBound, value: Float, default: Float): SliderText {
    val decimals = bound.step.toString().substringAfter('.', "").trimEnd('0').length
    val shown = "%.${decimals}f".format(value)
    if (abs(value - default) < bound.step / 100) return SliderText(shown, default = null)
    return SliderText(shown, "%.${decimals}f".format(default).takeIf { it != shown } ?: default.toString())
}

/** "TOP_K" → "Top-k". Rendered from the bound so a new entry needs no label literal (#196). */
internal val GenerationBound.label: String
    get() = name.lowercase().replace('_', '-').replaceFirstChar { it.uppercase() }

internal val GenerationBound.consequence: String
    get() = when (this) {
        GenerationBound.TEMPERATURE -> "Lower keeps to the likeliest wording, higher varies it."
        GenerationBound.TOP_K -> "How many candidate words each step picks from. On the phone only."
        GenerationBound.TOP_P -> "Lower drops more of the unlikely words."
    }

internal val ResourceLimit.label: String
    get() = when (this) {
        ResourceLimit.THREADS -> "Threads"
        ResourceLimit.CONTEXT_TOKENS -> "Context size"
        ResourceLimit.FIT_BUDGET_PERCENT -> "Memory budget"
    }

/** What a limit's slider says below it: what moving it costs, or a [warning] the slider shows in the error colour. */
internal data class LimitCaption(val text: String, val warning: Boolean = false)

/**
 * The caption under [limit]'s slider at [value]. A memory budget above the shipped default warns (#595): the S23 kills
 * that set the default don't move with the slider, so the larger models it lets in may close Yomu.
 */
internal fun limitCaption(limit: ResourceLimit, value: Int): LimitCaption {
    val default = LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT
    if (limit == ResourceLimit.FIT_BUDGET_PERCENT && value > default) return LimitCaption("Above $default%, larger models may close Yomu.", warning = true)
    return LimitCaption(limit.consequence)
}

private val ResourceLimit.consequence: String
    get() = when (this) {
        ResourceLimit.THREADS -> "Fewer keeps the phone responsive but translates slower."
        ResourceLimit.CONTEXT_TOKENS -> "Smaller uses less memory; a long page may go line by line."
        ResourceLimit.FIT_BUDGET_PERCENT -> "Models that need more are not offered."
    }
