package ai.frankenai.nativeapp.memory

import ai.frankenai.nativeapp.cognition.MemoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MemoryCompressionResult(
    val originalCount: Int,
    val compressedCount: Int,
    val compressionRatio: Float,
    val mergedEntries: List<MemoryEntry>,
    val removedEntries: List<MemoryEntry>
)

data class MemoryMergeProposal(
    val entriesToMerge: List<MemoryEntry>,
    val mergedContent: String,
    val confidence: Float,
    val reason: String
)

class MemoryCompressor {

    companion object {
        private const val SIMILARITY_THRESHOLD = 0.7f
        private const val MAX_COMPRESSION_RATIO = 0.5f
        private const val MIN_IMPORTANCE_TO_KEEP = 3
    }

    suspend fun compressMemories(
        memories: List<MemoryEntry>,
        targetCount: Int,
        strategy: CompressionStrategy = CompressionStrategy.SMART
    ): MemoryCompressionResult = withContext(Dispatchers.IO) {
        if (memories.size <= targetCount) {
            return@withContext MemoryCompressionResult(
                originalCount = memories.size,
                compressedCount = memories.size,
                compressionRatio = 1.0f,
                mergedEntries = memories,
                removedEntries = emptyList()
            )
        }

        when (strategy) {
            CompressionStrategy.SMART -> smartCompression(memories, targetCount)
            CompressionStrategy.IMPORTANCE_BASED -> importanceBasedCompression(memories, targetCount)
            CompressionStrategy.SIMILARITY_BASED -> similarityBasedCompression(memories, targetCount)
            CompressionStrategy.TIME_BASED -> timeBasedCompression(memories, targetCount)
        }
    }

    private fun smartCompression(memories: List<MemoryEntry>, targetCount: Int): MemoryCompressionResult {
        val grouped = memories.groupBy { it.category }

        val targetPerCategory = targetCount / grouped.size.coerceAtLeast(1)

        val result = mutableListOf<MemoryEntry>()
        val removed = mutableListOf<MemoryEntry>()

        for ((category, entries) in grouped) {
            val (kept, discarded) = compressCategory(entries, targetPerCategory)
            result.addAll(kept)
            removed.addAll(discarded)
        }

        val compressionRatio = result.size.toFloat() / memories.size.toFloat()

        return MemoryCompressionResult(
            originalCount = memories.size,
            compressedCount = result.size,
            compressionRatio = compressionRatio,
            mergedEntries = result.sortedByDescending { it.importance },
            removedEntries = removed
        )
    }

    private fun compressCategory(entries: List<MemoryEntry>, targetCount: Int): Pair<List<MemoryEntry>, List<MemoryEntry>> {
        if (entries.size <= targetCount) {
            return entries to emptyList()
        }

        val similarGroups = findSimilarGroups(entries)

        val merged = mutableListOf<MemoryEntry>()
        val kept = mutableListOf<MemoryEntry>()
        val removed = mutableListOf<MemoryEntry>()

        val processedIds = mutableSetOf<String>()

        for (group in similarGroups) {
            if (group.size > 1 && merged.size + kept.size < targetCount) {
                val mergedEntry = mergeEntries(group)
                merged.add(mergedEntry)
                processedIds.addAll(group.map { it.id })
                removed.addAll(group.drop(1))
            }
        }

        val unprocessed = entries.filter { it.id !in processedIds }

        val remaining = targetCount - merged.size
        val sorted = unprocessed.sortedByDescending { it.importance }

        kept.addAll(sorted.take(remaining))
        removed.addAll(sorted.drop(remaining))

        return (merged + kept) to removed
    }

    private fun importanceBasedCompression(memories: List<MemoryEntry>, targetCount: Int): MemoryCompressionResult {
        val sorted = memories.sortedByDescending { it.importance }

        val kept = sorted.take(targetCount)
        val removed = sorted.drop(targetCount)

        return MemoryCompressionResult(
            originalCount = memories.size,
            compressedCount = kept.size,
            compressionRatio = kept.size.toFloat() / memories.size.toFloat(),
            mergedEntries = kept,
            removedEntries = removed
        )
    }

    private fun similarityBasedCompression(memories: List<MemoryEntry>, targetCount: Int): MemoryCompressionResult {
        val similarGroups = findSimilarGroups(memories)

        val merged = mutableListOf<MemoryEntry>()
        val kept = mutableListOf<MemoryEntry>()
        val removed = mutableListOf<MemoryEntry>()

        val processedIds = mutableSetOf<String>()

        for (group in similarGroups) {
            if (group.size > 1) {
                val mergedEntry = mergeEntries(group)
                merged.add(mergedEntry)
                processedIds.addAll(group.map { it.id })
                removed.addAll(group.drop(1))
            }
        }

        val unprocessed = memories.filter { it.id !in processedIds }

        val remainingSlots = targetCount - merged.size
        kept.addAll(unprocessed.sortedByDescending { it.importance }.take(remainingSlots))
        removed.addAll(unprocessed.drop(remainingSlots))

        return MemoryCompressionResult(
            originalCount = memories.size,
            compressedCount = merged.size + kept.size,
            compressionRatio = (merged.size + kept.size).toFloat() / memories.size.toFloat(),
            mergedEntries = merged + kept,
            removedEntries = removed
        )
    }

