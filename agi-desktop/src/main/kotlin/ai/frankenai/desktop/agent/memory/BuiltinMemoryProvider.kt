package ai.frankenai.desktop.agent.memory

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

data class MemoryEntry(
    val id: String,
    val content: String,
    val category: String = "general",
    val tags: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
    val importance: Int = 5,
    val accessCount: Int = 0,
    val lastAccessed: Long = System.currentTimeMillis()
)

interface MemoryProvider {
    fun save(entry: MemoryEntry): Boolean
    fun recall(query: String, limit: Int = 10): List<MemoryEntry>
    fun delete(id: String): Boolean
    fun getAll(): List<MemoryEntry>
    fun getByCategory(category: String): List<MemoryEntry>
    fun searchByTags(tags: List<String>): List<MemoryEntry>
    fun count(): Int
}

class BuiltinMemoryProvider(private val memoryDir: File) : MemoryProvider {

    private val memories = ConcurrentHashMap<String, MemoryEntry>()
    private val index = mutableMapOf<String, MutableSet<String>>()

    init {
        memoryDir.mkdirs()
        loadFromDisk()
    }

    override fun save(entry: MemoryEntry): Boolean {
        try {
            memories[entry.id] = entry
            indexContent(entry)
            saveToDisk(entry)
            RuntimeLogger.i(TAG, "Memory saved: ${entry.id} [${entry.category}]")
            return true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save memory: ${e.message}")
            return false
        }
    }

    override fun recall(query: String, limit: Int): List<MemoryEntry> {
        val queryLower = query.lowercase()
        val queryWords = queryLower.split(Regex("\\s+")).filter { it.length > 1 }

        val scored = memories.values.map { entry ->
            var score = 0.0
            val contentLower = entry.content.lowercase()

            for (word in queryWords) {
                if (contentLower.contains(word)) score += 3.0
                if (entry.tags.any { it.lowercase().contains(word) }) score += 2.0
                if (entry.category.lowercase().contains(word)) score += 1.0
            }

            if (contentLower.contains(queryLower)) score += 5.0

            val ageHours = (System.currentTimeMillis() - entry.timestamp) / (1000.0 * 3600)
            score += entry.importance * 0.5
            score += entry.accessCount * 0.1
            if (ageHours < 24) score += 2.0
            else if (ageHours < 168) score += 1.0

            entry to score
        }.filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)

        scored.forEach { (entry, _) ->
            val updated = entry.copy(accessCount = entry.accessCount + 1, lastAccessed = System.currentTimeMillis())
            memories[entry.id] = updated
        }

        return scored.map { it.first }
    }

    override fun delete(id: String): Boolean {
        val removed = memories.remove(id) ?: return false
        removeFromIndex(removed)
        val file = File(memoryDir, "${id}.json")
        if (file.exists()) file.delete()
        RuntimeLogger.i(TAG, "Memory deleted: $id")
        return true
    }

    override fun getAll(): List<MemoryEntry> = memories.values.toList().sortedByDescending { it.timestamp }

    override fun getByCategory(category: String): List<MemoryEntry> =
        memories.values.filter { it.category.equals(category, ignoreCase = true) }
            .sortedByDescending { it.timestamp }

    override fun searchByTags(tags: List<String>): List<MemoryEntry> {
        val tagsLower = tags.map { it.lowercase() }
        return memories.values.filter { entry ->
            entry.tags.any { tag -> tagsLower.any { tag.lowercase().contains(it) } }
        }.sortedByDescending { it.timestamp }
    }

    override fun count(): Int = memories.size

    private fun indexContent(entry: MemoryEntry) {
        removeFromIndex(entry)
        val words = entry.content.lowercase().split(Regex("\\s+")).filter { it.length > 2 }
        for (word in words.take(50)) {
            index.getOrPut(word) { mutableSetOf() }.add(entry.id)
        }
        for (tag in entry.tags) {
            index.getOrPut(tag.lowercase()) { mutableSetOf() }.add(entry.id)
        }
        index.getOrPut(entry.category.lowercase()) { mutableSetOf() }.add(entry.id)
    }

    private fun removeFromIndex(entry: MemoryEntry) {
        index.values.forEach { ids -> ids.remove(entry.id) }
    }

    private fun saveToDisk(entry: MemoryEntry) {
        try {
            val file = File(memoryDir, "${entry.id}.json")
            val json = buildString {
                appendLine("{")
                appendLine("  \"id\": \"${escapeJson(entry.id)}\",")
                appendLine("  \"content\": \"${escapeJson(entry.content)}\",")
                appendLine("  \"category\": \"${escapeJson(entry.category)}\",")
                appendLine("  \"tags\": [${entry.tags.joinToString(",") { "\"${escapeJson(it)}\"" }}],")
                appendLine("  \"timestamp\": ${entry.timestamp},")
                appendLine("  \"importance\": ${entry.importance},")
                appendLine("  \"accessCount\": ${entry.accessCount},")
                appendLine("  \"lastAccessed\": ${entry.lastAccessed}")
                appendLine("}")
            }
            file.writeText(json)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save memory to disk: ${e.message}")
        }
    }

    private fun loadFromDisk() {
        val files = memoryDir.listFiles { f -> f.name.endsWith(".json") } ?: return
        for (file in files) {
            try {
                val content = file.readText()
                val idMatch = Regex(""""id"\s*:\s*"([^"]+)"""").find(content)?.groupValues?.get(1) ?: continue
                val contentMatch = Regex(""""content"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(content)?.groupValues?.get(1) ?: continue
                val categoryMatch = Regex(""""category"\s*:\s*"([^"]+)"""").find(content)?.groupValues?.get(1) ?: "general"
                val timestampMatch = Regex(""""timestamp"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toLong() ?: System.currentTimeMillis()
                val importanceMatch = Regex(""""importance"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toInt() ?: 5
                val accessMatch = Regex(""""accessCount"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toInt() ?: 0
                val lastAccessedMatch = Regex(""""lastAccessed"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toLong() ?: System.currentTimeMillis()

                val tagsMatch = Regex("\\[(.*?)\\]").find(content)?.groupValues?.get(1)
                val tags = tagsMatch?.split(",")?.map { it.trim().trim('"') }?.filter { it.isNotEmpty() } ?: emptyList()

                val entry = MemoryEntry(
                    id = idMatch,
                    content = contentMatch.replace("\\n", "\n").replace("\\\"", "\""),
                    category = categoryMatch,
                    tags = tags,
                    timestamp = timestampMatch,
                    importance = importanceMatch,
                    accessCount = accessMatch,
                    lastAccessed = lastAccessedMatch
                )
                memories[entry.id] = entry
                indexContent(entry)
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Failed to load memory file: ${file.name}")
            }
        }
        RuntimeLogger.i(TAG, "Loaded ${memories.size} memories from disk")
    }

    private fun escapeJson(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    companion object {
        private const val TAG = "BuiltinMemory"
    }
}
