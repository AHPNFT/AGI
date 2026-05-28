package ai.frankenai.nativeapp.agent.context

import ai.frankenai.nativeapp.llm.LlmMessage
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 上下文压缩器 - 学习�?Hermes Agent 的核心能�?
 * 
 * 核心算法�?
 * 1. 裁剪旧工具结果（廉价预过滤，无需 LLM�?
 * 2. 保护头部消息（系统提�?+ 前几轮对话）
 * 3. 保护尾部消息（最近的对话，按 token 预算�?
 * 4. �?LLM 摘要中间部分（结构化摘要�?
 * 5. 迭代更新摘要（多次压缩不丢失信息�?
 */
class ContextCompressor {

    companion object {
        private const val TAG = "ContextCompressor"
        private const val CHARS_PER_TOKEN = 4
        private const val DEFAULT_THRESHOLD_PERCENT = 0.75
        private const val PROTECT_FIRST_N = 3
        private const val PROTECT_LAST_N = 6
        private const val SUMMARY_RATIO = 0.20f
        private const val MIN_SUMMARY_CHARS = 8000
        private const val MAX_SUMMARY_CHARS = 48000
        private const val SUMMARY_FAILURE_COOLDOWN_MS = 600_000L
        private const val MAX_COMPRESSION_FAILURES = 3
    }

    private var contextLength: Int = 32000
    private var thresholdTokens: Int = 24000
    private var tailTokenBudget: Int = 8000
    private var maxSummaryChars: Int = 48000
    private var previousSummary: String? = null
    private var compressionCount: Int = 0
    private var lastCompressionSavingsPct: Float = 100f
    private var ineffectiveCompressionCount: Int = 0
    private var summaryFailureCooldownUntil: Long = 0L
    private var lastCompressionError: String? = null

    data class CompressionResult(
        val compressedMessages: List<LlmMessage>,
        val summary: String,
        val originalTokenCount: Int,
        val compressedTokenCount: Int,
        val savingsPct: Float
    )

    fun updateModelContextLength(newContextLength: Int) {
        contextLength = newContextLength
        thresholdTokens = (contextLength * DEFAULT_THRESHOLD_PERCENT).toInt()
            .coerceAtLeast(8000)
        val targetTokens = (thresholdTokens * SUMMARY_RATIO).toInt()
        tailTokenBudget = targetTokens
        maxSummaryChars = (contextLength * 0.05).toInt()
            .coerceAtMost(MAX_SUMMARY_CHARS)
            .coerceAtLeast(MIN_SUMMARY_CHARS)
        RuntimeLogger.i(TAG, "Context compressor updated: context=$contextLength, threshold=$thresholdTokens, tailBudget=$tailTokenBudget")
    }

    fun shouldCompress(promptTokens: Int): Boolean {
        if (promptTokens < thresholdTokens) return false
        if (System.currentTimeMillis() < summaryFailureCooldownUntil) {
            RuntimeLogger.w(TAG, "Compression skipped: in failure cooldown")
            return false
        }
        if (ineffectiveCompressionCount >= MAX_COMPRESSION_FAILURES) {
            RuntimeLogger.w(TAG, "Compression skipped: last $ineffectiveCompressionCount compressions saved <10% each")
            return false
        }
        return true
    }

