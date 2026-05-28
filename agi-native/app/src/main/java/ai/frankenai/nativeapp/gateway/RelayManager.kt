package ai.frankenai.nativeapp.gateway

import android.util.Log
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class RelayConfig(
    val id: String,
    val name: String,
    val url: String,
    val token: String,
    val enabled: Boolean = true,
    val direction: String = "bidirectional",
    val allowedChannels: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

data class RelayMessage(
    val id: String,
    val sourceRelayId: String,
    val channelId: String,
    val chatId: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

class RelayManager(
    private val server: GatewayServer
) {
    companion object {
        private const val TAG = "RelayManager"
        private const val HEARTBEAT_INTERVAL = 30_000L
    }

    private val relays = ConcurrentHashMap<String, RelayConfig>()
    private val clients = ConcurrentHashMap<String, OkHttpClient>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun addRelay(config: JSONObject): RelayConfig {
        val relay = RelayConfig(
            id = config.optString("id", UUID.randomUUID().toString()),
            name = config.optString("name", "relay-${System.currentTimeMillis()}"),
            url = config.optString("url"),
            token = config.optString("token"),
            enabled = config.optBoolean("enabled", true),
            direction = config.optString("direction", "bidirectional"),
            allowedChannels = parseAllowedChannels(config.optJSONArray("allowedChannels"))
        )

        relays[relay.id] = relay
        clients[relay.id] = createHttpClient(relay.token)

        if (relay.enabled) {
            startHeartbeat(relay.id)
        }

        Log.i(TAG, "Added relay: ${relay.name} (${relay.url})")
        return relay
    }

    fun removeRelay(id: String): Boolean {
        val removed = relays.remove(id) != null
        clients.remove(id)
        if (removed) {
            Log.i(TAG, "Removed relay: $id")
        }
        return removed
    }

    fun listRelays(): List<JSONObject> {
        return relays.values.map { relay ->
            JSONObject().apply {
                put("id", relay.id)
                put("name", relay.name)
                put("url", relay.url)
                put("enabled", relay.enabled)
                put("direction", relay.direction)
                put("createdAt", relay.createdAt)
            }
        }
    }

    suspend fun forwardMessage(message: RelayMessage): Boolean {
        val enabledRelays = relays.values.filter { it.enabled }

        return enabledRelays.all { relay ->
            if (relay.allowedChannels.isNotEmpty() && message.channelId !in relay.allowedChannels) {
                return@all true
            }

            try {
                val client = clients[relay.id] ?: return@all false
                val payload = JSONObject().apply {
                    put("id", message.id)
                    put("sourceRelayId", message.sourceRelayId)
                    put("channelId", message.channelId)
                    put("chatId", message.chatId)
                    put("content", message.content)
                    put("timestamp", message.timestamp)
                }

                val request = Request.Builder()
                    .url("${relay.url}/api/relay/incoming")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .header("Authorization", "Bearer ${relay.token}")
                    .build()

                val response = client.newCall(request).execute()
                val success = response.isSuccessful
                if (!success) {
                    Log.w(TAG, "Failed to forward message to relay: ${relay.name}")
                }
                success
            } catch (e: Exception) {
                Log.e(TAG, "Error forwarding to relay: ${relay.name}", e)
                false
            }
        }
    }

    suspend fun handleIncomingMessage(payload: JSONObject): Boolean {
        val relayId = payload.optString("sourceRelayId")
        val relay = relays[relayId] ?: return false

        if (!relay.enabled) return false

        val channelId = payload.optString("channelId")
        val chatId = payload.optString("chatId")
        val content = payload.optString("content")

        return try {
            server.sessionManager.processRelayMessage(
                relayId = relayId,
                channelId = channelId,
                chatId = chatId,
                message = content
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to process relay message", e)
            false
        }
    }

    private fun startHeartbeat(relayId: String) {
        scope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL)
                val relay = relays[relayId] ?: break
                if (!relay.enabled) continue

                try {
                    val client = clients[relayId] ?: continue
                    val request = Request.Builder()
                        .url("${relay.url}/api/health")
                        .get()
                        .header("Authorization", "Bearer ${relay.token}")
                        .build()

                    val response = client.newCall(request).execute()
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Relay heartbeat failed: ${relay.name}")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Relay heartbeat error: ${relay.name}", e)
                }
            }
        }
    }

    private fun createHttpClient(token: String): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    private fun parseAllowedChannels(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        return List(array.length()) { array.getString(it) }
    }

    fun shutdown() {
        scope.cancel()
        clients.values.forEach { it.dispatcher.executorService.shutdown() }
    }
}
