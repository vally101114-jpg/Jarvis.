package com.jarvis.app.core.audio

import android.speech.tts.TextToSpeech

/** Common speech output contract for local Android TTS and optional cloud voices. */
interface SpeechOutput {
    fun speak(text: String, queueMode: Int = TextToSpeech.QUEUE_FLUSH, onDone: (() -> Unit)? = null)
    fun stopSpeaking()
    fun shutdown()
}
