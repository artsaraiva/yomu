package com.yomu.learning

import com.atilika.kuromoji.ipadic.Token
import com.atilika.kuromoji.ipadic.Tokenizer
import com.yomu.core.SourceLanguage
import com.yomu.core.learning.Dictionary
import com.yomu.core.learning.DictionaryEntry
import com.yomu.core.learning.Word
import com.yomu.core.learning.WordBreakdown
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The word breakdown of Japanese text (ADR-0028): Kuromoji IPADIC splits the text into tokens, and a longest
 * match over consecutive tokens finds each word in [dictionary], so `気になる` is one word and `食べられた`
 * finds `食べる`. The tokenizer is built on the first breakdown of Japanese text, on [dispatcher], and kept;
 * other source languages get no breakdown and never build it.
 */
class JapaneseWordBreakdown internal constructor(
    private val dictionary: Dictionary,
    private val newTokenizer: () -> Tokenizer,
    private val dispatcher: CoroutineDispatcher
) : WordBreakdown {
    /** A breakdown that looks words up in [dictionary], building its tokenizer off the main thread. */
    constructor(dictionary: Dictionary) : this(dictionary, ::Tokenizer, Dispatchers.Default)

    private val mutex = Mutex()
    private var tokenizer: Tokenizer? = null

    override suspend fun breakDown(text: String, source: SourceLanguage): List<Word> {
        if (source != SourceLanguage.JAPANESE || text.isBlank()) return emptyList()
        val tokens = withContext(dispatcher) { tokenizer().tokenize(text) }
        return words(tokens)
    }

    private suspend fun tokenizer(): Tokenizer = mutex.withLock {
        tokenizer ?: newTokenizer().also { tokenizer = it }
    }

    private suspend fun words(tokens: List<Token>): List<Word> = buildList {
        var first = 0
        while (first < tokens.size) {
            val match = longestMatch(tokens, first)
            val end = conjugationEnd(tokens, first + match.length)
            add(word(tokens.subList(first, end), match))
            first = end
        }
    }

    /**
     * The longest run of up to [MAX_RUN] tokens from [first] that the dictionary has, each run looked up as its
     * tokens' surfaces with the last in its dictionary form. A single token falls back to its surface, and
     * then to no entries.
     */
    private suspend fun longestMatch(tokens: List<Token>, first: Int): Match {
        val token = tokens[first]
        if (token.isMark()) return Match(1, token.surface, emptyList(), token)
        for (length in minOf(MAX_RUN, tokens.size - first) downTo 2) {
            val run = tokens.subList(first, first + length)
            if (run.any { it.isMark() } || run.last().isTopicParticle()) continue
            val form = run.dropLast(1).joinToString("") { it.surface } + run.last().dictionaryForm()
            val entries = dictionary.lookup(form)
            if (entries.isNotEmpty()) return Match(length, form, entries, run.last(), run.matchReading())
        }
        val form = token.dictionaryForm()
        val entries = dictionary.lookup(form).ifEmpty {
            if (form == token.surface) emptyList() else dictionary.lookup(token.surface)
        }
        return Match(1, form, entries, token, listOf(token).matchReading())
    }

    private fun word(tokens: List<Token>, match: Match): Word {
        val surface = tokens.joinToString("") { it.surface }
        val reading = tokens.joinToString("") { it.hiraganaReading() }
        return Word(
            surface = surface,
            start = tokens.first().position,
            end = tokens.first().position + surface.length,
            reading = reading.takeIf { surface.hasKanji() && it != surface },
            dictionaryForm = match.form,
            entries = match.entries
                .let { if (match.form.hasKanji()) it else kanaEntryOrder(it, match.last) }
                .sortedByDescending { match.reading != null && match.reading in it.readings }
        )
    }

    /**
     * A run of tokens found as one dictionary form, with its [last] token and the reading of that form when the
     * tokens show it.
     */
    private class Match(
        val length: Int,
        val form: String,
        val entries: List<DictionaryEntry>,
        val last: Token,
        val reading: String? = null
    )

    private companion object {
        /** Long enough for set phrases such as `気になる` (three tokens) without trying whole clauses. */
        const val MAX_RUN = 4
    }
}

/**
 * Where the word ending at [end] really ends: a verb or adjective takes the auxiliaries, suffixes and `て`
 * that conjugate it, so `食べ` `られ` `た` is one word.
 */
private fun conjugationEnd(tokens: List<Token>, end: Int): Int {
    if (!tokens[end - 1].conjugates()) return end
    var last = end
    while (last < tokens.size && tokens[last].isInflection()) last++
    return last
}

/** The reading of [this] run's dictionary form, known only when its last token is already in that form. */
private fun List<Token>.matchReading(): String? =
    takeIf { last().surface == last().dictionaryForm() }?.joinToString("") { it.hiraganaReading() }

private const val UNKNOWN = "*"

private fun Token.dictionaryForm(): String = baseForm?.takeIf { it != UNKNOWN } ?: surface

private fun Token.hiraganaReading(): String = (reading?.takeIf { it != UNKNOWN } ?: surface).toHiragana()

private fun Token.isMark(): Boolean = partOfSpeechLevel1 == "記号" || surface.isBlank()

private fun Token.isTopicParticle(): Boolean = partOfSpeechLevel1 == "助詞" && partOfSpeechLevel2 == "係助詞"

private fun Token.conjugates(): Boolean = partOfSpeechLevel1 in setOf("動詞", "形容詞", "助動詞")

private fun Token.isInflection(): Boolean = when (partOfSpeechLevel1) {
    "助動詞" -> true
    "動詞" -> partOfSpeechLevel2 == "接尾" || partOfSpeechLevel2 == "非自立"
    "助詞" -> partOfSpeechLevel2 == "接続助詞" && (surface == "て" || surface == "で")
    else -> false
}
