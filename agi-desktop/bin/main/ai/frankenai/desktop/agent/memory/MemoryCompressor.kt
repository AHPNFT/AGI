package ai.frankenai.desktop.agent.memory

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

class MemoryCompressor(private val memoryDir: File) {

    companion object {
        private const val TAG = "MemoryCompressor"
        private const val MAX_MEMORY_CHARS = 100_000
        private const val COMPRESSED_TARGET_RATIO = 0.3f
    }

    enum class Strategy {
        TRUNCATE,
        SUMMARIZE,
        MERGE_SIMILAR,
        REMOVE_LOW_IMPORTANCE
    }

    fun compress(strategy: Strategy = Strategy.REMOVE_LOW_IMPORTANCE): CompressionResult {
        val memoryFiles = memoryDir.listFiles { f -> f.name.endsWith(".json") } ?: return CompressionResult(0, 0, 0f)
        if (memoryFiles.isEmpty()) return CompressionResult(0, 0, 0f)

        val totalSize = memoryFiles.sumOf { it.length() }
        if (totalSize < MAX_MEMORY_CHARS) return CompressionResult(totalSize.toInt(), totalSize.toInt(), 0f)

        RuntimeLogger.i(TAG, "Compressing memories: ${memoryFiles.size} files, ${totalSize / 1024}KB")

        when (strategy) {
            Strategy.TRUNCATE -> truncateStrategy(memoryFiles)
            Strategy.SUMMARIZE -> summarizeStrategy(memoryFiles)
            Strategy.MERGE_SIMILAR -> mergeSimilarStrategy(memoryFiles)
            Strategy.REMOVE_LOW_IMPORTANCE -> removeLowImportanceStrategy(memoryFiles)
        }

        val newSize = memoryDir.listFiles { f -> f.name.endsWith(".json") }?.sumOf { it.length() } ?: 0
        val savingsPct = if (totalSize > 0) (1 - newSize.toFloat() / totalSize) * 100 else 0f
        RuntimeLogger.i(TAG, "Compression complete: ${totalSize / 1024}KB â†?${newSize / 1024}KB (${savingsPct.toInt()}% saved)")
        return CompressionResult(totalSize.toInt(), newSize.toInt(), savingsPct)
    }

    data class CompressionResult(
        val originalSize: Int,
        val compressedSize: Int,
        val savingsPercent: Float
    )

    private fun truncateStrategy(files: Array<File>) {
        for (file in files) {
            try {
                val content = file.readText()
                if (content.length > 2000) {
                    val truncated = content.take(2000) + "\n...[truncated]"
                    file.writeText(truncated)
                }
            } catch (_: Exception) {}
        }
    }

    private fun summarizeStrategy(files: Array<File>) {
        val sorted = files.sortedByDescending { it.lastModified() }
        for ((index, file) in sorted.withIndex()) {
            if (index < 10) continue
            try {
                val content = file.readText()
                val contentMatch = Regex(""""content"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(content)
                if (contentMatch != null) {
                    val original = contentMatch.groupValues[1]
                    if (original.length > 200) {
                        val summary = original.take(200) + "...[summarized]"
                        val updated = content.replace(contentMatch.groupValues[0], "\"content\":\"${summary.replace("\"", "\\\"")}\"")
                        file.writeText(updated)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun mergeSimilarStrategy(files: Array<File>) {
        if (files.size < 20) return
        val threshold = files.size / 2
        val sorted = files.sortedBy { it.lastModified() }
        var merged = 0
        for (i in sorted.indices) {
            if (merged >= threshold) break
            if (!sorted[i].exists()) continue
            for (j in i + 1 until sorted.size) {
                if (!sorted[j].exists()) continue
                try {
                    val c1 = sorted[i].readText().take(500)
                    val c2 = sorted[j].readText().take(500)
                    if (similarity(c1, c2) > 0.7) {
                        sorted[j].delete()
                        merged++
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun removeLowImportanceStrategy(files: Array<File>) {
        val sorted = files.sortedByDescending { it.lastModified() }
        val keepCount = (sorted.size * COMPRESSED_TARGET_RATIO).toInt().coerceAtLeast(10)
        for ((index, file) in sorted.withIndex()) {
            if (index >= keepCount) {
                try {
                    val content = file.readText()
                    val importanceMatch = Regex(""""importance"\s*:\s*(\d+)""").find(content)
                    val importance = importanceMatch?.groupValues?.get(1)?.toInt() ?: 5
                    if (importance < 7) {
                        file.delete()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun similarity(a: String, b: String): Double {
        val wordsA = a.lowercase().split(Regex("\\s+")).toSet()
        val wordsB = b.lowercase().split(Regex("\\s+")).toSet()
        val intersection = wordsA.intersect(wordsB).size
        val union = wordsA.union(wordsB).size
        return if (union == 0) 0.0 else intersection.toDouble() / union
    }
}
