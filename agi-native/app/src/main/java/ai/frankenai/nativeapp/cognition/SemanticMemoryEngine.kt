package ai.frankenai.nativeapp.cognition

import android.content.Context
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SemanticMemoryEngine(private val context: Context) {

    companion object {
        private const val TAG = "SemanticMemory"
        private const val MAX_SESSIONS = 100
        private const val MAX_SESSION_ENTRIES = 50
    }

    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val semanticDir = File(context.filesDir, "semantic_memory").apply { mkdirs() }
    private val sessionsDir = File(semanticDir, "sessions").apply { mkdirs() }
    private val indexFile = File(semanticDir, "session_index.json")

    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    suspend fun saveSession(sessionId: String, messages: List<Map<String, String>>) {
        withContext(Dispatchers.IO) {
            try {
                val sessionData = SessionData(
                    sessionId = sessionId,
                    createdAt = dateTimeFormat.format(Date()),
                    messages = messages.takeLast(MAX_SESSION_ENTRIES),
                    summary = generateSessionSummary(messages),
                    keywords = extractKeywords(messages)
                )

                val sessionFile = File(sessionsDir, "$sessionId.json")
                sessionFile.writeText(json.encodeToString(SessionData.serializer(), sessionData))

                updateIndex(sessionData)
                cleanupOldSessions()

                RuntimeLogger.i(TAG, "Session saved: $sessionId with ${messages.size} messages")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to save session", e)
            }
        }
    }

    suspend fun searchSessions(query: String, limit: Int = 5): List<SemanticSessionSearchResult> {
        return withContext(Dispatchers.IO) {
            try {
                val queryKeywords = extractKeywordsFromString(query)
                val results = mutableListOf<SemanticSessionSearchResult>()

                val index = loadIndex()
                for (sessionInfo in index.reversed()) {
                    val sessionFile = File(sessionsDir, "${sessionInfo.sessionId}.json")
                    if (!sessionFile.exists()) continue

                    val sessionData = try {
                        json.decodeFromString(SessionData.serializer(), sessionFile.readText())
                    } catch (_: Exception) {
                        continue
                    }

                    val score = calculateRelevanceScore(sessionData, queryKeywords)
                    if (score > 0) {
                        val snippet = findRelevantSnippet(sessionData, queryKeywords)
                        results.add(SemanticSessionSearchResult(
                            sessionId = sessionData.sessionId,
                            createdAt = sessionData.createdAt,
                            summary = sessionData.summary,
                            snippet = snippet,
                            score = score
                        ))
                    }

                    if (results.size >= limit) break
                }

                results.sortedByDescending { it.score }.take(limit)
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to search sessions", e)
                emptyList()
            }
        }
    }

    suspend fun getRecentSessions(limit: Int = 5): List<SessionSummary> {
        return withContext(Dispatchers.IO) {
            try {
                val index = loadIndex()
                index.reversed().take(limit).map { info ->
                    SessionSummary(
                        sessionId = info.sessionId,
                        createdAt = info.createdAt,
                        summary = info.summary
                    )
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to get recent sessions", e)
                emptyList()
            }
        }
    }

    private fun generateSessionSummary(messages: List<Map<String, String>>): String {
        if (messages.isEmpty()) return "Empty session"

        val userMessages = messages.filter { it["role"] == "user" }
        val lastUserMessage = userMessages.lastOrNull()?.get("content") ?: "No user input"

        return "Session with ${userMessages.size} user messages. Last: ${lastUserMessage.take(100)}"
    }

    private fun extractKeywords(messages: List<Map<String, String>>): List<String> {
        val allText = messages.joinToString(" ") { it["content"] ?: "" }
        return extractKeywordsFromString(allText)
    }

    private fun extractKeywordsFromString(text: String): List<String> {
        val words = text.lowercase()
            .replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fff\\s]"), " ")
            .split("\\s+")
            .filter { it.length > 1 }

        val stopWords = setOf("the", "a", "an", "is", "are", "was", "were", "be", "been", "being",
            "have", "has", "had", "do", "does", "did", "will", "would", "could", "should",
            "may", "might", "must", "shall", "can", "need", "dare", "ought", "used",
            "to", "of", "in", "for", "on", "with", "at", "by", "from", "as", "into",
            "through", "during", "before", "after", "above", "below", "between", "under",
            "again", "further", "then", "once", "here", "there", "when", "where", "why",
            "how", "all", "both", "each", "few", "more", "most", "other", "some", "such",
            "no", "nor", "not", "only", "own", "same", "so", "than", "too", "very",
            "æˆ?, "ä½?, "ä»?, "å¥?, "å®?, "ä»?, "çš?, "äº?, "æ˜?, "åœ?, "æœ?, "å’?,
            "å°?, "ä¸?, "äº?, "éƒ?, "ä¸€", "ä¸€ä¸?, "ä¸?, "ä¹?, "å¾?, "åˆ?, "è¯?, "è¦?,
            "åŽ?, "ä½?, "ä¼?, "ç€", "æ²¡æœ‰", "çœ?, "å¥?, "è‡ªå·±", "è¿?)

        return words.filter { it !in stopWords }
            .groupBy { it }
            .mapValues { it.value.size }
            .filter { it.value >= 2 }
            .keys
            .toList()
            .take(20)
    }

    private fun calculateRelevanceScore(sessionData: SessionData, queryKeywords: List<String>): Int {
        var score = 0

        for (keyword in queryKeywords) {
            if (sessionData.keywords.any { it.contains(keyword) || keyword.contains(it) }) {
                score += 3
            }
            if (sessionData.summary.contains(keyword, ignoreCase = true)) {
                score += 2
            }
            for (message in sessionData.messages) {
                if (message["content"]?.contains(keyword, ignoreCase = true) == true) {
                    score += 1
                }
            }
        }

        return score
    }

    private fun findRelevantSnippet(sessionData: SessionData, queryKeywords: List<String>): String {
        for (message in sessionData.messages.reversed()) {
            val content = message["content"] ?: continue
            if (queryKeywords.any { content.contains(it, ignoreCase = true) }) {
                return content.take(200)
            }
        }
        return sessionData.summary.take(200)
    }

    private fun updateIndex(sessionData: SessionData) {
        val index = loadIndex()
        val existingIndex = index.indexOfFirst { it.sessionId == sessionData.sessionId }
        if (existingIndex >= 0) {
            index[existingIndex] = SessionIndexEntry(
                sessionId = sessionData.sessionId,
                createdAt = sessionData.createdAt,
                summary = sessionData.summary,
                keywords = sessionData.keywords
            )
        } else {
            index.add(SessionIndexEntry(
                sessionId = sessionData.sessionId,
                createdAt = sessionData.createdAt,
                summary = sessionData.summary,
                keywords = sessionData.keywords
            ))
        }

        if (index.size > MAX_SESSIONS) {
            index.subList(0, index.size - MAX_SESSIONS).clear()
        }

        try {
            indexFile.writeText(json.encodeToString(SessionIndexList.serializer(), SessionIndexList(index)))
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to update index", e)
        }
    }

    private fun loadIndex(): MutableList<SessionIndexEntry> {
        return try {
            if (indexFile.exists()) {
                val indexList = json.decodeFromString(SessionIndexList.serializer(), indexFile.readText())
                indexList.entries.toMutableList()
            } else {
                mutableListOf()
            }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun cleanupOldSessions() {
        val index = loadIndex()
        val sessionFiles = sessionsDir.listFiles()?.toList() ?: return

        val validSessionIds = index.map { "${it.sessionId}.json" }.toSet()
        for (file in sessionFiles) {
            if (file.name !in validSessionIds) {
                file.delete()
                RuntimeLogger.d(TAG, "Deleted orphaned session file: ${file.name}")
            }
        }
    }

    fun getMemoryStats(): SemanticMemoryStats {
        val index = loadIndex()
        val totalSessions = index.size
        val totalMessages = index.sumOf { sessionInfo ->
            val sessionFile = File(sessionsDir, "${sessionInfo.sessionId}.json")
            if (sessionFile.exists()) {
                try {
                    val sessionData = json.decodeFromString(SessionData.serializer(), sessionFile.readText())
                    sessionData.messages.size
                } catch (_: Exception) {
                    0
                }
            } else 0
        }

        return SemanticMemoryStats(
            totalSessions = totalSessions,
            totalMessages = totalMessages,
            indexSize = index.size,
            storageUsed = calculateStorageUsed()
        )
    }

    private fun calculateStorageUsed(): Long {
        var total = 0L
        sessionsDir.listFiles()?.forEach { file ->
            total += file.length()
        }
        total += indexFile.length()
        return total
    }
}

@kotlinx.serialization.Serializable
data class SessionData(
    val sessionId: String,
    val createdAt: String,
    val messages: List<Map<String, String>>,
    val summary: String,
    val keywords: List<String>
)

@kotlinx.serialization.Serializable
data class SessionIndexEntry(
    val sessionId: String,
    val createdAt: String,
    val summary: String,
    val keywords: List<String>
)

@kotlinx.serialization.Serializable
data class SessionIndexList(
    val entries: List<SessionIndexEntry>
)

@kotlinx.serialization.Serializable
data class SemanticSessionSearchResult(
    val sessionId: String,
    val createdAt: String,
    val summary: String,
    val snippet: String,
    val score: Int
)

@kotlinx.serialization.Serializable
data class SessionSummary(
    val sessionId: String,
    val createdAt: String,
    val summary: String
)

@kotlinx.serialization.Serializable
data class SemanticMemoryStats(
    val totalSessions: Int,
    val totalMessages: Int,
    val indexSize: Int,
    val storageUsed: Long
)
