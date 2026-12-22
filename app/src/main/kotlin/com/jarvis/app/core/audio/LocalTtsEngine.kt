package com.jarvis.app.core.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

/** Local Android TTS fallback with interruption support. */
class LocalTtsEngine(private val context: Context) : TextToSpeech.OnInitListener, SpeechOutput {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var isSpeaking = false
    private var onDoneCallback: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val preferredLocale = if (Locale.getDefault().language == "fr") Locale.CANADA_FRENCH else Locale.getDefault()
            val result = tts?.setLanguage(preferredLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "Preferred language is not supported by system TTS")
                tts?.setLanguage(Locale.US)
            }
            val maleVoice = tts?.voices
                ?.filter { it.locale.language == preferredLocale.language }
                ?.firstOrNull { it.name.contains("male", ignoreCase = true) || it.name.contains("mascul", ignoreCase = true) }
            if (maleVoice != null) {
                tts?.voice = maleVoice
                Log.i(TAG, "Selected male fallback voice: ${maleVoice.name}")
            } else {
                Log.w(TAG, "No explicitly labelled male system voice found; Fish Audio is required for the configured JARVIS voice")
            }
            isInitialized = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { isSpeaking = true }
                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    onDoneCallback?.invoke()
                    onDoneCallback = null
                }
                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    onDoneCallback?.invoke()
                    onDoneCallback = null
                }
            })
        } else {
            Log.e(TAG, "TextToSpeech initialization failed with status $status")
        }
    }

    override fun speak(text: String, queueMode: Int, onDone: (() -> Unit)?) {
        if (!isInitialized) {
            Log.w(TAG, "TTS not yet initialized")
            return
        }
        onDoneCallback = onDone
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(text, queueMode, null, utteranceId)
    }

    override fun stopSpeaking() {
        if (isSpeaking || isInitialized) {
            tts?.stop()
            isSpeaking = false
        }
    }

    override fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        isInitialized = false
        isSpeaking = false
        onDoneCallback = null
    }

    companion object { private const val TAG = "LocalTtsEngine" }
}
