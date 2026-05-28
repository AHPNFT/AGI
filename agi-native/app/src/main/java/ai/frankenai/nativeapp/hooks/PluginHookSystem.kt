package ai.frankenai.nativeapp.hooks

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 增强版插件生命周期钩子系�?�?学习 Hermes �?10+ 钩子
 * 
 * 功能�?
 * 1. 15+ 生命周期钩子
 * 2. 同步/异步钩子
 * 3. 钩子优先�?
 * 4. 钩子链式调用
 * 5. 钩子拦截与改�?
 */
object PluginHookSystem {
    private const val TAG = "PluginHookSystem"
    private const val HOOKS_DIR = "gateway_hooks"

    // 所有支持的钩子类型
    object HookTypes {
        const val PRE_TOOL_CALL = "pre_tool_call"
        const val POST_TOOL_CALL = "post_tool_call"
        const val PRE_LLM_CALL = "pre_llm_call"
        const val POST_LLM_CALL = "post_llm_call"
        const val PRE_API_REQUEST = "pre_api_request"
        const val POST_API_REQUEST = "post_api_request"
        const val ON_SESSION_START = "on_session_start"
        const val ON_SESSION_END = "on_session_end"
        const val ON_SESSION_RESET = "on_session_reset"
        const val ON_MESSAGE_RECEIVED = "on_message_received"
        const val ON_MESSAGE_SENT = "on_message_sent"
        const val TRANSFORM_TERMINAL_OUTPUT = "transform_terminal_output"
        const val TRANSFORM_TOOL_RESULT = "transform_tool_result"
        const val SUBAGENT_STOP = "subagent_stop"
        const val ON_MEMORY_WRITE = "on_memory_write"
    }

    // 钩子回调
    interface HookCallback {
        suspend fun execute(context: HookContext): HookResult
    }

    // 钩子上下�?
    data class HookContext(
        val hookType: String,
        val sessionId: String = "",
        val data: MutableMap<String, Any> = mutableMapOf(),
        val timestamp: Long = System.currentTimeMillis()
    )

    // 钩子结果
    sealed class HookResult {
        object Continue : HookResult()
        data class Skip(val reason: String) : HookResult()
        data class Rewrite(val newData: Map<String, Any>) : HookResult()
        data class Error(val message: String) : HookResult()
    }

    // 注册的钩�?
    data class RegisteredHook(
        val id: String,
        val hookType: String,
        val callback: HookCallback,
        val priority: Int = 0,
        val enabled: Boolean = true
    )

    // 钩子注册�?
    private val hooks = ConcurrentHashMap<String, CopyOnWriteArrayList<RegisteredHook>>()

    /**
     * 注册钩子
     */
    fun registerHook(
        id: String,
        hookType: String,
        callback: HookCallback,
        priority: Int = 0
    ) {
        val hook = RegisteredHook(id, hookType, callback, priority)
        hooks.getOrPut(hookType) { CopyOnWriteArrayList() }.add(hook)
        
        // 按优先级排序
        hooks[hookType]?.sortWith(compareBy { -it.priority })
        
        Log.d(TAG, "Registered hook: $id ($hookType, priority=$priority)")
    }

    /**
     * 注销钩子
     */
    fun unregisterHook(id: String, hookType: String? = null) {
        if (hookType != null) {
            hooks[hookType]?.removeIf { it.id == id }
        } else {
            hooks.values.forEach { it.removeIf { h -> h.id == id } }
        }
        Log.d(TAG, "Unregistered hook: $id")
    }

