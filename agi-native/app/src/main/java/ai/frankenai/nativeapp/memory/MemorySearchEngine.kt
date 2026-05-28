package ai.frankenai.nativeapp.memory

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全文记忆搜索引擎 �?学习 Hermes �?FTS5 能力
 * 
 * 功能�?
 * 1. 记忆文件全文索引
 * 2. 跨会话搜�?
 * 3. 搜索结果摘要
 * 4. 增量索引更新
 */
object MemorySearchEngine {
    private const val TAG = "MemorySearch"
    private const val MEMORY_DIR = "openclaw/workspace/memory"
    private const val INDEX_DIR = "memory_index"

    data class SearchResult(
        val filename: String,
        val date: String,
        val snippet: String,
        val relevanceScore: Float,
        val fullContent: String
    )

    data class SearchStats(
        val totalFiles: Int,
        val totalWords: Int,
        val lastIndexed: Long,
        val indexSize: Long
    )

    // 内存索引（简单实现，生产环境应使�?SQLite FTS5�?
    private val invertedIndex = mutableMapOf<String, MutableList<IndexEntry>>()
    private var lastIndexedTime = 0L

    data class IndexEntry(
        val filename: String,
        val date: String,
        val position: Int,
        val context: String
    )

    /**
     * 构建记忆索引
     */
    suspend fun buildIndex(context: Context): Int {
        return withContext(Dispatchers.IO) {
            try {
                invertedIndex.clear()
                val memoryDir = File(context.filesDir, MEMORY_DIR)
                
                if (!memoryDir.exists()) {
                    Log.w(TAG, "Memory directory not found")
                    return@withContext 0
                }

                var totalWords = 0
                val files = memoryDir.listFiles { f -> f.name.endsWith(".md") } ?: emptyArray()

                for (file in files) {
                    val content = file.readText()
                    val date = extractDateFromFilename(file.name)
                    val words = tokenize(content)
                    totalWords += words.size

                    words.forEachIndexed { position, word ->
                        val contextStart = maxOf(0, position - 5)
                        val contextEnd = minOf(words.size, position + 5)
                        val context = words.subList(contextStart, contextEnd).joinToString(" ")

                        val entry = IndexEntry(
                            filename = file.name,
                            date = date,
                            position = position,
                            context = context
                        )

                        invertedIndex.getOrPut(word.lowercase()) { mutableListOf() }.add(entry)
                    }
                }

                lastIndexedTime = System.currentTimeMillis()
                persistIndex(context)

                Log.i(TAG, "Index built: ${files.size} files, $totalWords words")
                files.size
            } catch (e: Exception) {
                Log.e(TAG, "Failed to build index", e)
                0
            }
        }
    }

    /**
     * 搜索记忆
     */
    suspend fun search(context: Context, query: String, maxResults: Int = 10): List<SearchResult> {
        return withContext(Dispatchers.IO) {
            try {
                // 确保索引是最新的
                val memoryDir = File(context.filesDir, MEMORY_DIR)
                val latestFile = memoryDir.listFiles()?.maxByOrNull { it.lastModified() }
                if (latestFile != null && latestFile.lastModified() > lastIndexedTime) {
                    buildIndex(context)
                }

                val queryWords = tokenize(query)
                val scores = mutableMapOf<String, Float>()
                val snippets = mutableMapOf<String, String>()
                val contents = mutableMapOf<String, String>()

                for (word in queryWords) {
                    val entries = invertedIndex[word.lowercase()] ?: continue
                    
                    for (entry in entries) {
                        val key = "${entry.date}_${entry.filename}"
                        scores[key] = (scores[key] ?: 0f) + 1f
                        snippets[key] = entry.context
                        
                        if (contents[key] == null) {
                            val file = File(memoryDir, entry.filename)
                            if (file.exists()) {
                                contents[key] = file.readText()
                            }
                        }
                    }
                }

                // 按相关性排�?
                scores.entries
                    .sortedByDescending { it.value }
                    .take(maxResults)
                    .map { (key, score) ->
                        val parts = key.split("_", limit = 2)
                        val date = parts.getOrElse(0) { "" }
                        val filename = parts.getOrElse(1) { "" }
                        
                        SearchResult(
                            filename = filename,
                            date = date,
                            snippet = snippets[key] ?: "",
                            relevanceScore = score,
                            fullContent = contents[key] ?: ""
                        )
                    }
            } catch (e: Exception) {
                Log.e(TAG, "Search failed", e)
                emptyList()
            }
        }
    }

