package com.yomu.core

/** Horizontal progression of panels and side-by-side bubbles within a row. */
enum class ReadingDirection {
    RIGHT_TO_LEFT,
    LEFT_TO_RIGHT
}

/**
 * The language of the comic being read (ADR-0027). [code] is what preferences and history rows
 * store; [promptName] is the full name written into prompts; [defaultReadingDirection] is the
 * layout order assumed unless the reader overrides it.
 */
enum class SourceLanguage(
    val code: String,
    val promptName: String,
    val defaultReadingDirection: ReadingDirection
) {
    JAPANESE("ja", "Japanese", ReadingDirection.RIGHT_TO_LEFT),
    KOREAN("ko", "Korean", ReadingDirection.LEFT_TO_RIGHT),
    CHINESE("zh", "Chinese", ReadingDirection.LEFT_TO_RIGHT);

    companion object {
        /** The source language stored as [code], defaulting to [JAPANESE] when unknown or absent. */
        fun fromCode(code: String?): SourceLanguage =
            entries.firstOrNull { it.code == code } ?: JAPANESE
    }
}
