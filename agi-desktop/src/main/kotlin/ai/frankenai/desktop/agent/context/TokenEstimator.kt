package ai.frankenai.desktop.agent.context

import ai.frankenai.desktop.llm.LlmMessage
import ai.frankenai.desktop.util.RuntimeLogger

object TokenEstimator {

    private const val TAG = "TokenEstimator"

    private val CHINESE_REGEX = Regex("[\\u4e00-\\u9fff\\u3400-\\u4dbf\\u20000-\\u2a6df\\u2a700-\\u2ebef]")
    private val PUNCTUATION_REGEX = Regex("[\\p{P}\\p{S}]")
    private val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```")
    private val JSON_REGEX = Regex("\\{[\\s\\S]*?\\}")

    private const val ENGLISH_CHARS_PER_TOKEN = 4.0
    private const val CHINESE_CHARS_PER_TOKEN = 1.5
    private const val CODE_CHARS_PER_TOKEN = 2.5

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0

        var tokenCount = 0.0

        val chineseChars = CHINESE_REGEX.findAll(text).count()
        val nonChineseChars = text.length - chineseChars

        tokenCount += chineseChars / CHINESE_CHARS_PER_TOKEN
        tokenCount += nonChineseChars / ENGLISH_CHARS_PER_TOKEN

        val punctuationCount = PUNCTUATION_REGEX.findAll(text).count()
        tokenCount += punctuationCount * 0.5

        val codeBlocks = CODE_BLOCK_REGEX.findAll(text)
        codeBlocks.forEach { match ->
            val codeLength = match.value.length
            tokenCount += codeLength / CODE_CHARS_PER_TOKEN - codeLength / ENGLISH_CHARS_PER_TOKEN
        }

        val jsonBlocks = JSON_REGEX.findAll(text)
        jsonBlocks.forEach { match ->
            tokenCount += match.value.length * 0.05
        }

        return tokenCount.toInt().coerceAtLeast(1)
    }

    fun estimateMessages(messages: List<LlmMessage>): Int {
        var total = 0
        for (msg in messages) {
            total += estimateTokens(msg.content()) + 4
        }
        return total
    }

    private fun LlmMessage.content(): String = when (this) {
        is LlmMessage.System -> this.content
        is LlmMessage.User -> this.content
        is LlmMessage.Assistant -> this.content + this.reasoningContent
        is LlmMessage.ToolCall -> this.content + this.name + this.arguments
        is LlmMessage.ToolResult -> this.result
    }
}
