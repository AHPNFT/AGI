package ai.frankenai.desktop.agent.memory

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File
import java.util.UUID

class MemoryManager(private val memoryDir: File) {

    private val builtinProvider = BuiltinMemoryProvider(File(memoryDir, "builtin"))
    private val hermesProvider = HermesMemoryEngine(File(memoryDir, "hermes"))

    private var activeProvider: MemoryProvider = hermesProvider

    enum class ProviderType {
        BUILTIN,
        HERMES
    }

    fun setProvider(type: ProviderType) {
        activeProvider = when (type) {
            ProviderType.BUILTIN -> builtinProvider
            ProviderType.HERMES -> hermesProvider
        }
        RuntimeLogger.i(TAG, "Memory provider set to: $type")
    }

    fun save(content: String, category: String = "general", tags: List<String> = emptyList(), importance: Int = 5): MemoryEntry {
        val entry = MemoryEntry(
            id = "mem_${UUID.randomUUID().toString().take(8)}",
            content = content,
            category = category,
            tags = tags,
            importance = importance
        )
        activeProvider.save(entry)
        return entry
    }

    fun recall(query: String, limit: Int = 10): List<MemoryEntry> {
        return activeProvider.recall(query, limit)
    }

    fun delete(id: String): Boolean {
        return activeProvider.delete(id)
    }

    fun getAll(): List<MemoryEntry> = activeProvider.getAll()

    fun getByCategory(category: String): List<MemoryEntry> = activeProvider.getByCategory(category)

    fun searchByTags(tags: List<String>): List<MemoryEntry> = activeProvider.searchByTags(tags)

    fun count(): Int = activeProvider.count()

    fun buildMemoryContext(query: String, maxEntries: Int = 5, maxChars: Int = 4000): String {
        val entries = recall(query, maxEntries)
        if (entries.isEmpty()) return ""

        val sb = StringBuilder()
        var totalChars = 0
        for (entry in entries) {
            val line = "[${entry.category}] ${entry.content}"
            if (totalChars + line.length > maxChars) break
            sb.appendLine(line)
            totalChars += line.length
        }
        return sb.toString().trim()
    }

    fun autoSaveFromConversation(userMessage: String, assistantResponse: String) {
        val importantPatterns = listOf(
            Regex("""(?:remember|note|save|store|keep in mind)\s+(.+)""", RegexOption.IGNORE_CASE),
            Regex("""(?:my name is|i am|i'm)\s+(.+)""", RegexOption.IGNORE_CASE),
            Regex("""(?:i (?:like|prefer|hate|dislike|work as|live in))\s+(.+)""", RegexOption.IGNORE_CASE),
            Regex("""(?:important|key|critical):\s*(.+)""", RegexOption.IGNORE_CASE)
        )

        for (pattern in importantPatterns) {
            val match = pattern.find(userMessage)
            if (match != null) {
                val content = match.groupValues[1].trim()
                if (content.length > 3) {
                    save(content, category = "auto_extracted", tags = listOf("auto", "conversation"), importance = 7)
                    RuntimeLogger.i(TAG, "Auto-saved memory from conversation: ${content.take(50)}")
                }
            }
        }
    }

    fun getStats(): MemoryStats {
        val all = getAll()
        val categories = all.groupBy { it.category }.mapValues { it.value.size }
        return MemoryStats(
            totalEntries = all.size,
            categories = categories,
            oldestTimestamp = all.minOfOrNull { it.timestamp } ?: 0L,
            newestTimestamp = all.maxOfOrNull { it.timestamp } ?: 0L,
            avgImportance = if (all.isEmpty()) 0.0 else all.map { it.importance }.average()
        )
    }

    data class MemoryStats(
        val totalEntries: Int,
        val categories: Map<String, Int>,
        val oldestTimestamp: Long,
        val newestTimestamp: Long,
        val avgImportance: Double
    )

    fun close() {
        hermesProvider.close()
    }

    companion object {
        private const val TAG = "MemoryManager"
    }
}
