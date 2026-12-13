package com.yomu.app.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import com.yomu.app.R
import com.yomu.app.db.entities.ModelType
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.ResourceLimit
import com.yomu.core.GenerationBound
import com.yomu.core.RuntimeLimits
import kotlin.math.abs

/** The Advanced page's sections, in the order it lists them (#549). */
internal enum class AdvancedSection(@StringRes val title: Int, @StringRes val appliedNote: Int? = null) {
    BubbleFinding(R.string.translator_section_bubble_finding, R.string.translator_section_applied_next_page),
    TextReading(R.string.translator_section_text_reading),
    Generation(R.string.translator_section_generation, R.string.translator_section_applied_next_page),
    Performance(R.string.translator_section_performance, R.string.translator_section_applied_next_page),
    LiveUsage(R.string.translator_section_live_usage)
}

/** The one line a closed section shows about its current state. */
internal fun SettingsUiState.summary(resources: Resources, section: AdvancedSection): String = when (section) {
    AdvancedSection.BubbleFinding -> {
        val threshold = thresholdText(detectionThreshold)
        val detector = selectedName(resources, ModelType.DETECTION)
        if (threshold.default == null) resources.getString(R.string.translator_summary_bubble_finding_default, detector)
        else resources.getString(R.string.translator_summary_bubble_finding_changed, detector, threshold.value)
    }
    AdvancedSection.TextReading -> selectedName(resources, ModelType.OCR)
    AdvancedSection.Generation -> resources.getString(
        if (generationOverridden) R.string.translator_summary_generation_changed else R.string.translator_summary_generation_default
    )
    AdvancedSection.Performance -> {
        val threads = resourceLimits.getValue(ResourceLimit.THREADS)
        resources.getQuantityString(
            R.plurals.translator_summary_performance, threads,
            threads, resourceLimits.getValue(ResourceLimit.CONTEXT_TOKENS), resourceLimits.getValue(ResourceLimit.FIT_BUDGET_PERCENT)
        )
    }
    AdvancedSection.LiveUsage -> resources.getString(R.string.translator_summary_live_usage)
}

private fun SettingsUiState.selectedName(resources: Resources, type: ModelType): String =
    deliverables[type].orEmpty().firstOrNull { it.id == selectedIds[type] }?.name ?: resources.getString(R.string.translator_no_model_selected)

/** Whether [section] holds a value off its default, which is when its Reset does anything. */
internal fun SettingsUiState.canReset(section: AdvancedSection): Boolean = when (section) {
    AdvancedSection.BubbleFinding -> detectionThreshold != DetectionThresholdStore.DEFAULT
    AdvancedSection.Generation -> generationOverridden
    AdvancedSection.Performance -> ResourceLimit.entries.any { resourceLimits[it] != it.default }
    AdvancedSection.TextReading, AdvancedSection.LiveUsage -> false
}

/** One message naming every stored value in [labels] that was recovered to its default, or null for none. */
internal fun recoveryWarning(resources: Resources, labels: List<String>): String? =
    labels.takeIf { it.isNotEmpty() }?.let { resources.getString(R.string.translator_recovery_warning, it.joinToString()) }

/** What a slider row says beside its label: the value now, and the default only while the value differs from it. */
internal data class SliderText(val value: String, val default: String?)

private fun <T> sliderText(value: T, default: T, format: (T) -> String): SliderText =
    SliderText(format(value), format(default).takeIf { value != default })

internal fun limitText(resources: Resources, limit: ResourceLimit, value: Int, cores: Int = RuntimeLimits.MAX_THREADS): SliderText =
    sliderText(value, limit.default) {
        when (limit) {
            ResourceLimit.THREADS -> resources.getString(R.string.translator_limit_threads_value, it, cores)
            ResourceLimit.CONTEXT_TOKENS -> resources.getString(R.string.translator_limit_tokens_value, it)
            ResourceLimit.FIT_BUDGET_PERCENT -> resources.getString(R.string.translator_limit_budget_value, it)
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

@get:StringRes
internal val GenerationBound.consequence: Int
    get() = when (this) {
        GenerationBound.TEMPERATURE -> R.string.translator_generation_temperature_consequence
        GenerationBound.TOP_K -> R.string.translator_generation_top_k_consequence
        GenerationBound.TOP_P -> R.string.translator_generation_top_p_consequence
    }

@get:StringRes
internal val ResourceLimit.label: Int
    get() = when (this) {
        ResourceLimit.THREADS -> R.string.translator_limit_threads
        ResourceLimit.CONTEXT_TOKENS -> R.string.translator_limit_context
        ResourceLimit.FIT_BUDGET_PERCENT -> R.string.translator_limit_budget
    }

/** What a limit's slider says below it: what moving it costs, or a [warning] the slider shows in the error colour. */
internal data class LimitCaption(val text: String, val warning: Boolean = false)

/**
 * The caption under [limit]'s slider at [value]. A memory budget above the shipped default warns (#595): the S23 kills
 * that set the default don't move with the slider, so the larger models it lets in may close Yomu.
 */
internal fun limitCaption(resources: Resources, limit: ResourceLimit, value: Int): LimitCaption {
    val default = LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT
    if (limit == ResourceLimit.FIT_BUDGET_PERCENT && value > default) {
        return LimitCaption(resources.getString(R.string.translator_limit_budget_warning, default), warning = true)
    }
    return LimitCaption(resources.getString(limit.consequence))
}

@get:StringRes
private val ResourceLimit.consequence: Int
    get() = when (this) {
        ResourceLimit.THREADS -> R.string.translator_limit_threads_consequence
        ResourceLimit.CONTEXT_TOKENS -> R.string.translator_limit_context_consequence
        ResourceLimit.FIT_BUDGET_PERCENT -> R.string.translator_limit_budget_consequence
    }
