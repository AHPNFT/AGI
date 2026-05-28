package ai.frankenai.nativeapp.agent.context

import ai.frankenai.nativeapp.llm.LlmMessage
import ai.frankenai.nativeapp.util.RuntimeLogger

/**
 * 精确 Token 估算�?- 学习�?OpenClaw 的精�?token 计数
 * 
 * 使用改进的估算算法，比简单的字符/4 更准确：
 * - 考虑中英文混合（中文�?1.5-2 token/字，英文�?0.25 token/字符�?
 * - 考虑标点符号、空格、换�?
 * - 考虑工具调用�?JSON 结构开销
 */
object TokenEstimator {

    private const val TAG = "TokenEstimator"

    // 基础估算常量
    private const val ENGLISH_CHARS_PER_TOKEN = 4.0
    private const val CHINESE_CHARS_PER_TOKEN = 1.5
    private const val CODE_CHARS_PER_TOKEN = 2.5
    private const val JSON_OVERHEAD_PER_TOKEN = 6.0

    // 常见 token 模式
    private val CHINESE_REGEX = Regex("[\\u4e00-\\u9fff\\u3400-\\u4dbf\\u20000-\\u2a6df\\u2a700-\\u2ebef]")
    private val PUNCTUATION_REGEX = Regex("[\\p{P}\\p{S}]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```")
    private val JSON_REGEX = Regex("\\{[\\s\\S]*?\\}")

    /**
     * 估算单个字符串的 token �?
     */
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0

        var tokenCount = 0.0

        // 分离中英�?
        val chineseChars = CHINESE_REGEX.findAll(text).count()
        val nonChineseChars = text.length - chineseChars

        // 中文部分
        tokenCount += chineseChars / CHINESE_CHARS_PER_TOKEN

        // 非中文部分（英文、数字、标点等�?
        tokenCount += nonChineseChars / ENGLISH_CHARS_PER_TOKEN

        // 标点符号额外开销（每个标点约 0.5 token�?
        val punctuationCount = PUNCTUATION_REGEX.findAll(text).count()
        tokenCount += punctuationCount * 0.5

        // 代码块额外开销（代码通常更�?token�?
        val codeBlocks = CODE_BLOCK_REGEX.findAll(text)
        codeBlocks.forEach { match ->
            val codeLength = match.value.length
            tokenCount += codeLength / CODE_CHARS_PER_TOKEN - codeLength / ENGLISH_CHARS_PER_TOKEN
        }

        // JSON 结构额外开销
        val jsonBlocks = JSON_REGEX.findAll(text)
        jsonBlocks.forEach { match ->
            val jsonLength = match.value.length
            tokenCount += jsonLength / JSON_OVERHEAD_PER_TOKEN
        }

        // 换行符额外开销
        val newlineCount = text.count { it == '\n' }
        tokenCount += newlineCount * 0.5

        // 确保至少 1 token
        return tokenCount.toInt().coerceAtLeast(1)
    }

    /**
     * 估算消息列表的�?token �?
     */
    fun estimateMessageTokens(messages: List<LlmMessage>): Int {
        return messages.sumOf { msg ->
            when (msg) {
                is LlmMessage.System -> estimateTokens(msg.content)
                is LlmMessage.User -> estimateTokens(msg.content)
                is LlmMessage.Assistant -> {
                    var tokens = estimateTokens(msg.content)
                    // 如果有工具调用，加上工具调用�?token
                    tokens
                }
                is LlmMessage.ToolCall -> {
                    var tokens = estimateTokens(msg.name)
                    tokens += estimateTokens(msg.arguments.toString())
                    tokens += 10 // 工具调用结构开销
                    tokens
                }
                is LlmMessage.ToolResult -> {
                    estimateTokens(msg.result) + 5 // 工具结果结构开销
                }
            }
        }
    }

    /**
     * 估算系统提示�?token �?
     */
    fun estimateSystemPromptTokens(systemPrompt: String): Int {
        return estimateTokens(systemPrompt)
    }

    /**
     * 估算工具定义�?token 数（用于工具 schema 注入�?
     */
    fun estimateToolSchemaTokens(toolName: String, toolDescription: String, parameters: Map<String, Any>): Int {
        var tokens = estimateTokens(toolName)
        tokens += estimateTokens(toolDescription)
        parameters.forEach { (key, value) ->
            tokens += estimateTokens(key)
            tokens += estimateTokens(value.toString())
        }
        tokens += 20 // JSON schema 结构开销
        return tokens
    }

    /**
     * 估算上下文窗口占用百分比
     */
    fun estimateContextUsagePercent(
        usedTokens: Int,
        totalContextTokens: Int
    ): Float {
        if (totalContextTokens == 0) return 0f
        return (usedTokens.toFloat() / totalContextTokens * 100f).coerceIn(0f, 100f)
    }

    /**
     * 获取上下文窗口状态报�?
     */
    fun getContextStatusReport(
        systemPromptTokens: Int,
        conversationTokens: Int,
        toolSchemaTokens: Int,
        memoryTokens: Int,
        totalContextTokens: Int
    ): String {
        val totalUsed = systemPromptTokens + conversationTokens + toolSchemaTokens + memoryTokens
        val remaining = totalContextTokens - totalUsed
        val usagePercent = estimateContextUsagePercent(totalUsed, totalContextTokens)

        return buildString {
            appendLine("=== 上下文窗口状�?===")
            appendLine("总容�? $totalContextTokens tokens")
            appendLine("已使�? $totalUsed tokens (${usagePercent.toInt()}%)")
            appendLine("剩余: $remaining tokens")
            appendLine()
            appendLine("系统提示: $systemPromptTokens tokens")
            appendLine("对话历史: $conversationTokens tokens")
            appendLine("工具定义: $toolSchemaTokens tokens")
            appendLine("记忆上下�? $memoryTokens tokens")
        }
    }

    /**
     * 估算压缩后的 token �?
     */
    fun estimateCompressedTokens(
        originalTokens: Int,
        compressionRatio: Float = 0.5f
    ): Int {
        return (originalTokens * compressionRatio).toInt()
    }

    /**
     * 计算安全上下文限制（保留 25% 余量�?
     */
    fun getSafeContextLimit(totalContextTokens: Int): Int {
        return (totalContextTokens * 0.75).toInt()
    }
}
