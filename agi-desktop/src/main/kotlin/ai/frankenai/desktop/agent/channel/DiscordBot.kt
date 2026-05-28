package ai.frankenai.desktop.agent.channel

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.serialization.json.*

class DiscordBot(override val config: ChannelConfig) : ChannelBot {

    override val type = ChannelType.DISCORD
    private val client = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private var running = false

    override suspend fun start(onMessage: (ChannelMessage) -> Unit) {
        running = true
        RuntimeLogger.i(TAG, "Discord bot started for ${config.name} (gateway mode - requires webhook)")
    }

    override suspend fun stop() {
        running = false
        RuntimeLogger.i(TAG, "Discord bot stopped")
    }

    override suspend fun sendMessage(chatId: String, text: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val webhookUrl = config.webhookUrl
                if (webhookUrl.isEmpty()) {
                    RuntimeLogger.w(TAG, "Discord: No webhook URL configured")
                    return@withContext false
                }
                val body = buildJsonObject {
                    put("content", text.take(2000))
                }
                val request = Request.Builder()
                    .url(webhookUrl)
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                val response = client.newCall(request).execute()
                response.isSuccessful
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Discord send failed: ${e.message}")
                false
            }
        }
    }

    override fun isRunning(): Boolean = running

    companion object {
        private const val TAG = "DiscordBot"
    }
}
