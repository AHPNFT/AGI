package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GatewayHttpServer(
    private val context: Context,
    port: Int,
    private val bindAddress: String,
    private val server: GatewayServer
) : NanoWSD(port) {

    companion object {
        private const val TAG = "GatewayHttpServer"
        private const val WS_PATH = "/ws"
        private const val API_PATH = "/api"
        private const val HEALTH_PATH = "/health"
        private const val V1_CHAT_PATH = "/v1/chat/completions"
        private const val V1_RESPONSES_PATH = "/v1/responses"
    }

    private val wsClients = mutableMapOf<String, GatewayWebSocket>()

    init {
        makeSecure(
            fi.iki.elonen.NanoHTTPD.makeSSLSocketFactory(
                "/keystore.bks",
                "changeit".toCharArray()
            ),
            null
        )
    }

    override fun openWebSocket(handshake: IHTTPSession): WebSocket {
        val uri = handshake.uri
        if (uri.startsWith(WS_PATH)) {
            val ws = GatewayWebSocket(handshake, server)
            wsClients[ws.id] = ws
            return ws
        }
        throw RuntimeException("Invalid WebSocket path")
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        val method = session.method

        return try {
            when {
                uri == HEALTH_PATH -> handleHealth(session)
                uri.startsWith(API_PATH) -> handleApi(session, uri, method)
                uri == V1_CHAT_PATH -> handleChatCompletions(session)
                uri == V1_RESPONSES_PATH -> handleResponses(session)
                else -> handleStaticContent(session)
            }
        } catch (e: Exception) {
            Log.e(TAG, "HTTP request failed: $uri", e)
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "application/json",
                """{"error": "Internal server error"}"""
            )
        }
    }

    private fun handleHealth(session: IHTTPSession): Response {
        val health = server.getHealthStatus()
        val json = JSONObject().apply {
            put("status", "ok")
            put("uptime", health.uptime)
            put("clients", health.clientCount)
            put("cronJobs", health.cronJobs)
            put("channels", health.channels)
            put("memoryUsage", health.memoryUsage)
        }
        return newFixedLengthResponse(
            Response.Status.OK,
            "application/json",
            json.toString()
        )
    }

    private fun handleApi(session: IHTTPSession, uri: String, method: Method): Response {
        val headers = session.headers
        val authHeader = headers["authorization"]

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return newFixedLengthResponse(
                Response.Status.UNAUTHORIZED,
                "application/json",
                """{"error": "Unauthorized"}"""
            )
        }

        val token = authHeader.substring(7)

        return when {
            uri.startsWith("$API_PATH/config") -> handleConfigApi(session, method, token)
            uri.startsWith("$API_PATH/channels") -> handleChannelsApi(session, method, token)
            uri.startsWith("$API_PATH/cron") -> handleCronApi(session, method, token)
            uri.startsWith("$API_PATH/sessions") -> handleSessionsApi(session, method, token)
            uri.startsWith("$API_PATH/agents") -> handleAgentsApi(session, method, token)
            uri.startsWith("$API_PATH/skills") -> handleSkillsApi(session, method, token)
            uri.startsWith("$API_PATH/secrets") -> handleSecretsApi(session, method, token)
            uri.startsWith("$API_PATH/webhooks") -> handleWebhooksApi(session, method, token)
            uri.startsWith("$API_PATH/relay") -> handleRelayApi(session, method, token)
            uri.startsWith("$API_PATH/tasks") -> handleTasksApi(session, method, token)
            uri.startsWith("/webhook/") -> handleIncomingWebhook(session, uri)
            uri.startsWith("/api/relay/incoming") -> handleIncomingRelay(session)
            else -> newFixedLengthResponse(
                Response.Status.NOT_FOUND,
                "application/json",
                """{"error": "Not found"}"""
            )
        }
    }

    private fun handleConfigApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val config = GatewayConfigManager.loadConfig(context)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    config.toString()
                )
            }
            Method.PUT, Method.POST -> {
                val body = readBody(session)
                val config = JSONObject(body)
                GatewayConfigManager.saveConfig(context, config)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "saved"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleChannelsApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val channels = server.channelManager.getChannelStatus()
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    channels.toString()
                )
            }
            Method.POST -> {
                val body = readBody(session)
                val config = JSONObject(body)
                val channel = config.optString("channel")
                if (channel.isEmpty()) {
                    return newFixedLengthResponse(
                        Response.Status.BAD_REQUEST,
                        "application/json",
                        """{"error": "Channel ID required"}"""
                    )
                }
                server.channelManager.configureChannel(channel, config)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "configured"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleCronApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val jobs = server.cronService.listJobs()
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    jobs.toString()
                )
            }
            Method.POST -> {
                val body = readBody(session)
                val jobConfig = JSONObject(body)
                val job = server.cronService.addJob(jobConfig)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    job.toString()
                )
            }
            Method.DELETE -> {
                val jobId = session.parms["id"] ?: ""
                server.cronService.removeJob(jobId)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "removed"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleSessionsApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val sessions = server.sessionManager.listSessions()
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    sessions.toString()
                )
            }
            Method.DELETE -> {
                val sessionId = session.parms["id"] ?: ""
                server.sessionManager.deleteSession(sessionId)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "deleted"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleAgentsApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val agents = GatewayAgentManager.listAgents(context)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    agents.toString()
                )
            }
            Method.POST -> {
                val body = readBody(session)
                val agentConfig = JSONObject(body)
                GatewayAgentManager.createAgent(context, agentConfig)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "created"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleSkillsApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val skills = GatewaySkillManager.listSkills(context)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    skills.toString()
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleSecretsApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val secrets = GatewaySecretManager.listSecrets(context)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    secrets.toString()
                )
            }
            Method.PUT, Method.POST -> {
                val body = readBody(session)
                val secret = JSONObject(body)
                GatewaySecretManager.saveSecret(context, secret)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "saved"}"""
                )
            }
            Method.DELETE -> {
                val secretId = session.parms["id"] ?: ""
                GatewaySecretManager.deleteSecret(context, secretId)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "deleted"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleWebhooksApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val webhookId = session.parms["id"]
                if (webhookId != null) {
                    val webhook = server.webhookManager.getWebhook(webhookId)
                    if (webhook != null) {
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json",
                            webhook.toJson().toString()
                        )
                    } else {
                        newFixedLengthResponse(
                            Response.Status.NOT_FOUND,
                            "application/json",
                            """{"error": "Webhook not found"}"""
                        )
                    }
                } else {
                    val executions = session.parms["executions"]
                    if (executions != null) {
                        val webhookId2 = session.parms["webhookId"]
                        val limit = session.parms["limit"]?.toIntOrNull() ?: 50
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json",
                            server.webhookManager.getExecutions(webhookId2, limit).toString()
                        )
                    } else {
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json",
                            server.webhookManager.listWebhooks().toString()
                        )
                    }
                }
            }
            Method.POST -> {
                val body = readBody(session)
                val config = JSONObject(body)
                val webhook = server.webhookManager.addWebhook(config)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    webhook.toJson().toString()
                )
            }
            Method.PUT -> {
                val webhookId = session.parms["id"] ?: ""
                val body = readBody(session)
                val config = JSONObject(body)
                val webhook = server.webhookManager.updateWebhook(webhookId, config)
                if (webhook != null) {
                    newFixedLengthResponse(
                        Response.Status.OK,
                        "application/json",
                        webhook.toJson().toString()
                    )
                } else {
                    newFixedLengthResponse(
                        Response.Status.NOT_FOUND,
                        "application/json",
                        """{"error": "Webhook not found"}"""
                    )
                }
            }
            Method.DELETE -> {
                val webhookId = session.parms["id"] ?: ""
                server.webhookManager.removeWebhook(webhookId)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "deleted"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleRelayApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val relays = server.relayManager.listRelays()
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    org.json.JSONArray(relays).toString()
                )
            }
            Method.POST -> {
                val body = readBody(session)
                val config = JSONObject(body)
                val relay = server.relayManager.addRelay(config)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"id": "${relay.id}", "name": "${relay.name}"}"""
                )
            }
            Method.DELETE -> {
                val relayId = session.parms["id"] ?: ""
                server.relayManager.removeRelay(relayId)
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    """{"status": "deleted"}"""
                )
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleTasksApi(session: IHTTPSession, method: Method, token: String): Response {
        return when (method) {
            Method.GET -> {
                val taskId = session.parms["id"]
                if (taskId != null) {
                    val task = server.taskTracker.getTask(taskId)
                    if (task != null) {
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json",
                            task.toJson().toString()
                        )
                    } else {
                        newFixedLengthResponse(
                            Response.Status.NOT_FOUND,
                            "application/json",
                            """{"error": "Task not found"}"""
                        )
                    }
                } else {
                    val stats = session.parms["stats"]
                    if (stats != null) {
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json",
                            server.taskTracker.getTaskStats().toString()
                        )
                    } else {
                        val type = session.parms["type"]
                        val status = session.parms["status"]
                        val limit = session.parms["limit"]?.toIntOrNull() ?: 50
                        newFixedLengthResponse(
                            Response.Status.OK,
                            "application/json",
                            server.taskTracker.listTasks(type, status, limit).toString()
                        )
                    }
                }
            }
            Method.POST -> {
                val body = readBody(session)
                val config = JSONObject(body)
                val task = server.taskTracker.createTask(
                    type = config.optString("type", "unknown"),
                    metadata = config.optJSONObject("metadata") ?: JSONObject()
                )
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    task.toJson().toString()
                )
            }
            Method.PUT -> {
                val taskId = session.parms["id"] ?: ""
                val body = readBody(session)
                val config = JSONObject(body)
                val task = server.taskTracker.updateTask(
                    taskId = taskId,
                    status = config.optString("status", "unknown"),
                    result = config.optJSONObject("result"),
                    error = config.optString("error").takeIf { it.isNotEmpty() }
                )
                if (task != null) {
                    newFixedLengthResponse(
                        Response.Status.OK,
                        "application/json",
                        task.toJson().toString()
                    )
                } else {
                    newFixedLengthResponse(
                        Response.Status.NOT_FOUND,
                        "application/json",
                        """{"error": "Task not found"}"""
                    )
                }
            }
            else -> newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "application/json",
                """{"error": "Method not allowed"}"""
            )
        }
    }

    private fun handleIncomingWebhook(session: IHTTPSession, uri: String): Response {
        return try {
            val body = readBody(session)
            val path = uri.substringAfter("/webhook/")
            val webhook = server.webhookManager.getWebhookByPath("/webhook/$path")
                ?: server.webhookManager.getWebhookByPath(path)

            if (webhook == null) {
                return newFixedLengthResponse(
                    Response.Status.NOT_FOUND,
                    "application/json",
                    """{"error": "Webhook not found"}"""
                )
            }

            val headers = session.headers.mapKeys { it.key.lowercase() }
            kotlinx.coroutines.runBlocking {
                server.webhookManager.executeWebhook(webhook.id, body, headers)
            }.let { result ->
                newFixedLengthResponse(
                    Response.Status.OK,
                    "application/json",
                    result.toString()
                )
            }
        } catch (e: Exception) {
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "application/json",
                """{"error": "${e.message}"}"""
            )
        }
    }

    private fun handleIncomingRelay(session: IHTTPSession): Response {
        return try {
            val body = readBody(session)
            val payload = JSONObject(body)
            kotlinx.coroutines.runBlocking {
                server.relayManager.handleIncomingMessage(payload)
            }
            newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                """{"status": "processed"}"""
            )
        } catch (e: Exception) {
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "application/json",
                """{"error": "${e.message}"}"""
            )
        }
    }

    private fun handleChatCompletions(session: IHTTPSession): Response {
        val authHeader = session.headers["authorization"]
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return newFixedLengthResponse(
                Response.Status.UNAUTHORIZED,
                "application/json",
                """{"error": "Unauthorized"}"""
            )
        }

        val body = readBody(session)
        val request = JSONObject(body)
        val model = request.optString("model", "default")
        val messages = request.optJSONArray("messages")
        val stream = request.optBoolean("stream", false)

        return if (stream) {
            handleStreamingChat(model, messages)
        } else {
            handleBlockingChat(model, messages)
        }
    }

    private fun handleResponses(session: IHTTPSession): Response {
        val authHeader = session.headers["authorization"]
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return newFixedLengthResponse(
                Response.Status.UNAUTHORIZED,
                "application/json",
                """{"error": "Unauthorized"}"""
            )
        }

        val body = readBody(session)
        val request = JSONObject(body)

        return newFixedLengthResponse(
            Response.Status.OK,
            "application/json",
            """{"status": "processed"}"""
        )
    }

    private fun handleStreamingChat(model: String, messages: org.json.JSONArray?): Response {
        val chunk = JSONObject().apply {
            put("id", "chatcmpl-${System.currentTimeMillis()}")
            put("object", "chat.completion.chunk")
            put("created", System.currentTimeMillis() / 1000)
            put("model", model)
            put("choices", org.json.JSONArray().apply {
                put(JSONObject().apply {
                    put("index", 0)
                    put("delta", JSONObject().apply {
                        put("content", "Response from $model")
                    })
                    put("finish_reason", "stop")
                })
            })
        }
        return newChunkedResponse(
            Response.Status.OK,
            "text/event-stream",
            java.io.ByteArrayInputStream("data: ${chunk.toString()}\n\n".toByteArray())
        )
    }

    private fun handleBlockingChat(model: String, messages: org.json.JSONArray?): Response {
        val response = JSONObject().apply {
            put("id", "chatcmpl-${System.currentTimeMillis()}")
            put("object", "chat.completion")
            put("created", System.currentTimeMillis() / 1000)
            put("model", model)
            put("choices", org.json.JSONArray().apply {
                put(JSONObject().apply {
                    put("index", 0)
                    put("message", JSONObject().apply {
                        put("role", "assistant")
                        put("content", "Response from $model")
                    })
                    put("finish_reason", "stop")
                })
            })
            put("usage", JSONObject().apply {
                put("prompt_tokens", 0)
                put("completion_tokens", 0)
                put("total_tokens", 0)
            })
        }

        return newFixedLengthResponse(
            Response.Status.OK,
            "application/json",
            response.toString()
        )
    }

    private fun handleStaticContent(session: IHTTPSession): Response {
        return newFixedLengthResponse(
            Response.Status.OK,
            "text/html",
            """
            <!DOCTYPE html>
            <html>
            <head><title>frankenAI Gateway</title></head>
            <body>
                <h1>frankenAI Gateway Server</h1>
                <p>WebSocket endpoint: ws://localhost:${getListeningPort()}$WS_PATH</p>
                <p>API endpoint: http://localhost:${getListeningPort()}$API_PATH</p>
                <p>Health check: http://localhost:${getListeningPort()}$HEALTH_PATH</p>
            </body>
            </html>
            """.trimIndent()
        )
    }

    private fun readBody(session: IHTTPSession): String {
        val inputStream = session.inputStream
        if (inputStream == null) return ""
        return inputStream.bufferedReader().use { it.readText() }
    }

    inner class GatewayWebSocket(
        private val handshake: IHTTPSession,
        private val server: GatewayServer
    ) : WebSocket(handshake) {

        val id = UUID.randomUUID().toString()
        private var role: GatewayRole = GatewayRole.OPERATOR
        private var isAuthenticated = false

        override fun onOpen() {
            Log.d(TAG, "WebSocket opened: $id")
        }

        override fun onClose(code: WebSocketFrame.CloseCode, reason: String, initiatedByRemote: Boolean) {
            Log.d(TAG, "WebSocket closed: $id ($reason)")
            wsClients.remove(id)
            server.onClientDisconnected(id)
        }

        override fun onMessage(message: WebSocketFrame) {
            try {
                val text = message.textPayload
                val json = JSONObject(text)
                val type = json.optString("type")

                when (type) {
                    "auth" -> handleAuth(json)
                    "call" -> handleMethodCall(json)
                    "subscribe" -> handleSubscribe(json)
                    "unsubscribe" -> handleUnsubscribe(json)
                    "ping" -> sendPong()
                    else -> Log.w(TAG, "Unknown message type: $type")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process WebSocket message", e)
                sendError("Invalid message format")
            }
        }

        override fun onPong(pong: WebSocketFrame) {
        }

        override fun onException(exception: IOException) {
            Log.e(TAG, "WebSocket exception: $id", exception)
        }

        private fun handleAuth(json: JSONObject) {
            val token = json.optString("token")
            val requestedRole = json.optString("role", "operator")

            if (token.isEmpty()) {
                sendError("Token required")
                return
            }

            val authResult = server.authManager.authenticate(token, requestedRole)
            if (authResult.success) {
                isAuthenticated = true
                role = authResult.role
                server.onClientConnected(GatewayClient(id, role))
                sendAuthSuccess(role)
            } else {
                sendError("Authentication failed: ${authResult.error}")
                close(WebSocketFrame.CloseCode.NormalClosure, "Auth failed", true)
            }
        }

        private fun handleMethodCall(json: JSONObject) {
            if (!isAuthenticated) {
                sendError("Not authenticated")
                return
            }

            val method = json.optString("method")
            val params = json.optJSONObject("params") ?: JSONObject()
            val callId = json.optString("id")

            CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                try {
                    val result = server.handleMethodCall(id, method, params)
                    sendMethodResult(callId, result)
                } catch (e: Exception) {
                    sendMethodError(callId, e.message ?: "Unknown error")
                }
            }
        }

        private fun handleSubscribe(json: JSONObject) {
            if (!isAuthenticated) {
                sendError("Not authenticated")
                return
            }

            val events = json.optJSONArray("events")
            if (events != null) {
                for (i in 0 until events.length()) {
                    val event = events.getString(i)
                    Log.d(TAG, "Subscribed to event: $event")
                }
            }
        }

        private fun handleUnsubscribe(json: JSONObject) {
            val events = json.optJSONArray("events")
            if (events != null) {
                for (i in 0 until events.length()) {
                    val event = events.getString(i)
                    Log.d(TAG, "Unsubscribed from event: $event")
                }
            }
        }

        private fun sendAuthSuccess(role: GatewayRole) {
            val response = JSONObject().apply {
                put("type", "auth_success")
                put("role", role.name)
                put("clientId", id)
            }
            send(response.toString())
        }

        private fun sendMethodResult(callId: String, result: JSONObject) {
            val response = JSONObject().apply {
                put("type", "result")
                put("id", callId)
                put("result", result)
            }
            send(response.toString())
        }

        private fun sendMethodError(callId: String, error: String) {
            val response = JSONObject().apply {
                put("type", "error")
                put("id", callId)
                put("error", error)
            }
            send(response.toString())
        }

        private fun sendError(error: String) {
            val response = JSONObject().apply {
                put("type", "error")
                put("error", error)
            }
            send(response.toString())
        }

        private fun sendPong() {
            val response = JSONObject().apply {
                put("type", "pong")
            }
            send(response.toString())
        }

        fun sendEvent(event: GatewayEvent) {
            if (!isOpen) return

            val response = JSONObject().apply {
                put("type", "event")
                put("event", event::class.java.simpleName)
                put("data", when (event) {
                    is GatewayEvent.ClientConnected -> JSONObject().apply {
                        put("clientId", event.clientId)
                        put("role", event.role.name)
                    }
                    is GatewayEvent.ClientDisconnected -> JSONObject().apply {
                        put("clientId", event.clientId)
                    }
                    is GatewayEvent.MessageReceived -> JSONObject().apply {
                        put("sessionId", event.sessionId)
                        put("content", event.content)
                    }
                    is GatewayEvent.MessageSent -> JSONObject().apply {
                        put("sessionId", event.sessionId)
                        put("content", event.content)
                    }
                    is GatewayEvent.CronJobExecuted -> JSONObject().apply {
                        put("jobId", event.jobId)
                        put("success", event.success)
                    }
                    is GatewayEvent.ChannelStatusChanged -> JSONObject().apply {
                        put("channel", event.channel)
                        put("status", event.status)
                    }
                    is GatewayEvent.HealthCheck -> JSONObject().apply {
                        put("uptime", event.status.uptime)
                        put("clients", event.status.clientCount)
                    }
                    is GatewayEvent.CustomEvent -> event.data
                })
            }
            send(response.toString())
        }
    }

    private fun sendError(error: String) {
    }
}