    /**
     * 增量更新索引
     */
    suspend fun updateIndex(context: Context, filename: String) {
        withContext(Dispatchers.IO) {
            try {
                val memoryDir = File(context.filesDir, MEMORY_DIR)
                val file = File(memoryDir, filename)
                
                if (!file.exists()) return@withContext

                // 删除旧索�?
                invertedIndex.entries.removeIf { (_, entries) ->
                    entries.removeAll { it.filename == filename }
                    entries.isEmpty()
                }

                // 重新索引文件
                val content = file.readText()
                val date = extractDateFromFilename(filename)
                val words = tokenize(content)

                words.forEachIndexed { position, word ->
                    val contextStart = maxOf(0, position - 5)
                    val contextEnd = minOf(words.size, position + 5)
                    val context = words.subList(contextStart, contextEnd).joinToString(" ")

                    val entry = IndexEntry(
                        filename = filename,
                        date = date,
                        position = position,
                        context = context
                    )

                    invertedIndex.getOrPut(word.lowercase()) { mutableListOf() }.add(entry)
                }

                lastIndexedTime = System.currentTimeMillis()
                persistIndex(context)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update index", e)
            }
        }
    }

    /**
     * 获取搜索统计
     */
    suspend fun getStats(context: Context): SearchStats {
        return withContext(Dispatchers.IO) {
            val memoryDir = File(context.filesDir, MEMORY_DIR)
            val files = memoryDir.listFiles { f -> f.name.endsWith(".md") } ?: emptyArray()
            val indexDir = File(context.filesDir, INDEX_DIR)
            
            SearchStats(
                totalFiles = files.size,
                totalWords = invertedIndex.values.sumOf { it.size },
                lastIndexed = lastIndexedTime,
                indexSize = if (indexDir.exists()) indexDir.length() else 0
            )
        }
    }

    /**
     * 按日期范围搜�?
     */
    suspend fun searchByDateRange(
        context: Context,
        query: String,
        startDate: String,
        endDate: String
    ): List<SearchResult> {
        val allResults = search(context, query, maxResults = 100)
        return allResults.filter { result ->
            result.date >= startDate && result.date <= endDate
        }
    }

    /**
     * 按关键词频率分析
     */
    suspend fun getTopKeywords(context: Context, limit: Int = 20): Map<String, Int> {
        return withContext(Dispatchers.IO) {
            invertedIndex.entries
                .filter { it.value.size > 1 }
                .sortedByDescending { it.value.size }
                .take(limit)
                .associate { (word, entries) -> word to entries.size }
        }
    }

    // ========== 私有方法 ==========

    private fun tokenize(text: String): List<String> {
        return text
            .lowercase()
            .replace(Regex("[^a-z0-9\\u4e00-\\u9fff\\s]"), " ")
            .split("\\s+".toRegex())
            .filter { it.length > 1 }
    }

    private fun extractDateFromFilename(filename: String): String {
        return try {
            val dateStr = filename.replace(".md", "")
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dateStr)?.let {
                SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(it)
            } ?: dateStr
        } catch (e: Exception) {
            filename
        }
    }

    private fun persistIndex(context: Context) {
        try {
            val indexDir = File(context.filesDir, INDEX_DIR)
            if (!indexDir.exists()) indexDir.mkdirs()

            val indexFile = File(indexDir, "inverted_index.json")
            val json = buildString {
                append("{")
                invertedIndex.entries.forEachIndexed { index, (word, entries) ->
                    if (index > 0) append(",")
                    append("\"$word\":[")
                    entries.forEachIndexed { i, entry ->
                        if (i > 0) append(",")
                        append("{\"f\":\"${entry.filename}\",\"d\":\"${entry.date}\",\"p\":${entry.position}}")
                    }
                    append("]")
                }
                append("}")
            }
            indexFile.writeText(json)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist index", e)
        }
    }
}
