package ai.frankenai.nativeapp.agent.context

import ai.frankenai.nativeapp.util.RuntimeLogger
import java.io.File

/**
 * @-语法内联引用解析�?- 学习�?Hermes Agent �?Context References
 * 
 * 支持的引用类型：
 * - @file:path/to/file - 注入文件内容
 * - @file:path/to/file:10-25 - 注入指定行范�?
 * - @folder:path/to/dir - 注入目录树列�?
 * - @diff - 注入变更（待实现�?
 * - @url:https://example.com - 注入网页内容
 * 
 * 安全限制�?
 * - 软限制：上下文长度的 25%
 * - 硬限制：上下文长度的 50%
 * - 文件夹条目：最�?200 个文�?
 * - 自动剥离尾随标点�? . ; ! ?�?
 */
object ContextReferenceParser {

    private const val TAG = "ContextReferenceParser"

    // 引用正则模式
    private val REFERENCE_PATTERN = Regex(
        """@(?<type>file|folder|url):(?<value>[^\s,.;!?]+)[,.;!?]?"""
    )

    // 敏感路径黑名�?
    private val BLOCKED_PATHS = setOf(
        ".ssh/id_rsa", ".ssh/id_ed25519", ".ssh/authorized_keys", ".ssh/config",
        ".bashrc", ".zshrc", ".profile", ".bash_profile", ".zprofile",
        ".netrc", ".pgpass", ".npmrc", ".pypirc",
        ".env"
    )

    // 敏感目录黑名�?
    private val BLOCKED_DIRS = setOf(
        ".ssh", ".aws", ".gnupg", ".kube"
    )

    // 已知文本扩展名（跳过二进制检测）
    private val TEXT_EXTENSIONS = setOf(
        ".py", ".md", ".json", ".yaml", ".yml", ".toml", ".js", ".ts",
        ".tsx", ".jsx", ".java", ".kt", ".kts", ".xml", ".html", ".css",
        ".scss", ".less", ".sql", ".sh", ".bash", ".zsh", ".bat", ".cmd",
        ".txt", ".log", ".ini", ".cfg", ".conf", ".properties",
        ".gradle", ".kts", ".proto", ".graphql", ".sql"
    )

    data class ReferenceResult(
        val originalRef: String,
        val expandedContent: String,
        val charCount: Int,
        val error: String? = null
    )

