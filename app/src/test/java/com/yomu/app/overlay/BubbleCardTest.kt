package com.yomu.app.overlay

import android.app.Activity
import android.content.ClipboardManager
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Insets
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import com.yomu.app.R
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.shadow
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BubbleCardTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup()
    private val saved = mutableListOf<Pair<String, String>>()
    private val typing = mutableListOf<Boolean>()
    private var closes = 0
    private var accepts = true

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `the translation is labelled with the language the page was translated into`() {
        val card = card(TargetLanguage.SPANISH)

        assertEquals(listOf("Japanese", "Spanish"), texts(card).filter { it in LANGUAGES })
        assertTrue(described(card, "Copy Spanish").isClickable)
        assertTrue(described(card, "Copy Japanese").isClickable)
    }

    @Test
    fun `a Korean bubble labels the original text, copy button, and name field Korean`() {
        val card = card(TargetLanguage.ENGLISH, SourceLanguage.KOREAN, originalText = "철수가 온다")

        assertEquals(listOf("Korean", "English"), texts(card).filter { it in LANGUAGES })
        assertTrue(described(card, "Copy Korean").isClickable)
        assertTrue(described(card, "Copy English").isClickable)

        labelled(card, "Add a name from this bubble").performClick()

        assertTrue("Korean" in texts(card))
        assertFalse("Japanese" in texts(card))
        assertEquals(listOf("철수가 온다", ""), fields(card).map { it.text.toString() })
    }

    /** Android's elevation blurs; the card is paper at the overlay-control level instead (#632). */
    @Test
    fun `the card casts the overlay control's hard shadow and no blurred one`() {
        val card = card()

        assertEquals(0f, card.elevation)
        val shadow = (card.background as LayerDrawable).getDrawable(0) as GradientDrawable
        assertEquals(DayPaper.shadow, shadow.color?.defaultColor)
    }

    @Test
    fun `each copy button copies its own text`() {
        val card = card()
        val clipboard = activity.get().getSystemService(ClipboardManager::class.java)

        described(card, "Copy Japanese").performClick()
        assertEquals("ルフィは来る", clipboard.primaryClip?.getItemAt(0)?.text.toString())

        described(card, "Copy English").performClick()
        assertEquals("Luffy is coming", clipboard.primaryClip?.getItemAt(0)?.text.toString())
    }

    @Test
    fun `a screen reader announces add a name as a button`() {
        val row = labelled(card(), "Add a name from this bubble")

        assertEquals(Button::class.java.name, row.createAccessibilityNodeInfo().className)
    }

    @Test
    fun `the card draws only the actions that apply to the bubble and runs the one tapped`() {
        val ran = mutableListOf<String>()
        fun action(label: String, place: CardActionPlace, applies: Boolean) = object : CardAction {
            override val place = place
            override val icon = R.drawable.ic_copy
            override fun label(resources: Resources, card: CardBubble) = label
            override fun appliesTo(card: CardBubble) = applies
            override fun run(scope: CardActionScope) {
                ran += "$label ${scope.card.bubble.originalText}"
            }
        }
        val card = card(
            actions = listOf(
                action("Beside", CardActionPlace.BESIDE_ORIGINAL, applies = true),
                action("Hidden", CardActionPlace.BESIDE_TRANSLATION, applies = false),
                action("Below", CardActionPlace.BELOW, applies = true)
            )
        )

        described(card, "Beside").performClick()
        labelled(card, "Below").performClick()

        assertNull(views(card).firstOrNull { it.contentDescription == "Hidden" })
        assertFalse("Hidden" in texts(card))
        assertEquals(listOf("Beside ルフィは来る", "Below ルフィは来る"), ran)
    }

    @Test
    fun `the close button closes the card`() {
        described(card(), "Close").performClick()

        assertEquals(1, closes)
    }

    @Test
    fun `each action hears when the card closes, not when a panel swaps its texts`() {
        var closed = 0
        val action = object : CardAction {
            override val place = CardActionPlace.BELOW
            override val icon = R.drawable.ic_copy
            override fun label(resources: Resources, card: CardBubble) = "Panel"
            override fun run(scope: CardActionScope) = scope.open(TextView(scope.context), false)
            override fun cardClosed() {
                closed++
            }
        }
        val card = card(actions = listOf(action))

        labelled(card, "Panel").performClick()
        assertEquals(0, closed)

        (card.parent as ViewGroup).removeView(card)
        assertEquals(1, closed)
    }

    @Test
    fun `adding a name opens the fields with the bubble's Japanese ready to edit`() {
        val card = card()

        labelled(card, "Add a name from this bubble").performClick()

        assertEquals(listOf("ルフィは来る", ""), fields(card).map { it.text.toString() })
        assertTrue(fields(card).all { it.isEnabled })
        assertEquals(listOf(true), typing)
    }

    @Test
    fun `a name is saved as typed and the card returns to its texts`() {
        val card = card()
        labelled(card, "Add a name from this bubble").performClick()
        fields(card)[0].setText("ルフィ")
        fields(card)[1].setText("Luffy")

        labelled(card, "Save").performClick()

        assertEquals(listOf("ルフィ" to "Luffy"), saved)
        assertEquals(listOf(true, false), typing)
        assertTrue(fields(card).isEmpty())
        assertTrue("Luffy is coming" in texts(card))
    }

    /** The theme's activated colour drew the cursor, handles and highlight; focus now changes the underline to ink (#648). */
    @Test
    @Config(sdk = [34])
    fun `a focused name field is drawn in ink, not the accent`() {
        val card = card()
        labelled(card, "Add a name from this bubble").performClick()

        fields(card).forEach { field ->
            val underline = checkNotNull(field.backgroundTintList)
            assertEquals(DayPaper.ink, underline.getColorForState(intArrayOf(android.R.attr.state_focused), 0))
            assertEquals(DayPaper.inkMuted, underline.defaultColor)
            assertEquals(DayPaper.ink, (field.textCursorDrawable as GradientDrawable).color?.defaultColor)
            assertEquals(DayPaper.ink and 0xFFFFFF, field.highlightColor and 0xFFFFFF)
            assertTrue(Color.alpha(field.highlightColor) < 255)
        }
    }

    @Test
    fun `before Android 11 the fields go to the top, clear of the keyboard`() {
        val card = card()
        fun gravity() = (card.layoutParams as FrameLayout.LayoutParams).gravity and Gravity.VERTICAL_GRAVITY_MASK

        labelled(card, "Add a name from this bubble").performClick()
        assertEquals(Gravity.TOP, gravity())

        labelled(card, "Cancel").performClick()
        assertEquals(Gravity.BOTTOM, gravity())
    }

    /**
     * Some Android versions fit the window above the keyboard but leave its views laid out full height, so the
     * keyboard still covers the bottom of the page (#642). The card makes room for whatever part of it overlaps.
     */
    @Test
    @Config(sdk = [34])
    fun `a card docked at the bottom sits above the keyboard covering the page`() {
        val card = card()
        fun bottomMargin() = (card.layoutParams as FrameLayout.LayoutParams).bottomMargin
        val resting = bottomMargin()

        labelled(card, "Add a name from this bubble").performClick()
        card.dispatchApplyWindowInsets(keyboard(900))
        assertEquals(Gravity.BOTTOM, (card.layoutParams as FrameLayout.LayoutParams).gravity and Gravity.VERTICAL_GRAVITY_MASK)
        assertEquals(resting + 900, bottomMargin())

        card.dispatchApplyWindowInsets(keyboard(0))
        assertEquals(resting, bottomMargin())
    }

    @Test
    fun `a blank name cannot be saved`() {
        val card = card()
        labelled(card, "Add a name from this bubble").performClick()

        assertFalse(labelled(card, "Save").isEnabled)
        fields(card)[1].setText("Luffy")
        assertTrue(labelled(card, "Save").isEnabled)
        fields(card)[0].setText("  ")
        assertFalse(labelled(card, "Save").isEnabled)
    }

    @Test
    fun `a refused name keeps the fields open`() {
        accepts = false
        val card = card()
        labelled(card, "Add a name from this bubble").performClick()
        fields(card)[1].setText("Luffy")

        labelled(card, "Save").performClick()

        assertEquals(2, fields(card).size)
        assertEquals(listOf(true), typing)
    }

    @Test
    fun `cancelling returns to the texts and saves nothing`() {
        val card = card()
        labelled(card, "Add a name from this bubble").performClick()

        labelled(card, "Cancel").performClick()

        assertTrue(saved.isEmpty())
        assertEquals(listOf(true, false), typing)
        assertTrue("Luffy is coming" in texts(card))
    }

    private fun card(
        language: TargetLanguage = TargetLanguage.ENGLISH,
        sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
        originalText: String = "ルフィは来る",
        actions: List<CardAction> = bubbleCardActions
    ): ViewGroup {
        val bubble = TypesetBubble(1, "Luffy is coming", originalText, 16f, listOf("Luffy is coming"), floatArrayOf(0f, 0f, 100f, 100f))
        val host = BubbleCardHost(
            saveName = { term, rendering -> accepts.also { if (it) saved += term to rendering } },
            setTyping = { typing += it },
            close = { closes++ },
            closePage = {}
        )
        return (bubbleCard(activity.get(), bubble, atTop = false, language, host, sourceLanguage, actions) as ViewGroup).also { FrameLayout(activity.get()).apply { addView(it); activity.get().setContentView(this) } }
    }

    /** The insets of a keyboard covering [height] pixels of the page's bottom. */
    private fun keyboard(height: Int): WindowInsets =
        WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height)).build()

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private fun texts(card: View): List<String> = views(card).filterIsInstance<TextView>().map { it.text.toString() }

    private fun fields(card: View): List<EditText> = views(card).filterIsInstance<EditText>()

    private fun described(card: View, description: String): View = views(card).first { it.contentDescription == description }

    /** The control showing [label]: the labelled view itself, or the clickable row it sits in. */
    private fun labelled(card: View, label: String): View {
        val text = views(card).first { it is TextView && it.text.toString() == label }
        return generateSequence(text) { it.parent as? View }.first { it.isClickable }
    }

    private companion object {
        val LANGUAGES = SourceLanguage.entries.map { it.promptName }.toSet() + TargetLanguage.entries.map { it.promptName }
    }
}
