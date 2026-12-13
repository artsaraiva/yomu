package com.yomu.app.overlay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.core.SourceLanguage
import com.yomu.pipeline.TranslationPipeline.Stage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The status line under the floating button, and its marker while a page goes to the reader's server (#490). */
@RunWith(RobolectricTestRunner::class)
class StageMessageTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun `a page translated on the server is marked while it is translated`() {
        assertEquals("Translating on your server", stageMessage(resources, Stage.TRANSLATION, onServer = true))
    }

    @Test
    fun `a page translated on the phone carries no marker`() {
        assertEquals("Translating", stageMessage(resources, Stage.TRANSLATION, onServer = false))
    }

    @Test
    fun `the stages that run on the phone read the same either way`() {
        for (stage in Stage.entries - Stage.TRANSLATION) {
            assertEquals(stage.name, stageMessage(resources, stage, onServer = false), stageMessage(resources, stage, onServer = true))
        }
        assertEquals("Finding speech bubbles", stageMessage(resources, Stage.BUBBLE_DETECTION, onServer = true))
    }

    @Test
    fun `the reading stage names the page's source language`() {
        assertEquals("Reading Japanese text", stageMessage(resources, Stage.OCR, onServer = false, SourceLanguage.JAPANESE))
        assertEquals("Reading Korean text", stageMessage(resources, Stage.OCR, onServer = false, SourceLanguage.KOREAN))
    }

    @Test
    fun `finding, reading and translating are steps one to three of the run`() {
        assertEquals(1, stageStep(Stage.BUBBLE_DETECTION))
        assertEquals(2, stageStep(Stage.OCR))
        assertEquals(3, stageStep(Stage.TRANSLATION))
        assertEquals(3, PROGRESS_STEPS)
    }

    @Test
    fun `preparing the prompt belongs to the translating step`() {
        assertEquals(3, stageStep(Stage.CONTEXT_ASSEMBLY))
    }
}
