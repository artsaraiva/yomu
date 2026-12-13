package com.yomu.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.pipeline.NO_BUBBLES_FOUND
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderMessagesTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun `the pipeline's own messages read the same in English`() {
        listOf(
            NO_BUBBLES_FOUND,
            "Part of the reading kit is missing. Open Yomu to finish setup.",
            "Couldn't load the reading kit. Try again."
        ).forEach { assertEquals(it, pipelineMessage(resources, it)) }
    }

    @Test
    fun `a message the app doesn't know stays as it is`() {
        assertEquals("Out of memory", pipelineMessage(resources, "Out of memory"))
    }

    @Test
    fun `the switches describe themselves`() {
        assertEquals("Translates each new page once the screen is still.", resources.getString(AutoModeStore.description(onServer = false)))
        assertEquals(
            "Translates each new page once the screen is still.\nEach page you turn is sent to your server.",
            resources.getString(AutoModeStore.description(onServer = true))
        )
        assertEquals("Furigana and word meanings in the bubble card, for Japanese pages.", resources.getString(LearningModeStore.DESCRIPTION))
    }
}
