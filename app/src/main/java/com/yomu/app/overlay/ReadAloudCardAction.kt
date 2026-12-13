package com.yomu.app.overlay

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.speech.tts.TextToSpeech
import android.widget.Toast
import com.yomu.app.R
import com.yomu.app.ui.inlineLabel

/**
 * Reads the bubble's original text aloud with the phone's own voice for the source language (ADR-0028); a tap while it
 * reads stops it. The engine starts at the first tap and goes when the card closes, so a page nobody listens to never
 * starts one. When the voice data is missing it opens Android's install screen; when there is no voice it says so.
 */
internal class ReadAloud(private val newSpeech: (Context) -> Speech = ::AndroidSpeech) : CardAction {
    private var speech: Speech? = null

    override val place = CardActionPlace.BESIDE_ORIGINAL
    override val icon = R.drawable.ic_speaker
    override fun label(resources: Resources, card: CardBubble): String =
        resources.getString(R.string.overlay_card_read_aloud, resources.getString(card.source.inlineLabel))

    override fun run(scope: CardActionScope) {
        val speech = speech ?: newSpeech(scope.context).also { speech = it }
        if (speech.isSpeaking) {
            speech.stop()
            return
        }
        val card = scope.card
        val locale = card.source.speechLocale
        speech.check(locale) { status ->
            when (status) {
                VoiceStatus.READY -> speech.speak(card.originalText, locale)
                VoiceStatus.MISSING_DATA -> installVoice(scope)
                VoiceStatus.NOT_SUPPORTED -> noVoice(scope)
            }
        }
    }

    override fun cardClosed() {
        speech?.shutdown()
        speech = null
    }

    private fun installVoice(scope: CardActionScope) {
        val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            scope.context.startActivity(install)
        } catch (_: ActivityNotFoundException) {
            noVoice(scope)
            return
        }
        // The page covers the screen, so the install screen would open out of sight behind it.
        scope.host.closePage()
    }

    private fun noVoice(scope: CardActionScope) {
        val context = scope.context
        val message = context.getString(R.string.overlay_card_no_voice, context.getString(scope.card.source.inlineLabel))
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
