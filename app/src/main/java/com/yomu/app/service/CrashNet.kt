package com.yomu.app.service

import android.content.SharedPreferences
import android.os.Build
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.ml.ModelLoadWatch
import java.io.File

/** Why a phone model closed Yomu (#594). */
enum class CrashCause {
    /** Yomu closed while the model loaded, before its first page came back. */
    LOADING,

    /** Android killed Yomu for low memory while the model was in memory; known on API 30 and up only. */
    LOW_MEMORY
}

/** A crash the reader hasn't answered yet: the model that was in memory, and why Yomu closed. */
data class ModelCrash(val modelId: String, val cause: CrashCause)

/** How Android recorded the end of Yomu's last process (`getHistoricalProcessExitReasons`), so the crash net is host-tested. */
fun interface ExitReasons {
    /** Whether Yomu's last process ended in a low-memory kill at or after [sinceMs], epoch milliseconds. Asked on API 30 and up only. */
    fun lowMemoryExitSince(sinceMs: Long): Boolean
}

/**
 * The crash net (#594, ADR-0026). It marks the phone model from just before its load until it leaves memory, and at
 * the next launch, [checkLastRun] turns a mark the last process left behind into a crash for the reader to answer.
 *
 * A mark left while the model was still loading, before its first page came back, is a crash on every API level. On
 * API 30 and up, a mark left any time later counts only when Android recorded a low-memory exit; below 30 it counts
 * for nothing, since a force-stop leaves it too.
 */
class CrashNet(
    private val prefs: SharedPreferences,
    private val exits: ExitReasons,
    private val sdkInt: Int,
    private val now: () -> Long
) : ModelLoadWatch {

    /** Reads the mark the last process left, if any, once per process and before any model loads. */
    fun checkLastRun() {
        val model = prefs.getString(MARK_MODEL, null) ?: return
        val lowMemory = sdkInt >= Build.VERSION_CODES.R && exits.lowMemoryExitSince(prefs.getLong(MARK_SINCE, 0L))
        val cause = when {
            lowMemory -> CrashCause.LOW_MEMORY
            prefs.getBoolean(MARK_LOADING, false) -> CrashCause.LOADING
            else -> null
        }
        val edit = prefs.edit().remove(MARK_MODEL).remove(MARK_SINCE).remove(MARK_LOADING)
        if (cause != null) edit.putString(CRASH_MODEL, model).putString(CRASH_CAUSE, cause.name)
        edit.apply()
    }

    /** The crash the reader hasn't answered, or null. */
    fun unanswered(): ModelCrash? {
        val model = prefs.getString(CRASH_MODEL, null) ?: return null
        val cause = CrashCause.entries.firstOrNull { it.name == prefs.getString(CRASH_CAUSE, null) } ?: return null
        return ModelCrash(model, cause)
    }

    /** The reader answered, accepting or declining; the prompt stays away until another crash. */
    fun answer() {
        prefs.edit().remove(CRASH_MODEL).remove(CRASH_CAUSE).apply()
    }

    override fun loading(modelPath: String) {
        val model = LlmModelCatalog.ALL.firstOrNull { it.ggufFileName == File(modelPath).name } ?: return
        // commit, not apply: lmkd can kill Yomu mid-load, before an asynchronous write reaches the disk.
        prefs.edit().putString(MARK_MODEL, model.id).putLong(MARK_SINCE, now()).putBoolean(MARK_LOADING, true).commit()
    }

    override fun loadFailed() = clearMark()

    override fun pageTranslated() {
        if (prefs.getBoolean(MARK_LOADING, false)) prefs.edit().putBoolean(MARK_LOADING, false).apply()
    }

    override fun released() = clearMark()

    private fun clearMark() {
        prefs.edit().remove(MARK_MODEL).remove(MARK_SINCE).remove(MARK_LOADING).apply()
    }

    private companion object {
        const val MARK_MODEL = "crash_net_model"
        const val MARK_SINCE = "crash_net_since"
        const val MARK_LOADING = "crash_net_loading"
        const val CRASH_MODEL = "crash_net_unanswered_model"
        const val CRASH_CAUSE = "crash_net_unanswered_cause"
    }
}
