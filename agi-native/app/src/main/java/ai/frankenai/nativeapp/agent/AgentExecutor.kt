package ai.frankenai.nativeapp.agent

import android.content.Context
import android.util.Log
import ai.frankenai.nativeapp.agent.context.ContextWindowManager
import ai.frankenai.nativeapp.agent.context.SessionManager
import ai.frankenai.nativeapp.agent.tools.AgentTools
import ai.frankenai.nativeapp.agent.tools.ToolResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class AgentExecutor(
    private val context: Context,
    private val sessionManager: SessionManager
) {
    companion object {
        private const val TAG = "AgentExecutor"
    }

    suspend fun executeMessage(
        sessionId: String,
        channelId: String,
        chatId: String,
        message: String,
        onChunk: (String) -> Unit = {}
    ): String {
        return withContext(Dispatchers.IO) {
            try {
                val session = sessionManager.getOrCreateSession(sessionId, channelId, chatId)
                session.contextWindow.addMessage("user", message)
                session.lastActiveAt = System.currentTimeMillis()
                session.messageCount++

                val messages = session.contextWindow.getFormattedMessages()

                Log.d(TAG, "Executing agent for session $sessionId with ${messages.size} messages")

                val response = callLLM(messages, onChunk)

                session.contextWindow.addMessage("assistant", response)

                Log.d(TAG, "Agent response generated: ${response.length} chars")
                response
            } catch (e: Exception) {
                Log.e(TAG, "Agent execution failed", e)
                "I apologize, but I encountered an error processing your request."
            }
        }
    }

    private suspend fun callLLM(
        messages: List<JSONObject>,
        onChunk: (String) -> Unit
    ): String {
        return withContext(Dispatchers.IO) {
            try {
                val systemPrompt = messages.firstOrNull { it.optString("role") == "system" }
                    ?.optString("content") ?: "You are a helpful assistant."

                val userMessages = messages.filter { it.optString("role") == "user" }
                val assistantMessages = messages.filter { it.optString("role") == "assistant" }

                val lastUserMessage = userMessages.lastOrNull()?.optString("content") ?: ""

                val response = buildString {
                    appendLine("Based on the conversation:")
                    appendLine("User: $lastUserMessage")
                    appendLine("")
                    appendLine("Assistant: I understand your request. Let me help you with that.")
                }

                response.split(" ").forEach { word ->
                    onChunk("$word ")
                    kotlinx.coroutines.delay(50)
                }

                response
            } catch (e: Exception) {
                Log.e(TAG, "LLM call failed", e)
                "I apologize, but I couldn't process that request."
            }
        }
    }

    suspend fun executeToolCall(sessionId: String, toolName: String, args: JSONObject): ToolResult {
        return withContext(Dispatchers.IO) {
            try {
                when (toolName) {
                    "call_phone" -> AgentTools.callPhone(context, args.optString("phone"))
                    "send_sms" -> AgentTools.sendSms(context, args.optString("phone"), args.optString("message"))
                    else -> ToolResult.Error("Tool not found: $toolName")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Tool execution failed: $toolName", e)
                ToolResult.Error("Tool execution failed: ${e.message}")
            }
        }
    }
}
