package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.LlmModelCatalog
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What Home and Start reading show after a crash (#594): the model that closed Yomu and why, and the smaller rung
 * offered in its place with the download it needs, or no rung when none is smaller.
 */
data class CrashOffer(val crashed: SlotDeliverable, val cause: CrashCause, val switchTo: SlotDeliverable?, val downloadBytes: Long = 0L)

/**
 * The reader's way back after a phone model closed Yomu (ADR-0026): an offer of a smaller rung, never a switch made for
 * them. Accepting picks it through the pending mechanism; declining keeps the model.
 */
@Singleton
class CrashRecovery @Inject constructor(
    private val net: CrashNet,
    private val slots: ModelSlotSelection,
    private val models: ModelManager
) {
    /**
     * The unanswered crash of the translation model in use, with the highest rung of [ladder] that needs less memory
     * than it and that the reader can pick now. Null when there is no crash, or the reader has since left that model.
     */
    fun offer(totalMemBytes: Long, statuses: Map<String, ModelStatus>, ladder: List<String> = LlmModelCatalog.LADDER): CrashOffer? {
        val crash = net.unanswered()?.takeIf { it.modelId == slots.selectedId(ModelType.LLM) } ?: return null
        val options = slots.deliverables(ModelType.LLM)
        val crashed = options.firstOrNull { it.id == crash.modelId } ?: return null
        val switchTo = smallerRung(crash.modelId, totalMemBytes, ladder)?.let { id -> options.firstOrNull { it.id == id } }
        val download = switchTo?.takeIf { statuses[it.id] != ModelStatus.READY }?.sizeBytes ?: 0L
        return CrashOffer(crashed, crash.cause, switchTo, download)
    }

    /**
     * Answers the crash, so it isn't offered again until another. Accepting picks the offered rung through
     * [ModelSlotSelection.pick] and returns its id, which the caller downloads if it waits as pending; declining, or a
     * pick refused, returns null.
     */
    suspend fun answer(accept: Boolean, totalMemBytes: Long, ladder: List<String> = LlmModelCatalog.LADDER): String? {
        val crash = net.unanswered() ?: return null
        net.answer()
        if (!accept) return null
        val id = smallerRung(crash.modelId, totalMemBytes, ladder) ?: return null
        return id.takeIf { slots.pick(ModelType.LLM, it, models.getModel(it)?.status, totalMemBytes) }
    }

    // The ladder runs lowest memory first, so the last rung that qualifies is the highest.
    private fun smallerRung(crashedId: String, totalMemBytes: Long, ladder: List<String>): String? {
        val crashed = LlmModelCatalog.fromId(crashedId) ?: return null
        val budget = slots.fitBudget(totalMemBytes)
        val needed = LlmModelCatalog.neededBytes(crashed, budget)
        return ladder.mapNotNull(LlmModelCatalog::fromId)
            .lastOrNull { LlmModelCatalog.neededBytes(it, budget) < needed && slots.pickable(ModelType.LLM, it.id, totalMemBytes) }
            ?.id
    }
}
