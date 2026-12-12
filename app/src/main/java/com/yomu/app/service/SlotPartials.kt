package com.yomu.app.service

import com.yomu.app.db.entities.ModelType

/**
 * The models of [type]'s slot whose partial downloads stay (#664): the one in use, the one a pick waits on, the one setup
 * would fetch, and the translation model recommended for this phone. Every other partial in the slot is a model the
 * reader moved away from. A model downloading keeps its own partial too, which [ModelManager.sweepPartials] checks itself.
 */
suspend fun ModelSlotSelection.partialsToKeep(type: ModelType, models: ModelManager): Set<String> {
    val selected = selectedId(type)
    val statuses = selected?.let { id -> models.getModel(id)?.status?.let { mapOf(id to it) } }.orEmpty()
    val recommended = recommendedId(models.deviceTotalMemBytes())
    val sourceOcr = ocrModelId(chosenSourceLanguage()).takeIf { type == ModelType.OCR }
    return setOfNotNull(selected, pendingId(type), chosenId(type, recommended, statuses), recommended.takeIf { type == ModelType.LLM }, sourceOcr)
}
