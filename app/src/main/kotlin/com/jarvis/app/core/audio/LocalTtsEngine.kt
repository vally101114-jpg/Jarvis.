package com.jarvis.app.core.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

/** Fully on-device Android speech output. Queues speech until Android TTS finishes initializing. */
class LocalTtsEngine(private val context: Context) : TextToSpeech.OnInitListener, SpeechOutput {
    private var tts: TextToSpeech? = null
    @Volatile private var isInitialized = false
    private var isSpeaking = false
    private var pendingText: String? = null
    private var pendingQueueMode: Int = TextToSpeech.QUEUE_FLUSH
    private var pendingCallback: (() -> Unit)? = null
    private var activeCallback: (() -> Unit)? = null

    init { tts = TextToSpeech(context.applicationContext, this) }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TextToSpeech initialization failed with status $status")
            finishPending()
            return
        }
        val preferredLocale = if (Locale.getDefault().language == "fr") Locale.CANADA_FRENCH else Locale.getDefault()
        val result = tts?.setLanguage(preferredLocale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "Preferred language unavailable; using device default")
            tts?.setLanguage(Locale.getDefault())
        }
        val maleVoice = tts?.voices
            ?.filter { it.locale.language == preferredLocale.language }
            ?.firstOrNull {
                val voiceName = it.name.lowercase(Locale.ROOT)
                !voiceName.contains("female") &&
                    (Regex("(^|[^a-z])male([^a-z]|$)").containsMatchIn(voiceName) || voiceName.contains("mascul"))
            }
        if (maleVoice != null) {
            tts?.voice = maleVoice
            Log.i(TAG, "Selected male system voice: ${maleVoice.name}")
        } else {
            Log.i(TAG, "No male-labelled system voice available; using installed local voice")
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { isSpeaking = true }
            override fun onDone(utteranceId: String?) { isSpeaking = false; finishActive() }
            override fun onError(utteranceId: String?) { isSpeaking = false; finishActive() }
        })
        isInitialized = true
        val text = pendingText
        if (!text.isNullOrBlank()) {
            val mode = pendingQueueMode
            val callback = pendingCallback
            pendingText = null
            pendingCallback = null
            speakNow(text, mode, callback)
        }
    }

    override fun speak(text: String, queueMode: Int, onDone: (() -> Unit)?) {
        if (text.isBlank()) { onDone?.invoke(); return }
        if (!isInitialized) {
            pendingText = text
            pendingQueueMode = queueMode
            pendingCallback = onDone
            Log.i(TAG, "TTS is initializing; queued response")
            return
        }
        speakNow(text, queueMode, onDone)
    }

    private fun speakNow(text: String, queueMode: Int, onDone: (() -> Unit)?) {
        activeCallback = onDone
        val result = tts?.speak(text, queueMode, null, UUID.randomUUID().toString())
        if (result == TextToSpeech.ERROR || tts == null) {
            Log.e(TAG, "Android TTS rejected speech request")
            finishActive()
        }
    }

    private fun finishActive() {
        val callback = activeCallback
        activeCallback = null
        callback?.invoke()
    }

    private fun finishPending() {
        pendingText = null
        val callback = pendingCallback
        pendingCallback = null
        callback?.invoke()
    }

    override fun stopSpeaking() {
        pendingText = null
        finishPending()
        if (isInitialized) tts?.stop()
        isSpeaking = false
        finishActive()
    }

    override fun shutdown() {
        pendingText = null
        pendingCallback = null
        activeCallback = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        isInitialized = false
        isSpeaking = false
        tts = null
    }

    companion object { private const val TAG = "LocalTtsEngine" }
}
