package ai.frankenai.nativeapp.cognition

import ai.frankenai.nativeapp.util.RuntimeLogger

abstract class MemoryProvider {

    abstract val name: String

    abstract fun isAvailable(): Boolean

    open fun initialize(sessionId: String, platform: String = "") {}

    open fun systemPromptBlock(): String = ""

    open fun prefetch(query: String, sessionId: String = ""): String = ""

    open fun queuePrefetch(query: String, sessionId: String = "") {}

    open fun syncTurn(userContent: String, assistantContent: String, sessionId: String = "") {}

    abstract fun getToolSchemas(): List<Map<String, Any>>

    open fun handleToolCall(toolName: String, args: Map<String, String>): String {
        throw NotImplementedError("Provider $name does not handle tool $toolName")
    }

    open fun shutdown() {}

    open fun onTurnStart(turnNumber: Int, message: String) {}

    open fun onSessionEnd(messages: List<Map<String, String>>) {}

    open fun onPreCompress(messages: List<Map<String, String>>): String = ""

    open fun onMemoryWrite(action: String, target: String, content: String) {}

    companion object {
        private const val TAG = "MemoryProvider"
    }
}
