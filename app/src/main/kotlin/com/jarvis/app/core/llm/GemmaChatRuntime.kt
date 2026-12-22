package com.jarvis.app.core.llm

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.jarvis.app.core.memory.ChatTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gemma chat inference through Google's LiteRT-LM Android runtime.
 * Engine initialization and inference are kept off the UI thread.
 */
class GemmaChatRuntime(
    context: Context,
    private val modelPath: String
) {
    private val appContext = context.applicationContext
    @Volatile private var engine: Engine? = null
    private val lock = Any()

    suspend fun complete(prompt: String, history: List<ChatTurn>, memory: List<String>): String =
        withContext(Dispatchers.IO) {
            require(prompt.isNotBlank()) { "Prompt must not be blank" }
            val activeEngine = getEngine()
            val memoryText = if (memory.isEmpty()) "" else
                "\n\nRelevant memories from previous conversations:\n" +
                    memory.joinToString("\n") { "- $it" }
            val systemInstruction = """
                You are JARVIS, the user's personal assistant on Android.
                Be natural, calm, concise, professional and warm. Use the same language as the user,
                French or English. Address the user formally in French (vous).
                Be honest about capabilities. Never claim an action was completed unless the app confirms it.
                Use remembered details only when relevant. Do not invent personal facts.
                $memoryText
            """.trimIndent()
            val initial = history.takeLast(24).mapNotNull { turn ->
                when (turn.role) {
                    "user" -> Message.user(turn.content)
                    "assistant" -> Message.model(turn.content)
                    else -> null
                }
            }
            val config = ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                initialMessages = initial,
                samplerConfig = SamplerConfig(topK = 40, topP = 0.92, temperature = 0.7),
                maxOutputToken = 768
            )
            activeEngine.createConversation(config).use { conversation ->
                val response = conversation.sendMessage(prompt)
                response.toString().trim()
            }
        }

    private fun getEngine(): Engine {
        engine?.let { return it }
        synchronized(lock) {
            engine?.let { return it }
            Log.i(TAG, "Initializing Gemma LiteRT-LM engine")
            val created = Engine(
                EngineConfig(
                    modelPath = modelPath,
                    backend = Backend.GPU(),
                    cacheDir = appContext.cacheDir.absolutePath
                )
            )
            created.initialize()
            engine = created
            return created
        }
    }

    fun close() {
        synchronized(lock) {
            runCatching { engine?.close() }
            engine = null
        }
    }

    private companion object {
        const val TAG = "GemmaChatRuntime"
    }
}
