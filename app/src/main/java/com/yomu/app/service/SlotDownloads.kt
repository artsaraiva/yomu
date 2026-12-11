package com.yomu.app.service

import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job

/**
 * Deduplicates model downloads across screens and tracks each active download's percentage progress.
 * When a download fails, is refused, or is cancelled, [onIncomplete] drops any pick waiting on it.
 */
internal class SlotDownloads(
    private val models: ModelManager,
    private val onIncomplete: (String) -> Unit
) {
    private val jobs = mutableMapOf<String, Job>()
    private val _progress = MutableStateFlow<Map<String, Int>>(emptyMap())

    val progress: StateFlow<Map<String, Int>> = _progress.asStateFlow()

    suspend fun download(id: String): Boolean {
        if (id in jobs) return false
        jobs[id] = currentCoroutineContext().job
        _progress.update { it + (id to 0) }
        var ready = false
        try {
            ready = models.downloadModel(id) { p -> _progress.update { it + (id to p.percentage.coerceIn(0, 100)) } }
        } finally {
            jobs.remove(id)
            _progress.update { it - id }
            if (!ready) onIncomplete(id)
        }
        return ready
    }

    fun cancel(id: String) {
        onIncomplete(id)
        jobs[id]?.cancel()
    }
}
