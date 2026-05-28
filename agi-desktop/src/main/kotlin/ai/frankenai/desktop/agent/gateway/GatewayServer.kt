package ai.frankenai.desktop.agent.gateway

import ai.frankenai.desktop.agent.AgentOrchestrator
import ai.frankenai.desktop.llm.LlmConfig
import ai.frankenai.desktop.llm.LlmMessage
import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GatewayServer(
    private val port: Int = 8080,
    private val orchestrator: AgentOrchestrator
) {
    private var serverSocket: ServerSocket? = null
    private var running = false
    private var serverThread: Thread? = null
    private val sessions = ConcurrentHashMap<String, GatewaySession>()
    private val apiKey = UUID.randomUUID().toString()

    data class GatewaySession(
        val id: String,
        val remoteAddress: String,
        val createdAt: Long = System.currentTimeMillis(),
        var lastActiveAt: Long = System.currentTimeMillis(),
        var requestCount: Int = 0
    )

    fun start(): Boolean {
        if (running) return true
        try {
            serverSocket = ServerSocket(port)
            running = true
            serverThread = Thread {
                RuntimeLogger.i(TAG, "Gateway server started on port $port")
                RuntimeLogger.i(TAG, "Gateway API Key: $apiKey")
                while (running) {
                    try {
                        val client = serverSocket?.accept() ?: break
                        Thread { handleRequest(client) }.start()
                    } catch (_: Exception) {
                        if (!running) break
                    }
                }
            }
            serverThread?.isDaemon = true
            serverThread?.start()
            return true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to start gateway: ${e.message}")
            return false
        }
    }

    fun stop() {
        running = false
        serverSocket?.close()
        serverThread?.interrupt()
        RuntimeLogger.i(TAG, "Gateway server stopped")
    }

    private fun handleRequest(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(socket.getOutputStream(), true)

            val requestLine = reader.readLine() ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                val parts = line.split(": ", limit = 2)
                if (parts.size == 2) headers[parts[0].lowercase()] = parts[1]
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            var body = ""
            if (contentLength > 0) {
                val chars = CharArray(contentLength)
                reader.read(chars, 0, contentLength)
                body = String(chars)
            }

            val method = requestLine.split(" ").getOrNull(0) ?: "GET"
            val path = requestLine.split(" ").getOrNull(1) ?: "/"

            if (path.startsWith("/api/") && !path.startsWith("/api/health")) {
                val authKey = headers["authorization"]?.removePrefix("Bearer ")?.trim()
                val queryKey = if (path.contains("key=")) path.substringAfter("key=").substringBefore("&") else null
                if (authKey != apiKey && queryKey != apiKey) {
                    sendJson(writer, 401, buildJsonObject { put("error", "Unauthorized") })
                    return
                }
            }

            val sessionId = headers["x-session-id"] ?: "gw_${UUID.randomUUID().toString().take(8)}"
            sessions.getOrPut(sessionId) {
                GatewaySession(sessionId, socket.remoteSocketAddress.toString())
            }.let {
                it.lastActiveAt = System.currentTimeMillis()
                it.requestCount++
            }

            val corsHeaders = mapOf(
                "Access-Control-Allow-Origin" to "*",
                "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
                "Access-Control-Allow-Headers" to "Content-Type, Authorization, X-Session-ID"
            )

            if (method == "OPTIONS") {
                sendOptions(writer, corsHeaders)
                return
            }

            when {
                method == "POST" && path == "/api/chat" -> handleChat(writer, body, sessionId)
                method == "POST" && path == "/api/chat/stream" -> handleChatStream(writer, body, sessionId)
                method == "GET" && path == "/api/sessions" -> handleSessions(writer)
                method == "POST" && path == "/api/sessions/new" -> handleNewSession(writer)
                method == "GET" && path == "/api/health" -> handleHealth(writer)
                method == "GET" && path == "/api/info" -> handleInfo(writer)
                method == "GET" && path == "/" -> handleDashboard(writer)
                else -> sendJson(writer, 404, buildJsonObject { put("error", "Not found") })
            }
        } catch (_: Exception) {} finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun handleChat(writer: PrintWriter, body: String, sessionId: String) {
        try {
            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val message = parsed["message"]?.jsonPrimitive?.content ?: ""
            if (message.isEmpty()) {
                sendJson(writer, 400, buildJsonObject { put("error", "Message is required") })
                return
            }

            val response = StringBuilder()
            kotlinx.coroutines.runBlocking {
                orchestrator.sendMessage(message).collect { event ->
                    when (event) {
                        is ai.frankenai.desktop.agent.AgentEvent.Text -> response.append(event.text)
                        is ai.frankenai.desktop.agent.AgentEvent.Token -> response.append(event.text)
                        is ai.frankenai.desktop.agent.AgentEvent.ToolCalling -> {
                            response.append("\n[Tool: ${event.name}]")
                        }
                        is ai.frankenai.desktop.agent.AgentEvent.ToolResult -> {
                            response.append("\n[Result: ${event.result.take(200)}]")
                        }
                        is ai.frankenai.desktop.agent.AgentEvent.Error -> {
                            response.append("\n[Error: ${event.message}]")
                        }
                        ai.frankenai.desktop.agent.AgentEvent.Done -> {}
                    }
                }
            }

            sendJson(writer, 200, buildJsonObject {
                put("session_id", sessionId)
                put("response", response.toString())
                put("timestamp", System.currentTimeMillis())
            })
        } catch (e: Exception) {
            sendJson(writer, 500, buildJsonObject { put("error", e.message ?: "Internal error") })
        }
    }

    private fun handleChatStream(writer: PrintWriter, body: String, sessionId: String) {
        try {
            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val message = parsed["message"]?.jsonPrimitive?.content ?: ""
            if (message.isEmpty()) {
                sendJson(writer, 400, buildJsonObject { put("error", "Message is required") })
                return
            }

            writer.println("HTTP/1.1 200 OK")
            writer.println("Content-Type: text/event-stream")
            writer.println("Cache-Control: no-cache")
            writer.println("Access-Control-Allow-Origin: *")
            writer.println()

            kotlinx.coroutines.runBlocking {
                orchestrator.sendMessage(message).collect { event ->
                    val data = when (event) {
                        is ai.frankenai.desktop.agent.AgentEvent.Token -> buildJsonObject { put("type", "token"); put("content", event.text) }
                        is ai.frankenai.desktop.agent.AgentEvent.Text -> buildJsonObject { put("type", "text"); put("content", event.text) }
                        is ai.frankenai.desktop.agent.AgentEvent.ToolCalling -> buildJsonObject { put("type", "tool_call"); put("name", event.name) }
                        is ai.frankenai.desktop.agent.AgentEvent.ToolResult -> buildJsonObject { put("type", "tool_result"); put("name", event.name); put("result", event.result.take(500)) }
                        is ai.frankenai.desktop.agent.AgentEvent.Error -> buildJsonObject { put("type", "error"); put("message", event.message) }
                        ai.frankenai.desktop.agent.AgentEvent.Done -> buildJsonObject { put("type", "done") }
                    }
                    writer.print("data: ${data.toString()}\n\n")
                    writer.flush()
                }
            }
        } catch (_: Exception) {}
    }

    private fun handleSessions(writer: PrintWriter) {
        val sessionsList = sessions.values.map { s ->
            buildJsonObject {
                put("id", s.id)
                put("remote_address", s.remoteAddress)
                put("created_at", s.createdAt)
                put("last_active_at", s.lastActiveAt)
                put("request_count", s.requestCount)
            }
        }
        sendJson(writer, 200, buildJsonObject { put("sessions", JsonArray(sessionsList)) })
    }

    private fun handleNewSession(writer: PrintWriter) {
        val newId = "gw_${UUID.randomUUID().toString().take(8)}"
        sendJson(writer, 200, buildJsonObject { put("session_id", newId) })
    }

    private fun handleHealth(writer: PrintWriter) {
        sendJson(writer, 200, buildJsonObject {
            put("status", "running")
            put("uptime", System.currentTimeMillis())
            put("sessions", sessions.size)
        })
    }

    private fun handleInfo(writer: PrintWriter) {
        sendJson(writer, 200, buildJsonObject {
            put("name", "AGI Desktop Gateway")
            put("version", "1.0.0")
            put("tools", orchestrator.getToolCount())
        })
    }

    private fun handleDashboard(writer: PrintWriter) {
        val html = """
<!DOCTYPE html>
<html><head><title>AGI Gateway</title>
<style>body{font-family:system-ui;margin:40px;background:#1a1a2e;color:#eee}
.card{background:#16213e;border-radius:8px;padding:20px;margin:10px 0}
h1{color:#0f3460}a{color:#e94560}</style></head>
<body><h1>AGI Desktop Gateway</h1>
<div class="card"><h3>API Endpoints</h3>
<p>POST /api/chat - Send message</p>
<p>POST /api/chat/stream - Stream response</p>
<p>GET /api/health - Health check</p>
<p>GET /api/sessions - List sessions</p>
<p>GET /api/info - Server info</p></div>
<div class="card"><h3>Auth</h3><p>Bearer token required for /api/* endpoints</p></div>
</body></html>""".trimIndent()
        writer.println("HTTP/1.1 200 OK")
        writer.println("Content-Type: text/html")
        writer.println()
        writer.println(html)
        writer.flush()
    }

    private fun sendJson(writer: PrintWriter, statusCode: Int, body: JsonObject) {
        val statusText = when (statusCode) {
            200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"
            404 -> "Not Found"; 500 -> "Internal Server Error"; else -> "Unknown"
        }
        writer.println("HTTP/1.1 $statusCode $statusText")
        writer.println("Content-Type: application/json")
        writer.println("Access-Control-Allow-Origin: *")
        writer.println()
        writer.println(body.toString())
        writer.flush()
    }

    private fun sendOptions(writer: PrintWriter, headers: Map<String, String>) {
        writer.println("HTTP/1.1 204 No Content")
        headers.forEach { (k, v) -> writer.println("$k: $v") }
        writer.println()
        writer.flush()
    }

    fun isRunning(): Boolean = running
    fun getPort(): Int = port
    fun getApiKey(): String = apiKey
    fun getSessionCount(): Int = sessions.size

    companion object {
        private const val TAG = "GatewayServer"
    }
}
