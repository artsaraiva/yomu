package com.yomu.core.learning

/** Looks words up in a dictionary, so the word breakdown can be tested with a fake. */
interface Dictionary {
    /**
     * The entries that have [form] as a written form or a reading, exactly as given, common entries first.
     * Empty when none does. Suspends while the dictionary is read; never call it expecting a quick answer
     * on the main thread.
     */
    suspend fun lookup(form: String): List<DictionaryEntry>
}
