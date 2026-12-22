package com.jarvis.app.core.memory

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Private, on-device conversation memory. Entries stay in app-private storage
 * and are never uploaded by this class.
 */
class PersistentMemoryStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "jarvis_memory.jsonl")

    @Synchronized
    fun append(role: String, content: String) {
        if (content.isBlank()) return
        runCatching {
            file.appendText(
                JSONObject()
                    .put("time", System.currentTimeMillis())
                    .put("role", role)
                    .put("content", content)
                    .toString() + "\n"
            )
            trimIfNeeded()
        }
    }

    @Synchronized
    fun recent(limit: Int): List<ChatTurn> {
        if (!file.exists()) return emptyList()
        return runCatching {
            file.readLines().asReversed().asSequence()
                .filter { it.isNotBlank() }
                .take(limit)
                .mapNotNull { line ->
                    runCatching {
                        val item = JSONObject(line)
                        ChatTurn(item.optString("role"), item.optString("content"))
                    }.getOrNull()
                }
                .filter { it.role in setOf("user", "assistant") && it.content.isNotBlank() }
                .toList()
                .asReversed()
        }.getOrDefault(emptyList())
    }

    /** Finds older conversation details that overlap with the current request. */
    @Synchronized
    fun search(query: String, limit: Int = 6): List<String> {
        if (!file.exists()) return emptyList()
        val terms = tokens(query)
        if (terms.isEmpty()) return emptyList()
        return runCatching {
            file.readLines().asReversed().asSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    runCatching {
                        val item = JSONObject(line)
                        val content = item.optString("content")
                        val role = item.optString("role")
                        if (role != "user" || content.isBlank() || content.equals(query, ignoreCase = true)) return@runCatching null
                        val overlap = tokens(content).intersect(terms).size
                        if (overlap == 0) null else overlap to content
                    }.getOrNull()
                }
                .filterNotNull()
                .sortedByDescending { it.first }
                .distinctBy { it.second }
                .take(limit)
                .map { it.second }
                .toList()
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun clear() {
        runCatching { file.delete() }
    }

    private fun trimIfNeeded() {
        if (!file.exists() || file.length() < MAX_BYTES) return
        val keep = file.readLines().takeLast(MAX_ENTRIES)
        file.writeText(keep.joinToString("\n", postfix = if (keep.isEmpty()) "" else "\n"))
    }

    private fun tokens(value: String): Set<String> =
        value.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .toSet()

    private companion object {
        const val MAX_BYTES = 2L * 1024L * 1024L
        const val MAX_ENTRIES = 5000
    }
}
