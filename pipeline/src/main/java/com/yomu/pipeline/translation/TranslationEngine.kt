package com.yomu.pipeline.translation

import com.yomu.core.ERROR_ENGLISH_ONLY
import com.yomu.core.ERROR_MODEL_MISSING
import com.yomu.core.GlossaryEntry
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.TranslatableBubble
import com.yomu.core.TranslatablePage
import com.yomu.core.TranslationOutcome
import com.yomu.core.TranslationSlot
import com.yomu.core.applyTo
import com.yomu.pipeline.context.ConversationBlock

private val NON_TRANSLATION_PATTERNS = listOf(
    Regex("""(?i)^\s*(?:sure[!,.]?\s*)?(?:here(?:['’]s| is| are)\s+(?:the |an? )?(?:english )?translations?\b|(?:english )?translation\s*:)"""),
    Regex("""(?i)translate the following|translate these (?:japanese|korean|chinese)|reply with the translation|one per line, numbered"""),
    Regex("""(?i)\bas an ai\b"""),
    Regex("""(?i)\bi\s*['’]?m unable to\b"""),
    Regex("""(?i)\bi\s+(?:can['’]?t|cannot|can not|will not|won['’]?t)\s+(?:help|assist|translate|provide|comply|fulfill|do that|with that)"""),
    Regex("""(?i)\b(?:please provide|provide me with)\b.{0,80}\b(?:japanese|korean|chinese|manga|target|complete)\s+(?:manga\s+)?text\b"""),
    Regex("""(?i)^\s*the (?:(?:english )?translation of (?:the )?(?:given )?(?:japanese|korean|chinese) text\b|(?:japanese|korean|chinese) text\b.{0,150}\btranslates? to\b)""")
)

private val TOKEN_SPLIT = Regex("""\s+""")
private const val MIN_LOOP_TOKENS = 8
private const val LOOP_UNIQUE_DIVISOR = 4

internal fun looksLikeNonTranslation(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    if (NON_TRANSLATION_PATTERNS.any { it.containsMatchIn(trimmed) }) return true
    val tokens = trimmed.split(TOKEN_SPLIT).filter { it.isNotBlank() }
    if (tokens.size < MIN_LOOP_TOKENS) return false
    return tokens.map { it.lowercase() }.toSet().size * LOOP_UNIQUE_DIVISOR <= tokens.size
}

// ・ and ー stand in for ellipses and long vowels in otherwise English lines, so they are not residue.
private val CJK = Regex("[぀-ヺヽ-ヿ㐀-䶿一-鿿豈-﫿ｦ-ﾟ]")
// Hangul syllables, Jamo, and Compatibility Jamo (ADR-0027).
private val HANGUL = Regex("[\uAC00-\uD7A3\u1100-\u11FF\u3130-\u318F]")

// Iterates Unicode code points so surrogate-pair CJK Extension B Traditional Hanzi are counted (ADR-0027).
private fun String.countHanCodePoints(): Int {
    var count = 0
    var index = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) count++
        index += Character.charCount(codePoint)
    }
    return count
}

private fun String.hasHanCodePoint(): Boolean {
    var index = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) return true
        index += Character.charCount(codePoint)
    }
    return false
}

/**
 * Why [text] cannot be a live translation, or null when it can: empty, a non-translation, or
 * [sourceLanguage] script residue. It is a shape check, not a quality bar.
 */
fun deadTranslationReason(
    text: String?,
    sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE
): String? = when {
    text.isNullOrBlank() -> "empty"
    looksLikeNonTranslation(text) -> "non-translation"
    text.hasSourceScript(sourceLanguage) -> "${sourceLanguage.promptName.lowercase()} residue"
    else -> null
}

/** Whether the text has any character of [sourceLanguage]'s script. */
internal fun String.hasSourceScript(sourceLanguage: SourceLanguage): Boolean = when (sourceLanguage) {
    SourceLanguage.JAPANESE -> CJK.containsMatchIn(this)
    SourceLanguage.KOREAN -> HANGUL.containsMatchIn(this)
    SourceLanguage.CHINESE -> hasHanCodePoint()
}

/** Whether the text has any kana or kanji, which reader-app labels, dates and a lone "!?" never do. */
internal fun String.hasJapaneseScript(): Boolean = hasSourceScript(SourceLanguage.JAPANESE)

private val LATIN = Regex("[A-Za-zＡ-Ｚａ-ｚ]")

private fun String.scriptCharCount(sourceLanguage: SourceLanguage): Int = when (sourceLanguage) {
    SourceLanguage.JAPANESE -> CJK.findAll(this).count()
    SourceLanguage.KOREAN -> HANGUL.findAll(this).count()
    SourceLanguage.CHINESE -> countHanCodePoints()
}

/**
 * Whether an OCR read belongs to [sourceLanguage]: it has characters of that script and no more Latin letters than
 * those, so a reader app's label read with its icon as a stray glyph, such as `ぺ。Share`, is left out (#442).
 */
internal fun String.readsAs(sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE): Boolean {
    val scriptCount = scriptCharCount(sourceLanguage)
    return scriptCount > 0 && LATIN.findAll(this).count() <= scriptCount
}

private fun String?.usableTranslation(sourceLanguage: SourceLanguage): String? =
    this?.takeIf { deadTranslationReason(it, sourceLanguage) == null }

/**
 * [originalText] is the bubble's OCR text as read; [sourceText] is what the model was given, which
 * differs only where the name glossary replaced a term. [answered] is false when the model gave this
 * bubble nothing usable; [translatedText] is then its OCR text.
 */