    /**
     * 执行钩子�?
     */
    suspend fun invokeHook(
        hookType: String,
        context: HookContext
    ): HookResult {
        val typeHooks = hooks[hookType] ?: return HookResult.Continue
        
        for (hook in typeHooks) {
            if (!hook.enabled) continue

            try {
                val result = hook.callback.execute(context)
                when (result) {
                    is HookResult.Continue -> continue
                    is HookResult.Skip -> {
                        Log.d(TAG, "Hook ${hook.id} skipped: ${result.reason}")
                        return result
                    }
                    is HookResult.Rewrite -> {
                        context.data.putAll(result.newData)
                        Log.d(TAG, "Hook ${hook.id} rewrote data")
                    }
                    is HookResult.Error -> {
                        Log.w(TAG, "Hook ${hook.id} error: ${result.message}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Hook ${hook.id} exception", e)
            }
        }

        return HookResult.Continue
    }

    /**
     * 便捷方法：执行工具调用前钩子
     */
    suspend fun onPreToolCall(
        sessionId: String,
        toolName: String,
        toolArgs: Map<String, Any>
    ): HookResult {
        val context = HookContext(
            hookType = HookTypes.PRE_TOOL_CALL,
            sessionId = sessionId,
            data = mutableMapOf(
                "tool_name" to toolName,
                "tool_args" to toolArgs
            )
        )
        return invokeHook(HookTypes.PRE_TOOL_CALL, context)
    }

    /**
     * 便捷方法：执行工具调用后钩子
     */
    suspend fun onPostToolCall(
        sessionId: String,
        toolName: String,
        toolResult: String,
        success: Boolean
    ): HookResult {
        val context = HookContext(
            hookType = HookTypes.POST_TOOL_CALL,
            sessionId = sessionId,
            data = mutableMapOf(
                "tool_name" to toolName,
                "tool_result" to toolResult,
                "success" to success
            )
        )
        return invokeHook(HookTypes.POST_TOOL_CALL, context)
    }

    /**
     * 便捷方法：LLM 调用前钩�?
     */
    suspend fun onPreLlmCall(
        sessionId: String,
        messages: List<Map<String, String>>
    ): HookResult {
        val context = HookContext(
            hookType = HookTypes.PRE_LLM_CALL,
            sessionId = sessionId,
            data = mutableMapOf(
                "messages" to messages
            )
        )
        return invokeHook(HookTypes.PRE_LLM_CALL, context)
    }

    /**
     * 便捷方法：LLM 调用后钩�?
     */
    suspend fun onPostLlmCall(
        sessionId: String,
        response: String,
        tokenUsage: Int
    ): HookResult {
        val context = HookContext(
            hookType = HookTypes.POST_LLM_CALL,
            sessionId = sessionId,
            data = mutableMapOf(
                "response" to response,
                "token_usage" to tokenUsage
            )
        )
        return invokeHook(HookTypes.POST_LLM_CALL, context)
    }

    /**
     * 便捷方法：会话开始钩�?
     */
    suspend fun onSessionStart(sessionId: String, platform: String) {
        val context = HookContext(
            hookType = HookTypes.ON_SESSION_START,
            sessionId = sessionId,
            data = mutableMapOf("platform" to platform)
        )
        invokeHook(HookTypes.ON_SESSION_START, context)
    }

    /**
     * 便捷方法：会话结束钩�?
     */
    suspend fun onSessionEnd(sessionId: String, messageCount: Int) {
        val context = HookContext(
            hookType = HookTypes.ON_SESSION_END,
            sessionId = sessionId,
            data = mutableMapOf("message_count" to messageCount)
        )
        invokeHook(HookTypes.ON_SESSION_END, context)
    }

    /**
     * 便捷方法：消息接收钩�?
     */
    suspend fun onMessageReceived(
        sessionId: String,
        channel: String,
        content: String
    ): HookResult {
        val context = HookContext(
            hookType = HookTypes.ON_MESSAGE_RECEIVED,
            sessionId = sessionId,
            data = mutableMapOf(
                "channel" to channel,
                "content" to content
            )
        )
        return invokeHook(HookTypes.ON_MESSAGE_RECEIVED, context)
    }

    /**
     * 便捷方法：消息发送钩�?
     */
    suspend fun onMessageSent(
        sessionId: String,
        channel: String,
        content: String
    ): HookResult {
        val context = HookContext(
            hookType = HookTypes.ON_MESSAGE_SENT,
            sessionId = sessionId,
            data = mutableMapOf(
                "channel" to channel,
                "content" to content
            )
        )
        return invokeHook(HookTypes.ON_MESSAGE_SENT, context)
    }

    /**
     * 获取钩子统计
     */
    fun getHookStats(): Map<String, Int> {
        return hooks.mapValues { it.value.size }
    }

    /**
     * 列出所有注册的钩子
     */
    fun listAllHooks(): List<RegisteredHook> {
        return hooks.values.flatten()
    }
}
