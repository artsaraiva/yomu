package com.yomu.pipeline

/** Files needed to load one OCR reader backend behind [com.yomu.pipeline.ocr.OcrEngine]. */
sealed interface OcrModelSpec {

    data class Hayai(
        val prefillPath: String,
        val decodePath: String,
        val tokenizerPath: String,
        val positionsPath: String
    ) : OcrModelSpec

    data class PpOcrV6(
        val detPath: String,
        val recPath: String,
        val dictPath: String
    ) : OcrModelSpec
}

data class ModelPaths(
    val bubbleDetectionPath: String,
    val ocr: OcrModelSpec
) {
    /** Builds Hayai paths from the four individual files so existing callers keep compiling unchanged. */
    constructor(
        bubbleDetectionPath: String,
        ocrPrefillPath: String,
        ocrDecodePath: String,
        ocrTokenizerPath: String,
        ocrPositionsPath: String
    ) : this(
        bubbleDetectionPath = bubbleDetectionPath,
        ocr = OcrModelSpec.Hayai(ocrPrefillPath, ocrDecodePath, ocrTokenizerPath, ocrPositionsPath)
    )
}
