package ai.frankenai.desktop.agent.gateway

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.serialization.json.*
import java.io.*
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object StitchedGatewayServer {
    private const val TAG = "StitchedGatewayServer"
    private const val VERSION = "1.8.7"
    private var serverSocket: ServerSocket? = null
    private var running = false
    private val threadPool = Executors.newCachedThreadPool()
    private val wsClients = ConcurrentHashMap<String, WebSocketClient>()
    private var messageHandler: ((String, String) -> Unit)? = null

    fun setMessageHandler(handler: (String, String) -> Unit) {
        messageHandler = handler
    }

    fun start(port: Int = 8765): Boolean {
        if (running) return true
        return try {
            serverSocket = ServerSocket(port)
            running = true
            RuntimeLogger.i(TAG, "StitchedGateway started on port $port")
            threadPool.submit { acceptLoop() }
            true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to start gateway: ${e.message}")
            false
        }
    }

    fun stop() {
        running = false
        serverSocket?.close()
        wsClients.values.forEach { it.close() }
        wsClients.clear()
        threadPool.shutdown()
        RuntimeLogger.i(TAG, "StitchedGateway stopped")
    }

    private fun acceptLoop() {
        while (running) {
            try {
                val socket = serverSocket?.accept() ?: break
                threadPool.submit { handleConnection(socket) }
            } catch (_: Exception) { break }
        }
    }

    private fun handleConnection(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = OutputStreamWriter(socket.getOutputStream())
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1]

            val headers = mutableMapOf<String, String>()
            var line: String?
            while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) {
                val idx = line!!.indexOf(':')
                if (idx > 0) headers[line!!.substring(0, idx).trim().lowercase()] = line!!.substring(idx + 1).trim()
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val body = if (contentLength > 0) {
                val chars = CharArray(contentLength)
                reader.read(chars, 0, contentLength)
                String(chars)
            } else ""

            val upgrade = headers["upgrade"]?.lowercase()
            if (upgrade == "websocket") {
                handleWebSocketUpgrade(socket, headers, writer)
                return
            }

            val response = routeRequest(method, path, body, headers)
            writer.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nAccess-Control-Allow-Origin: *\r\nContent-Length: ${response.toByteArray().size}\r\n\r\n$response")
            writer.flush()
            socket.close()
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Connection error: ${e.message}")
        }
    }

    private fun routeRequest(method: String, path: String, body: String, headers: Map<String, String>): String {
        return when {
            path == "/api/health" -> buildJsonObject {
                put("status", "ok")
                put("version", VERSION)
                put("gateway", "frankenAI")
                put("channels", ChannelRouter.getEnabledChannels().size)
                put("cronTasks", CronScheduler.getTasks().size)
                put("webhooks", WebhookHandler.getRegisteredPaths().size)
                put("wsClients", wsClients.size)
            }.toString()

            path == "/api/info" -> buildJsonObject {
                put("name", "frankenAI StitchedGateway")
                put("version", VERSION)
                put("features", buildJsonArray {
                    add("websocket"); add("cron"); add("webhook"); add("channels"); add("sse")
                })
            }.toString()

            path == "/api/channels" && method == "GET" -> Json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(ChannelConfig.serializer()),
                ChannelRouter.getChannels()
            )

            path == "/api/channels/send" && method == "POST" -> {
                try {
                    val json = Json.parseToJsonElement(body).jsonObject
                    val channel = json["channel"]?.jsonPrimitive?.content ?: ""
                    val content = json["content"]?.jsonPrimitive?.content ?: ""
                    ChannelRouter.sendMessage(channel, content)
                } catch (e: Exception) { """{"error":"${e.message}"}""" }
            }

            path == "/api/cron" && method == "GET" -> {
                Json.encodeToString(
                    kotlinx.serialization.builtins.ListSerializer(CronTask.serializer()),
                    CronScheduler.getTasks()
                )
            }

            path == "/api/cron" && method == "POST" -> {
                try {
                    val task = Json.decodeFromString(CronTask.serializer(), body)
                    val added = CronScheduler.addTask(task)
                    Json.encodeToString(CronTask.serializer(), added)
                } catch (e: Exception) { """{"error":"${e.message}"}""" }
            }

            path.startsWith("/api/cron/") && method == "DELETE" -> {
                val id = path.removePrefix("/api/cron/")
                CronScheduler.removeTask(id)
                """{"deleted":"$id"}"""
            }

            path.startsWith("/webhook/") -> {
                val wp = path.removePrefix("/webhook/")
                WebhookHandler.handleWebhook(wp, body, headers)
            }

            else -> """{"error":"Not found: $path"}"""
        }
    }

    private fun handleWebSocketUpgrade(socket: Socket, headers: Map<String, String>, writer: OutputStreamWriter) {
        val key = headers["sec-websocket-key"] ?: return
        val acceptKey = java.util.Base64.getEncoder().encodeToString(
            java.security.MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-5AB5DC65B856").toByteArray())
        )
        writer.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $acceptKey\r\n\r\n")
        writer.flush()

        val clientId = java.util.UUID.randomUUID().toString()
        val client = WebSocketClient(clientId, socket)
        wsClients[clientId] = client
        RuntimeLogger.i(TAG, "WebSocket client connected: $clientId")

        try {
            val input = socket.getInputStream()
            while (running && !socket.isClosed) {
                val frame = readWsFrame(input) ?: break
                handleWebSocketMessage(client, frame)
            }
        } catch (_: Exception) {} finally {
            wsClients.remove(clientId)
            client.close()
        }
    }

    private fun readWsFrame(input: InputStream): String? {
        val b1 = input.read() ?: return null
        val b2 = input.read() ?: return null
        val opcode = b1 and 0x0F
        val masked = (b2 and 0x80) != 0
        var payloadLen = b2 and 0x7F
        if (payloadLen == 126) {
            payloadLen = (input.read() shl 8) or input.read()
        } else if (payloadLen == 127) {
            payloadLen = 0
            repeat(8) { payloadLen = (payloadLen shl 8) or input.read() }
        }
        val mask = if (masked) ByteArray(4) { input.read().toByte() } else null
        val payload = ByteArray(payloadLen)
        input.read(payload)
        if (masked && mask != null) {
            for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        if (opcode == 0x08) return null
        return String(payload, Charsets.UTF_8)
    }

    private fun handleWebSocketMessage(client: WebSocketClient, payload: String) {
        try {
            val msg = Json.parseToJsonElement(payload).jsonObject
            val type = msg["type"]?.jsonPrimitive?.content ?: return
            when (type) {
                "chat" -> {
                    val content = msg["content"]?.jsonPrimitive?.content ?: return
                    messageHandler?.invoke(client.id, content)
                }
                "ping" -> sendWebSocketMessage(client, buildJsonObject { put("type", "pong") }.toString())
            }
        } catch (_: Exception) {}
    }

    private fun sendWebSocketMessage(client: WebSocketClient, message: String) {
        try {
            val bytes = message.toByteArray(Charsets.UTF_8)
            val output = client.socket.getOutputStream()
            val header = mutableListOf<Byte>()
            header.add(0x81.toByte())
            when {
                bytes.size < 126 -> header.add(bytes.size.toByte())
                bytes.size < 65536 -> {
                    header.add(126.toByte())
                    header.add((bytes.size shr 8).toByte())
                    header.add((bytes.size and 0xFF).toByte())
                }
                else -> {
                    header.add(127.toByte())
                    repeat(8) { i -> header.add((bytes.size shr (56 - i * 8) and 0xFF).toByte()) }
                }
            }
            output.write(header.toByteArray() + bytes)
            output.flush()
        } catch (_: Exception) {}
    }

    fun broadcastWebSocket(message: String) {
        wsClients.values.forEach { sendWebSocketMessage(it, message) }
    }

    class WebSocketClient(val id: String, val socket: Socket) {
        fun close() { try { socket.close() } catch (_: Exception) {} }
    }
}
