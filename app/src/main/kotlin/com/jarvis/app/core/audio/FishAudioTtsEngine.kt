package com.jarvis.app.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Fish Audio voice output with a local Android TTS fallback.
 * The API key is read from encrypted app settings and never hard-coded.
 */
class FishAudioTtsEngine(
    context: Context,
    private val apiKeyProvider: () -> String?,
    private val fallback: SpeechOutput,
    private val voiceId: String = VOICE_ID
) : SpeechOutput {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var activeJob: kotlinx.coroutines.Job? = null
    private var currentFile: File? = null
    private var onDone: (() -> Unit)? = null

    override fun speak(text: String, queueMode: Int, onDone: (() -> Unit)?) {
        if (text.isBlank()) return
        fallback.stopSpeaking()
        stopFishOnly()
        val key = apiKeyProvider()?.trim().orEmpty()
        if (key.isBlank()) {
            fallback.speak(text, queueMode, onDone)
            return
        }
        this.onDone = onDone
        activeJob = scope.launch {
            try {
                val audioFile = withContext(Dispatchers.IO) { requestSpeech(key, text) }
                currentFile = audioFile
                val media = MediaPlayer()
                player = media
                media.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                media.setDataSource(audioFile.absolutePath)
                media.setOnCompletionListener {
                    releasePlayer()
                    currentFile?.delete()
                    currentFile = null
                    this@FishAudioTtsEngine.onDone?.invoke()
                    this@FishAudioTtsEngine.onDone = null
                }
                media.setOnErrorListener { _, _, _ ->
                    releasePlayer()
                    currentFile?.delete()
                    currentFile = null
                    fallback.speak(text, TextToSpeech.QUEUE_FLUSH, this@FishAudioTtsEngine.onDone)
                    this@FishAudioTtsEngine.onDone = null
                    true
                }
                media.setOnPreparedListener { it.start() }
                media.prepareAsync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Fish Audio unavailable; using Android TTS: ${e.message}")
                fallback.speak(text, queueMode, this@FishAudioTtsEngine.onDone)
                this@FishAudioTtsEngine.onDone = null
            }
        }
    }

    private fun requestSpeech(key: String, text: String): File {
        val connection = (URL(TTS_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 90000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("model", "s2.1-pro-free")
        }
        val body = JSONObject()
            .put("text", text)
            .put("reference_id", voiceId)
            .put("format", "mp3")
            .toString()
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            val error = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("Fish Audio HTTP ${connection.responseCode}: ${error.take(180)}")
        }
        val file = File(appContext.cacheDir, "jarvis-voice-${UUID.randomUUID()}.mp3")
        connection.inputStream.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
        connection.disconnect()
        if (file.length() < 128L) {
            file.delete()
            throw IllegalStateException("Fish Audio returned an empty audio file")
        }
        return file
    }

    override fun stopSpeaking() {
        stopFishOnly()
        fallback.stopSpeaking()
    }

    private fun stopFishOnly() {
        activeJob?.cancel()
        activeJob = null
        releasePlayer()
        currentFile?.delete()
        currentFile = null
        onDone = null
    }

    private fun releasePlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    override fun shutdown() {
        stopFishOnly()
        scope.cancel()
        fallback.shutdown()
    }

    companion object {
        private const val TAG = "FishAudioTts"
        private const val TTS_URL = "https://api.fish.audio/v1/tts"
        private const val VOICE_ID = "c700b259c8554960b218a7cb275ee565"
    }
}
