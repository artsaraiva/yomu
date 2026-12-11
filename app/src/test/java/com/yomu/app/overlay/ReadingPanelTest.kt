package com.yomu.app.overlay

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.detection.BubblesFound
import com.yomu.app.translation.PageActionOutcome
import com.yomu.app.translation.TranslatorPageAction
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.shadow
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ReadingPanelTest {
    private val windowManager = mock(WindowManager::class.java)
    private var releaseOutside: (() -> Unit)? = null
    private var unblocks = 0
    private var unavailable: String? = null
    private val chosen = mutableListOf<TargetLanguage>()
    private val recallChanges = mutableListOf<Boolean>()
    private val recallSwitch = OverlayRecallSwitch(RuntimeEnvironment.getApplication()) { recallChanges += it }
    private val autoModeChanges = mutableListOf<Boolean>()
    private var onServer = false
    private val autoModeSwitch = OverlayAutoModeSwitch(RuntimeEnvironment.getApplication(), translatesOnServer = { onServer }) { autoModeChanges += it }
    private var hasLastPage = false
    private var translating = false
    private var translateAgainRequests = 0
    private var regionRequests = 0
    private var keptBox = false
    private var letGoRequests = 0
    private var adjustRequests = 0
    private var stopRequests = 0
    private var pageAction: TranslatorPageAction? = null
    private val pageActionRequests = mutableListOf<TranslatorPageAction>()
    private val fontSizes = mutableListOf<Float>()
    private val thresholds = mutableListOf<Float>()
    private val bubblesFoundChoice = OverlayBubblesFoundChoice(RuntimeEnvironment.getApplication()) { thresholds += it }
    private val panel = ReadingPanel(
        context = RuntimeEnvironment.getApplication(),
        windowManager = windowManager,
        modelName = { "Model" },
        languageSwitch = OverlayLanguageSwitch(
            RuntimeEnvironment.getApplication(),
            targetLanguage = { TargetLanguage.ENGLISH },
            unavailable = { language -> unavailable.takeIf { language != TargetLanguage.ENGLISH } },
            onChosen = { chosen += it }
        ),
        recallSwitch = recallSwitch,
        autoModeSwitch = autoModeSwitch,
        bubblesFoundChoice = bubblesFoundChoice,
        onFontSizeChanged = { fontSizes += it },
        hasLastPage = { hasLastPage },
        isTranslating = { translating },
        onTranslateAgainRequested = { translateAgainRequests++ },
        onRegionRequested = { regionRequests++ },
        hasKeptBox = { keptBox },
        onLetGoRequested = { letGoRequests++ },
        onAdjustRequested = { adjustRequests++ },
        onReportRequested = {},
        onOpenAppRequested = {},
        onStopRequested = { stopRequests++ },
        blockTouchesBelow = { releaseOutside = it },
        unblockTouchesBelow = { unblocks++ },
        pageAction = { pageAction },
        onPageActionRequested = { pageActionRequests += it }
    )

    /** An outside tap must close the panel through the touch layer, not by watching it pass through to the app (#352). */
    @Test
    fun releaseOutsideClosesThePanelAndUnblocksTouches() {
        panel.show(0)
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager).addView(any(View::class.java), params.capture())
        assertEquals(0, params.value.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)

        checkNotNull(releaseOutside).invoke()
        assertEquals(1, unblocks)

        panel.show(0)
        verify(windowManager, times(2)).addView(any(View::class.java), any(WindowManager.LayoutParams::class.java))
    }

    /** Only the window holding input focus is offered Back, so the open panel takes focus, but never the keyboard (#626). */
    @Test
    fun `the open panel takes back from the reading app but leaves it the keyboard and the touches beside it`() {
        panel.show(0)
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager).addView(any(View::class.java), params.capture())
        val flags = params.value.flags

        assertEquals(0, flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        assertFalse(WindowManager.LayoutParams.mayUseInputMethod(flags))
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
    }

    @Test
    fun `back closes the panel and unblocks touches`() {
        val content = shownContent()

        assertTrue(content.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertTrue(panel.isShowing)
        assertTrue(content.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))

        assertFalse(panel.isShowing)
        assertEquals(1, unblocks)
    }

    private fun shownContent(): View {
        panel.show(0)
        val view = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager).addView(view.capture(), any(WindowManager.LayoutParams::class.java))
        return view.value
    }

    private fun View.withText(text: String): TextView? = when {
        this is TextView && this.text.toString() == text -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).withText(text) }
        else -> null
    }

    @Test
    fun theLanguageChipOpensTheLanguagesAndChoosingOneSwitchesToIt() {
        val content = shownContent()
        val spanish = checkNotNull(content.withText("Spanish"))
        val languages = spanish.parent as View
        assertEquals(View.GONE, languages.visibility)

        checkNotNull(content.withText("Japanese → English")).performClick()
        assertEquals(View.VISIBLE, languages.visibility)
        spanish.performClick()

        assertEquals(listOf(TargetLanguage.SPANISH), chosen)
    }

    @Test
    fun russianIsOfferedAndChoosingItSwitchesToIt() {
        val content = shownContent()

        checkNotNull(content.withText("Japanese → English")).performClick()
        checkNotNull(content.withText("Russian")).performClick()

        assertEquals(listOf(TargetLanguage.RUSSIAN), chosen)
    }

    @Test
    fun otherLanguagesAreDisabledWithTheReasonWhenNoMultilingualModelFits() {
        unavailable = "No model for other languages fits this phone"
        val content = shownContent()

        assertFalse(checkNotNull(content.withText("French · No model for other languages fits this phone")).isEnabled)
        assertTrue((checkNotNull(content.withText("English")) as RadioButton).isChecked)
    }

    private fun View.recallSwitch(): Switch {
        val row = checkNotNull(withText("Reuse translated pages")).parent as ViewGroup
        return (0 until row.childCount).map(row::getChildAt).filterIsInstance<Switch>().single()
    }

    /** The switch shows the stored value and only a tap by the reader reports a change (#401). */
    @Test
    fun thePageRecallSwitchShowsTheStoredValueAndReportsOnlyTheReadersFlips() {
        recallSwitch.update(false)
        val content = shownContent()
        val recall = content.recallSwitch()
        assertFalse(recall.isChecked)

        recallSwitch.update(true)
        assertTrue(recall.isChecked)
        assertEquals(emptyList<Boolean>(), recallChanges)

        recall.performClick()
        assertEquals(listOf(false), recallChanges)
    }

    private fun View.autoModeSwitch(): Switch {
        val row = checkNotNull(withText("Auto mode")).parent as ViewGroup
        return (0 until row.childCount).map(row::getChildAt).filterIsInstance<Switch>().single()
    }

    /** One stored value with Settings, as with page recall: the switch shows it and reports only the reader's taps. */
    @Test
    fun theAutoModeSwitchShowsTheStoredValueAndReportsOnlyTheReadersFlips() {
        autoModeSwitch.update(false)
        val content = shownContent()
        val autoMode = content.autoModeSwitch()
        assertFalse(autoMode.isChecked)

        autoModeSwitch.update(true)
        assertTrue(autoMode.isChecked)
        assertEquals(emptyList<Boolean>(), autoModeChanges)

        autoMode.performClick()
        assertEquals(listOf(false), autoModeChanges)
    }

    @Test
    fun theAutoModeRowSaysWhatItDoesAndNamesNoServerWhileThePhoneTranslates() {
        val content = shownContent()

        checkNotNull(content.withText("Translates each new page once the screen is still."))
        assertTrue(content.texts().none { it.text.contains("server") })
    }

    /** With a server or a key that charges per request, every page auto mode sends costs the reader. */
    @Test
    fun theAutoModeRowSaysEachPageIsSentWhileYourServerTranslates() {
        onServer = true
        val content = shownContent()

        checkNotNull(content.withText("Translates each new page once the screen is still.\nEach page you turn is sent to your server."))
    }

    /** Translate again sits before "Report page" and follows the same rule: enabled only once a page exists (#402). */
    @Test
    fun translateAgainIsDimmedWithoutALastPageAndOtherwiseClosesThePanelAndRetranslates() {
        val content = shownContent()
        val translateAgain = checkNotNull(content.withText("Translate again"))
        val report = checkNotNull(content.withText("Report page"))
        val actions = translateAgain.parent as ViewGroup
        assertEquals(actions.indexOfChild(report) - 1, actions.indexOfChild(translateAgain))
        assertFalse(translateAgain.isEnabled)

        hasLastPage = true
        panel.refreshAvailability()
        assertTrue(translateAgain.isEnabled)

        translateAgain.performClick()
        assertEquals(1, translateAgainRequests)
        assertEquals(1, unblocks)
    }

    /** A translator's action on the page on screen sits below the last page's actions and follows their rule (#670). */
    @Test
    fun `a translator's page action shows its label and caption below the last page's actions, and runs only with a page`() {
        assertEquals("none offered", null, shownContent().withText("Suggest"))
        panel.remove()

        val action = TranslatorPageAction("Suggest", caption = "Sends this page") { PageActionOutcome.Say("Done") }
        pageAction = action
        panel.show(0)
        val views = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager, times(2)).addView(views.capture(), any(WindowManager.LayoutParams::class.java))
        val content = views.value
        val button = checkNotNull(content.withText("Suggest"))
        val rows = (checkNotNull(content.withText("Translate again")).parent as View).parent as ViewGroup
        val lastPageRow = rows.indexOfChild(checkNotNull(content.withText("Translate again")).parent as View)
        assertEquals(lastPageRow + 1, rows.indexOfChild(button.rowIn(rows)))
        assertEquals(lastPageRow + 2, rows.indexOfChild(checkNotNull(content.withText("Sends this page")).rowIn(rows)))
        assertFalse("no last page", button.isEnabled)

        hasLastPage = true
        translating = true
        panel.refreshAvailability()
        assertFalse("a page translating", button.isEnabled)

        translating = false
        panel.refreshAvailability()
        assertTrue(button.isEnabled)
        button.performClick()
        assertEquals(listOf(action), pageActionRequests)
        assertFalse(panel.isShowing)
    }

    private fun View.rowIn(rows: ViewGroup): View = if (parent === rows) this else (parent as View).rowIn(rows)

    /** A box drawn from here reads part of the screen, so it sits with the actions on this page (#575). */
    @Test
    fun translatePartOfTheScreenHasItsOwnRowDirectlyAboveTranslateAgainAndReportPage() {
        val content = shownContent()
        val actions = checkNotNull(content.withText("Translate again")).parent as View
        val rows = actions.parent as ViewGroup
        val region = checkNotNull(content.withText("Translate part of the screen"))

        assertEquals(rows.indexOfChild(actions) - 1, rows.indexOfChild(region.rowIn(rows)))
        assertEquals(listOf(region), region.rowIn(rows).texts())
    }

    /** The box stays for every later page until the row that drew it lets it go (#582). */
    @Test
    fun whileABoxIsKeptItsRowStopsTranslatingPartOfTheScreenAndTappingItLetsTheBoxGo() {
        keptBox = true
        val content = shownContent()
        val actions = checkNotNull(content.withText("Translate again")).parent as View
        val rows = actions.parent as ViewGroup
        val stop = checkNotNull(content.withText("Stop translating part of the screen"))
        assertEquals(null, content.withText("Translate part of the screen"))
        assertEquals(rows.indexOfChild(actions) - 1, rows.indexOfChild(stop.rowIn(rows)))

        stop.performClick()

        assertEquals(1, letGoRequests)
        assertEquals(0, regionRequests)
        assertFalse(panel.isShowing)
    }

    /** The double-tap that opens a kept box is a shortcut nothing on screen names, so the panel offers the edit too (#608). */
    @Test
    fun whileABoxIsKeptItsRowAlsoAdjustsTheBox() {
        keptBox = true
        val content = shownContent()
        val rows = (checkNotNull(content.withText("Translate again")).parent as View).parent as ViewGroup
        val adjust = checkNotNull(content.withText("Adjust the box"))
        assertEquals(checkNotNull(content.withText("Stop translating part of the screen")).rowIn(rows), adjust.rowIn(rows))

        adjust.performClick()

        assertEquals(1, adjustRequests)
        assertEquals(0, letGoRequests)
        assertFalse(panel.isShowing)
    }

    /** An edit ends by reading the box, which starts a page, so it waits while one translates. */
    @Test
    fun adjustTheBoxIsDimmedWhileAPageTranslatesAndEnabledOtherwise() {
        keptBox = true
        translating = true
        val adjust = checkNotNull(shownContent().withText("Adjust the box"))
        assertFalse(adjust.isEnabled)

        translating = false
        panel.refreshAvailability()
        assertTrue(adjust.isEnabled)
    }

    /** Letting the box go starts no page, so it need not wait for one. */
    @Test
    fun aKeptBoxCanBeLetGoWhileAPageTranslates() {
        keptBox = true
        translating = true

        assertTrue(checkNotNull(shownContent().withText("Stop translating part of the screen")).isEnabled)
    }

    @Test
    fun translatePartOfTheScreenIsDimmedWhileAPageTranslatesAndEnabledOtherwise() {
        translating = true
        val region = checkNotNull(shownContent().withText("Translate part of the screen"))
        assertFalse(region.isEnabled)

        translating = false
        panel.refreshAvailability()

        assertTrue(region.isEnabled)
    }

    @Test
    fun translatePartOfTheScreenNeedsNoLastPageAndClosesThePanelWhenTapped() {
        val region = checkNotNull(shownContent().withText("Translate part of the screen"))
        assertTrue(region.isEnabled)

        region.performClick()

        assertEquals(1, regionRequests)
        assertFalse(panel.isShowing)
        assertEquals(1, unblocks)
    }

    private fun View.described(description: String): View? = when {
        contentDescription?.toString() == description -> this
        this is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).described(description) }
        else -> null
    }

    private fun View.texts(): List<TextView> = when (this) {
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }
        is TextView -> listOf(this)
        else -> emptyList()
    }

    /** Auto mode waits while the panel covers the page, and the panel closes itself from its ✕ (#573). */
    @Test
    fun thePanelSaysItIsOpenUntilItsCloseButtonClosesIt() {
        val content = shownContent()
        assertTrue(panel.isShowing)

        checkNotNull(content.described("Close reading panel")).performClick()

        assertFalse(panel.isShowing)
    }

    /** What the reader does to this page comes before what tunes every page. */
    @Test
    fun theActionsOnThisPageSitAboveTheReadingControls() {
        val content = shownContent()
        val rows = checkNotNull(content.withText("Translate again")).parent.parent as ViewGroup
        val actions = checkNotNull(content.withText("Translate again")).parent as View
        val textSize = checkNotNull(content.withText("Text size"))

        assertTrue(rows.indexOfChild(actions) < rows.indexOfChild(textSize.rowIn(rows)))
    }

    @Test
    fun theTextSizeButtonsStepTenPercentAndShowTheSize() {
        panel.updateFontSizeScale(1.0f)
        val content = shownContent()

        checkNotNull(content.described("Larger text")).performClick()
        assertEquals(listOf(1.1f), fontSizes)
        checkNotNull(content.withText("110%"))

        checkNotNull(content.described("Smaller text")).performClick()
        checkNotNull(content.described("Smaller text")).performClick()
        assertEquals(0.9f, fontSizes.last(), 1e-6f)
    }

    @Test
    fun theTextSizeButtonsStopAtTheEndsOfTheRange() {
        panel.updateFontSizeScale(2.0f)
        val content = shownContent()

        assertFalse(checkNotNull(content.described("Larger text")).isEnabled)
        assertTrue(checkNotNull(content.described("Smaller text")).isEnabled)
    }

    @Test
    fun choosingHowManyBubblesAreFoundSavesItsThreshold() {
        val content = shownContent()
        assertTrue(checkNotNull(content.withText("Default")).isSelected)

        checkNotNull(content.withText("More")).performClick()

        assertEquals(listOf(BubblesFound.MORE.threshold), thresholds)
        assertTrue(checkNotNull(content.withText("More")).isSelected)
        assertFalse(checkNotNull(content.withText("Default")).isSelected)
    }

    /** A threshold from the Pipeline slider is kept, and named, until the reader picks one of the three. */
    @Test
    fun aThresholdThatMatchesNoChoiceShowsAsCustom() {
        bubblesFoundChoice.update(0.30f)
        val content = shownContent()

        checkNotNull(content.withText("$BUBBLES_LABEL · Custom"))
        assertTrue(BubblesFound.entries.none { checkNotNull(content.withText(it.label)).isSelected })
        assertEquals(emptyList<Float>(), thresholds)
    }

    /** The accent belongs to the floating button; in the panel it used to mark the exit. */
    @Test
    fun nothingInThePanelIsDrawnInTheAccentColour() {
        val content = shownContent()

        assertTrue(content.texts().none { it.currentTextColor == DayPaper.accent })
        checkNotNull(content.withText("Stop reading"))
    }

    private fun View.isInside(group: View): Boolean = this === group || (parent as? View)?.isInside(group) == true

    /** Whether this view and every parent up to [root] are visible; a detached panel never reports itself shown. */
    private fun View.visibleWithin(root: View): Boolean =
        visibility == View.VISIBLE && (this === root || (parent as? View)?.visibleWithin(root) == true)

    private fun View.descendants(): List<View> =
        listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).descendants() } else emptyList()

    /** A reader holding the phone in one hand reaches the exits without scrolling, however long the rows above get (#625). */
    @Test
    fun autoModeOpenYomuAndStopReadingStayOutsideTheRowsThatScroll() {
        val content = shownContent()
        val body = content.descendants().filterIsInstance<ScrollView>().single()

        listOf("Auto mode", "Open Yomu", "Stop reading").forEach { assertFalse(it, checkNotNull(content.withText(it)).isInside(body)) }
        assertTrue(checkNotNull(content.withText("Translate again")).isInside(body))
    }

    /** In a window shorter than the panel, the exits keep their own height and the rows above scroll in what is left. */
    @Test
    fun inAShortWindowThePinnedPartKeepsItsHeightAndTheRowsAboveGetTheRest() {
        val content = shownContent() as ViewGroup
        val body = content.descendants().filterIsInstance<ScrollView>().single()
        val pinned = content.getChildAt(content.childCount - 1)
        val width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        content.measure(width, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val pinnedHeight = pinned.measuredHeight
        val window = pinnedHeight + body.measuredHeight / 2

        content.measure(width, View.MeasureSpec.makeMeasureSpec(window, View.MeasureSpec.EXACTLY))

        assertEquals(pinnedHeight, pinned.measuredHeight)
        assertEquals(window - pinnedHeight, body.measuredHeight)
    }

    /** The rows that tune every page wait behind one row, which keeps the panel short enough to open uncut (#625). */
    @Test
    fun theTuningRowsWaitBehindMoreSettingsWhichSaysWhetherTheyAreShown() {
        val content = shownContent()
        val more = checkNotNull(content.withText("More settings"))
        val tuning = listOf("Text size", BUBBLES_LABEL, "Reuse translated pages").map { checkNotNull(content.withText(it)) }
        assertEquals(Button::class.java.name, more.accessibilityClassName)
        assertTrue(tuning.none { it.visibleWithin(content) })
        assertEquals("Collapsed", ViewCompat.getStateDescription(more))

        more.performClick()
        assertTrue(tuning.all { it.visibleWithin(content) })
        assertEquals("Expanded", ViewCompat.getStateDescription(more))

        more.performClick()
        assertTrue(tuning.none { it.visibleWithin(content) })
    }

    /** Unfolded rows below the fold would look like nothing happened, so the body scrolls More settings up to its top. */
    @Test
    fun unfoldingMoreSettingsScrollsItToTheTopOfTheRowsAbove() {
        val content = shownContent() as ViewGroup
        val body = content.descendants().filterIsInstance<ScrollView>().single()
        val pinned = content.getChildAt(content.childCount - 1)
        val more = checkNotNull(content.withText("More settings"))
        val width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        content.measure(width, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val window = pinned.measuredHeight + body.measuredHeight
        content.measure(width, View.MeasureSpec.makeMeasureSpec(window, View.MeasureSpec.EXACTLY))
        content.layout(0, 0, 1080, window)
        assertEquals(0, body.scrollY)

        more.performClick()
        content.measure(width, View.MeasureSpec.makeMeasureSpec(window, View.MeasureSpec.EXACTLY))
        content.layout(0, 0, 1080, window)

        assertEquals(more.top, body.scrollY)
    }

    /** Stopping ends the session, so one stray tap only asks; the question takes the exits' place and TalkBack says it. */
    @Test
    fun stopReadingAsksFirstAndOnlyStopEndsTheSession() {
        val content = shownContent()
        val stopReading = checkNotNull(content.withText("Stop reading"))

        stopReading.performClick()

        assertEquals(0, stopRequests)
        assertTrue(panel.isShowing)
        val question = checkNotNull(content.withText("Stop reading?"))
        assertTrue(question.visibleWithin(content))
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, question.accessibilityLiveRegion)
        assertFalse(stopReading.visibleWithin(content))

        checkNotNull(content.withText("Stop")).performClick()
        assertEquals(1, stopRequests)
    }

    /** Stop reading sat at the row's end; a second tap there lands on Keep reading, so even a double tap stops nothing. */
    @Test
    fun keepReadingTakesTheEndOfTheRowWhereStopReadingWas() {
        val content = shownContent()
        val stopReading = checkNotNull(content.withText("Stop reading"))
        val exits = stopReading.parent as ViewGroup
        assertEquals(exits.childCount - 1, exits.indexOfChild(stopReading))

        stopReading.performClick()

        val keepReading = checkNotNull(content.withText("Keep reading"))
        val question = keepReading.parent as ViewGroup
        assertEquals(question.childCount - 1, question.indexOfChild(keepReading))
    }

    @Test
    fun keepReadingPutsTheExitsBackWithoutStopping() {
        val content = shownContent()
        checkNotNull(content.withText("Stop reading")).performClick()

        checkNotNull(content.withText("Keep reading")).performClick()

        assertEquals(0, stopRequests)
        assertTrue(checkNotNull(content.withText("Stop reading")).visibleWithin(content))
        assertFalse(checkNotNull(content.withText("Stop reading?")).visibleWithin(content))
    }

    /** Each time the panel opens it shows the exits, not a question left from the last time. */
    @Test
    fun anUnansweredStopQuestionIsGoneWhenThePanelOpensAgain() {
        val first = shownContent()
        checkNotNull(first.withText("Stop reading")).performClick()
        panel.remove()

        panel.show(0)
        val views = ArgumentCaptor.forClass(View::class.java)
        verify(windowManager, times(2)).addView(views.capture(), any(WindowManager.LayoutParams::class.java))

        assertTrue(checkNotNull(views.value.withText("Stop reading")).visibleWithin(views.value))
    }

    @Test
    fun aDisabledPanelActionLiesFlatWithNoFillOrShadow() {
        val translateAgain = checkNotNull(shownContent().withText("Translate again")) as Button
        assertFalse(translateAgain.isEnabled)

        val layers = translateAgain.background.current as LayerDrawable
        assertEquals(Color.TRANSPARENT, (layers.getDrawable(1) as GradientDrawable).color?.defaultColor)
        assertEquals(Color.TRANSPARENT, (layers.getDrawable(0) as GradientDrawable).color?.defaultColor)
        assertEquals(DayPaper.inkMuted, translateAgain.currentTextColor)
    }

    /** Android's elevation blurs; the panel is paper at the overlay-control level instead (#632). */
    @Test
    fun thePanelCastsTheOverlayControlsHardShadowAndNoBlurredOne() {
        val content = shownContent()

        assertEquals(0f, content.elevation)
        val shadow = (content.background as LayerDrawable).getDrawable(0) as GradientDrawable
        assertEquals(DayPaper.shadow, shadow.color?.defaultColor)
    }

    /** "Bubbles found" didn't say what Fewer and More change (#625). */
    @Test
    fun theBubbleRowSaysWhatItChoosesAndIsAnnouncedAsAHeading() {
        val label = checkNotNull(shownContent().withText(BUBBLES_LABEL))

        assertTrue(ViewCompat.isAccessibilityHeading(label))
    }

    @Test
    fun theLanguageChipIsAnnouncedAsAButtonThatSaysWhetherTheLanguagesAreShown() {
        val chip = checkNotNull(shownContent().withText("Japanese → English"))
        assertEquals(Button::class.java.name, chip.accessibilityClassName)
        assertEquals("Collapsed", ViewCompat.getStateDescription(chip))

        chip.performClick()

        assertEquals("Expanded", ViewCompat.getStateDescription(chip))
    }

    /** The − and + were 14 sp glyphs; the size between them is spoken as it changes. */
    @Test
    fun theTextSizeStepperHasLargeGlyphsAndSpeaksTheNewSize() {
        val content = shownContent()
        val larger = checkNotNull(content.described("Larger text")) as Button
        val size = checkNotNull(content.withText("100%"))

        assertTrue(larger.textSize >= TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22f, larger.resources.displayMetrics))
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, size.accessibilityLiveRegion)
    }

    private companion object {
        const val BUBBLES_LABEL = "How many bubbles to find"
    }
}
