package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class WebhookDefinition(
    val id: String,
    val name: String,
    val path: String,
    val method: String = "POST",
    val targetSession: String,
    val targetChannel: String,
    val systemPrompt: String = "",
    val headers: Map<String, String> = emptyMap(),
    val secret: String? = null,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    var executionCount: Int = 0,
    var lastExecutedAt: Long = 0
)

data class WebhookExecution(
    val id: String,
    val webhookId: String,
    val timestamp: Long,
    val status: String,
    val requestPayload: String,
    val responsePayload: String,
    val durationMs: Long,
    val error: String? = null
)

class WebhookManager(
    private val context: Context,
    private val server: GatewayServer
) {
    companion object {
        private const val TAG = "WebhookManager"
        private const val WEBHOOKS_DIR = "gateway_webhooks"
    }

    private val webhooks = ConcurrentHashMap<String, WebhookDefinition>()
    private val executions = mutableListOf<WebhookExecution>()
    private val maxExecutions = 1000

    init {
        loadWebhooks()
    }

    fun addWebhook(config: JSONObject): WebhookDefinition {
        val webhook = WebhookDefinition(
            id = config.optString("id", UUID.randomUUID().toString()),
            name = config.optString("name", "webhook-${System.currentTimeMillis()}"),
            path = config.optString("path", "/webhook/${UUID.randomUUID().toString().take(8)}"),
            method = config.optString("method", "POST"),
            targetSession = config.optString("targetSession", "main"),
            targetChannel = config.optString("targetChannel", "webhook"),
            systemPrompt = config.optString("systemPrompt", ""),
            headers = parseHeaders(config.optJSONObject("headers")),
            secret = config.optString("secret").takeIf { it.isNotEmpty() },
            enabled = config.optBoolean("enabled", true)
        )

        webhooks[webhook.id] = webhook
        saveWebhook(webhook)

        Log.i(TAG, "Added webhook: ${webhook.name} (${webhook.path})")
        return webhook
    }

    fun removeWebhook(id: String): Boolean {
        val removed = webhooks.remove(id) != null
        if (removed) {
            deleteWebhookFile(id)
            Log.i(TAG, "Removed webhook: $id")
        }
        return removed
    }

    fun updateWebhook(id: String, config: JSONObject): WebhookDefinition? {
        val existing = webhooks[id] ?: return null
        val updated = existing.copy(
            name = config.optString("name", existing.name),
            path = config.optString("path", existing.path),
            method = config.optString("method", existing.method),
            targetSession = config.optString("targetSession", existing.targetSession),
            targetChannel = config.optString("targetChannel", existing.targetChannel),
            systemPrompt = config.optString("systemPrompt", existing.systemPrompt),
            headers = parseHeaders(config.optJSONObject("headers")),
            secret = config.optString("secret").takeIf { it.isNotEmpty() } ?: existing.secret,
            enabled = config.optBoolean("enabled", existing.enabled)
        )

        webhooks[id] = updated
        saveWebhook(updated)
        return updated
    }

    fun getWebhook(id: String): WebhookDefinition? = webhooks[id]

    fun getWebhookByPath(path: String): WebhookDefinition? {
        return webhooks.values.find { it.path == path && it.enabled }
    }

    fun listWebhooks(): JSONArray {
        return JSONArray().apply {
            webhooks.values.forEach { webhook ->
                put(webhook.toJson())
            }
        }
    }

    suspend fun executeWebhook(webhookId: String, payload: String, headers: Map<String, String>): JSONObject {
        val webhook = webhooks[webhookId] ?: return JSONObject().apply {
            put("error", "Webhook not found")
        }

        if (!webhook.enabled) {
            return JSONObject().apply {
                put("error", "Webhook is disabled")
            }
        }

        val startTime = System.currentTimeMillis()
        return try {
            val systemPrompt = if (webhook.systemPrompt.isNotEmpty()) {
                webhook.systemPrompt
            } else {
                "Webhook triggered: ${webhook.name}"
            }

            val response = server.sessionManager.processWebhookMessage(
                sessionKey = webhook.targetSession,
                channelId = webhook.targetChannel,
                message = payload,
                systemEvent = systemPrompt
            )

            val duration = System.currentTimeMillis() - startTime
            webhook.executionCount++
            webhook.lastExecutedAt = System.currentTimeMillis()

            val execution = WebhookExecution(
                id = UUID.randomUUID().toString(),
                webhookId = webhookId,
                timestamp = System.currentTimeMillis(),
                status = "success",
                requestPayload = payload.take(500),
                responsePayload = response.toString().take(500),
                durationMs = duration
            )
            addExecution(execution)

            JSONObject().apply {
                put("status", "success")
                put("response", response)
                put("durationMs", duration)
            }
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - startTime
            Log.e(TAG, "Webhook execution failed: ${webhook.name}", e)

            val execution = WebhookExecution(
                id = UUID.randomUUID().toString(),
                webhookId = webhookId,
                timestamp = System.currentTimeMillis(),
                status = "error",
                requestPayload = payload.take(500),
                responsePayload = "",
                durationMs = duration,
                error = e.message
            )
            addExecution(execution)

            JSONObject().apply {
                put("status", "error")
                put("error", e.message)
                put("durationMs", duration)
            }
        }
    }

    fun getExecutions(webhookId: String? = null, limit: Int = 50): JSONArray {
        val filtered = if (webhookId != null) {
            executions.filter { it.webhookId == webhookId }
        } else {
            executions
        }

        return JSONArray().apply {
            filtered.takeLast(limit).forEach { exec ->
                put(exec.toJson())
            }
        }
    }

    private fun addExecution(execution: WebhookExecution) {
        executions.add(execution)
        if (executions.size > maxExecutions) {
            executions.removeAt(0)
        }
    }

    private fun parseHeaders(headersJson: JSONObject?): Map<String, String> {
        if (headersJson == null) return emptyMap()
        return headersJson.keys().asSequence().associateWith { headersJson.getString(it) }
    }

    private fun loadWebhooks() {
        try {
            val dir = File(context.filesDir, WEBHOOKS_DIR)
            if (!dir.exists()) {
                dir.mkdirs()
                return
            }

            dir.listFiles()?.forEach { file ->
                if (file.extension == "json") {
                    val content = file.readText()
                    val json = JSONObject(content)
                    val webhook = WebhookDefinition(
                        id = json.optString("id"),
                        name = json.optString("name"),
                        path = json.optString("path"),
                        method = json.optString("method", "POST"),
                        targetSession = json.optString("targetSession"),
                        targetChannel = json.optString("targetChannel"),
                        systemPrompt = json.optString("systemPrompt", ""),
                        enabled = json.optBoolean("enabled", true),
                        createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                        executionCount = json.optInt("executionCount", 0),
                        lastExecutedAt = json.optLong("lastExecutedAt", 0)
                    )
                    webhooks[webhook.id] = webhook
                }
            }
            Log.i(TAG, "Loaded ${webhooks.size} webhooks")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load webhooks", e)
        }
    }

    private fun saveWebhook(webhook: WebhookDefinition) {
        try {
            val dir = File(context.filesDir, WEBHOOKS_DIR)
            if (!dir.exists()) dir.mkdirs()

            val file = File(dir, "${webhook.id}.json")
            file.writeText(webhook.toJson().toString(2))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save webhook: ${webhook.id}", e)
        }
    }

    private fun deleteWebhookFile(id: String) {
        try {
            val file = File(context.filesDir, "$WEBHOOKS_DIR/$id.json")
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete webhook file: $id", e)
        }
    }
}

fun WebhookDefinition.toJson(): JSONObject {
    return JSONObject().apply {
        put("id", id)
        put("name", name)
        put("path", path)
        put("method", method)
        put("targetSession", targetSession)
        put("targetChannel", targetChannel)
        put("systemPrompt", systemPrompt)
        put("enabled", enabled)
        put("createdAt", createdAt)
        put("executionCount", executionCount)
        put("lastExecutedAt", lastExecutedAt)

        if (headers.isNotEmpty()) {
            put("headers", JSONObject(headers))
        }
        secret?.let { put("hasSecret", true) }
    }
}

private fun WebhookExecution.toJson(): JSONObject {
    return JSONObject().apply {
        put("id", id)
        put("webhookId", webhookId)
        put("timestamp", timestamp)
        put("status", status)
        put("durationMs", durationMs)
        put("requestPayload", requestPayload)
        put("responsePayload", responsePayload)
        error?.let { put("error", it) }
    }
}