    /**
     * 工具结果裁剪（廉价预过滤，无需 LLM�?
     * 替换旧工具输出为信息性单行摘要，而非通用占位�?
     */
    fun pruneOldToolResults(
        messages: List<LlmMessage>,
        protectTailCount: Int = PROTECT_LAST_N
    ): Pair<List<LlmMessage>, Int> {
        if (messages.size <= protectTailCount + 2) return messages to 0

        val result = messages.toMutableList()
        var prunedCount = 0
        val pruneBoundary = messages.size - protectTailCount

        val callIdToTool = mutableMapOf<String, Pair<String, String>>()
        messages.forEach { msg ->
            if (msg is LlmMessage.ToolCall) {
                callIdToTool[msg.id] = msg.name to msg.arguments.toString()
            }
        }

        for (i in 0 until pruneBoundary) {
            val msg = result[i]
            if (msg is LlmMessage.ToolResult) {
                val toolInfo = callIdToTool[msg.id]
                val toolName = toolInfo?.first ?: "unknown"
                val toolArgs = toolInfo?.second ?: ""
                val content = msg.result
                val contentLen = content.length
                val lineCount = content.count { c -> c == '\n' } + 1

                val summary = summarizeToolResult(toolName, toolArgs, content, contentLen, lineCount)
                result[i] = LlmMessage.ToolResult(msg.id, summary)
                prunedCount++
            }
        }

        RuntimeLogger.i(TAG, "Pruned $prunedCount old tool results")
        return result to prunedCount
    }

    private fun summarizeToolResult(
        toolName: String,
        toolArgs: String,
        content: String,
        contentLen: Int,
        lineCount: Int
    ): String {
        return when (toolName) {
            "shell_exec", "adb_shell" -> {
                val cmd = extractArg(toolArgs, "command")
                val truncatedCmd = if (cmd.length > 80) cmd.take(77) + "..." else cmd
                "[shell] ran `$truncatedCmd` -> $lineCount lines output ($contentLen chars)"
            }
            "get_screen_info", "take_screenshot" -> {
                "[screen] read screen info ($contentLen chars)"
            }
            "screen_click", "adb_tap" -> {
                val x = extractArg(toolArgs, "x")
                val y = extractArg(toolArgs, "y")
                "[click] tapped ($x, $y)"
            }
            "list_installed_apps" -> {
                val filter = extractArg(toolArgs, "filter")
                "[apps] listed apps${if (filter.isNotEmpty()) " (filter: $filter)" else ""} -> $lineCount results"
            }
            "search_contacts" -> {
                val query = extractArg(toolArgs, "query")
                "[contacts] searched '$query' -> $lineCount results"
            }
            "call_phone" -> {
                val phone = extractArg(toolArgs, "phone_number")
                "[call] called $phone"
            }
            "send_sms" -> {
                val phone = extractArg(toolArgs, "phone_number")
                "[sms] sent to $phone"
            }
            "open_app_by_name" -> {
                val app = extractArg(toolArgs, "app_name")
                "[app] opened $app"
            }
            "memory" -> {
                val action = extractArg(toolArgs, "action")
                val target = extractArg(toolArgs, "target")
                "[memory] $action on $target"
            }
            "web_search" -> {
                val query = extractArg(toolArgs, "query")
                "[web] searched '$query' -> $lineCount results"
            }
            "execute_code" -> {
                val lang = extractArg(toolArgs, "language")
                val code = extractArg(toolArgs, "code")
                val preview = if (code.length > 60) code.take(60) + "..." else code
                "[code] $lang: `$preview` -> $lineCount lines output"
            }
            else -> {
                val firstArg = extractFirstArg(toolArgs)
                "[$toolName]$firstArg ($contentLen chars result)"
            }
        }
    }