data class TranslatedBubble(
    val bubbleId: Int,
    val originalText: String,
    val translatedText: String,
    val answered: Boolean,
    val sourceText: String = originalText
)

data class TranslationResult(
    val translations: List<TranslatedBubble>,
    val rawResponse: String,
    val translationTimeMs: Long,
    val outcome: TranslationOutcome = TranslationOutcome.SUCCESS,
    val errorCode: String? = null,
    val batchOverflowFallback: Boolean = false,
    /** The language the page was asked for, which is what history records. */
    val targetLanguage: TargetLanguage = TargetLanguage.ENGLISH,
    /** The language the page was read from, which is what history and recall record. */
    val sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE
)

/**
 * The phone's own message for a page that came back untranslated because the slot could not load or its
 * English-only model refused the target language, or null when the model ran. Such a page still renders every
 * bubble's source text, which reads as a capture that silently did nothing (#308) — the caller shows this
 * instead. A translator's own error codes are its to explain (`Translator.readerMessage`, #509); this is the
 * fallback when it has nothing to say.
 */
fun TranslationResult.readerFailure(): String? = when {
    errorCode == ERROR_ENGLISH_ONLY -> "This model writes English only. Pick another translator, or set Language to English."
    outcome != TranslationOutcome.NOT_LOADED -> null
    errorCode == ERROR_MODEL_MISSING -> "Translation model is missing — download it again in Settings"
    else -> "Translation model could not be loaded (${errorCode ?: "not_ready"})"
}

fun TranslationResult.untranslatedNotice(): String? {
    val unanswered = translations.count { !it.answered }
    return if (unanswered == 0) null else "$unanswered of ${translations.size} bubbles not translated"
}

class TranslationEngine(
    private val slotProvider: () -> TranslationSlot,
    private val closeSlots: () -> Unit
) {

    constructor(slotProvider: () -> TranslationSlot) : this(
        slotProvider,
        { slotProvider().close() }
    )

    companion object {
        private const val MAX_SOURCE_CHARS = 300
    }

    /**
     * [onBubble] hears every answered bubble exactly once: a reported bubble as it arrives, once it
     * passes the same check as the final result, and the rest when the page ends. The returned
     * page's answered bubbles are exactly the forwarded ones. The model reads each bubble's OCR text
     * with [glossary] applied.
     */
    suspend fun translate(
        blocks: List<ConversationBlock>,
        targetLanguage: TargetLanguage = TargetLanguage.ENGLISH,
        glossary: List<GlossaryEntry> = emptyList(),
        sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
        onBubble: (TranslatedBubble) -> Unit = {}
    ): TranslationResult {
        val ocrById = blocks.flatMap { it.textByBubbleId.entries }.associate { (id, read) -> id to read.text.take(MAX_SOURCE_CHARS) }
        val page = project(ocrById, blocks, targetLanguage, sourceLanguage, glossary)
        val bubbles = page.panels.flatten()
        if (bubbles.isEmpty()) {
            return TranslationResult(emptyList(), "", 0L, targetLanguage = targetLanguage, sourceLanguage = sourceLanguage)
        }

        val bubbleById = bubbles.associateBy { it.bubbleId }
        fun translated(bubble: TranslatableBubble, text: String?): TranslatedBubble {
            val ocrText = ocrById.getValue(bubble.bubbleId)
            return TranslatedBubble(bubble.bubbleId, ocrText, text ?: ocrText, answered = text != null, sourceText = bubble.sourceText)
        }
        val forwarded = mutableMapOf<Int, String>()
        val output = slotProvider().translatePage(page) { bubbleId, text ->
            val bubble = bubbleById[bubbleId] ?: return@translatePage
            val usable = text.usableTranslation(sourceLanguage) ?: return@translatePage
            if (forwarded.putIfAbsent(bubbleId, usable) == null) onBubble(translated(bubble, usable))
        }
        val translations = bubbles.map { bubble ->
            translated(bubble, forwarded[bubble.bubbleId] ?: output.byId[bubble.bubbleId].usableTranslation(sourceLanguage))
        }
        translations.filter { it.answered && it.bubbleId !in forwarded }.forEach(onBubble)
        return TranslationResult(
            translations = translations,
            rawResponse = output.rawResponse,
            translationTimeMs = output.durationMs,
            outcome = output.outcome,
            errorCode = output.errorCode,
            batchOverflowFallback = output.batchOverflowFallback,
            targetLanguage = targetLanguage,
            sourceLanguage = sourceLanguage
        )
    }

    /** Every prompt shape reads the page from here, so the glossary is applied once and no template changes. */
    private fun project(
        ocrById: Map<Int, String>,
        blocks: List<ConversationBlock>,
        targetLanguage: TargetLanguage,
        sourceLanguage: SourceLanguage,
        glossary: List<GlossaryEntry>
    ): TranslatablePage = TranslatablePage(
        blocks.map { block ->
            block.readingOrder.mapNotNull { bubbleId ->
                ocrById[bubbleId]
                    ?.takeIf { it.isNotBlank() }
                    ?.let { TranslatableBubble(bubbleId, glossary.applyTo(it)) }
            }
        }.filter { it.isNotEmpty() },
        targetLanguage,
        sourceLanguage
    )

    fun endSession() {
        slotProvider().endSession()
    }

    fun close() {
        closeSlots()
    }
}
