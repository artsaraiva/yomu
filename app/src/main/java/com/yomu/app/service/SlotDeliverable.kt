package com.yomu.app.service

import com.yomu.app.translation.DeliverableSpeed
import com.yomu.core.TargetLanguage

/** One model a slot's picker lists, as every picking surface shows it. */
data class SlotDeliverable(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val licence: String,
    val experimental: Boolean = false,
    val speedOverride: DeliverableSpeed? = null,
    /** Null for the reading models, which write no language. */
    val multilingual: Boolean? = null
) {
    val languageLabel: String? get() = multilingual?.let { if (it) "${TargetLanguage.entries.size} languages" else "English only" }

    /** Read off the download size unless the entry states its own, so a reader is told the same thing on every device. */
    val speed: DeliverableSpeed
        get() = speedOverride ?: when {
            sizeBytes <= FAST_MAX_BYTES -> DeliverableSpeed.FAST
            sizeBytes <= MEDIUM_MAX_BYTES -> DeliverableSpeed.MEDIUM
            else -> DeliverableSpeed.SLOW
        }

    val slow: Boolean get() = speed == DeliverableSpeed.SLOW

    companion object {
        private const val GB = 1024L * 1024 * 1024
        private const val FAST_MAX_BYTES = 3 * GB / 2
        private const val MEDIUM_MAX_BYTES = 7 * GB / 2
    }
}
