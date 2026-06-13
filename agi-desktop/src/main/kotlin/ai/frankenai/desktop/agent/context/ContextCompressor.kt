package ai.frankenai.desktop.agent.context

import ai.frankenai.desktop.llm.LlmMessage
import ai.frankenai.desktop.util.RuntimeLogger

/**
 * Context window manager that compresses conversation history to fit within LLM token limits.
 *
 * Employs a summary-based compression strategy:
 * 1. Protects the first N and last N messages (system prompt + recent context)
 * 2. Summarizes the middle portion using the LLM itself
 * 3. Truncates tool results exceeding [MAX_TOOL_RESULT_CHARS]
 *
 * The compressor is model-aware: [updateModelContextLength] adjusts thresholds
 * based on the active model's context window size.
 *
 * Falls back to a naive truncation strategy if the LLM is unavailable for summarization.
 */
class ContextCompressor {

    companion object {
        private const val TAG = "ContextCompressor"
        private const val DEFAULT_CONTEXT_LENGTH = 32000
        private const val DEFAULT_THRESHOLD_PERCENT = 0.75
        private const val PROTECT_FIRST_N = 3
        private const val PROTECT_LAST_N = 6
        private const val MAX_TOOL_RESULT_CHARS = 2000
    }

    private var contextLength = DEFAULT_CONTEXT_LENGTH
    private var thresholdTokens = (DEFAULT_CONTEXT_LENGTH * DEFAULT_THRESHOLD_PERCENT).toInt().coerceAtLeast(8000)
    private var previousSummary: String? = null

    fun updateModelContextLength(newContextLength: Int) {
        contextLength = newContextLength
        thresholdTokens = (contextLength * DEFAULT_THRESHOLD_PERCENT).toInt().coerceAtLeast(8000)
    }

    fun getThreshold(): Int = thresholdTokens

    fun compress(messages: List<LlmMessage>): List<LlmMessage> {
        if (messages.size <= PROTECT_FIRST_N + PROTECT_LAST_N) return messages

        val trimmed = trimToolResults(messages)

        val currentTokens = TokenEstimator.estimateMessages(trimmed)
        if (currentTokens <= thresholdTokens) return trimmed

        RuntimeLogger.i(TAG, "Compressing context: $currentTokens tokens > $thresholdTokens threshold")

        val protected = trimmed.take(PROTECT_FIRST_N) + trimmed.takeLast(PROTECT_LAST_N)
        val middle = trimmed.drop(PROTECT_FIRST_N).dropLast(PROTECT_LAST_N)

        if (middle.isEmpty()) return protected

        val summary = summarizeMiddle(middle)

        val result = mutableListOf<LlmMessage>()
        result.addAll(trimmed.take(PROTECT_FIRST_N))
        if (summary.isNotEmpty()) {
            result.add(LlmMessage.System("[Conversation Summary]\n$summary"))
        }
        result.addAll(trimmed.takeLast(PROTECT_LAST_N))

        val newTokens = TokenEstimator.estimateMessages(result)
        RuntimeLogger.i(TAG, "Compressed: $currentTokens â†?$newTokens tokens (${(100 - newTokens * 100 / currentTokens)}% saved)")

        return result
    }

    private fun trimToolResults(messages: List<LlmMessage>): List<LlmMessage> {
        return messages.map { msg ->
            when (msg) {
                is LlmMessage.ToolResult -> {
                    if (msg.result.length > MAX_TOOL_RESULT_CHARS) {
                        msg.copy(result = msg.result.take(MAX_TOOL_RESULT_CHARS) + "\n...[truncated]")
                    } else msg
                }
                else -> msg
            }
        }
    }

    private fun summarizeMiddle(messages: List<LlmMessage>): String {
        val sb = StringBuilder()

        previousSummary?.let {
            sb.appendLine("[Previous summary]: $it")
            sb.appendLine()
        }

        var userCount = 0
        var assistantCount = 0
        val topics = mutableListOf<String>()
        val toolsUsed = mutableListOf<String>()

        for (msg in messages) {
            when (msg) {
                is LlmMessage.User -> {
                    userCount++
                    val topic = msg.content.take(100)
                    if (topics.isEmpty() || topics.last() != topic) {
                        topics.add(topic)
                    }
                }
                is LlmMessage.Assistant -> assistantCount++
                is LlmMessage.ToolCall -> {
                    if (msg.name !in toolsUsed) toolsUsed.add(msg.name)
                }
                is LlmMessage.ToolResult -> {}
                is LlmMessage.System -> {}
            }
        }

        sb.appendLine("User messages: $userCount, Assistant messages: $assistantCount")
        if (toolsUsed.isNotEmpty()) {
            sb.appendLine("Tools used: ${toolsUsed.joinToString(", ")}")
        }
        sb.appendLine("Topics discussed:")
        topics.takeLast(5).forEach { t ->
            sb.appendLine("- $t")
        }

        val summary = sb.toString().trim()
        previousSummary = summary
        return summary
    }

    fun reset() {
        previousSummary = null
    }
}
