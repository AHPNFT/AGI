package ai.frankenai.nativeapp.memory

import ai.frankenai.nativeapp.cognition.MemoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MemoryRetrievalResult(
    val entries: List<MemoryEntry>,
    val totalMatches: Int,
    val retrievalStrategy: String,
    val relevanceScores: Map<String, Float>
)

enum class RetrievalStrategy {
    KEYWORD_MATCH,
    CATEGORY_FILTER,
    TAG_MATCH,
    RECENCY,
    IMPORTANCE,
    HYBRID
}

class MemoryRetrievalOptimizer {

    companion object {
        private const val DEFAULT_RESULT_LIMIT = 10
        private const val RECENCY_WEIGHT = 0.3f
        private const val IMPORTANCE_WEIGHT = 0.2f
        private const val MATCH_WEIGHT = 0.5f
    }

    suspend fun retrieveMemories(
        query: String,
        memories: List<MemoryEntry>,
        strategy: RetrievalStrategy = RetrievalStrategy.HYBRID,
        limit: Int = DEFAULT_RESULT_LIMIT,
        categoryFilter: String? = null,
        tagFilter: List<String>? = null,
        timeWindowDays: Int = 0
    ): MemoryRetrievalResult = withContext(Dispatchers.IO) {
        val filtered = filterByConstraints(memories, categoryFilter, tagFilter, timeWindowDays)

        val scored = when (strategy) {
            RetrievalStrategy.KEYWORD_MATCH -> keywordMatch(query, filtered)
            RetrievalStrategy.CATEGORY_FILTER -> categoryMatch(query, filtered)
            RetrievalStrategy.TAG_MATCH -> tagMatch(query, filtered)
            RetrievalStrategy.RECENCY -> recencyRank(filtered)
            RetrievalStrategy.IMPORTANCE -> importanceRank(filtered)
            RetrievalStrategy.HYBRID -> hybridRank(query, filtered)
        }

        val topResults = scored.sortedByDescending { it.second }.take(limit)

        MemoryRetrievalResult(
            entries = topResults.map { it.first },
            totalMatches = scored.size,
            retrievalStrategy = strategy.name,
            relevanceScores = topResults.associate { it.first.id to it.second }
        )
    }

    private fun filterByConstraints(
        memories: List<MemoryEntry>,
        categoryFilter: String?,
        tagFilter: List<String>?,
        timeWindowDays: Int
    ): List<MemoryEntry> {
        var filtered = memories

        if (categoryFilter != null) {
            filtered = filtered.filter { it.category.equals(categoryFilter, ignoreCase = true) }
        }

        if (tagFilter != null && tagFilter.isNotEmpty()) {
            filtered = filtered.filter { memory ->
                memory.tags.any { tag -> tagFilter.any { filterTag -> tag.equals(filterTag, ignoreCase = true) } }
            }
        }

        if (timeWindowDays > 0) {
            val cutoffTime = System.currentTimeMillis() - (timeWindowDays * 24 * 60 * 60 * 1000L)
            filtered = filtered.filter { memory ->
                try {
                    val memoryTime = parseTimestamp(memory.timestamp)
                    memoryTime >= cutoffTime
                } catch (e: Exception) {
                    false
                }
            }
        }

        return filtered
    }

    private fun keywordMatch(query: String, memories: List<MemoryEntry>): List<Pair<MemoryEntry, Float>> {
        val queryTerms = query.lowercase().split(Regex("\\s+")).filter { it.length > 2 }

        return memories.map { memory ->
            val content = memory.content.lowercase()
            val matchScore = queryTerms.sumOf { term ->
                when {
                    content.contains(term) -> 1.0
                    content.contains(term.take(3)) -> 0.5
                    else -> 0.0
                }
            }.toFloat() / queryTerms.size.coerceAtLeast(1)

            memory to matchScore
        }.filter { it.second > 0 }
    }

    private fun categoryMatch(query: String, memories: List<MemoryEntry>): List<Pair<MemoryEntry, Float>> {
        return memories.map { memory ->
            val score = if (memory.category.equals(query, ignoreCase = true)) 1.0f else 0.0f
            memory to score
        }.filter { it.second > 0 }
    }

