package com.yomu.app.overlay

import android.view.View
import android.widget.LinearLayout
import com.yomu.app.R

/**
 * The reading panel's exits (#625): Open Yomu at one end and Stop reading at the other. Stopping ends the session, so Stop
 * reading asks first, in the exits' place, and only Stop ends it; Keep reading puts the exits back. Keep reading takes the
 * end Stop reading had, so a second tap where the first one landed keeps reading. Built afresh each time the panel opens,
 * so a question left unanswered is gone the next time.
 */
internal class PanelExits(private val views: PanelViews, private val onOpenApp: () -> Unit, private val onStop: () -> Unit) {

    fun createView(): LinearLayout = views.column().apply {
        val exits = views.row(topMargin = 8)
        val question = views.row(topMargin = 8)
        val stopQuestion = context.getString(R.string.overlay_panel_stop_question)
        val asking = views.label(stopQuestion).apply {
            layoutParams = views.weighted()
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        fun ask(asked: Boolean) {
            exits.visibility = if (asked) View.GONE else View.VISIBLE
            question.visibility = if (asked) View.VISIBLE else View.GONE
            // Set again as it appears, so a screen reader hears the question in place of the button it was on.
            if (asked) asking.text = stopQuestion
        }
        exits.addView(views.textButton(context.getString(R.string.overlay_panel_open_app), onOpenApp))
        // No height: a bare view asked to wrap its content takes all the height the pinned part offers it.
        exits.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) })
        exits.addView(views.textButton(context.getString(R.string.overlay_panel_stop_reading)) { ask(true) })
        question.addView(asking)
        question.addView(views.shapedButton(context.getString(R.string.overlay_panel_stop), onStop))
        question.addView(views.textButton(context.getString(R.string.overlay_panel_keep_reading)) { ask(false) })
        addView(exits)
        addView(question)
        ask(false)
    }
}
