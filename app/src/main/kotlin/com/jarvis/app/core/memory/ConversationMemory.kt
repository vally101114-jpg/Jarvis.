package com.jarvis.app.core.memory

import android.content.Context

/** One turn in the live conversation window. */
data class ChatTurn(val role: String, val content: String)

/**
 * Bounded recent context backed by a private on-device journal.
 * Recent turns survive app restarts; older user turns remain searchable as memory.
 */
class ConversationMemory(
    context: Context? = null,
    private val tokenBudget: Int = 1500
) {
    private val store = context?.let { PersistentMemoryStore(it) }
    private val turns = ArrayDeque<ChatTurn>()

    init {
        store?.recent(MAX_TURNS)?.forEach { turns.addLast(it) }
    }

    fun addUser(text: String) = add("user", text)
    fun addAssistant(text: String) = add("assistant", text)

    fun addToolResult(tool: String, spokenSummary: String) =
        add("assistant", "[$tool → $spokenSummary]")

    private fun add(role: String, content: String) {
        if (content.isBlank()) return
        turns.addLast(ChatTurn(role, content))
        store?.append(role, content)
        while (turns.size > MAX_TURNS) turns.removeFirst()
    }

    fun window(): List<ChatTurn> {
        val picked = ArrayDeque<ChatTurn>()
        var used = 0
        for (turn in turns.asReversed()) {
            val cost = estimateTokens(turn.content)
            if (picked.isNotEmpty() && used + cost > tokenBudget) break
            picked.addFirst(turn)
            used += cost
        }
        return picked.toList()
    }

    /** Search the on-device journal for older details relevant to this request. */
    fun relevantMemories(query: String): List<String> = store?.search(query).orEmpty()

    fun clear() {
        turns.clear()
        store?.clear()
    }

    private fun estimateTokens(text: String): Int = (text.length + 3) / 4

    private companion object {
        const val MAX_TURNS = 200
    }
}