    private fun tagMatch(query: String, memories: List<MemoryEntry>): List<Pair<MemoryEntry, Float>> {
        val queryTags = query.lowercase().split(Regex("[,;]")).map { it.trim() }

        return memories.map { memory ->
            val matchCount = memory.tags.count { tag ->
                queryTags.any { queryTag -> tag.equals(queryTag, ignoreCase = true) }
            }
            val score = matchCount.toFloat() / queryTags.size.coerceAtLeast(1)
            memory to score
        }.filter { it.second > 0 }
    }

    private fun recencyRank(memories: List<MemoryEntry>): List<Pair<MemoryEntry, Float>> {
        val now = System.currentTimeMillis()
        val maxAge = 30L * 24 * 60 * 60 * 1000

        return memories.map { memory ->
            try {
                val memoryTime = parseTimestamp(memory.timestamp)
                val age = now - memoryTime
                val score = 1.0f - (age.toFloat() / maxAge.toFloat())
                memory to score.coerceIn(0.0f, 1.0f)
            } catch (e: Exception) {
                memory to 0.0f
            }
        }
    }

    private fun importanceRank(memories: List<MemoryEntry>): List<Pair<MemoryEntry, Float>> {
        return memories.map { memory ->
            memory to (memory.importance.toFloat() / 10.0f)
        }
    }

    private fun hybridRank(query: String, memories: List<MemoryEntry>): List<Pair<MemoryEntry, Float>> {
        val keywordScores = keywordMatch(query, memories).toMap()
        val recencyScores = recencyRank(memories).toMap()
        val importanceScores = importanceRank(memories).toMap()

        return memories.map { memory ->
            val keywordScore = keywordScores[memory] ?: 0.0f
            val recencyScore = recencyScores[memory] ?: 0.0f
            val importanceScore = importanceScores[memory] ?: 0.0f

            val hybridScore = (
                MATCH_WEIGHT * keywordScore +
                RECENCY_WEIGHT * recencyScore +
                IMPORTANCE_WEIGHT * importanceScore
            )

            memory to hybridScore
        }.filter { it.second > 0.05f }
    }

    private fun parseTimestamp(timestamp: String): Long {
        val formats = listOf(
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()),
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        )

        for (format in formats) {
            try {
                return format.parse(timestamp)?.time ?: 0
            } catch (e: Exception) {
                continue
            }
        }

        return 0
    }

    fun consolidateMemories(
        memories: List<MemoryEntry>,
        targetCount: Int = 100
    ): List<MemoryEntry> {
        if (memories.size <= targetCount) {
            return memories
        }

        val grouped = memories.groupBy { it.category }

        val consolidated = mutableListOf<MemoryEntry>()

        for ((category, entries) in grouped) {
            val targetForCategory = maxOf(1, (targetCount * entries.size) / memories.size)

            if (entries.size <= targetForCategory) {
                consolidated.addAll(entries)
            } else {
                val scored = hybridRank("", entries)
                consolidated.addAll(scored.take(targetForCategory).map { it.first })
            }
        }

        return consolidated.sortedByDescending { it.importance }
    }

    fun findSimilarMemories(
        targetMemory: MemoryEntry,
        memories: List<MemoryEntry>,
        limit: Int = 5
    ): List<MemoryEntry> {
        return memories
            .filter { it.id != targetMemory.id }
            .map { memory ->
                val contentSimilarity = calculateContentSimilarity(targetMemory.content, memory.content)
                val tagOverlap = calculateTagOverlap(targetMemory.tags, memory.tags)
                val categoryMatch = if (targetMemory.category == memory.category) 1.0f else 0.0f

                val similarity = (contentSimilarity * 0.5f) + (tagOverlap * 0.3f) + (categoryMatch * 0.2f)
                memory to similarity
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun calculateContentSimilarity(content1: String, content2: String): Float {
        val words1 = content1.lowercase().split(Regex("\\s+")).toSet()
        val words2 = content2.lowercase().split(Regex("\\s+")).toSet()

        if (words1.isEmpty() || words2.isEmpty()) return 0.0f

        val intersection = words1.intersect(words2)
        val union = words1.union(words2)

        return intersection.size.toFloat() / union.size.toFloat()
    }

    private fun calculateTagOverlap(tags1: List<String>, tags2: List<String>): Float {
        if (tags1.isEmpty() || tags2.isEmpty()) return 0.0f

        val set1 = tags1.toSet()
        val set2 = tags2.toSet()

        val intersection = set1.intersect(set2)

        return intersection.size.toFloat() / maxOf(set1.size, set2.size)
    }
}
