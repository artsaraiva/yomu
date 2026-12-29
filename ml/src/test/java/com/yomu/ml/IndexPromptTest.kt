package com.yomu.ml

import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class IndexPromptTest {
    @Test
    fun `the Index user turn names the target and preserves page structure`() {
        val page = "[8] 待って\n---\n[9] 行くよ\n"
        assertEquals(
            "请将以下文本翻译为英语，直接输出翻译结果，不要进行任何解释。\n\n$page",
            indexPrompt(page, TargetLanguage.ENGLISH)
        )
        assertEquals(
            "请将以下文本翻译为巴西葡萄牙语，直接输出翻译结果，不要进行任何解释。\n\n帰ろう",
            indexPrompt("帰ろう", TargetLanguage.BRAZILIAN_PORTUGUESE)
        )
    }
}
