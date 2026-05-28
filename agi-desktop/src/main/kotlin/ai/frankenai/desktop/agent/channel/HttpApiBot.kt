package ai.frankenai.desktop.agent.channel

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

class HttpApiBot(override val config: ChannelConfig) : ChannelBot {

    override val type = ChannelType.HTTP
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null
    private var onMessage: ((ChannelMessage) -> Unit)? = null

    override suspend fun start(onMessage: (ChannelMessage) -> Unit) {
        if (running) return
        this.onMessage = onMessage
        running = true
        val port = try { config.webhookUrl.substringAfterLast(":").toIntOrNull() ?: 5102 } catch (_: Exception) { 5102 }

        serverThread = Thread {
            try {
                serverSocket = ServerSocket(port)
                RuntimeLogger.i(TAG, "HTTP API bot listening on port $port")
                while (running) {
                    val client = serverSocket?.accept() ?: break
                    Thread { handleHttpRequest(client) }.start()
                }
            } catch (_: Exception) {
                if (running) RuntimeLogger.e(TAG, "HTTP API server error")
            }
        }
        serverThread?.isDaemon = true
        serverThread?.start()
    }

    override suspend fun stop() {
        running = false
        serverSocket?.close()
        serverThread?.interrupt()
        RuntimeLogger.i(TAG, "HTTP API bot stopped")
    }

    override suspend fun sendMessage(chatId: String, text: String): Boolean {
        return true
    }

    override fun isRunning(): Boolean = running

    private fun handleHttpRequest(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(socket.getOutputStream(), true)

            val requestLine = reader.readLine() ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                val parts = line.split(": ", limit = 2)
                if (parts.size == 2) headers[parts[0]] = parts[1]
            }

            val contentLength = headers["Content-Length"]?.toIntOrNull() ?: 0
            var body = ""
            if (contentLength > 0) {
                val chars = CharArray(contentLength)
                reader.read(chars, 0, contentLength)
                body = String(chars)
            }

            val method = requestLine.split(" ").getOrNull(0) ?: "GET"
            val path = requestLine.split(" ").getOrNull(1) ?: "/"

            when {
                method == "POST" && path == "/message" -> {
                    val json = Json { ignoreUnknownKeys = true }
                    val parsed = json.parseToJsonElement(body).jsonObject
                    val text = parsed["text"]?.jsonPrimitive?.content ?: ""
                    val chatId = parsed["chat_id"]?.jsonPrimitive?.content ?: "api"

                    onMessage?.invoke(ChannelMessage(
                        channelId = config.id,
                        chatId = chatId,
                        senderId = "http_api",
                        senderName = "HTTP API",
                        text = text
                    ))

                    sendJsonResponse(writer, 200, buildJsonObject { put("status", "ok") })
                }
                method == "GET" && path == "/health" -> {
                    sendJsonResponse(writer, 200, buildJsonObject { put("status", "running") })
                }
                method == "GET" && path == "/" -> {
                    sendJsonResponse(writer, 200, buildJsonObject {
                        put("name", "AGI Desktop API")
                        put("version", "1.0.0")
                        put("endpoints", JsonArray(listOf(
                            buildJsonObject { put("method", "POST"); put("path", "/message") },
                            buildJsonObject { put("method", "GET"); put("path", "/health") }
                        )))
                    })
                }
                else -> {
                    sendJsonResponse(writer, 404, buildJsonObject { put("error", "Not found") })
                }
            }
        } catch (_: Exception) {} finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun sendJsonResponse(writer: PrintWriter, statusCode: Int, body: JsonObject) {
        val statusText = when (statusCode) {
            200 -> "OK"
            404 -> "Not Found"
            else -> "Unknown"
        }
        writer.println("HTTP/1.1 $statusCode $statusText")
        writer.println("Content-Type: application/json")
        writer.println("Access-Control-Allow-Origin: *")
        writer.println()
        writer.println(body.toString())
        writer.flush()
    }

    companion object {
        private const val TAG = "HttpApiBot"
    }
}
