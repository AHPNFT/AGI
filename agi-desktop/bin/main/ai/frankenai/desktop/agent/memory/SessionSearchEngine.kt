package ai.frankenai.desktop.agent.memory

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

class SessionSearchEngine(private val sessionsDir: File) {

    companion object {
        private const val TAG = "SessionSearch"
    }

    data class SearchResult(
        val sessionId: String,
        val timestamp: Long,
        val matchedContent: String,
        val relevanceScore: Double
    )

    fun search(query: String, limit: Int = 10): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        val queryLower = query.lowercase()
        val sessionFiles = sessionsDir.listFiles { f -> f.name.endsWith(".json") } ?: return emptyList()

        for (file in sessionFiles) {
            try {
                val content = file.readText()
                val contentLower = content.lowercase()
                if (!contentLower.contains(queryLower)) continue

                val sessionId = file.nameWithoutExtension
                val timestampMatch = Regex(""""created_at"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toLong() ?: file.lastModified()

                val matches = Regex(Regex.escape(queryLower)).findAll(contentLower).count()
                val score = matches.toDouble()

                val contextStart = contentLower.indexOf(queryLower).coerceAtLeast(0)
                val contextEnd = (contextStart + 200).coerceAtMost(content.length)
                val matchedContent = content.substring(contextStart, contextEnd)

                results.add(SearchResult(sessionId, timestampMatch, matchedContent, score))
            } catch (_: Exception) {}
        }

        return results.sortedByDescending { it.relevanceScore }.take(limit)
    }

    fun searchByDate(fromTimestamp: Long, toTimestamp: Long): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        val sessionFiles = sessionsDir.listFiles { f -> f.name.endsWith(".json") } ?: return emptyList()

        for (file in sessionFiles) {
            try {
                val content = file.readText()
                val timestampMatch = Regex(""""created_at"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toLong() ?: continue
                if (timestampMatch in fromTimestamp..toTimestamp) {
                    results.add(SearchResult(file.nameWithoutExtension, timestampMatch, content.take(300), 1.0))
                }
            } catch (_: Exception) {}
        }

        return results.sortedByDescending { it.timestamp }
    }

    fun getRecentSessions(limit: Int = 10): List<SearchResult> {
        val sessionFiles = sessionsDir.listFiles { f -> f.name.endsWith(".json") } ?: return emptyList()
        return sessionFiles.sortedByDescending { it.lastModified() }.take(limit).map { file ->
            try {
                val content = file.readText()
                val timestamp = Regex(""""created_at"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toLong() ?: file.lastModified()
                val msgCount = Regex(""""message_count"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toInt() ?: 0
                SearchResult(file.nameWithoutExtension, timestamp, "Messages: $msgCount", 1.0)
            } catch (_: Exception) {
                SearchResult(file.nameWithoutExtension, file.lastModified(), "", 0.0)
            }
        }
    }
}
