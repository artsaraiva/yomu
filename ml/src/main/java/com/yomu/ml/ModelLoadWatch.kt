package com.yomu.ml

/**
 * Hears the phone model's load and release (#594), so the crash net can tell at the next launch whether Yomu closed
 * while a model was loading or in memory. Each call comes on the thread doing the work and may write to disk first.
 */
interface ModelLoadWatch {
    /** The native load of [modelPath] is about to start. */
    fun loading(modelPath: String)

    /** The load ended with no model, cleanly: `load_failed`, not a crash. */
    fun loadFailed()

    /** A page came back from the loaded model. */
    fun pageTranslated()

    /** The model left memory. */
    fun released()

    companion object {
        /** Hears nothing, for a slot no crash net watches. */
        val NONE: ModelLoadWatch = object : ModelLoadWatch {
            override fun loading(modelPath: String) = Unit
            override fun loadFailed() = Unit
            override fun pageTranslated() = Unit
            override fun released() = Unit
        }
    }
}
