package com.yomu.pipeline.ocr

import android.graphics.Bitmap
import com.yomu.ml.OnnxRuntime
import com.yomu.pipeline.OcrModelSpec
import java.io.File

/**
 * Reads one crop with Hayai v2.7 (ADR-0024): the crop keeps its shape on a [PatchGrid], the prefill graph reads it and
 * the decode graph writes the text one byte-level token at a time.
 */
class HayaiOcrReader(private val onnxRuntime: OnnxRuntime) : OcrReader {

    companion object {
        // From hayai_onnx_config.json at the pinned revision; a new pin must re-check them.
        private const val BOS_TOKEN_ID = 16001L
        private const val EOS_TOKEN_ID = 16002
        private const val PAD_TOKEN_ID = 16000
    }

    private var prefillPath: String? = null
    private var decodePath: String? = null
    private var vocab: ByteLevelVocab? = null
    private var positions: PositionTable? = null

    /** Loads both graphs, the tokenizer and the position table from [spec]; true only when all four loaded. */
    fun load(spec: OcrModelSpec.Hayai): Boolean {
        release()
        val prefillLoaded = onnxRuntime.loadModel(spec.prefillPath)
        val decodeLoaded = prefillLoaded && onnxRuntime.loadModel(spec.decodePath)
        val loadedVocab = if (decodeLoaded) runCatching { ByteLevelVocab.load(File(spec.tokenizerPath)) }.getOrNull() else null
        val loadedPositions = if (loadedVocab != null) {
            runCatching { PositionTable(NpyFloats.read(File(spec.positionsPath))) }.getOrNull()
        } else {
            null
        }
        if (!decodeLoaded || loadedVocab == null || loadedPositions == null) {
            if (prefillLoaded) onnxRuntime.releaseModel(spec.prefillPath)
            if (decodeLoaded) onnxRuntime.releaseModel(spec.decodePath)
            return false
        }
        prefillPath = spec.prefillPath
        decodePath = spec.decodePath
        vocab = loadedVocab
        positions = loadedPositions
        if (!isLoaded()) {
            release()
            return false
        }
        return true
    }

    override fun isLoaded(): Boolean =
        prefillPath?.let(onnxRuntime::isModelLoaded) == true && decodePath?.let(onnxRuntime::isModelLoaded) == true &&
            vocab != null && positions != null

    override fun extractText(region: Bitmap): OcrResult? {
        if (!isLoaded()) return null
        val vocab = vocab ?: return null
        val positions = positions ?: return null
        val prefillPath = prefillPath ?: return null
        val decodePath = decodePath ?: return null
        val pixels = IntArray(region.width * region.height)
        region.getPixels(pixels, 0, region.width, 0, 0, region.width, region.height)
        val input = HayaiInput.of(
            pixels, region.width, region.height, positions, PatchGrid.of(region.height, region.width)
        )
        val decode = onnxRuntime.startHayaiDecode(
            prefillPath, decodePath,
            input.pixelValues, input.positions, input.slots, input.grid.rows, input.grid.columns, BOS_TOKEN_ID
        ) ?: return null
        val decoded = decode.use {
            decodeGreedy({ it == EOS_TOKEN_ID || it == PAD_TOKEN_ID }) { previous ->
                val logits = if (previous == null) decode.firstLogits else decode.step(previous.toLong())
                logits?.let { chooseToken(it, 0, it.size) }
            }
        }
        return OcrResult(
            text = vocab.decode(decoded.tokenIds).trim(),
            confidence = decoded.confidence,
            boundingBox = floatArrayOf(region.width.toFloat(), region.height.toFloat(), 0f, 0f)
        )
    }

    override fun release() {
        prefillPath?.let(onnxRuntime::releaseModel)
        decodePath?.let(onnxRuntime::releaseModel)
        prefillPath = null
        decodePath = null
        vocab = null
        positions = null
    }
}
