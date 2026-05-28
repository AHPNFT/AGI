package ai.frankenai.nativeapp.agent.context

import android.util.Log
import org.json.JSONObject
import java.util.LinkedList
import java.util.concurrent.atomic.AtomicInteger

class ContextWindowManager(
    private val maxTokens: Int = 4096,
    private val compactionThreshold: Float = 0.8f
) {
    companion object {
        private const val TAG = "ContextWindow"
        private const val SAFETY_MARGIN = 1.2f
    }

    private val messages = LinkedList<ContextMessage>()
    private val tokenCounter = AtomicInteger(0)
    private var summary: String? = null

    data class ContextMessage(
        val role: String,
        val content: String,
        val tokenCount: Int,
        val timestamp: Long = System.currentTimeMillis(),
        val isToolCall: Boolean = false,
        val toolCallId: String? = null
    )

    fun addMessage(role: String, content: String, isToolCall: Boolean = false, toolCallId: String? = null) {
        val tokenCount = estimateTokens(content)
        val message = ContextMessage(role, content, tokenCount, isToolCall = isToolCall, toolCallId = toolCallId)
        messages.add(message)
        tokenCounter.addAndGet(tokenCount)

        if (shouldCompact()) {
            compact()
        }
    }

    fun getMessages(): List<ContextMessage> {
        return messages.toList()
    }

    fun getFormattedMessages(): List<JSONObject> {
        val result = mutableListOf<JSONObject>()

        summary?.let {
            result.add(JSONObject().apply {
                put("role", "system")
                put("content", "Previous conversation summary:\n$it")
            })
        }

        messages.forEach { msg ->
            result.add(JSONObject().apply {
                put("role", msg.role)
                put("content", msg.content)
                if (msg.isToolCall) {
                    put("tool_call_id", msg.toolCallId)
                }
            })
        }

        return result
    }

    fun getTokenCount(): Int = tokenCounter.get()

    fun getMessageCount(): Int = messages.size

    fun clear() {
        messages.clear()
        tokenCounter.set(0)
        summary = null
    }

    private fun shouldCompact(): Boolean {
        val effectiveMax = (maxTokens / SAFETY_MARGIN).toInt()
        return tokenCounter.get() > effectiveMax * compactionThreshold
    }

    private fun compact() {
        if (messages.size < 4) return

        val effectiveMax = (maxTokens / SAFETY_MARGIN).toInt()
        val targetTokens = (effectiveMax * 0.5).toInt()

        val systemMessages = messages.filter { it.role == "system" }.toList()
        val recentMessages = messages.filter { it.role != "system" }.takeLast(4)

        val oldMessages = messages.filter { it.role != "system" }.dropLast(4)

        if (oldMessages.isNotEmpty()) {
            val summaryText = generateSummary(oldMessages)
            this.summary = summaryText
            Log.d(TAG, "Compacted ${oldMessages.size} messages into summary")
        }

        messages.clear()
        messages.addAll(systemMessages)
        summary?.let {
            messages.add(ContextMessage("system", "Previous conversation summary:\n$it", estimateTokens(it)))
        }
        messages.addAll(recentMessages)

        val newTokenCount = messages.sumOf { it.tokenCount }
        tokenCounter.set(newTokenCount)

        Log.d(TAG, "Context compacted: ${messages.size} messages, $newTokenCount tokens")
    }

    private fun generateSummary(messages: List<ContextMessage>): String {
        val userMessages = messages.filter { it.role == "user" }
        val assistantMessages = messages.filter { it.role == "assistant" }

        val summary = buildString {
            appendLine("Conversation Summary:")
            appendLine("- ${userMessages.size} user messages")
            appendLine("- ${assistantMessages.size} assistant responses")
            appendLine("- Key topics discussed: ${extractKeyTopics(messages)}")
        }

        return summary
    }

    private fun extractKeyTopics(messages: List<ContextMessage>): String {
        val content = messages.joinToString(" ") { it.content }
        val words = content.split("\\s+".toRegex())
            .filter { it.length > 4 }
            .groupBy { it }
            .mapValues { it.value.size }
            .toList()
            .sortedByDescending { it.second }
            .take(5)
            .joinToString(", ") { it.first }

        return words.ifEmpty { "general discussion" }
    }

    private fun estimateTokens(text: String): Int {
        return (text.length / 4.0).toInt()
    }
}
