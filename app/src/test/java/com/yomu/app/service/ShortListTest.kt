package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.translation.LlmModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortListTest {
    private val gb = 1024L * 1024 * 1024
    private val default = SlotDeliverable("default", "Default", gb, "Apache-2.0", multilingual = true)
    private val floor = SlotDeliverable("floor", "Floor", gb / 2, "Apache-2.0", multilingual = true)
    private val experimental = SlotDeliverable("experimental", "Experimental", 2 * gb, "MIT", experimental = true, multilingual = true)
    private val large = SlotDeliverable("large", "Large", 5 * gb, "MIT", multilingual = true)
    private val catalog = listOf(default, floor, experimental, large)
    private val ladder = listOf(floor.id, default.id)

    private fun listed(
        recommendedId: String = floor.id,
        kept: Set<String> = emptySet(),
        statuses: Map<String, ModelStatus> = emptyMap(),
        showAll: Boolean = false
    ): List<SlotDeliverable> = shortList(catalog, recommendedId, kept, statuses, showAll, ladder)

    @Test
    fun `a reader with no model of their own sees only the ladder, recommended first`() {
        assertEquals(listOf(floor, default), listed())
        assertEquals(listOf(default, floor), listed(recommendedId = default.id))
    }

    @Test
    fun `the model in use or waiting to take over is listed when it isn't a rung`() {
        assertEquals(listOf(floor, default, experimental), listed(kept = setOf(experimental.id)))
        assertEquals(listOf(floor, default, experimental, large), listed(kept = setOf(large.id, experimental.id)))
    }

    @Test
    fun `a rung the reader uses is listed once`() {
        assertEquals(listOf(floor, default), listed(kept = setOf(default.id)))
    }

    @Test
    fun `a downloaded model stays listed so it can still be deleted`() {
        assertEquals(listOf(floor, default, large), listed(statuses = mapOf(large.id to ModelStatus.READY)))
    }

    @Test
    fun `a model downloading stays listed so its download can still be cancelled`() {
        assertEquals(listOf(floor, default, experimental), listed(statuses = mapOf(experimental.id to ModelStatus.DOWNLOADING)))
    }

    @Test
    fun `a model the reader only tried to download is hidden`() {
        assertEquals(listOf(floor, default), listed(statuses = mapOf(large.id to ModelStatus.ERROR, experimental.id to ModelStatus.AVAILABLE)))
    }

    @Test
    fun `showing all models lists the whole catalog, recommended first`() {
        assertEquals(listOf(floor, default, experimental, large), listed(showAll = true))
    }

    @Test
    fun `the catalog's short list on a fresh install is its ladder`() {
        val deliverables = LlmModelCatalog.ALL.map { SlotDeliverable(it.id, it.displayName, it.sizeBytes, it.licenceWithCredit) }

        val shown = shortList(deliverables, LlmModelCatalog.LADDER.last(), emptySet(), emptyMap(), showAll = false)

        assertEquals(LlmModelCatalog.LADDER.toSet(), shown.map { it.id }.toSet())
        assertEquals(LlmModelCatalog.LADDER.last(), shown.first().id)
    }
}
