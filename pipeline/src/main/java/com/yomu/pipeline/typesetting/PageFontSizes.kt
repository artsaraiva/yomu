package com.yomu.pipeline.typesetting

/**
 * The sizes one page's bubbles fit at. Bubbles are drawn as their translations arrive and never move afterwards, so
 * each is held near the median of the bubbles typeset so far, itself included, rather than the finished page's.
 */
class PageFontSizes {
    private val fits = mutableListOf<Float>()

    /**
     * Records [fit], the largest size a bubble's text fits its area at, and returns the largest size the page lets it
     * have. Only a roomy bubble is pulled, down: raising a tight one would grow its box over the art.
     */
    internal fun ceilingFor(fit: Float): Float {
        fits.add(fit)
        val sorted = fits.sorted()
        val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2f
        return median * BAND_ABOVE_MEDIAN
    }

    private companion object {
        const val BAND_ABOVE_MEDIAN = 1.15f
    }
}
