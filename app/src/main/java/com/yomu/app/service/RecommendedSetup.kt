package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.TranslationModelSelection
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The model Yomu recommends for this phone, [id], and what "Use recommended for this phone" changes to reach it (#591):
 * the model it switches to, if any, with its download, and whether it resets Performance.
 */
data class Recommendation(val id: String, val switchTo: SlotDeliverable? = null, val downloadBytes: Long = 0L, val resetsLimits: Boolean = false) {
    /** Whether the reader is on the recommended setup, so using it would change nothing. */
    val inUse: Boolean get() = switchTo == null && !resetsLimits
}

/**
 * "Use recommended for this phone" (#591, ADR-0026): back to the recommended model at default Performance in one tap. It
 * deletes nothing, and leaves sampling, the target language and the server translator alone.
 */
@Singleton
class RecommendedSetup @Inject constructor(
    private val slots: ModelSlotSelection,
    private val translation: TranslationModelSelection,
    private val models: ModelManager
) {
    /**
     * The recommended model, and what [use] changes for a reader on [current], the model they have or are waiting on:
     * the switch to it and the reset of the resource limits, each only when it changes something.
     */
    fun recommendation(
        totalMemBytes: Long,
        statuses: Map<String, ModelStatus>,
        current: String? = slots.pendingId(ModelType.LLM) ?: slots.selectedId(ModelType.LLM)
    ): Recommendation {
        val recommended = slots.recommendedId(totalMemBytes)
        val switchTo = slots.deliverables(ModelType.LLM).firstOrNull { it.id == recommended && it.id != current }
        val download = switchTo?.takeIf { statuses[it.id] != ModelStatus.READY }?.sizeBytes ?: 0L
        return Recommendation(recommended, switchTo, download, ResourceLimit.entries.any { translation.resourceLimit(it) != it.default })
    }

    /**
     * Resets the resource limits and picks the recommended model through [ModelSlotSelection.pick], so one that isn't
     * downloaded waits as pending while the model in use keeps translating. False when the pick is refused.
     */
    suspend fun use(totalMemBytes: Long): Boolean {
        val recommended = slots.recommendedId(totalMemBytes)
        // Reset first: the recommended model is worked out at default Performance, which the reader's limits may refuse.
        translation.resetResourceLimits()
        return slots.pick(ModelType.LLM, recommended, models.getModel(recommended)?.status, totalMemBytes)
    }
}
