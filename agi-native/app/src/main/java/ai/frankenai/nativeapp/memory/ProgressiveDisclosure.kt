package ai.frankenai.nativeapp.memory

import ai.frankenai.nativeapp.cognition.MemoryProvider
import ai.frankenai.nativeapp.util.RuntimeLogger

enum class MemoryLevel {
    L0_METADATA,
    L1_SUMMARY,
    L2_FULL_CONTENT
}

data class ProgressiveMemoryResult(
    val level: MemoryLevel,
    val content: String,
    val tokenEstimate: Int,
    val hasMore: Boolean,
    val nextLevel: MemoryLevel?
)

class ProgressiveDisclosure(
    private val providers: List<MemoryProvider>
) {

    companion object {
        private const val TAG = "ProgressiveDisclosure"
        private const val L0_TOKEN_LIMIT = 500
        private const val L1_TOKEN_LIMIT = 2000
    }

    fun getMemoryAtLevel(query: String, level: MemoryLevel, sessionId: String = ""): ProgressiveMemoryResult {
        return when (level) {
            MemoryLevel.L0_METADATA -> getMetadataOnly(query)
            MemoryLevel.L1_SUMMARY -> getSummaryLevel(query, sessionId)
            MemoryLevel.L2_FULL_CONTENT -> getFullContent(query, sessionId)
        }
    }

    private fun getMetadataOnly(query: String): ProgressiveMemoryResult {
        val metadata = providers.filter { it.name != "builtin" }.map { provider ->
            try {
                val schemas = provider.getToolSchemas()
                "${provider.name}: ${schemas.size} tools available"
            } catch (e: Exception) {
                "${provider.name}: unavailable"
            }
        }

        val content = buildString {
            appendLine("══�?MEMORY PROVIDERS (L0 - Metadata) ══�?)
            appendLine("Query: $query")
            appendLine()
            metadata.forEach { appendLine(it) }
            appendLine()
            appendLine("Use L1 for summaries, L2 for full content.")
        }

        return ProgressiveMemoryResult(
            level = MemoryLevel.L0_METADATA,
            content = content.toString(),
            tokenEstimate = content.length / 4,
            hasMore = true,
            nextLevel = MemoryLevel.L1_SUMMARY
        )
    }

    private fun getSummaryLevel(query: String, sessionId: String): ProgressiveMemoryResult {
        val summaries = mutableListOf<String>()

        for (provider in providers) {
            try {
                val summary = provider.prefetch(query, sessionId)
                if (summary.isNotBlank()) {
                    summaries.add("── ${provider.name} ──\n$summary")
                }
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Provider ${provider.name} summary failed: ${e.message}")
            }
        }

        val content = buildString {
            appendLine("══�?MEMORY SUMMARIES (L1) ══�?)
            appendLine("Query: $query")
            appendLine()
            if (summaries.isEmpty()) {
                appendLine("No relevant memories found.")
            } else {
                summaries.forEach { appendLine(it); appendLine() }
            }
            appendLine("Use L2 for full content of specific memories.")
        }

        return ProgressiveMemoryResult(
            level = MemoryLevel.L1_SUMMARY,
            content = content.toString(),
            tokenEstimate = content.length / 4,
            hasMore = true,
            nextLevel = MemoryLevel.L2_FULL_CONTENT
        )
    }

    private fun getFullContent(query: String, sessionId: String): ProgressiveMemoryResult {
        val fullContent = mutableListOf<String>()

        for (provider in providers) {
            try {
                val content = provider.prefetch(query, sessionId)
                if (content.isNotBlank()) {
                    fullContent.add("══ ${provider.name} ══\n$content")
                }
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Provider ${provider.name} full content failed: ${e.message}")
            }
        }

        val content = buildString {
            appendLine("══�?FULL MEMORY CONTENT (L2) ══�?)
            appendLine("Query: $query")
            appendLine()
            if (fullContent.isEmpty()) {
                appendLine("No relevant memories found.")
            } else {
                fullContent.forEach { appendLine(it); appendLine() }
            }
        }

        return ProgressiveMemoryResult(
            level = MemoryLevel.L2_FULL_CONTENT,
            content = content.toString(),
            tokenEstimate = content.length / 4,
            hasMore = false,
            nextLevel = null
        )
    }

    fun estimateTokensForLevel(level: MemoryLevel): Int {
        return when (level) {
            MemoryLevel.L0_METADATA -> L0_TOKEN_LIMIT
            MemoryLevel.L1_SUMMARY -> L1_TOKEN_LIMIT
            MemoryLevel.L2_FULL_CONTENT -> Int.MAX_VALUE
        }
    }

    fun shouldLoadLevel(currentTokens: Int, level: MemoryLevel): Boolean {
        return currentTokens + estimateTokensForLevel(level) < 8000
    }
}