    /**
     * 解析并展开消息中的所�?@-引用
     * 
     * @param message 用户消息
     * @param contextLength 上下文窗口总长�?
     * @param workspaceRoot 工作区根目录（用于路径解析）
     * @return 展开后的消息和引用结果列�?
     */
    fun expandReferences(
        message: String,
        contextLength: Int,
        workspaceRoot: String = "/storage/emulated/0/frankenAI"
    ): Pair<String, List<ReferenceResult>> {
        val results = mutableListOf<ReferenceResult>()
        var expandedMessage = message

        val softLimit = (contextLength * 0.25).toInt() * 4 // chars
        val hardLimit = (contextLength * 0.50).toInt() * 4

        val matches = REFERENCE_PATTERN.findAll(message).toList()
        if (matches.isEmpty()) return message to emptyList()

        for (match in matches.reversed()) {
            val refType = match.groups["type"]?.value ?: continue
            val refValue = match.groups["value"]?.value ?: continue
            val originalRef = match.value

            try {
                val result = when (refType) {
                    "file" -> expandFileReference(refValue, workspaceRoot, softLimit, hardLimit)
                    "folder" -> expandFolderReference(refValue, workspaceRoot, softLimit)
                    "url" -> expandUrlReference(refValue, softLimit, hardLimit)
                    else -> ReferenceResult(originalRef, "", 0, "Unknown reference type: $refType")
                }
                results.add(0, result)

                if (result.error != null) {
                    expandedMessage = expandedMessage.replace(originalRef, "[$originalRef: ${result.error}]")
                } else {
                    val separator = "\n\n--- Attached Context ($originalRef) ---\n${result.expandedContent}\n--- End Attached Context ---\n\n"
                    expandedMessage = expandedMessage.replace(originalRef, separator)
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to expand reference $originalRef: ${e.message}")
                results.add(0, ReferenceResult(originalRef, "", 0, e.message ?: "Unknown error"))
                expandedMessage = expandedMessage.replace(originalRef, "[$originalRef: Error]")
            }
        }

        return expandedMessage to results
    }

    /**
     * 展开 @file: 引用
     */
    private fun expandFileReference(
        refValue: String,
        workspaceRoot: String,
        softLimit: Int,
        hardLimit: Int
    ): ReferenceResult {
        // 解析行范�?
        val (filePath, lineRange) = parseFileReference(refValue)

        // 安全检�?
        val securityCheck = checkPathSecurity(filePath, workspaceRoot)
        if (securityCheck != null) {
            return ReferenceResult("@file:$refValue", "", 0, securityCheck)
        }

        val file = File(filePath)
        if (!file.exists()) {
            return ReferenceResult("@file:$refValue", "", 0, "File not found: $filePath")
        }
        if (!file.isFile) {
            return ReferenceResult("@file:$refValue", "", 0, "Not a file: $filePath")
        }

        // 二进制检�?
        if (isBinaryFile(file)) {
            return ReferenceResult("@file:$refValue", "", 0, "Binary file detected")
        }

        val content = try {
            if (lineRange != null) {
                val lines = file.readLines()
                val startIdx = (lineRange.first - 1).coerceAtLeast(0)
                val endIdx = lineRange.second.coerceAtMost(lines.size)
                if (startIdx < endIdx) {
                    lines.subList(startIdx, endIdx).joinToString("\n")
                } else {
                    ""
                }
            } else {
                file.readText()
            }
        } catch (e: Exception) {
            return ReferenceResult("@file:$refValue", "", 0, "Failed to read file: ${e.message}")
        }

        // 大小限制检�?
        if (content.length > hardLimit) {
            return ReferenceResult("@file:$refValue", "", 0, "File too large (${content.length} chars > ${hardLimit} chars hard limit)")
        }

        var warning: String? = null
        if (content.length > softLimit) {
            warning = "Warning: File exceeds soft limit (${content.length} chars > ${softLimit} chars)"
        }

        return ReferenceResult(
            "@file:$refValue",
            if (warning != null) "$warning\n$content" else content,
            content.length
        )
    }

    /**
     * 展开 @folder: 引用
     */
    private fun expandFolderReference(
        refValue: String,
        workspaceRoot: String,
        softLimit: Int
    ): ReferenceResult {
        val folder = File(refValue)
        if (!folder.exists()) {
            return ReferenceResult("@folder:$refValue", "", 0, "Folder not found: $refValue")
        }
        if (!folder.isDirectory) {
            return ReferenceResult("@folder:$refValue", "", 0, "Not a folder: $refValue")
        }

        val maxEntries = 200
        val treeBuilder = StringBuilder()
        var entryCount = 0

        buildTree(folder, treeBuilder, "", maxEntries) { count ->
            entryCount = count
        }

        if (entryCount >= maxEntries) {
            treeBuilder.appendLine("- ... (truncated, $maxEntries entries max)")
        }

        return ReferenceResult(
            "@folder:$refValue",
            treeBuilder.toString(),
            treeBuilder.length
        )
    }

    /**
     * 展开 @url: 引用
     */
    private fun expandUrlReference(
        refValue: String,
        softLimit: Int,
        hardLimit: Int
    ): ReferenceResult {
        // 简化实现：仅返�?URL，实际获取需要网络请�?
        return ReferenceResult(
            "@url:$refValue",
            "[URL reference: $refValue - content fetching not implemented yet]",
            refValue.length
        )
    }

    /**
     * 解析文件引用（支持行范围�?
     */
    private fun parseFileReference(refValue: String): Pair<String, Pair<Int, Int>?> {
        val lineRangePattern = Regex("""^(.+):(\d+)(?:-(\d+))?$""")
        val match = lineRangePattern.matchEntire(refValue)

        if (match != null) {
            val filePath = match.groupValues[1]
            val startLine = match.groupValues[2].toInt()
            val endLine = match.groupValues[3].toIntOrNull() ?: startLine
            return filePath to (startLine to endLine)
        }

        return refValue to null
    }

    /**
     * 路径安全检�?
     */
    private fun checkPathSecurity(filePath: String, workspaceRoot: String): String? {
        // 检查敏感路�?
        BLOCKED_PATHS.forEach { blocked ->
            if (filePath.endsWith(blocked) || filePath.contains("/$blocked")) {
                return "Blocked: sensitive path ($blocked)"
            }
        }

        // 检查敏感目�?
        BLOCKED_DIRS.forEach { dir ->
            if (filePath.contains("/$dir/")) {
                return "Blocked: sensitive directory ($dir)"
            }
        }

        // 路径遍历保护
        val canonicalPath = File(filePath).canonicalPath
        val canonicalRoot = File(workspaceRoot).canonicalPath
        if (!canonicalPath.startsWith(canonicalRoot)) {
            return "Blocked: path traversal detected"
        }

        return null
    }

    /**
     * 二进制文件检�?
     */
    private fun isBinaryFile(file: File): Boolean {
        val extension = file.extension.lowercase()
        if (extension in TEXT_EXTENSIONS) return false

        // 检查空字节
        val inputStream = file.inputStream()
        val buffer = ByteArray(8192)
        val bytesRead = inputStream.read(buffer)
        inputStream.close()

        if (bytesRead > 0) {
            for (i in 0 until bytesRead) {
                if (buffer[i] == 0.toByte()) {
                    return true
                }
            }
        }

        return false
    }

    /**
     * 构建目录�?
     */
    private fun buildTree(
        dir: File,
        builder: StringBuilder,
        prefix: String,
        maxEntries: Int,
        countCallback: (Int) -> Unit
    ) {
        var count = 0
        val files = dir.listFiles()?.sortedBy { it.name } ?: return

        for (file in files) {
            if (count >= maxEntries) break

            val isLast = file == files.last()
            val connector = if (isLast) "└── " else "├── "

            builder.appendLine("$prefix$connector${file.name}${if (file.isDirectory) "/" else ""} ${formatSize(file.length())}")

            if (file.isDirectory) {
                val newPrefix = prefix + if (isLast) "    " else "�?  "
                buildTree(file, builder, newPrefix, maxEntries - count) { subCount ->
                    count += subCount
                }
            }
            count++
        }

        countCallback(count)
    }

    /**
     * 格式化文件大�?
     */
    private fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            bytes < 1024 * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
            else -> "${bytes / (1024 * 1024 * 1024)} GB"
        }
    }

    /**
     * 获取引用使用统计
     */
    fun getReferenceStats(results: List<ReferenceResult>): String {
        val totalChars = results.sumOf { it.charCount }
        val errors = results.count { it.error != null }
        val successful = results.count { it.error == null }

        return buildString {
            appendLine("=== @-引用展开统计 ===")
            appendLine("总引用数: ${results.size}")
            appendLine("成功: $successful")
            appendLine("失败: $errors")
            appendLine("注入字符�? $totalChars")
        }
    }
}
