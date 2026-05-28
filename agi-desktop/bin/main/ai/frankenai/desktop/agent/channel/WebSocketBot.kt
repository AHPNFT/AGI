package ai.frankenai.desktop.agent.channel

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

class WebSocketBot(override val config: ChannelConfig) : ChannelBot {

    override val type = ChannelType.WEBSOCKET
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null
    private val clients = mutableListOf<Socket>()
    private var onMessage: ((ChannelMessage) -> Unit)? = null

    override suspend fun start(onMessage: (ChannelMessage) -> Unit) {
        if (running) return
        this.onMessage = onMessage
        running = true
        val port = try { config.webhookUrl.substringAfterLast(":").toIntOrNull() ?: 5101 } catch (_: Exception) { 5101 }

        serverThread = Thread {
            try {
                serverSocket = ServerSocket(port)
                RuntimeLogger.i(TAG, "WebSocket bot listening on port $port")
                while (running) {
                    val client = serverSocket?.accept() ?: break
                    synchronized(clients) { clients.add(client) }
                    Thread { handleClient(client) }.start()
                }
            } catch (_: Exception) {
                if (running) RuntimeLogger.e(TAG, "WebSocket server error")
            }
        }
        serverThread?.isDaemon = true
        serverThread?.start()
    }

    override suspend fun stop() {
        running = false
        synchronized(clients) {
            clients.forEach { try { it.close() } catch (_: Exception) {} }
            clients.clear()
        }
        serverSocket?.close()
        serverThread?.interrupt()
        RuntimeLogger.i(TAG, "WebSocket bot stopped")
    }

    override suspend fun sendMessage(chatId: String, text: String): Boolean {
        synchronized(clients) {
            val deadClients = mutableListOf<Socket>()
            for (client in clients) {
                try {
                    val writer = PrintWriter(client.getOutputStream(), true)
                    writer.println(text)
                } catch (_: Exception) {
                    deadClients.add(client)
                }
            }
            clients.removeAll(deadClients)
        }
        return true
    }

    override fun isRunning(): Boolean = running

    private fun handleClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            while (running && !socket.isClosed) {
                val line = reader.readLine() ?: break
                onMessage?.invoke(ChannelMessage(
                    channelId = config.id,
                    chatId = socket.remoteSocketAddress.toString(),
                    senderId = socket.remoteSocketAddress.toString(),
                    senderName = "WS Client",
                    text = line
                ))
            }
        } catch (_: Exception) {} finally {
            try { socket.close() } catch (_: Exception) {}
            synchronized(clients) { clients.remove(socket) }
        }
    }

    companion object {
        private const val TAG = "WebSocketBot"
    }
}
