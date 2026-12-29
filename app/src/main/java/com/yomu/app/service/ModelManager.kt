package com.yomu.app.service
import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.StatFs
import android.util.Log
import com.yomu.app.db.ModelDao
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.pipeline.OcrModelSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModelManager internal constructor(
    private val context: Context,
    private val modelDao: ModelDao,
    private val download: ResumableDownload,
    /** Whether a download of this many bytes fits; null asks the filesystem. */
    private val roomFor: ((Long) -> Boolean)? = null
) {
    @Inject
    constructor(@ApplicationContext context: Context, modelDao: ModelDao, okHttpClient: OkHttpClient) :
        this(context, modelDao, ResumableDownload(okHttpClient, log = { Log.i(TAG, it) }))

    /**
     * One lock per model: two writers on one partial file would splice it, so a second download of a model waits for
     * the first and then carries on from what it left. A held lock also tells a sweep the model is downloading.
     */
    private val locks = ConcurrentHashMap<String, Mutex>()

    data class DownloadProgress(
        val modelId: String,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val percentage: Int
    )

    internal data class AdditionalFile(
        val fileName: String,
        val url: String,
        val checksum: String,
        val size: Long
    )

    internal data class DownloadTask(
        val file: File,
        val url: String,
        val checksum: String,
        val size: Long
    )

    fun getAllModels(): Flow<List<ModelEntity>> = modelDao.getAllModels()

    suspend fun getModel(id: String): ModelEntity? = modelDao.getModelById(id)

    suspend fun getModelsByType(type: ModelType): List<ModelEntity> = modelDao.getModelsByType(type.name)

    companion object {
        private const val TAG = "ModelManager"

        // Yomu's own export of Hayai's smallest ONNX set, at its pinned revision; all four files come from it (#519).
        private const val HAYAI_FILES_URL =
            "https://huggingface.co/artsaraiva/hayai-ocr-v2.7-onnx/resolve/faa0433c8d5150f1745ea1e3b711ecc674498fdc"

        // Pinned Apache-2.0 PP-OCRv6 Chinese pack (det + rec + dict), downloaded on demand (ADR-0027, #681).
        private const val PP_OCRV6_ZH_FILES_URL =
            "https://huggingface.co/artsaraiva/pp-ocrv6-zh-onnx/resolve/3a90ff0e4bf23b0fe31de020d0a5240c2be95e0c"

        /** Every model Yomu ships. [refreshModelList] upserts these rows; plain data so JVM tests can read it. */
        internal val REGISTRY = listOf(
            ModelEntity(
                id = Constants.BUBBLE_DETECTION_MODEL_ID,
                name = "Bubble Detection (RT-DETR v4-s)",
                type = ModelType.DETECTION,
                fileName = Constants.BUBBLE_DETECTION_MODEL,
                fileSize = 11_120_765L,
                downloadUrl = "https://huggingface.co/ogkalu/comic-text-and-bubble-detector/resolve/16e8a622f91fabc6b5b65c96d32d1183f8843546/detector-v4-s_int8.onnx",
                checksum = "5fe9e4f576e49d4e7e8b0e029d6d3cdc252abd4694113e1cae120e62c931ea79",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = true
            ),
            ModelEntity(
                id = Constants.HAYAI_OCR_MODEL_ID,
                name = "Hayai OCR v2.7 (Prefill + Decode)",
                type = ModelType.OCR,
                fileName = Constants.OCR_PREFILL_MODEL,
                fileSize = 109_497_185L,
                downloadUrl = "$HAYAI_FILES_URL/hayai_prefill_int4.onnx",
                checksum = "53a26559a9180c9c0a2c01a475b0b19b91e54578e3991fa82db3dcd7d7990a83",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = true
            ),
            ModelEntity(
                id = Constants.PP_OCRV6_ZH_MODEL_ID,
                name = "PP-OCRv6 (Chinese)",
                type = ModelType.OCR,
                fileName = Constants.PP_OCRV6_ZH_DET_MODEL,
                fileSize = 1_780_590L,
                downloadUrl = "$PP_OCRV6_ZH_FILES_URL/det.onnx",
                checksum = "193bab7a04fca699a6c82e6abb5b81bdb28177f0abd4062552b04908dafb19f8",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.CAT_TRANSLATION_MODEL_ID,
                name = "CAT-Translate 0.8B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.TRANSLATION_MODEL_4BIT,
                fileSize = Constants.TRANSLATION_MODEL_4BIT_SIZE,
                downloadUrl = "https://huggingface.co/mradermacher/CAT-Translate-0.8b-GGUF/resolve/834d0624185e964856a1b3c43eb5e114c9c41df5/CAT-Translate-0.8b.Q4_K_M.gguf",
                checksum = "6de8e40b687eb2248727c8ad208c54af8c82ad52b415901859d5fcd7fd65bb4c",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            // URL, exact size, and SHA-256 are the pinned Q4_K_M revisions (checksum is the HuggingFace
            // LFS oid, which is the sha256 of the file content — the same digest ResumableDownload verifies).
            ModelEntity(
                id = Constants.CAT_TRANSLATION_14B_MODEL_ID,
                name = "CAT-Translate 1.4B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.CAT_TRANSLATION_14B_MODEL,
                fileSize = Constants.CAT_TRANSLATION_14B_SIZE,
                downloadUrl = "https://huggingface.co/mradermacher/CAT-Translate-1.4b-GGUF/resolve/2eb35647e57b5981c14611e67b9ad205329b498d/CAT-Translate-1.4b.Q4_K_M.gguf",
                checksum = "332371e7aa764c6dde6df70956062e839aed69ad3db28e1af118aa99b6f63467",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN25_15B_MODEL_ID,
                name = "Qwen2.5 1.5B Instruct (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN25_15B_MODEL,
                fileSize = Constants.QWEN25_15B_SIZE,
                downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/9eadc66189c7641e1ddd226b8267a9119b2ce2d4/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
                checksum = "1adf0b11065d8ad2e8123ea110d1ec956dab4ab038eab665614adba04b6c3370",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN35_08B_MODEL_ID,
                name = "Qwen3.5 0.8B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_08B_MODEL,
                fileSize = Constants.QWEN35_08B_SIZE,
                downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0/Qwen3.5-0.8B-Q4_K_M.gguf",
                checksum = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN35_2B_MODEL_ID,
                name = "Qwen3.5 2B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_2B_MODEL,
                fileSize = Constants.QWEN35_2B_SIZE,
                downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf",
                checksum = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN35_4B_MODEL_ID,
                name = "Qwen3.5 4B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_4B_MODEL,
                fileSize = Constants.QWEN35_4B_SIZE,
                downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/e87f176479d0855a907a41277aca2f8ee7a09523/Qwen3.5-4B-Q4_K_M.gguf",
                checksum = "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN35_9B_MODEL_ID,
                name = "Qwen3.5 9B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_9B_MODEL,
                fileSize = Constants.QWEN35_9B_SIZE,
                downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/3885219b6810b007914f3a7950a8d1b469d598a5/Qwen3.5-9B-Q4_K_M.gguf",
                checksum = "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN3_4B_2507_MODEL_ID,
                name = "Qwen3 4B Instruct 2507 (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN3_4B_2507_MODEL,
                fileSize = Constants.QWEN3_4B_2507_SIZE,
                downloadUrl = "https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/resolve/a06e946bb6b655725eafa393f4a9745d460374c9/Qwen3-4B-Instruct-2507-Q4_K_M.gguf",
                checksum = "3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.MINISTRAL3_3B_MODEL_ID,
                name = "Ministral 3 3B Instruct 2512 (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.MINISTRAL3_3B_MODEL,
                fileSize = Constants.MINISTRAL3_3B_SIZE,
                downloadUrl = "https://huggingface.co/mistralai/Ministral-3-3B-Instruct-2512-GGUF/resolve/eb599d408350ea2bb60452cb86be7c7b2fc28227/Ministral-3-3B-Instruct-2512-Q4_K_M.gguf",
                checksum = "9ed150d4367e68df0ac8e1540f6ddc65b42d0ee26378329d1ecbca60f93fc5f8",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.MINISTRAL3_8B_MODEL_ID,
                name = "Ministral 3 8B Instruct 2512 (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.MINISTRAL3_8B_MODEL,
                fileSize = Constants.MINISTRAL3_8B_SIZE,
                downloadUrl = "https://huggingface.co/mistralai/Ministral-3-8B-Instruct-2512-GGUF/resolve/0102285ad796bd99af90f58de616092e5630e970/Ministral-3-8B-Instruct-2512-Q4_K_M.gguf",
                checksum = "33e7a72cf5e6e2cfc2f2847075acc013d68bba023e35310cef86b5cf8fdca761",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            // Google publishes its own QAT GGUFs for Gemma 4, so both pins are first-party.
            ModelEntity(
                id = Constants.GEMMA4_E2B_MODEL_ID,
                name = "Gemma 4 E2B (QAT Q4_0)",
                type = ModelType.LLM,
                fileName = Constants.GEMMA4_E2B_MODEL,
                fileSize = Constants.GEMMA4_E2B_SIZE,
                downloadUrl = "https://huggingface.co/google/gemma-4-E2B-it-qat-q4_0-gguf/resolve/675cff42a74c774d6cb76f76d8eacb49b48c9b93/gemma-4-E2B_q4_0-it.gguf",
                checksum = "fa401b55b07ee70a54c6dae3903c783a6e65064312529ea57175cb5f8dec6634",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.GEMMA4_E4B_MODEL_ID,
                name = "Gemma 4 E4B (QAT Q4_0)",
                type = ModelType.LLM,
                fileName = Constants.GEMMA4_E4B_MODEL,
                fileSize = Constants.GEMMA4_E4B_SIZE,
                downloadUrl = "https://huggingface.co/google/gemma-4-E4B-it-qat-q4_0-gguf/resolve/4b4a2c1d584be7264f87aac328a1bc739ce81b6c/gemma-4-E4B_q4_0-it.gguf",
                checksum = "676c35070db6dbe52f93e9c864ee0fba4eddea94b9c875d9cb10daff453fbaee",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.INDEX_TRANSLATE_2B_MODEL_ID,
                name = "Index-Translate 2B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.INDEX_TRANSLATE_2B_MODEL,
                fileSize = Constants.INDEX_TRANSLATE_2B_SIZE,
                downloadUrl = "https://huggingface.co/IndexTeam/Index-Translate-2B-GGUF/resolve/3a0eca6ce931d88d00614d427ab3ed8ff0743902/Index-Translate-2B.Q4_K_M.gguf",
                checksum = "044b313d29342bd3b2c77cbb64023ca0d209bd9b3247763f9d162767ef2d746a",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.HY_MT2_18B_MODEL_ID,
                name = "Hy-MT2 1.8B (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.HY_MT2_18B_MODEL,
                fileSize = Constants.HY_MT2_18B_SIZE,
                downloadUrl = "https://huggingface.co/tencent/Hy-MT2-1.8B-GGUF/resolve/a0c709d9fac510f2c807aa3af52872340dc37a4a/Hy-MT2-1.8B-Q4_K_M.gguf",
                checksum = "dc5f44fcf1fa496ee7ad725982c0c8c553a4de00259b53af84c4b89fb0c06699",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.TERNARY_BONSAI_4B_MODEL_ID,
                name = "Ternary-Bonsai 4B (Q2_0)",
                type = ModelType.LLM,
                fileName = Constants.TERNARY_BONSAI_4B_MODEL,
                fileSize = Constants.TERNARY_BONSAI_4B_SIZE,
                downloadUrl = "https://huggingface.co/prism-ml/Ternary-Bonsai-4B-gguf/resolve/a3eb42bafe873f9686bc97486c43b72ef7d75ec8/Ternary-Bonsai-4B-Q2_0_g64.gguf",
                checksum = "9d968b04a3c9a794897bcc744c8072fb6a061c0e42efd03c989401ddf8baef0c",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.TERNARY_BONSAI_8B_MODEL_ID,
                name = "Ternary-Bonsai 8B (Q2_0)",
                type = ModelType.LLM,
                fileName = Constants.TERNARY_BONSAI_8B_MODEL,
                fileSize = Constants.TERNARY_BONSAI_8B_SIZE,
                downloadUrl = "https://huggingface.co/prism-ml/Ternary-Bonsai-8B-gguf/resolve/c2aefbeb4b24469cd11579c3384b990404c17a30/Ternary-Bonsai-8B-Q2_0_g64.gguf",
                checksum = "e17b298d84ee78797916ae5c2ecc8211469cc65cccfe3080cd9a9bb503fbc55e",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            // huihui-ai abliterations: its own GGUFs for the Gemma 4 QAT pair, mradermacher's static
            // quants for Qwen3.5, where huihui-ai publishes none.
            ModelEntity(
                id = Constants.QWEN35_2B_UNCENSORED_MODEL_ID,
                name = "Qwen3.5 2B Uncensored (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_2B_UNCENSORED_MODEL,
                fileSize = Constants.QWEN35_2B_UNCENSORED_SIZE,
                downloadUrl = "https://huggingface.co/mradermacher/Huihui-Qwen3.5-2B-abliterated-GGUF/resolve/f36848fead3fdda244cf60195c46993d23183d4c/Huihui-Qwen3.5-2B-abliterated.Q4_K_M.gguf",
                checksum = "aa25eea787afe56a097268f7ed3460cb623e1901d2e89cd2b654cabb42f80636",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN35_4B_UNCENSORED_MODEL_ID,
                name = "Qwen3.5 4B Uncensored (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_4B_UNCENSORED_MODEL,
                fileSize = Constants.QWEN35_4B_UNCENSORED_SIZE,
                downloadUrl = "https://huggingface.co/mradermacher/Huihui-Qwen3.5-4B-abliterated-GGUF/resolve/4a5daa6fbefca5fe822dc65fcb95cc4576fa9720/Huihui-Qwen3.5-4B-abliterated.Q4_K_M.gguf",
                checksum = "423f10b6ec2d99c3378143d7cd3b80eb4887b3ed92103103ac59173b404f4f7c",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.QWEN35_9B_UNCENSORED_MODEL_ID,
                name = "Qwen3.5 9B Uncensored (Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.QWEN35_9B_UNCENSORED_MODEL,
                fileSize = Constants.QWEN35_9B_UNCENSORED_SIZE,
                downloadUrl = "https://huggingface.co/mradermacher/Huihui-Qwen3.5-9B-abliterated-GGUF/resolve/9f646d7eda193ddf2348134f3bff3d49eed7a2c6/Huihui-Qwen3.5-9B-abliterated.Q4_K_M.gguf",
                checksum = "ea1858ef4dc4b648b8dbb44612962a0333e945060dd0545ac0f28d7c4416e4b3",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.GEMMA4_E2B_UNCENSORED_MODEL_ID,
                name = "Gemma 4 E2B Uncensored (QAT Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.GEMMA4_E2B_UNCENSORED_MODEL,
                fileSize = Constants.GEMMA4_E2B_UNCENSORED_SIZE,
                downloadUrl = "https://huggingface.co/huihui-ai/Huihui-gemma-4-E2B-it-qat-q4_0-unquantized-abliterated-GGUF/resolve/e38a3cdcf55879424c971d0961ea70b82870b989/Huihui-gemma-4-E2B-it-qat-q4_0-unquantized-abliterated-Q4_K.gguf",
                checksum = "6bc1f421ba870b01a2efbb6904a28bda0ae3ccde57b18eb5e9203c3db05effe9",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            ),
            ModelEntity(
                id = Constants.GEMMA4_E4B_UNCENSORED_MODEL_ID,
                name = "Gemma 4 E4B Uncensored (QAT Q4_K_M)",
                type = ModelType.LLM,
                fileName = Constants.GEMMA4_E4B_UNCENSORED_MODEL,
                fileSize = Constants.GEMMA4_E4B_UNCENSORED_SIZE,
                downloadUrl = "https://huggingface.co/huihui-ai/Huihui-gemma-4-E4B-it-qat-q4_0-unquantized-abliterated-GGUF/resolve/bc37dec4db35ea0fcad97be7a8c6b3f6a499616b/Huihui-gemma-4-E4B-it-qat-q4_0-unquantized-abliterated-Q4_K.gguf",
                checksum = "64434f2da081f912729e5c4732def7303eb5244d3fee493b9675bc4e9af52d4c",
                status = ModelStatus.AVAILABLE,
                version = "1.0",
                isRequired = false
            )
        )

        /** The curated model each slot holds when nothing (or an unknown id) is selected. */
        val SLOT_DEFAULTS: Map<ModelType, String> = mapOf(
            ModelType.DETECTION to Constants.BUBBLE_DETECTION_MODEL_ID,
            ModelType.OCR to Constants.HAYAI_OCR_MODEL_ID,
            ModelType.LLM to LlmModelCatalog.DEFAULT.id
        )

        /** The OCR model id derived from [source]: PP-OCRv6 for Chinese, Hayai for Japanese and Korean (ADR-0027). */
        fun ocrModelIdFor(source: SourceLanguage): String = when (source) {
            SourceLanguage.CHINESE -> Constants.PP_OCRV6_ZH_MODEL_ID
            SourceLanguage.JAPANESE, SourceLanguage.KOREAN -> Constants.HAYAI_OCR_MODEL_ID
        }

        /** Total download size in bytes for [modelId], counting its main file plus any [additionalFiles]. */
        fun totalSizeBytes(modelId: String): Long {
            val entity = REGISTRY.firstOrNull { it.id == modelId } ?: return 0L
            return entity.fileSize + additionalFiles(modelId).sumOf { it.size }
        }

        /**
         * Extra files downloaded with a model, in the order its consumer reads them from [modelFiles]: Hayai's decode
         * graph, its tokenizer, then its position table; or PP-OCRv6's recognizer and character dictionary.
         */
        internal fun additionalFiles(modelId: String): List<AdditionalFile> = when (modelId) {
            Constants.HAYAI_OCR_MODEL_ID -> listOf(
                AdditionalFile(
                    fileName = Constants.OCR_DECODE_MODEL,
                    url = "$HAYAI_FILES_URL/hayai_decode_int8.onnx",
                    checksum = "0b96dc072b147123636d643db6708cab991e26345383e2b0efc4a034c268e32a",
                    size = 87_872_542L
                ),
                AdditionalFile(
                    fileName = Constants.OCR_TOKENIZER_FILE,
                    url = "$HAYAI_FILES_URL/tokenizer.json",
                    checksum = "f8a0a909c628a684fe463094614e236a8b1d3609e7770f77e7beafaf1056bf13",
                    size = 1_247_253L
                ),
                AdditionalFile(
                    fileName = Constants.OCR_POSITIONS_FILE,
                    url = "$HAYAI_FILES_URL/pos_embedding.npy",
                    checksum = "39f018f1ad06c8183d0eaa1531186b7241706678304f1bf50814604211ac1039",
                    size = 786_560L
                )
            )
            Constants.PP_OCRV6_ZH_MODEL_ID -> listOf(
                AdditionalFile(
                    fileName = Constants.PP_OCRV6_ZH_REC_MODEL,
                    url = "$PP_OCRV6_ZH_FILES_URL/rec.onnx",
                    checksum = "5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634",
                    size = 21_159_378L
                ),
                AdditionalFile(
                    fileName = Constants.PP_OCRV6_ZH_DICT_FILE,
                    url = "$PP_OCRV6_ZH_FILES_URL/dict.txt",
                    checksum = "b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d",
                    size = 74_947L
                )
            )
            else -> emptyList()
        }

        /** Extra files of models no longer curated, by model id, so dropping a row also removes them (#510). */
        private val RETIRED_FILES: Map<String, List<String>> = mapOf(
            "manga_ocr_v1" to listOf("manga_ocr_decoder.onnx", "vocab.txt")
        )
    }

    /**
     * Brings the rows in line with [REGISTRY]. A model's partial downloads go with its row, or with its old pin; a
     * curated model's survive, since a failure or a restart leaves them for the next try to resume (#664).
     */
    suspend fun refreshModelList() = withContext(Dispatchers.IO) {
        val registryIds = REGISTRY.map { it.id }.toSet()
        for (stale in modelDao.getAllModels().first().filterNot { it.id in registryIds }) {
            deleteFiles(withLeftovers(modelFiles(stale)) + RETIRED_FILES[stale.id].orEmpty().map { File(getModelDir(stale.type), it) })
            modelDao.deleteModel(stale)
        }
        for (model in REGISTRY) {
            val existing = modelDao.getModelById(model.id)
            if (existing == null) {
                modelDao.insertModel(model)
            } else {
                // A READY row whose files left without going through deleteModel — benchmark
                // staging, storage pressure, a restore that missed filesDir — otherwise keeps
                // being selected and translates nothing in silence (#308).
                val lostItsFiles = existing.status == ModelStatus.READY &&
                    modelFiles(model).any { !it.exists() }
                // A model's files share one pinned revision, so a new pin changes the main file's URL.
                // The files on disk are the old pin's and must not be mixed with the new ones (#393).
                val newPin = existing.downloadUrl != model.downloadUrl || existing.checksum != model.checksum
                val repinned = existing.status == ModelStatus.READY && newPin
                // A partial file of the old pin can't be resumed into the new one, whatever the row's status.
                if (newPin) deleteFiles(withLeftovers(modelFiles(model)))
                val outdated = lostItsFiles || repinned
                modelDao.insertModel(
                    existing.copy(
                        name = model.name,
                        type = model.type,
                        fileName = model.fileName,
                        fileSize = model.fileSize,
                        downloadUrl = model.downloadUrl,
                        checksum = model.checksum,
                        version = model.version,
                        isRequired = model.isRequired,
                        status = if (outdated) ModelStatus.AVAILABLE else existing.status,
                        downloadProgress = if (outdated) 0 else existing.downloadProgress
                    )
                )
            }
        }
    }

    /**
     * Deletes the partial downloads of [type]'s models outside [keep], except one downloading now. A download still
     * unwinding from a cancel is spared only by the sweep that finds it running.
     */
    suspend fun sweepPartials(type: ModelType, keep: Set<String>) = withContext(Dispatchers.IO) {
        for (model in modelDao.getModelsByType(type.name)) {
            if (model.id !in keep && locks[model.id]?.isLocked != true) deleteFiles(modelFiles(model).flatMap(ResumableDownload::leftovers))
        }
    }
    private fun getModelDir(type: ModelType): File = when (type) {
        ModelType.DETECTION, ModelType.OCR -> File(context.filesDir, "${Constants.MODELS_DIR}/${Constants.VISION_MODELS_DIR}")
        ModelType.LLM -> File(context.filesDir, "${Constants.MODELS_DIR}/${Constants.LLM_MODELS_DIR}")
    }
    fun deviceTotalMemBytes(): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }

    fun isOnMeteredNetwork(): Boolean =
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered

    private fun hasEnoughSpace(requiredBytes: Long): Boolean {
        roomFor?.let { return it(requiredBytes) }
        val dir = File(context.filesDir, Constants.MODELS_DIR)
        dir.mkdirs()
        val stat = StatFs(dir.absolutePath)
        return stat.availableBytes > requiredBytes * 1.1
    }
    suspend fun downloadModel(
        modelId: String,
        onProgress: (DownloadProgress) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        val model = modelDao.getModelById(modelId) ?: return@withContext false
        val additionalFiles = additionalFiles(model.id)
        val totalRequiredBytes = model.fileSize + additionalFiles.sumOf { it.size }

        if (!hasEnoughSpace(totalRequiredBytes)) {
            return@withContext false
        }

        val outputDir = getModelDir(model.type)
        outputDir.mkdirs()

        val tasks = listOf(
            DownloadTask(
                file = File(outputDir, model.fileName),
                url = model.downloadUrl,
                checksum = model.checksum,
                size = model.fileSize
            )
        ) + additionalFiles.map {
            DownloadTask(
                file = File(outputDir, it.fileName),
                url = it.url,
                checksum = it.checksum,
                size = it.size
            )
        }

        downloadTasks(modelId, tasks, onProgress)
    }

    /**
     * Downloads [tasks] in turn, each resumed from what an earlier try left (#664), and reports progress over all of them
     * from the bytes already on disk. A cancel keeps every file, partial or verified, for the next try.
     */
    internal suspend fun downloadTasks(
        modelId: String,
        tasks: List<DownloadTask>,
        onProgress: (DownloadProgress) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        locks.computeIfAbsent(modelId) { Mutex() }.withLock {
            // A download this one waited on may have finished the model, whose files it has just verified.
            if (modelDao.getModelById(modelId)?.status == ModelStatus.READY) return@withContext true
            try {
                // Only once this download holds the lock: one it waited on writes AVAILABLE when it is cancelled.
                modelDao.updateModelStatus(modelId, ModelStatus.DOWNLOADING)
                val totalBytes = tasks.sumOf { it.size }
                var finished = 0L
                for ((index, task) in tasks.withIndex()) {
                    // Files further on may already hold bytes too; counting them keeps the bar from dipping on a resume.
                    val later = tasks.drop(index + 1).sumOf { ResumableDownload.bytesOnDisk(it.file) }
                    val success = download.fetch(task.url, task.file, task.checksum) { onDisk ->
                        if (totalBytes > 0) {
                            val bytes = finished + onDisk + later
                            val progress = ((bytes * 100) / totalBytes).toInt()
                            modelDao.updateDownloadProgress(modelId, progress)
                            onProgress(DownloadProgress(modelId, bytes, totalBytes, progress))
                        }
                    }
                    if (!success) {
                        modelDao.updateModelStatus(modelId, ModelStatus.ERROR)
                        return@withContext false
                    }
                    finished += task.size
                }
                modelDao.updateModelStatus(modelId, ModelStatus.READY)
                true
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    modelDao.updateModelStatus(modelId, ModelStatus.AVAILABLE)
                    modelDao.updateDownloadProgress(modelId, 0)
                }
                throw e
            } catch (e: Exception) {
                modelDao.updateModelStatus(modelId, ModelStatus.ERROR)
                false
            }
        }
    }

    /** The bytes of [modelId]'s files on disk, finished or partial, which a download resumes from. */
    suspend fun bytesOnDisk(modelId: String): Long = withContext(Dispatchers.IO) {
        val model = modelDao.getModelById(modelId) ?: return@withContext 0L
        modelFiles(model).sumOf(ResumableDownload::bytesOnDisk)
    }

    private fun withLeftovers(files: List<File>): List<File> = files + files.flatMap(ResumableDownload::leftovers)

    private fun deleteFiles(files: List<File>) {
        for (file in files) {
            if (file.exists()) {
                file.delete()
            }
        }
    }

    suspend fun deleteModel(modelId: String): Boolean = withContext(Dispatchers.IO) {
        val model = modelDao.getModelById(modelId) ?: return@withContext false

        deleteFiles(withLeftovers(modelFiles(model)))

        modelDao.updateModelStatus(modelId, ModelStatus.AVAILABLE)
        modelDao.updateDownloadProgress(modelId, 0)
        true
    }

    /** The model's main file followed by its [additionalFiles], whether or not they are downloaded. */
    fun modelFiles(model: ModelEntity): List<File> {
        val modelDir = getModelDir(model.type)
        return listOf(File(modelDir, model.fileName)) + additionalFiles(model.id).map { File(modelDir, it.fileName) }
    }

    /** Resolves the on-disk [OcrModelSpec] for [source] when its pack is [ModelStatus.READY] and every file exists, else null. */
    suspend fun ocrSpecFor(source: SourceLanguage): OcrModelSpec? {
        val model = modelDao.getModelById(ocrModelIdFor(source)) ?: return null
        if (model.status != ModelStatus.READY) return null
        val files = modelFiles(model)
        if (files.any { !it.exists() }) return null
        return when (model.id) {
            Constants.HAYAI_OCR_MODEL_ID -> files.takeIf { it.size == 4 }?.let {
                OcrModelSpec.Hayai(it[0].absolutePath, it[1].absolutePath, it[2].absolutePath, it[3].absolutePath)
            }
            Constants.PP_OCRV6_ZH_MODEL_ID -> files.takeIf { it.size == 3 }?.let {
                OcrModelSpec.PpOcrV6(it[0].absolutePath, it[1].absolutePath, it[2].absolutePath)
            }
            else -> null
        }
    }

    fun getModelFile(model: ModelEntity): File? {
        val modelFile = File(getModelDir(model.type), model.fileName)
        return if (modelFile.exists()) modelFile else null
    }

    fun getTotalModelSize(): Long {
        val modelsDir = File(context.filesDir, Constants.MODELS_DIR)
        if (!modelsDir.exists()) return 0
        return modelsDir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }
}
