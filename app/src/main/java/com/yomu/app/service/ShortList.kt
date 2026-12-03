package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.translation.LlmModelCatalog

/**
 * The translation models the picker lists (#593, ADR-0026), out of [deliverables]: the [ladder]'s rungs, plus the
 * reader's own models, so a reader who doesn't know local models isn't faced with the whole catalog. The reader's own
 * are the ones in [kept] (in use, chosen or waiting to take over) and any downloaded or downloading ([statuses]), so
 * none of them is out of reach, nor its Delete or Cancel. [showAll] lists every deliverable. Either way the
 * recommended model, [recommendedId], comes first, and the rest keep catalog order.
 */
fun shortList(
    deliverables: List<SlotDeliverable>,
    recommendedId: String?,
    kept: Set<String>,
    statuses: Map<String, ModelStatus>,
    showAll: Boolean,
    ladder: List<String> = LlmModelCatalog.LADDER
): List<SlotDeliverable> {
    val onPhone = statuses.filterValues { it == ModelStatus.READY || it == ModelStatus.DOWNLOADING }.keys
    val listed = if (showAll) deliverables else deliverables.filter { it.id in ladder || it.id in kept || it.id in onPhone }
    return listed.sortedByDescending { it.id == recommendedId }
}