    private fun timeBasedCompression(memories: List<MemoryEntry>, targetCount: Int): MemoryCompressionResult {
        val now = System.currentTimeMillis()
        val oneDay = 24 * 60 * 60 * 1000L
        val oneWeek = 7 * oneDay
        val oneMonth = 30 * oneDay

        val recent = memories.filter { isWithinTimeWindow(it.timestamp, oneWeek) }
        val medium = memories.filter { isWithinTimeWindow(it.timestamp, oneMonth) && !isWithinTimeWindow(it.timestamp, oneWeek) }
        val old = memories.filter { !isWithinTimeWindow(it.timestamp, oneMonth) }

        val recentTarget = (targetCount * 0.5).toInt().coerceAtLeast(1)
        val mediumTarget = (targetCount * 0.3).toInt().coerceAtLeast(1)
        val oldTarget = (targetCount * 0.2).toInt().coerceAtLeast(1)

        val keptRecent = recent.sortedByDescending { it.importance }.take(recentTarget)
        val keptMedium = medium.sortedByDescending { it.importance }.take(mediumTarget)
        val keptOld = old.sortedByDescending { it.importance }.take(oldTarget)

        val kept = keptRecent + keptMedium + keptOld
        val removed = memories.filter { it !in kept }

        return MemoryCompressionResult(
            originalCount = memories.size,
            compressedCount = kept.size,
            compressionRatio = kept.size.toFloat() / memories.size.toFloat(),
            mergedEntries = kept,
            removedEntries = removed
        )
    }

    fun findMergeProposals(memories: List<MemoryEntry>): List<MemoryMergeProposal> {
        val similarGroups = findSimilarGroups(memories)

        return similarGroups
            .filter { it.size > 1 }
            .map { group ->
                val similarity = calculateGroupSimilarity(group)
                MemoryMergeProposal(
                    entriesToMerge = group,
                    mergedContent = mergeContent(group),
                    confidence = similarity,
                    reason = "Found ${group.size} similar memories with ${(similarity * 100).toInt()}% similarity"
                )
            }
            .sortedByDescending { it.confidence }
    }

    private fun findSimilarGroups(memories: List<MemoryEntry>): List<List<MemoryEntry>> {
        val groups = mutableListOf<List<MemoryEntry>>()
        val processed = mutableSetOf<String>()

        for (i in memories.indices) {
            if (memories[i].id in processed) continue

            val group = mutableListOf(memories[i])
            processed.add(memories[i].id)

            for (j in i + 1 until memories.size) {
                if (memories[j].id in processed) continue

                val similarity = calculateSimilarity(memories[i], memories[j])
                if (similarity >= SIMILARITY_THRESHOLD) {
                    group.add(memories[j])
                    processed.add(memories[j].id)
                }
            }

            if (group.size > 1) {
                groups.add(group)
            }
        }

        return groups
    }

    private fun calculateSimilarity(entry1: MemoryEntry, entry2: MemoryEntry): Float {
        val contentSimilarity = calculateContentSimilarity(entry1.content, entry2.content)
        val tagOverlap = calculateTagOverlap(entry1.tags, entry2.tags)
        val categoryMatch = if (entry1.category == entry2.category) 1.0f else 0.0f

        return (contentSimilarity * 0.6f) + (tagOverlap * 0.2f) + (categoryMatch * 0.2f)
    }

    private fun calculateGroupSimilarity(group: List<MemoryEntry>): Float {
        if (group.size < 2) return 1.0f

        var totalSimilarity = 0.0f
        var pairCount = 0

        for (i in group.indices) {
            for (j in i + 1 until group.size) {
                totalSimilarity += calculateSimilarity(group[i], group[j])
                pairCount++
            }
        }

        return totalSimilarity / pairCount
    }

    private fun mergeEntries(entries: List<MemoryEntry>): MemoryEntry {
        val mergedContent = mergeContent(entries)

        val maxImportance = entries.maxOfOrNull { it.importance } ?: 5
        val allTags = entries.flatMap { it.tags }.distinct()
        val mostCommonCategory = entries.groupBy { it.category }.maxByOrNull { it.value.size }?.key ?: "general"

        return MemoryEntry(
            id = "merged_${System.currentTimeMillis()}",
            content = mergedContent,
            category = mostCommonCategory,
            timestamp = entries.maxByOrNull { parseTimestamp(it.timestamp) }?.timestamp ?: "",
            importance = maxImportance,
            accessCount = entries.sumOf { it.accessCount },
            tags = allTags
        )
    }

    private fun mergeContent(entries: List<MemoryEntry>): String {
        val contents = entries.map { it.content }

        val commonPrefix = findCommonPrefix(contents)
        val uniqueParts = contents.map { it.removePrefix(commonPrefix).trim() }.filter { it.isNotEmpty() }

        return if (commonPrefix.isNotEmpty() && uniqueParts.isNotEmpty()) {
            "$commonPrefix\n\nAdditionally:\n${uniqueParts.joinToString("\n- ") { it }}"
        } else {
            contents.joinToString("\n\n")
        }
    }

    private fun findCommonPrefix(strings: List<String>): String {
        if (strings.isEmpty()) return ""

        val sentences = strings.map { it.split(Regex("[.!?]+")) }.flatten().map { it.trim() }.filter { it.length > 10 }

        if (sentences.isEmpty()) return ""

        val firstSentences = sentences.take(3)

        var commonPrefix = ""
        for (sentence in firstSentences) {
            if (strings.all { it.contains(sentence, ignoreCase = true) }) {
                commonPrefix = sentence
            } else {
                break
            }
        }

        return commonPrefix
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

    private fun isWithinTimeWindow(timestamp: String, windowMs: Long): Boolean {
        try {
            val memoryTime = parseTimestamp(timestamp)
            val now = System.currentTimeMillis()
            return (now - memoryTime) <= windowMs
        } catch (e: Exception) {
            return false
        }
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
}

enum class CompressionStrategy {
    SMART,
    IMPORTANCE_BASED,
    SIMILARITY_BASED,
    TIME_BASED
}
