/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.audiobook

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * Text-to-Speech wrapper for synthesizing generated audiobook catch-up recaps
 * into spoken audio pre-rolls.
 */
class RecapSpeechSynthesizer(
    context: Context,
    private val locale: Locale = Locale.US
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isInitialized = false
    private var pendingText: String? = null
    private var pendingOnComplete: (() -> Unit)? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(locale)
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                isInitialized = true
                pendingText?.let { text ->
                    speakRecap(text, pendingOnComplete)
                    pendingText = null
                    pendingOnComplete = null
                }
            }
        }
    }

    /**
     * Synthesizes and speaks the provided [recapText]. Invokes [onComplete] when speech finishes.
     */
    fun speakRecap(recapText: String, onComplete: (() -> Unit)? = null) {
        if (!isInitialized) {
            pendingText = recapText
            pendingOnComplete = onComplete
            return
        }

        val utteranceId = UUID.randomUUID().toString()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(id: String?) {
                if (id == utteranceId) {
                    onComplete?.invoke()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                onComplete?.invoke()
            }
        })

        tts?.speak(recapText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    /** Stops current speech output. */
    fun stop() {
        tts?.stop()
    }

    /** Releases TextToSpeech resources. */
    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}
