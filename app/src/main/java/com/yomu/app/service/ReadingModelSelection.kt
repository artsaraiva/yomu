package com.yomu.app.service

import android.content.SharedPreferences
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelType
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The curated model selected for the detection and OCR slots. An unset, unreadable or unknown stored id falls back to
 * the slot's default, so a registry change never leaves a slot empty.
 */
@Singleton
class ReadingModelSelection @Inject constructor(private val sharedPreferences: SharedPreferences) {

    fun selected(type: ModelType): ModelEntity {
        val stored = stored(type)
        return ModelManager.REGISTRY.firstOrNull { it.type == type && it.id == stored }
            ?: ModelManager.REGISTRY.single { it.id == ModelManager.SLOT_DEFAULTS.getValue(type) }
    }

    /** The OCR model derived from [source]: PP-OCRv6 for Chinese, Hayai for Japanese and Korean (ADR-0027). */
    fun ocrFor(source: SourceLanguage): ModelEntity =
        ModelManager.REGISTRY.single { it.id == ModelManager.ocrModelIdFor(source) }

    fun select(model: ModelEntity) {
        sharedPreferences.edit().putString(prefKey(model.type), model.id).apply()
    }

    /** An empty stored id marks a slot whose model was deleted; [select] stores an id over it. */
    fun isCleared(type: ModelType): Boolean = stored(type) == ""

    fun clear(type: ModelType) {
        sharedPreferences.edit().putString(prefKey(type), "").apply()
    }

    private fun stored(type: ModelType): String? =
        runCatching { sharedPreferences.getString(prefKey(type), null) }.getOrNull()

    private fun prefKey(type: ModelType): String = when (type) {
        ModelType.DETECTION -> Constants.PREF_DETECTION_MODEL
        ModelType.OCR -> Constants.PREF_OCR_MODEL
        ModelType.LLM -> throw IllegalArgumentException("The translation slot is selected through TranslationModelSelection")
    }
}
