package ai.frankenai.nativeapp.agent.context

import ai.frankenai.nativeapp.util.RuntimeLogger
import java.io.File

/**
 * 渐进式上下文发现系统 - 学习�?Hermes Agent �?Context Files
 * 
 * 核心思想�?
 * - 启动时仅注入根目录上下文文件（AGENTS.md, SOUL.md 等）
 * - 子目录的上下文文件按需发现注入
 * - �?frankenAI 进入新目录时，自动加载该目录的上下文文件
 * - 减少初始上下文占用，提升可用空间
 */
object ProgressiveContextDiscovery {

    private const val TAG = "ProgressiveContextDiscovery"

    // 上下文文件名列表（按优先级排序）
    private val CONTEXT_FILE_NAMES = listOf(
        "AGENTS.md",
        "SOUL.md",
        "MEMORY.md",
        "RULES.md",
        "GUIDELINES.md",
        "CONTEXT.md",
        "INSTRUCTIONS.md",
        ".hermes.md",
        ".frankenAI.md"
    )

    // 最大上下文文件大小（字符）
    private const val MAX_FILE_SIZE = 20_000

    // 最大总上下文大小（字符）
    private const val MAX_TOTAL_SIZE = 150_000

    // 已加载的上下文文件缓�?
    private val loadedContextFiles = mutableMapOf<String, String>()

    data class ContextFile(
        val path: String,
        val content: String,
        val charCount: Int,
        val priority: Int
    )

    /**
     * 发现并加载根目录上下文文�?
     * 
     * @param rootDir 根目录路�?
     * @return 加载的上下文文件列表
     */
    fun discoverRootContext(rootDir: String): List<ContextFile> {
        val contextFiles = mutableListOf<ContextFile>()
        val root = File(rootDir)

        if (!root.exists() || !root.isDirectory) {
            RuntimeLogger.w(TAG, "Root directory not found: $rootDir")
            return emptyList()
        }

        for (fileName in CONTEXT_FILE_NAMES) {
            val file = File(rootDir, fileName)
            if (file.exists() && file.isFile) {
                val content = loadContextFile(file)
                if (content != null) {
                    val priority = CONTEXT_FILE_NAMES.indexOf(fileName)
                    contextFiles.add(ContextFile(file.absolutePath, content, content.length, priority))
                    loadedContextFiles[file.absolutePath] = content
                    RuntimeLogger.i(TAG, "Loaded root context file: ${file.absolutePath}")
                }
            }
        }

        return contextFiles
    }

    /**
     * 按需发现子目录上下文文件
     * 
     * @param targetDir 目标目录路径
     * @return 新加载的上下文文件列�?
     */
    fun discoverDirectoryContext(targetDir: String): List<ContextFile> {
        val contextFiles = mutableListOf<ContextFile>()
        val dir = File(targetDir)

        if (!dir.exists() || !dir.isDirectory) {
            RuntimeLogger.w(TAG, "Directory not found: $targetDir")
            return emptyList()
        }

        for (fileName in CONTEXT_FILE_NAMES) {
            val file = File(targetDir, fileName)
            if (file.exists() && file.isFile) {
                if (file.absolutePath !in loadedContextFiles) {
                    val content = loadContextFile(file)
                    if (content != null) {
                        val priority = CONTEXT_FILE_NAMES.indexOf(fileName) + 100
                        contextFiles.add(ContextFile(file.absolutePath, content, content.length, priority))
                        loadedContextFiles[file.absolutePath] = content
                        RuntimeLogger.i(TAG, "Loaded directory context file: ${file.absolutePath}")
                    }
                }
            }
        }

        return contextFiles
    }

    /**
     * 卸载指定目录的上下文文件（释放上下文空间�?
     */
    fun unloadDirectoryContext(targetDir: String): List<String> {
        val unloadedPaths = mutableListOf<String>()
        val dir = File(targetDir)

        if (!dir.exists() || !dir.isDirectory) {
            return emptyList()
        }

        for (fileName in CONTEXT_FILE_NAMES) {
            val file = File(targetDir, fileName)
            if (file.absolutePath in loadedContextFiles) {
                loadedContextFiles.remove(file.absolutePath)
                unloadedPaths.add(file.absolutePath)
                RuntimeLogger.i(TAG, "Unloaded context file: ${file.absolutePath}")
            }
        }

        return unloadedPaths
    }

    /**
     * 获取当前加载的所有上下文文件内容
     */
    fun getAllLoadedContext(): String {
        if (loadedContextFiles.isEmpty()) return ""

        return buildString {
            appendLine("=== 已加载的上下文文�?===")
            loadedContextFiles.forEach { (path, content) ->
                appendLine()
                appendLine("--- $path ---")
                appendLine(content.take(MAX_FILE_SIZE))
                if (content.length > MAX_FILE_SIZE) {
                    appendLine("... (truncated, ${content.length} chars total)")
                }
            }
        }
    }

    /**
     * 获取上下文加载统�?
     */
    fun getContextStats(): String {
        val totalChars = loadedContextFiles.values.sumOf { it.length }
        val fileCount = loadedContextFiles.size

        return buildString {
            appendLine("=== 渐进式上下文发现统计 ===")
            appendLine("已加载文件数: $fileCount")
            appendLine("总字符数: $totalChars")
            appendLine("最大限�? $MAX_TOTAL_SIZE chars")
            appendLine("使用�? ${(totalChars.toFloat() / MAX_TOTAL_SIZE * 100f).toInt()}%")
            appendLine()
            appendLine("已加载文�?")
            loadedContextFiles.keys.forEach { path ->
                appendLine("  - $path")
            }
        }
    }

    /**
     * 重置所有已加载的上下文
     */
    fun reset() {
        loadedContextFiles.clear()
        RuntimeLogger.i(TAG, "Reset all loaded context files")
    }

    /**
     * 加载单个上下文文�?
     */
    private fun loadContextFile(file: File): String? {
        return try {
            val content = file.readText()
            if (content.length > MAX_FILE_SIZE) {
                content.take(MAX_FILE_SIZE) + "\n... (truncated, ${content.length} chars total)"
            } else {
                content
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to load context file ${file.absolutePath}: ${e.message}")
            null
        }
    }

    /**
     * 检查目录是否包含上下文文件
     */
    fun hasContextFiles(dir: String): Boolean {
        val directory = File(dir)
        if (!directory.exists() || !directory.isDirectory) return false

        return CONTEXT_FILE_NAMES.any { fileName ->
            File(directory, fileName).exists()
        }
    }

    /**
     * 获取目录中的上下文文件列�?
     */
    fun listContextFiles(dir: String): List<String> {
        val directory = File(dir)
        if (!directory.exists() || !directory.isDirectory) return emptyList()

        return CONTEXT_FILE_NAMES.filter { fileName ->
            File(directory, fileName).exists()
        }.map { fileName ->
            File(directory, fileName).absolutePath
        }
    }
}
