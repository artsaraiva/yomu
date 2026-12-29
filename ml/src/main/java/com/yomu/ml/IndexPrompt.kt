package com.yomu.ml

import com.yomu.core.TargetLanguage

/** IndexTeam's text instruction, without a system turn. */
internal fun indexPrompt(text: String, target: TargetLanguage): String {
    val language = when (target) {
        TargetLanguage.ENGLISH -> "英语"
        TargetLanguage.BRAZILIAN_PORTUGUESE -> "巴西葡萄牙语"
        TargetLanguage.SPANISH -> "西班牙语"
        TargetLanguage.FRENCH -> "法语"
        TargetLanguage.GERMAN -> "德语"
        TargetLanguage.RUSSIAN -> "俄语"
    }
    return "请将以下文本翻译为${language}，直接输出翻译结果，不要进行任何解释。\n\n$text"
}
