package ai.frankenai.nativeapp.hooks

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class Hook(
    val id: String,
    val event: String,
    val script: String,
    val enabled: Boolean = true,
    var lastExecuted: Long? = null,
    var lastStatus: String? = null
)

class HookManager {
    companion object {
        private const val TAG = "HookManager"
        private const val HOOKS_DIR = "gateway_hooks"
    }

    private val hooks = ConcurrentHashMap<String, Hook>()

    fun loadHooks(context: Context) {
        val hooksDir = File(context.filesDir, HOOKS_DIR)
        if (!hooksDir.exists()) {
            createDefaultHooks(context)
            return
        }

        hooksDir.listFiles()?.forEach { hookFile ->
            if (hookFile.name.endsWith(".json")) {
                try {
                    val content = hookFile.readText()
                    val json = JSONObject(content)
                    val hook = parseHook(json)
                    hooks[hook.id] = hook
                    Log.d(TAG, "Loaded hook: ${hook.id}")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load hook: ${hookFile.name}", e)
                }
            }
        }

        Log.i(TAG, "Loaded ${hooks.size} hooks")
    }

    private fun createDefaultHooks(context: Context) {
        val hooksDir = File(context.filesDir, HOOKS_DIR)
        hooksDir.mkdirs()

        val defaultHooks = listOf(
            Hook(
                id = "on-message-received",
                event = "message.received",
                script = "echo 'Message received'"
            ),
            Hook(
                id = "on-message-sent",
                event = "message.sent",
                script = "echo 'Message sent'"
            ),
            Hook(
                id = "on-session-start",
                event = "session.start",
                script = "echo 'Session started'"
            ),
            Hook(
                id = "on-session-end",
                event = "session.end",
                script = "echo 'Session ended'"
            )
        )

        defaultHooks.forEach { hook ->
            saveHook(context, hook)
            hooks[hook.id] = hook
        }

        Log.i(TAG, "Created ${defaultHooks.size} default hooks")
    }

    private fun parseHook(json: JSONObject): Hook {
        return Hook(
            id = json.optString("id"),
            event = json.optString("event"),
            script = json.optString("script"),
            enabled = json.optBoolean("enabled", true),
            lastExecuted = if (json.has("lastExecuted")) json.getLong("lastExecuted") else null,
            lastStatus = if (json.has("lastStatus")) json.getString("lastStatus") else null
        )
    }

    private fun saveHook(context: Context, hook: Hook) {
        val hooksDir = File(context.filesDir, HOOKS_DIR)
        hooksDir.mkdirs()

        val json = JSONObject().apply {
            put("id", hook.id)
            put("event", hook.event)
            put("script", hook.script)
            put("enabled", hook.enabled)
            hook.lastExecuted?.let { put("lastExecuted", it) }
            hook.lastStatus?.let { put("lastStatus", it) }
        }

        val hookFile = File(hooksDir, "${hook.id}.json")
        hookFile.writeText(json.toString(2))
    }

    fun getHook(id: String): Hook? = hooks[id]

    fun listHooks(): List<Hook> = hooks.values.toList()

    fun listHooksByEvent(event: String): List<Hook> {
        return hooks.values.filter { it.event == event && it.enabled }
    }

    fun addHook(context: Context, hook: Hook) {
        hooks[hook.id] = hook
        saveHook(context, hook)
        Log.d(TAG, "Added hook: ${hook.id}")
    }

    fun removeHook(context: Context, id: String) {
        hooks.remove(id)
        val hookFile = File(context.filesDir, "$HOOKS_DIR/$id.json")
        if (hookFile.exists()) {
            hookFile.delete()
        }
        Log.d(TAG, "Removed hook: $id")
    }

    suspend fun executeHooks(context: Context, event: String, data: JSONObject) {
        val eventHooks = listHooksByEvent(event)

        eventHooks.forEach { hook ->
            try {
                Log.d(TAG, "Executing hook: ${hook.id}")
                val process = Runtime.getRuntime().exec(hook.script)
                process.waitFor()

                hooks[hook.id] = hook.copy(
                    lastExecuted = System.currentTimeMillis(),
                    lastStatus = if (process.exitValue() == 0) "success" else "failed"
                )

                saveHook(context, hook)
            } catch (e: Exception) {
                Log.e(TAG, "Hook execution failed: ${hook.id}", e)
                hooks[hook.id] = hook.copy(
                    lastExecuted = System.currentTimeMillis(),
                    lastStatus = "error: ${e.message}"
                )
            }
        }
    }
}
