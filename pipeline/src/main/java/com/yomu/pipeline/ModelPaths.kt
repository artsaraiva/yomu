package com.yomu.pipeline

/** Files needed to load one OCR reader backend behind [com.yomu.pipeline.ocr.OcrEngine]. */
sealed interface OcrModelSpec {

    data class Hayai(
        val prefillPath: String,
        val decodePath: String,
        val tokenizerPath: String,
        val positionsPath: String
    ) : OcrModelSpec
}

data class ModelPaths(
    val bubbleDetectionPath: String,
    val ocrPrefillPath: String,
    val ocrDecodePath: String,
    val ocrTokenizerPath: String,
    val ocrPositionsPath: String
)
