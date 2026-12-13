package com.yomu.app.detection

import androidx.annotation.StringRes
import com.yomu.app.R
import kotlin.math.abs

/**
 * The reading panel's three named detection thresholds (#551). A lower threshold keeps fainter boxes,
 * so [MORE] sits below the default and [FEWER] above it.
 */
enum class BubblesFound(@StringRes val label: Int, val threshold: Float) {
    FEWER(R.string.service_bubbles_found_fewer, 0.40f),
    DEFAULT(R.string.service_bubbles_found_default, DetectionThresholdStore.DEFAULT),
    MORE(R.string.service_bubbles_found_more, 0.15f);

    companion object {
        /** The choice stored as [threshold], or null for a value from the Pipeline slider that matches none. */
        fun of(threshold: Float): BubblesFound? = entries.firstOrNull { abs(it.threshold - threshold) < 1e-3f }
    }
}