    private fun extractArg(jsonStr: String, key: String): String {
        return try {
            val obj = JSONObject(jsonStr)
            obj.optString(key, "")
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractFirstArg(jsonStr: String): String {
        return try {
            val obj = JSONObject(jsonStr)
            val keys = obj.keys()
            if (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "")
                val truncated = if (value.length > 40) value.take(40) + "..." else value
                " $key=$truncated"
            } else ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * 估算消息列表�?token �?
     */
    fun estimateTokenCount(messages: List<LlmMessage>): Int {
        return messages.sumOf { msg ->
            when (msg) {
                is LlmMessage.User -> estimateTokens(msg.content)
                is LlmMessage.Assistant -> estimateTokens(msg.content)
                is LlmMessage.ToolCall -> estimateTokens(msg.name) + estimateTokens(msg.arguments.toString())
                is LlmMessage.ToolResult -> estimateTokens(msg.result)
                is LlmMessage.System -> estimateTokens(msg.content)
            }
        }
    }

    private fun estimateTokens(text: String): Int {
        return (text.length / CHARS_PER_TOKEN) + 1
    }

    /**
     * 执行上下文压�?
     * 
     * @param messages 当前对话消息列表
     * @param focusTopic 可选的聚焦主题，用于引导压缩保留相关信�?
     * @return 压缩后的消息列表和摘�?
     */
    suspend fun compress(
        messages: List<LlmMessage>,
        focusTopic: String? = null
    ): CompressionResult = withContext(Dispatchers.IO) {
        val originalTokenCount = estimateTokenCount(messages)

        if (messages.size <= PROTECT_FIRST_N + PROTECT_LAST_N + 2) {
            RuntimeLogger.i(TAG, "Too few messages to compress (${messages.size})")
            return@withContext CompressionResult(
                compressedMessages = messages,
                summary = previousSummary ?: "",
                originalTokenCount = originalTokenCount,
                compressedTokenCount = originalTokenCount,
                savingsPct = 0f
            )
        }

        try {
            val prunedMessages = pruneOldToolResults(messages, PROTECT_LAST_N).first

            val headMessages = prunedMessages.take(PROTECT_FIRST_N)
            val tailMessages = prunedMessages.takeLast(PROTECT_LAST_N)

            val middleMessages = prunedMessages.subList(
                PROTECT_FIRST_N,
                prunedMessages.size - PROTECT_LAST_N
            )

            val summary = generateStructuredSummary(
                headMessages = headMessages,
                middleMessages = middleMessages,
                tailMessages = tailMessages,
                previousSummary = previousSummary,
                focusTopic = focusTopic
            )

            val compressedMessages = buildList {
                addAll(headMessages)
                if (summary.isNotEmpty()) {
                    add(LlmMessage.System(buildSummaryPrefix(summary)))
                }
                addAll(tailMessages)
            }

            val compressedTokenCount = estimateTokenCount(compressedMessages)
            val savingsPct = if (originalTokenCount > 0) {
                ((originalTokenCount - compressedTokenCount).toFloat() / originalTokenCount * 100f)
            } else 0f

            compressionCount++
            previousSummary = summary

            if (savingsPct < 10f) {
                ineffectiveCompressionCount++
            } else {
                ineffectiveCompressionCount = 0
            }

            RuntimeLogger.i(TAG, "Compression #${compressionCount}: $originalTokenCount -> $compressedTokenCount tokens (${savingsPct.toInt()}% saved)")

            CompressionResult(
                compressedMessages = compressedMessages,
                summary = summary,
                originalTokenCount = originalTokenCount,
                compressedTokenCount = compressedTokenCount,
                savingsPct = savingsPct
            )
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Compression failed: ${e.message}")
            lastCompressionError = e.message
            summaryFailureCooldownUntil = System.currentTimeMillis() + SUMMARY_FAILURE_COOLDOWN_MS

            CompressionResult(
                compressedMessages = messages,
                summary = previousSummary ?: "",
                originalTokenCount = originalTokenCount,
                compressedTokenCount = originalTokenCount,
                savingsPct = 0f
            )
        }
    }

    /**
     * 生成结构化摘�?- 学习�?Hermes 的摘要模�?
     * 包含：已解决问题、待解决问题、关键上下文、剩余工�?
     */
    private fun generateStructuredSummary(
        headMessages: List<LlmMessage>,
        middleMessages: List<LlmMessage>,
        tailMessages: List<LlmMessage>,
        previousSummary: String?,
        focusTopic: String?
    ): String {
        val userMessages = middleMessages.filterIsInstance<LlmMessage.User>()
        val assistantMessages = middleMessages.filterIsInstance<LlmMessage.Assistant>()
        val toolCalls = middleMessages.filterIsInstance<LlmMessage.ToolCall>()
        val toolResults = middleMessages.filterIsInstance<LlmMessage.ToolResult>()

        val resolvedItems = mutableListOf<String>()
        val pendingItems = mutableListOf<String>()
        val keyContext = mutableListOf<String>()

        userMessages.forEach { msg ->
            val content = msg.content.take(200)
            if (content.contains("?") || content.contains("�?) || content.contains("怎么") || content.contains("如何")) {
                pendingItems.add("- 用户询问�?content")
            } else {
                resolvedItems.add("- 用户要求�?content")
            }
        }

        assistantMessages.forEach { msg ->
            val content = msg.content.take(200)
            if (content.isNotEmpty()) {
                keyContext.add("- 助手回复�?content")
            }
        }

        toolCalls.groupBy { it.name }.forEach { (toolName, calls) ->
            keyContext.add("- 调用工具 $toolName ${calls.size} �?)
        }

        val completedTools = toolResults.filter { result ->
            !result.result.contains("Error", ignoreCase = true) &&
            !result.result.contains("失败", ignoreCase = true)
        }
        val failedTools = toolResults.filter { result ->
            result.result.contains("Error", ignoreCase = true) ||
            result.result.contains("失败", ignoreCase = true)
        }

        if (completedTools.isNotEmpty()) {
            resolvedItems.add("- 成功执行 ${completedTools.size} 个工具调�?)
        }
        if (failedTools.isNotEmpty()) {
            pendingItems.add("- ${failedTools.size} 个工具调用失败，需要重�?)
        }

        val summary = buildString {
            appendLine("[CONTEXT COMPACTION �?REFERENCE ONLY]")
            appendLine("早期对话已压缩为以下摘要。这是背景参考，不是活跃指令�?)
            appendLine("不要回答摘要中提到的问题，它们已被处理�?)
            appendLine("你的当前任务�?'## 活跃任务' 部分 - 从那里继续�?)
            appendLine("仅响应该摘要之后出现的最新用户消息�?)
            appendLine()

            if (previousSummary != null && previousSummary!!.isNotEmpty()) {
                appendLine("## 之前摘要的更�?)
                appendLine(previousSummary)
                appendLine()
            }

            appendLine("## 已解�?已完�?)
            if (resolvedItems.isEmpty()) {
                appendLine("- �?)
            } else {
                resolvedItems.take(10).forEach { appendLine(it) }
            }
            appendLine()

            appendLine("## 待解�?进行�?)
            if (pendingItems.isEmpty()) {
                appendLine("- �?)
            } else {
                pendingItems.take(10).forEach { appendLine(it) }
            }
            appendLine()

            appendLine("## 关键上下�?)
            if (keyContext.isEmpty()) {
                appendLine("- �?)
            } else {
                keyContext.take(15).forEach { appendLine(it) }
            }
            appendLine()

            appendLine("## 活跃任务")
            if (pendingItems.isNotEmpty()) {
                appendLine("继续处理待解决的项目�?)
            } else {
                appendLine("等待用户的新指令�?)
            }
        }

        return summary.take(maxSummaryChars)
    }

    private fun buildSummaryPrefix(summary: String): String {
        return buildString {
            appendLine("=== 之前对话摘要 ===")
            appendLine(summary)
            appendLine()
            appendLine("=== 摘要结束 - 以下是最新对�?===")
        }
    }

    fun reset() {
        previousSummary = null
        compressionCount = 0
        ineffectiveCompressionCount = 0
        lastCompressionSavingsPct = 100f
        summaryFailureCooldownUntil = 0L
        lastCompressionError = null
    }

    fun getStats(): Map<String, Any> {
        return mapOf(
            "compressionCount" to compressionCount,
            "previousSummaryLength" to (previousSummary?.length ?: 0),
            "ineffectiveCompressionCount" to ineffectiveCompressionCount,
            "contextLength" to contextLength,
            "thresholdTokens" to thresholdTokens,
            "tailTokenBudget" to tailTokenBudget
        )
    }
}
