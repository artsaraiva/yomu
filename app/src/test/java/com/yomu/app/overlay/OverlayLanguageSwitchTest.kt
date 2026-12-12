package com.yomu.app.overlay

import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.ui.theme.DayPaper
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OverlayLanguageSwitchTest {
    private val context = RuntimeEnvironment.getApplication()
    private var source = SourceLanguage.JAPANESE
    private var target = TargetLanguage.ENGLISH
    private var targetUnavailableReason: String? = null
    private var sourceUnavailableReason: String? = null
    private var sourceHintText: ((SourceLanguage) -> String?) = { null }
    private val chosenTargets = mutableListOf<TargetLanguage>()
    private val chosenSources = mutableListOf<SourceLanguage>()

    private fun newSwitch() = OverlayLanguageSwitch(
        context = context,
        sourceLanguage = { source },
        sourceUnavailable = { lang -> sourceUnavailableReason.takeIf { lang != SourceLanguage.JAPANESE } },
        sourceHint = { lang -> sourceHintText(lang) },
        onSourceChosen = { chosenSources += it },
        targetLanguage = { target },
        unavailable = { lang -> targetUnavailableReason.takeIf { lang != TargetLanguage.ENGLISH } },
        onChosen = { chosenTargets += it }
    )

    @Test
    fun `chip shows active source and target languages`() {
        val japaneseView = newSwitch().createView()
        checkNotNull(japaneseView.withText("Japanese → English"))

        source = SourceLanguage.KOREAN
        target = TargetLanguage.SPANISH
        val koreanView = newSwitch().createView()
        checkNotNull(koreanView.withText("Korean → Spanish"))
    }

    @Test
    fun `tapping the chip unfolds Read from above Translate into and folds them away again`() {
        val root = newSwitch().createView()
        val chip = checkNotNull(root.withText("Japanese → English"))
        val readFrom = checkNotNull(root.withText("Read from"))
        val translateInto = checkNotNull(root.withText("Translate into"))
        val korean = checkNotNull(root.withText("Korean"))
        val spanish = checkNotNull(root.withText("Spanish"))

        assertFalse(readFrom.visibleWithin(root))
        assertFalse(translateInto.visibleWithin(root))
        assertFalse(korean.visibleWithin(root))
        assertFalse(spanish.visibleWithin(root))
        assertEquals("Collapsed", ViewCompat.getStateDescription(chip))

        chip.performClick()

        assertTrue(readFrom.visibleWithin(root))
        assertTrue(translateInto.visibleWithin(root))
        assertTrue(korean.visibleWithin(root))
        assertTrue(spanish.visibleWithin(root))
        assertEquals("Expanded", ViewCompat.getStateDescription(chip))

        val labels = root.texts().map { it.text.toString() }
        assertTrue(labels.indexOf("Read from") < labels.indexOf("Korean"))
        assertTrue(labels.indexOf("Korean") < labels.indexOf("Translate into"))
        assertTrue(labels.indexOf("Translate into") < labels.indexOf("English"))
        TargetLanguage.entries.forEach { assertTrue(it.promptName in labels) }
        SourceLanguage.entries.forEach { assertTrue(it.promptName in labels) }

        chip.performClick()

        assertFalse(readFrom.visibleWithin(root))
        assertFalse(korean.visibleWithin(root))
        assertFalse(spanish.visibleWithin(root))
        assertEquals("Collapsed", ViewCompat.getStateDescription(chip))
    }

    @Test
    fun `Read from and Translate into are announced as accessibility headings`() {
        val root = newSwitch().createView()

        assertTrue(ViewCompat.isAccessibilityHeading(checkNotNull(root.withText("Read from"))))
        assertTrue(ViewCompat.isAccessibilityHeading(checkNotNull(root.withText("Translate into"))))
    }

    @Test
    fun `choosing a source language reports it and update refreshes the chip and folds the list`() {
        val switcher = newSwitch()
        val root = switcher.createView()
        val chip = checkNotNull(root.withText("Japanese → English"))
        chip.performClick()

        checkNotNull(root.withText("Korean")).performClick()
        assertEquals(listOf(SourceLanguage.KOREAN), chosenSources)

        source = SourceLanguage.KOREAN
        switcher.update()

        assertEquals("Korean → English", chip.text.toString())
        assertFalse(checkNotNull(root.withText("Korean")).visibleWithin(root))
        assertEquals("Collapsed", ViewCompat.getStateDescription(chip))

        chip.performClick()
        assertTrue((checkNotNull(root.withText("Korean")) as RadioButton).isChecked)
        assertFalse((checkNotNull(root.withText("Japanese")) as RadioButton).isChecked)
    }

    @Test
    fun `an unavailable source language is disabled with its reason`() {
        sourceUnavailableReason = "No model for Korean fits this phone"
        val root = newSwitch().createView()

        val korean = checkNotNull(root.withText("Korean · No model for Korean fits this phone"))
        assertFalse(korean.isEnabled)
        assertTrue((checkNotNull(root.withText("Japanese")) as RadioButton).isChecked)
        assertTrue(checkNotNull(root.withText("Japanese")).isEnabled)
    }

    @Test
    fun `a source language with a download hint stays enabled and tappable`() {
        sourceHintText = { lang -> "22 MB download (open Yomu)".takeIf { lang == SourceLanguage.CHINESE } }
        val root = newSwitch().createView()
        checkNotNull(root.withText("Japanese → English")).performClick()

        val chinese = checkNotNull(root.withText("Chinese · 22 MB download (open Yomu)"))
        assertTrue(chinese.isEnabled)
        chinese.performClick()

        assertEquals(listOf(SourceLanguage.CHINESE), chosenSources)
    }

    @Test
    fun `an unavailable source language shows its unavailability reason disabled instead of the hint`() {
        sourceUnavailableReason = "No model fits this phone"
        sourceHintText = { lang -> "22 MB download (open Yomu)".takeIf { lang == SourceLanguage.CHINESE } }
        val root = newSwitch().createView()

        val chinese = checkNotNull(root.withText("Chinese · No model fits this phone"))
        assertFalse(chinese.isEnabled)
    }

    @Test
    fun `once the download hint clears, Chinese shows plain label and switches normally`() {
        sourceHintText = { null }
        val switcher = newSwitch()
        val root = switcher.createView()
        checkNotNull(root.withText("Japanese → English")).performClick()

        val chinese = checkNotNull(root.withText("Chinese"))
        assertTrue(chinese.isEnabled)
        chinese.performClick()
        assertEquals(listOf(SourceLanguage.CHINESE), chosenSources)

        source = SourceLanguage.CHINESE
        switcher.update()
        checkNotNull(root.withText("Chinese → English"))
    }

    @Test
    fun `applyColors paints the chip, headings, and radios with theme colors`() {
        val switcher = newSwitch()
        val root = switcher.createView()

        switcher.applyColors(DayPaper)

        assertEquals(DayPaper.ink, checkNotNull(root.withText("Japanese → English")).currentTextColor)
        assertEquals(DayPaper.inkMuted, checkNotNull(root.withText("Read from")).currentTextColor)
        assertEquals(DayPaper.inkMuted, checkNotNull(root.withText("Translate into")).currentTextColor)
        assertTrue(root.texts().none { it.currentTextColor == DayPaper.accent })
    }

    private fun View.withText(text: String): TextView? = when {
        this is TextView && this.text.toString() == text -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).withText(text) }
        else -> null
    }

    private fun View.texts(): List<TextView> = when (this) {
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        is TextView -> listOf(this)
        else -> emptyList()
    }

    private fun View.visibleWithin(root: View): Boolean =
        visibility == View.VISIBLE && (this === root || (parent as? View)?.visibleWithin(root) == true)
}
