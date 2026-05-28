package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GatewayServer(
    private val context: Context,
    private val port: Int = DEFAULT_GATEWAY_PORT,
    private val bindMode: GatewayBindMode = GatewayBindMode.AUTO
) {
    companion object {
        private const val TAG = "GatewayServer"
        const val DEFAULT_GATEWAY_PORT = 18789
    }

    private var httpServer: GatewayHttpServer? = null
    private val clients = ConcurrentHashMap<String, GatewayClient>()
    private val eventBus = Channel<GatewayEvent>(Channel.UNLIMITED)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var serverStartedAt: Long = 0
    internal val authManager = GatewayAuthManager()
    internal val sessionManager = GatewaySessionManager()
    internal val cronService = GatewayCronService()
    internal val channelManager = GatewayChannelManager()
    internal val webhookManager = WebhookManager(context, this)
    internal val relayManager = RelayManager(this)
    internal val taskTracker = TaskTracker()
    private val healthMonitor = GatewayHealthMonitor()
    private val methodRegistry = GatewayMethodRegistry()

    suspend fun start(): GatewayServer {
        serverStartedAt = System.currentTimeMillis()
        Log.i(TAG, "Starting Gateway server on port $port (bind: $bindMode)")

        val bindAddress = resolveBindAddress()
        Log.i(TAG, "Binding to $bindAddress:$port")

        httpServer = GatewayHttpServer(
            context = context,
            port = port,
            bindAddress = bindAddress,
            server = this
        )

        try {
            httpServer?.start()
            Log.i(TAG, "Gateway HTTP server started")
        } catch (e: IOException) {
            if (e.message?.contains("bind") == true) {
                Log.w(TAG, "Port $port in use, trying ${port + 1}")
                httpServer = GatewayHttpServer(
                    context = context,
                    port = port + 1,
                    bindAddress = bindAddress,
                    server = this
                )
                httpServer?.start()
            } else {
                throw e
            }
        }

        scope.launch {
            eventBusProcessor()
        }

        scope.launch {
            healthMonitor.startMonitoring()
        }

        cronService.start()
        channelManager.initialize()

        Log.i(TAG, "Gateway server fully started")
        return this
    }

    suspend fun stop(reason: String? = null) {
        Log.i(TAG, "Stopping Gateway server: $reason")
        cronService.stop()
        healthMonitor.stopMonitoring()
        channelManager.shutdown()

        clients.values.forEach { client ->
            client.close()
        }
        clients.clear()

        httpServer?.stop()
        httpServer = null

        scope.cancel()
        Log.i(TAG, "Gateway server stopped")
    }

    fun getClientCount(): Int = clients.size

    fun broadcast(event: GatewayEvent) {
        scope.launch {
            eventBus.send(event)
        }
    }

    fun broadcastToRole(role: GatewayRole, event: GatewayEvent) {
        scope.launch {
            clients.values.filter { it.role == role }.forEach { client ->
                client.send(event)
            }
        }
    }

    internal fun onClientConnected(client: GatewayClient) {
        clients[client.id] = client
        Log.d(TAG, "Client connected: ${client.id} (role: ${client.role})")
        broadcast(GatewayEvent.ClientConnected(client.id, client.role))
    }

    internal fun onClientDisconnected(clientId: String) {
        clients.remove(clientId)
        Log.d(TAG, "Client disconnected: $clientId")
        broadcast(GatewayEvent.ClientDisconnected(clientId))
    }

    internal suspend fun handleMethodCall(
        clientId: String,
        method: String,
        params: JSONObject
    ): JSONObject {
        val client = clients[clientId] ?: throw IllegalStateException("Client not found")
        return methodRegistry.execute(method, client, params)
    }

    private suspend fun eventBusProcessor() {
        try {
            for (event in eventBus) {
                clients.values.forEach { client ->
                    if (client.shouldReceiveEvent(event)) {
                        client.send(event)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Event bus processor failed", e)
        }
    }

    private fun resolveBindAddress(): String {
        return when (bindMode) {
            GatewayBindMode.LOOPBACK -> "127.0.0.1"
            GatewayBindMode.LAN -> "0.0.0.0"
            GatewayBindMode.AUTO -> {
                try {
                    val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
                    while (interfaces.hasMoreElements()) {
                        val iface = interfaces.nextElement()
                        if (iface.isUp && !iface.isLoopback && !iface.isVirtual) {
                            val addresses = iface.inetAddresses
                            while (addresses.hasMoreElements()) {
                                val addr = addresses.nextElement()
                                if (addr is java.net.Inet4Address && !addr.isLoopbackAddress) {
                                    return addr.hostAddress ?: "0.0.0.0"
                                }
                            }
                        }
                    }
                    "127.0.0.1"
                } catch (e: Exception) {
                    "127.0.0.1"
                }
            }
        }
    }

    fun getHealthStatus(): GatewayHealthStatus {
        return GatewayHealthStatus(
            uptime = System.currentTimeMillis() - serverStartedAt,
            clientCount = clients.size,
            cronJobs = cronService.getJobCount(),
            channels = channelManager.getActiveChannelCount(),
            memoryUsage = healthMonitor.getCurrentMemoryUsage()
        )
    }
}

enum class GatewayBindMode {
    LOOPBACK,
    LAN,
    AUTO
}

enum class GatewayRole {
    ADMIN,
    OPERATOR,
    DEVICE,
    CHANNEL,
    HOOK
}

sealed class GatewayEvent {
    data class ClientConnected(val clientId: String, val role: GatewayRole) : GatewayEvent()
    data class ClientDisconnected(val clientId: String) : GatewayEvent()
    data class MessageReceived(val sessionId: String, val content: String) : GatewayEvent()
    data class MessageSent(val sessionId: String, val content: String) : GatewayEvent()
    data class CronJobExecuted(val jobId: String, val success: Boolean) : GatewayEvent()
    data class ChannelStatusChanged(val channel: String, val status: String) : GatewayEvent()
    data class HealthCheck(val status: GatewayHealthStatus) : GatewayEvent()
    data class CustomEvent(val type: String, val data: JSONObject) : GatewayEvent()
}

data class GatewayHealthStatus(
    val uptime: Long,
    val clientCount: Int,
    val cronJobs: Int,
    val channels: Int,
    val memoryUsage: Long
)
