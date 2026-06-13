package ai.frankenai.desktop.agent.gateway

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap

object WebhookHandler {
    private const val TAG = "WebhookHandler"
    private val json = Json { ignoreUnknownKeys = true }
    private val handlers = ConcurrentHashMap<String, (String, Map<String, String>) -> String>()

    fun registerHandler(path: String, handler: (String, Map<String, String>) -> String) {
        handlers[path] = handler
        RuntimeLogger.i(TAG, "Webhook handler registered: $path")
    }

    fun removeHandler(path: String) {
        handlers.remove(path)
    }

    fun handleWebhook(path: String, body: String, headers: Map<String, String> = emptyMap()): String {
        val handler = handlers[path]
        return if (handler != null) {
            try {
                handler(body, headers)
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Webhook handler error: $path - ${e.message}")
                buildJsonObject {
                    put("error", e.message ?: "Unknown error")
                    put("path", path)
                }.toString()
            }
        } else {
            buildJsonObject {
                put("error", "No handler for path: $path")
                put("availablePaths", handlers.keys.joinToString(","))
            }.toString()
        }
    }

    fun getRegisteredPaths(): List<String> = handlers.keys.toList()
}
