package ai.frankenai.desktop.agent.context

import ai.frankenai.desktop.llm.LlmMessage
import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

object ProgressiveContextDiscovery {

    private const val TAG = "ProgressiveContextDiscovery"
    private val CONTEXT_FILE_NAMES = listOf(
        "AGENTS.md", "SOUL.md", "MEMORY.md", "RULES.md",
        "GUIDELINES.md", "CONTEXT.md", "INSTRUCTIONS.md",
        ".hermes.md", ".agi.md"
    )
    private const val MAX_FILE_SIZE = 20_000
    private const val MAX_TOTAL_SIZE = 150_000

    private val loadedContextFiles = mutableMapOf<String, String>()

    data class ContextFile(
        val path: String,
        val content: String,
        val charCount: Int,
        val priority: Int
    )

    fun discoverRootContext(rootDir: String): List<ContextFile> {
        val contextFiles = mutableListOf<ContextFile>()
        val root = File(rootDir)
        if (!root.exists() || !root.isDirectory) return emptyList()

        var totalChars = 0
        for (fileName in CONTEXT_FILE_NAMES) {
            val file = File(root, fileName)
            if (!file.exists() || !file.isFile) continue
            try {
                val content = file.readText().take(MAX_FILE_SIZE)
                val priority = CONTEXT_FILE_NAMES.indexOf(fileName)
                contextFiles.add(ContextFile(file.absolutePath, content, content.length, priority))
                totalChars += content.length
                loadedContextFiles[file.absolutePath] = content
                if (totalChars >= MAX_TOTAL_SIZE) break
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Failed to read context file: ${file.name}")
            }
        }
        return contextFiles.sortedBy { it.priority }
    }

    fun discoverDirectoryContext(dirPath: String): List<ContextFile> {
        val dir = File(dirPath)
        if (!dir.exists() || !dir.isDirectory) return emptyList()

        val contextFiles = mutableListOf<ContextFile>()
        for (fileName in CONTEXT_FILE_NAMES) {
            val file = File(dir, fileName)
            if (!file.exists() || !file.isFile) continue
            if (loadedContextFiles.containsKey(file.absolutePath)) continue
            try {
                val content = file.readText().take(MAX_FILE_SIZE)
                val priority = CONTEXT_FILE_NAMES.indexOf(fileName)
                contextFiles.add(ContextFile(file.absolutePath, content, content.length, priority))
                loadedContextFiles[file.absolutePath] = content
            } catch (_: Exception) {}
        }
        return contextFiles.sortedBy { it.priority }
    }

    fun buildContextSection(rootDir: String): String {
        val files = discoverRootContext(rootDir)
        if (files.isEmpty()) return ""
        val sb = StringBuilder()
        for (cf in files) {
            sb.appendLine("--- ${File(cf.path).name} ---")
            sb.appendLine(cf.content)
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    fun clearCache() {
        loadedContextFiles.clear()
    }
}
